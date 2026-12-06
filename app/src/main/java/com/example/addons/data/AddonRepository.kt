package com.example.addons.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.database.AddonDao
import com.example.core.database.AddonEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.addonsSeedDataStore by preferencesDataStore(name = "addons_seed_state")

class AddonRepository(
    private val addonDao: AddonDao,
    private val httpClient: StremioHttpClient,
    private val context: Context? = null,
) {
    private val keyCinemetaSeeded = booleanPreferencesKey("cinemeta_seeded_v1")
    private val seedMutex = Mutex()

    private val _isSeedingBuiltInAddons = MutableStateFlow(false)
    val isSeedingBuiltInAddons: StateFlow<Boolean> = _isSeedingBuiltInAddons.asStateFlow()

    private val _builtInSeedError = MutableStateFlow<String?>(null)
    val builtInSeedError: StateFlow<String?> = _builtInSeedError.asStateFlow()

    val addons: Flow<List<RegisteredAddon>> = addonDao.observeAllAddons().map { entities ->
        entities.mapNotNull { it.toRegisteredAddonOrNull() }
    }

    val enabledAddons: Flow<List<RegisteredAddon>> = addonDao.observeEnabledAddons().map { entities ->
        entities.mapNotNull { it.toRegisteredAddonOrNull() }
    }

    val addonCount: Flow<Int> = addonDao.observeAddonCount()

    suspend fun ensureBuiltInAddonsSeeded() {
        val appContext = context?.applicationContext ?: return
        seedMutex.withLock {
            val alreadySeeded = runCatching {
                appContext.addonsSeedDataStore.data.map { it[keyCinemetaSeeded] ?: false }.first()
            }.getOrDefault(false)
            if (alreadySeeded) return

            val existing = addonDao.getByManifestUrl(BUILTIN_CINEMETA_MANIFEST_URL)
            if (existing != null) {
                markCinemetaSeeded(appContext)
                return
            }

            _isSeedingBuiltInAddons.value = true
            _builtInSeedError.value = null
            try {
                addAddon(BUILTIN_CINEMETA_MANIFEST_URL)
                markCinemetaSeeded(appContext)
            } catch (t: Throwable) {
                _builtInSeedError.value = t.message ?: "Unable to reach built-in catalog addon."
            } finally {
                _isSeedingBuiltInAddons.value = false
            }
        }
    }

    private suspend fun markCinemetaSeeded(appContext: Context) {
        runCatching {
            appContext.addonsSeedDataStore.edit { prefs ->
                prefs[keyCinemetaSeeded] = true
            }
        }
    }

    suspend fun addAddon(rawUrl: String): RegisteredAddon {
        val normalizedUrl = StremioUrlUtils.normalizeManifestUrl(rawUrl)
        val domain = StremioUrlUtils.extractDomainOnly(normalizedUrl)
        val existing = addonDao.getByManifestUrl(normalizedUrl)

        val (rawManifest, manifest) = try {
            httpClient.fetchManifest(normalizedUrl)
        } catch (t: Throwable) {
            throw IllegalStateException(StremioUrlUtils.sanitizeErrorMessage(t, domain))
        }

        val now = System.currentTimeMillis()
        if (existing != null) {
            val updated = existing.copy(
                domain = domain,
                manifestId = manifest.id,
                name = manifest.name,
                version = manifest.version,
                description = manifest.description,
                manifestJson = rawManifest,
                isEnabled = true,
            )
            addonDao.updateAddon(updated)
            httpClient.clearCatalogCache()
            return updated.toRegisteredAddon(manifest)
        }

        val nextOrder = (addonDao.getMaxSortOrder() ?: -1) + 1
        val entity = AddonEntity(
            manifestUrl = normalizedUrl,
            domain = domain,
            manifestId = manifest.id,
            name = manifest.name,
            version = manifest.version,
            description = manifest.description,
            manifestJson = rawManifest,
            isEnabled = true,
            sortOrder = nextOrder,
            addedAt = now,
        )
        val newId = addonDao.insertAddon(entity)
        httpClient.clearCatalogCache()
        return entity.copy(id = newId).toRegisteredAddon(manifest)
    }

    suspend fun setAddonEnabled(addonId: Long, enabled: Boolean) {
        addonDao.setAddonEnabled(addonId, enabled)
        httpClient.clearCatalogCache()
    }

    suspend fun moveAddon(addonId: Long, moveUp: Boolean) {
        val ordered = addonDao.getAllAddonsOrdered().toMutableList()
        val index = ordered.indexOfFirst { it.id == addonId }
        if (index < 0) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in ordered.indices) return
        val item = ordered.removeAt(index)
        ordered.add(targetIndex, item)
        addonDao.updateSortOrders(ordered.map { it.id })
        httpClient.clearCatalogCache()
    }

    suspend fun removeAddon(addonId: Long) {
        addonDao.deleteById(addonId)
        httpClient.clearCatalogCache()
    }

    suspend fun getEnabledAddonEntities(): List<Pair<AddonEntity, StremioManifest>> {
        return addonDao.getEnabledAddonsOrdered().mapNotNull { entity ->
            val manifest = runCatching { StremioJsonParser.parseManifest(entity.manifestJson) }.getOrNull()
                ?: return@mapNotNull null
            entity to manifest
        }
    }

    private fun AddonEntity.toRegisteredAddonOrNull(): RegisteredAddon? {
        val manifest = runCatching { StremioJsonParser.parseManifest(manifestJson) }.getOrNull()
            ?: return null
        return toRegisteredAddon(manifest)
    }

    private fun AddonEntity.toRegisteredAddon(manifest: StremioManifest): RegisteredAddon {
        return RegisteredAddon(
            id = id,
            domain = domain,
            manifestId = manifestId,
            name = name,
            version = version,
            description = description,
            isEnabled = isEnabled,
            sortOrder = sortOrder,
            manifest = manifest,
        )
    }

    companion object {
        const val BUILTIN_CINEMETA_MANIFEST_URL = "https://v3-cinemeta.strem.io/manifest.json"
    }
}
