package com.example.addons.data

import java.net.URLEncoder

object AddonRequestRouter {

    fun supportsResource(
        manifest: StremioManifest,
        resourceName: String,
        type: String,
        targetId: String? = null,
    ): Boolean {
        val resourceSpec = manifest.resources.firstOrNull {
            it.name.equals(resourceName, ignoreCase = true)
        } ?: return false

        val effectiveTypes = resourceSpec.types?.takeIf { it.isNotEmpty() } ?: manifest.types
        if (effectiveTypes.isNotEmpty() && effectiveTypes.none { it.equals(type, ignoreCase = true) }) {
            return false
        }

        if (!targetId.isNullOrBlank()) {
            val effectivePrefixes = resourceSpec.idPrefixes ?: manifest.idPrefixes
            if (effectivePrefixes.isNotEmpty()) {
                val baseId = targetId.substringBefore(':')
                val matchesPrefix = effectivePrefixes.any { prefix ->
                    prefix.isNotBlank() && (targetId.startsWith(prefix) || baseId.startsWith(prefix))
                }
                if (!matchesPrefix) return false
            }
        }

        return true
    }

    fun supportsCatalog(
        manifest: StremioManifest,
        type: String,
        catalogId: String,
    ): Boolean {
        if (!supportsResource(manifest = manifest, resourceName = "catalog", type = type)) {
            return false
        }
        return manifest.catalogs.any { catalog ->
            catalog.type.equals(type, ignoreCase = true) && catalog.id == catalogId
        }
    }

    fun buildCatalogUrl(
        baseUrl: String,
        type: String,
        catalogId: String,
        extras: Map<String, String> = emptyMap(),
    ): String {
        val cleanBase = baseUrl.trimEnd('/')
        val encodedType = encodeSegment(type)
        val encodedId = encodeSegment(catalogId)
        val extraEntries = extras.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
        return if (extraEntries.isEmpty()) {
            "$cleanBase/catalog/$encodedType/$encodedId.json"
        } else {
            val extraSegment = extraEntries.joinToString("&") { (k, v) ->
                "${encodeSegment(k)}=${encodeSegment(v)}"
            }
            "$cleanBase/catalog/$encodedType/$encodedId/$extraSegment.json"
        }
    }

    fun buildMetaUrl(
        baseUrl: String,
        type: String,
        id: String,
    ): String {
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/meta/${encodeSegment(type)}/${encodeSegment(id)}.json"
    }

    fun buildStreamUrl(
        baseUrl: String,
        type: String,
        id: String,
    ): String {
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/stream/${encodeSegment(type)}/${encodeSegment(id)}.json"
    }

    fun buildSubtitlesUrl(
        baseUrl: String,
        type: String,
        id: String,
    ): String {
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/subtitles/${encodeSegment(type)}/${encodeSegment(id)}.json"
    }

    private fun encodeSegment(value: String): String {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
