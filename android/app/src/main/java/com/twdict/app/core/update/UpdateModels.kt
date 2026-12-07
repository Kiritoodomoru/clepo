package com.twdict.app.core.update

import org.json.JSONObject
import java.io.File

data class ReadyUpdate(
    val versionCode: Int,
    val versionName: String,
    val apkFile: File,
)

data class DirectPatchInfo(
    val fromVersionCode: Int,
    val patchUrl: String,
    val patchSha256: String,
)

data class ChainPatchHop(
    val fromVersionCode: Int,
    val toVersionCode: Int,
    val patchUrl: String,
    val patchSha256: String,
)

data class UpdateManifest(
    val appSlug: String,
    val latestVersionCode: Int,
    val latestVersionName: String,
    val fullApkUrl: String,
    val fullApkSha256: String,
    val archivedSha256: Map<Int, String>,
    val patches: Map<Int, DirectPatchInfo>,
    val chainPatches: Map<Int, ChainPatchHop>,
) {
    /**
     * Finds a continuous sequential patch chain from [fromVersionCode] to [latestVersionCode],
     * or returns `null` if no valid chain exists.
     */
    fun findChainPath(fromVersionCode: Int): List<ChainPatchHop>? {
        if (fromVersionCode >= latestVersionCode) return null
        val path = mutableListOf<ChainPatchHop>()
        val visited = mutableSetOf<Int>()
        var current = fromVersionCode

        while (current != latestVersionCode) {
            if (!visited.add(current)) return null // cycle guard
            val hop = chainPatches[current] ?: return null
            if (hop.toVersionCode <= current || hop.toVersionCode > latestVersionCode) {
                return null
            }
            path.add(hop)
            current = hop.toVersionCode
        }
        return path.takeIf { it.isNotEmpty() }
    }
}

object UpdateManifestParser {

    fun parse(jsonText: String): UpdateManifest {
        val root = JSONObject(jsonText)
        val appSlug = root.optString("appSlug", "clepo")
        val latestVersionCode = root.getInt("latestVersionCode")
        val latestVersionName = root.getString("latestVersionName")
        val fullApkUrl = root.getString("fullApkUrl")
        val fullApkSha256 = root.getString("fullApkSha256").lowercase()

        val archivedMap = mutableMapOf<Int, String>()
        root.optJSONObject("archivedSha256")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                key.toIntOrNull()?.let { code ->
                    archivedMap[code] = obj.getString(key).lowercase()
                }
            }
        }

        val directPatchesMap = mutableMapOf<Int, DirectPatchInfo>()
        root.optJSONObject("patches")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val code = key.toIntOrNull() ?: continue
                val item = obj.getJSONObject(key)
                directPatchesMap[code] = DirectPatchInfo(
                    fromVersionCode = code,
                    patchUrl = item.getString("patchUrl"),
                    patchSha256 = item.getString("patchSha256").lowercase(),
                )
            }
        }

        val chainPatchesMap = mutableMapOf<Int, ChainPatchHop>()
        root.optJSONObject("chainPatches")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val fromCode = key.toIntOrNull() ?: continue
                val item = obj.getJSONObject(key)
                chainPatchesMap[fromCode] = ChainPatchHop(
                    fromVersionCode = fromCode,
                    toVersionCode = item.getInt("toVersionCode"),
                    patchUrl = item.getString("patchUrl"),
                    patchSha256 = item.getString("patchSha256").lowercase(),
                )
            }
        }

        return UpdateManifest(
            appSlug = appSlug,
            latestVersionCode = latestVersionCode,
            latestVersionName = latestVersionName,
            fullApkUrl = fullApkUrl,
            fullApkSha256 = fullApkSha256,
            archivedSha256 = archivedMap,
            patches = directPatchesMap,
            chainPatches = chainPatchesMap,
        )
    }

    fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        return "${baseUrl.trimEnd('/')}/${trimmed.trimStart('/')}"
    }
}
