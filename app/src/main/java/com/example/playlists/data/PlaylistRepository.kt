package com.example.playlists.data

import androidx.room.withTransaction
import com.example.core.database.AppDatabase
import com.example.core.database.ChannelUserStateSnapshot
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.settings.data.GroupOverrideRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Privacy-safe playlist summary shared across UI and assistant layers.
 * Intentionally omits m3uUrl, serverUrl, username, and password.
 */
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val type: String,
    val channelCount: Int,
    val lastUpdatedAt: Long,
    val lastError: String?,
)

data class PlaylistImportStatus(
    val activePlaylistIds: Set<Long> = emptySet(),
    val lastErrorMessage: String? = null,
) {
    val isImporting: Boolean get() = activePlaylistIds.isNotEmpty()
}

class PlaylistRepository(
    private val database: AppDatabase,
    private val okHttpClient: OkHttpClient,
    private val m3uStreamParser: M3uStreamParser,
    private val xtreamClient: XtreamClient,
    private val groupOverrideRepository: GroupOverrideRepository? = null,
) {
    private val playlistDao = database.playlistDao()
    private val channelDao = database.channelDao()

    val playlists: Flow<List<PlaylistEntity>> = playlistDao.observePlaylists()
    val playlistSummaries: Flow<List<PlaylistSummary>> = playlistDao.observePlaylists()
        .map { list ->
            list.map { entity ->
                PlaylistSummary(
                    id = entity.id,
                    name = entity.name,
                    type = entity.type,
                    channelCount = entity.channelCount,
                    lastUpdatedAt = entity.lastUpdatedAt,
                    lastError = entity.lastError,
                )
            }
        }
    val playlistCount: Flow<Int> = playlistDao.observePlaylistCount()

    private val _importStatus = MutableStateFlow(PlaylistImportStatus())
    val importStatus: StateFlow<PlaylistImportStatus> = _importStatus.asStateFlow()

    suspend fun getPlaylistSummaries(): List<PlaylistSummary> = withContext(Dispatchers.IO) {
        playlistSummaries.first()
    }

    suspend fun addM3uPlaylist(
        name: String,
        url: String,
        customEpgUrl: String = "",
    ): Result<Int> {
        val cleanName = name.trim()
        val cleanUrl = url.trim()
        val cleanEpg = customEpgUrl.trim()
        if (cleanName.isBlank()) {
            val error = PlaylistImportException("Please enter a playlist name.")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            val error = PlaylistImportException("Playlist URL must start with http:// or https://")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }
        if (cleanUrl.toHttpUrlOrNull() == null) {
            val error = PlaylistImportException("Invalid playlist URL format.")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }
        if (cleanEpg.isNotEmpty() && !isValidHttpUrl(cleanEpg)) {
            val error = PlaylistImportException("TV Guide URL must be a valid http:// or https:// URL.")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }

        val playlistId = withContext(Dispatchers.IO) {
            playlistDao.insertPlaylist(
                PlaylistEntity(
                    name = cleanName,
                    type = PlaylistType.M3U.name,
                    m3uUrl = cleanUrl,
                    customEpgUrl = cleanEpg,
                ),
            )
        }
        return refreshPlaylist(playlistId)
    }

    suspend fun addXtreamPlaylist(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        customEpgUrl: String = "",
    ): Result<Int> {
        val cleanName = name.trim()
        val cleanServer = serverUrl.trim().trimEnd('/')
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        val cleanEpg = customEpgUrl.trim()

        if (cleanName.isBlank()) {
            val error = PlaylistImportException("Please enter a playlist name.")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }
        if (!cleanServer.startsWith("http://", ignoreCase = true) &&
            !cleanServer.startsWith("https://", ignoreCase = true)
        ) {
            val error = PlaylistImportException("Server URL must start with http:// or https://")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }
        if (cleanServer.toHttpUrlOrNull() == null) {
            val error = PlaylistImportException("Invalid server URL format.")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }
        if (cleanUser.isBlank() || cleanPass.isBlank()) {
            val error = PlaylistImportException("Username and password are required.")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }
        if (cleanEpg.isNotEmpty() && !isValidHttpUrl(cleanEpg)) {
            val error = PlaylistImportException("TV Guide URL must be a valid http:// or https:// URL.")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }

        val autoEpgUrl = buildXtreamXmltvUrl(cleanServer, cleanUser, cleanPass).orEmpty()
        val playlistId = withContext(Dispatchers.IO) {
            playlistDao.insertPlaylist(
                PlaylistEntity(
                    name = cleanName,
                    type = PlaylistType.XTREAM.name,
                    serverUrl = cleanServer,
                    username = cleanUser,
                    password = cleanPass,
                    autoEpgUrl = autoEpgUrl,
                    customEpgUrl = cleanEpg,
                ),
            )
        }
        return refreshPlaylist(playlistId)
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        withContext(Dispatchers.IO) {
            playlistDao.updatePlaylistName(playlistId, trimmed)
        }
    }

    suspend fun updateCustomEpgUrl(playlistId: Long, customEpgUrl: String): Result<Unit> {
        val trimmed = customEpgUrl.trim()
        if (trimmed.isNotEmpty() && !isValidHttpUrl(trimmed)) {
            val error = PlaylistImportException("TV Guide URL must be a valid http:// or https:// URL.")
            _importStatus.update { it.copy(lastErrorMessage = error.message) }
            return Result.failure(error)
        }
        withContext(Dispatchers.IO) {
            playlistDao.updateCustomEpgUrl(playlistId, trimmed)
        }
        return Result.success(Unit)
    }

    suspend fun deletePlaylist(playlistId: Long) {
        withContext(Dispatchers.IO) {
            playlistDao.deletePlaylistById(playlistId)
        }
    }

    fun clearError() {
        _importStatus.update { it.copy(lastErrorMessage = null) }
    }

    suspend fun refreshPlaylist(playlistId: Long): Result<Int> {
        _importStatus.update {
            it.copy(
                activePlaylistIds = it.activePlaylistIds + playlistId,
                lastErrorMessage = null,
            )
        }

        return try {
            val count = withContext(Dispatchers.IO) {
                val playlist = playlistDao.getPlaylistById(playlistId)
                    ?: throw PlaylistImportException("Playlist not found.")

                val importedCount = when (playlist.type) {
                    PlaylistType.M3U.name -> importM3u(playlist)
                    PlaylistType.XTREAM.name -> importXtream(playlist)
                    else -> throw PlaylistImportException("Unsupported playlist type.")
                }

                playlistDao.updatePlaylistStatus(
                    id = playlistId,
                    channelCount = importedCount,
                    lastUpdatedAt = System.currentTimeMillis(),
                    lastError = null,
                )
                importedCount
            }
            Result.success(count)
        } catch (t: Throwable) {
            val message = toUserFriendlyError(t)
            withContext(Dispatchers.IO) {
                val existing = playlistDao.getPlaylistById(playlistId)
                if (existing != null) {
                    playlistDao.updatePlaylistStatus(
                        id = playlistId,
                        channelCount = existing.channelCount,
                        lastUpdatedAt = existing.lastUpdatedAt,
                        lastError = message,
                    )
                }
            }
            _importStatus.update { it.copy(lastErrorMessage = message) }
            Result.failure(PlaylistImportException(message, t))
        } finally {
            _importStatus.update {
                it.copy(activePlaylistIds = it.activePlaylistIds - playlistId)
            }
        }
    }

    private suspend fun importM3u(playlist: PlaylistEntity): Int {
        val httpUrl = playlist.m3uUrl.toHttpUrlOrNull()
            ?: throw PlaylistImportException("Invalid M3U URL.")

        val request = Request.Builder().url(httpUrl).get().build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val message = when (response.code) {
                    401, 403 -> "Access denied (HTTP ${response.code}). Check the URL or credentials."
                    404 -> "Playlist file not found (HTTP 404). Check the URL."
                    in 500..599 -> "Server error (HTTP ${response.code}). Try again later."
                    else -> "Download failed with HTTP ${response.code}."
                }
                throw PlaylistImportException(message)
            }

            val body = response.body
                ?: throw PlaylistImportException("Server returned an empty playlist response.")

            var parseResult = M3uParseResult(channelCount = 0)
            database.withTransaction {
                val overrideRepo = groupOverrideRepository ?: GroupOverrideRepository(database)
                var currentOverrides = overrideRepo.getOverridesForPlaylist(playlist.id).associateBy { it.originalGroupName }
                val preserved = channelDao.getSavedUserStatesForPlaylist(playlist.id)
                    .associateBy { it.streamUrl }
                channelDao.deleteChannelsByPlaylistId(playlist.id)
                parseResult = m3uStreamParser.parseWithMetadata(
                    inputStream = body.byteStream(),
                    playlistId = playlist.id,
                ) { batch ->
                    val batchGroups = batch.map { it.groupTitle.ifBlank { "Uncategorized" } }.distinct()
                    val newGroups = batchGroups.filter { !currentOverrides.containsKey(it) }
                    if (newGroups.isNotEmpty() || currentOverrides.isEmpty()) {
                        currentOverrides = overrideRepo.syncPlaylistGroupsOnImport(playlist.id, batchGroups)
                    }
                    val transformed = batch.map { channel ->
                        val origGroup = channel.groupTitle.ifBlank { "Uncategorized" }
                        val override = currentOverrides[origGroup]
                        val effectiveGroupTitle = override?.customName?.takeIf { it.isNotBlank() } ?: origGroup
                        val isGroupHidden = override?.let { !it.isEnabled } ?: false
                        channel.copy(
                            originalGroupTitle = origGroup,
                            groupTitle = effectiveGroupTitle,
                            isGroupHidden = isGroupHidden,
                        )
                    }
                    channelDao.insertChannels(applyPreservedUserState(transformed, preserved))
                }
                val discoveredEpg = parseResult.discoveredEpgUrl.orEmpty()
                if (discoveredEpg != playlist.autoEpgUrl) {
                    playlistDao.updateAutoEpgUrl(playlist.id, discoveredEpg)
                }
            }
            return parseResult.channelCount
        }
    }

    private suspend fun importXtream(playlist: PlaylistEntity): Int {
        var count = 0
        database.withTransaction {
            val autoEpg = buildXtreamXmltvUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
            ).orEmpty()
            if (autoEpg.isNotEmpty() && autoEpg != playlist.autoEpgUrl) {
                playlistDao.updateAutoEpgUrl(playlist.id, autoEpg)
            }
            val overrideRepo = groupOverrideRepository ?: GroupOverrideRepository(database)
            var currentOverrides = overrideRepo.getOverridesForPlaylist(playlist.id).associateBy { it.originalGroupName }
            val preserved = channelDao.getSavedUserStatesForPlaylist(playlist.id)
                .associateBy { it.streamUrl }
            channelDao.deleteChannelsByPlaylistId(playlist.id)
            count = xtreamClient.fetchLiveStreams(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                playlistId = playlist.id,
            ) { batch ->
                val batchGroups = batch.map { it.groupTitle.ifBlank { "Uncategorized" } }.distinct()
                val newGroups = batchGroups.filter { !currentOverrides.containsKey(it) }
                if (newGroups.isNotEmpty() || currentOverrides.isEmpty()) {
                    currentOverrides = overrideRepo.syncPlaylistGroupsOnImport(playlist.id, batchGroups)
                }
                val transformed = batch.map { channel ->
                    val origGroup = channel.groupTitle.ifBlank { "Uncategorized" }
                    val override = currentOverrides[origGroup]
                    val effectiveGroupTitle = override?.customName?.takeIf { it.isNotBlank() } ?: origGroup
                    val isGroupHidden = override?.let { !it.isEnabled } ?: false
                    channel.copy(
                        originalGroupTitle = origGroup,
                        groupTitle = effectiveGroupTitle,
                        isGroupHidden = isGroupHidden,
                    )
                }
                channelDao.insertChannels(applyPreservedUserState(transformed, preserved))
            }
        }
        return count
    }

    private fun applyPreservedUserState(
        batch: List<com.example.core.database.ChannelEntity>,
        preserved: Map<String, ChannelUserStateSnapshot>,
    ): List<com.example.core.database.ChannelEntity> {
        if (preserved.isEmpty()) return batch
        return batch.map { channel ->
            val saved = preserved[channel.streamUrl]
            if (saved != null) {
                channel.copy(
                    isFavorite = saved.isFavorite,
                    lastWatchedAt = saved.lastWatchedAt,
                    manualGuideChannelId = saved.manualGuideChannelId,
                    isHidden = saved.isHidden,
                )
            } else {
                channel
            }
        }
    }

    private fun isValidHttpUrl(raw: String): Boolean {
        return (raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)) &&
            raw.toHttpUrlOrNull() != null
    }

    private fun buildXtreamXmltvUrl(
        serverUrl: String,
        username: String,
        password: String,
    ): String? {
        val base = serverUrl.trim().trimEnd('/').toHttpUrlOrNull() ?: return null
        return base.newBuilder()
            .addPathSegment("xmltv.php")
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
            .build()
            .toString()
    }

    private fun toUserFriendlyError(t: Throwable): String {
        return when (t) {
            is PlaylistImportException -> t.message ?: "Failed to import playlist."
            is UnknownHostException ->
                "Could not find the server. Check the URL and your internet connection."
            is SocketTimeoutException ->
                "Connection timed out while downloading the playlist."
            is ConnectException ->
                "Could not connect to the server. Check the URL and port."
            is SSLException ->
                "HTTPS security error. Check the server address or try http:// if supported."
            is IOException ->
                t.message?.takeIf { it.isNotBlank() }
                    ?: "Network error while downloading playlist."
            else -> t.message?.takeIf { it.isNotBlank() } ?: "Unexpected error during import."
        }
    }
}
