package com.twdict.app.core.update

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.twdict.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class ApkUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val updatesDir = File(applicationContext.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
        val candidateBaseUrls = listOf(
            BuildConfig.UPDATE_BASE_URL,
            FALLBACK_GITHUB_BASE_URL,
        ).distinct()

        var resolvedBaseUrl: String? = null
        var resolvedManifest: UpdateManifest? = null
        for (candidate in candidateBaseUrls) {
            val manifestUrl = UpdateManifestParser.resolveUrl(candidate, "version.json")
            val parsed = runCatching {
                val json = fetchString(manifestUrl) ?: return@runCatching null
                UpdateManifestParser.parse(json)
            }.onFailure { t ->
                Log.w(TAG, "Failed to fetch or parse update manifest from $manifestUrl", t)
            }.getOrNull()

            if (parsed != null) {
                resolvedBaseUrl = candidate
                resolvedManifest = parsed
                break
            }
        }

        val baseUrl = resolvedBaseUrl ?: return@withContext Result.retry()
        val manifest = resolvedManifest ?: return@withContext Result.retry()

        val currentVersionCode = BuildConfig.VERSION_CODE
        if (currentVersionCode >= manifest.latestVersionCode) {
            cleanAllArtifacts(updatesDir)
            UpdateStateRepository.clearReadyUpdate()
            Log.i(TAG, "App is up to date (installed=$currentVersionCode, latest=${manifest.latestVersionCode})")
            return@withContext Result.success()
        }

        val targetApkName = "${BuildConfig.APP_SLUG}-v${manifest.latestVersionCode}.apk"
        val targetApk = File(updatesDir, targetApkName)

        // Remove stale files from older target versions while preserving a valid cached target APK
        cleanStaleArtifacts(updatesDir, keepFileName = targetApkName)

        // Already-patched cache hit
        if (targetApk.exists()) {
            if (verifySha256(targetApk, manifest.fullApkSha256)) {
                Log.i(TAG, "Verified cached update APK hit: ${targetApk.name}")
                emitReadyAndNotify(manifest, targetApk)
                return@withContext Result.success()
            } else {
                Log.w(TAG, "Cached APK checksum mismatch; deleting ${targetApk.name}")
                targetApk.delete()
            }
        }

        val tmpOutApk = File(updatesDir, "${targetApkName}.tmp")
        tmpOutApk.delete()

        val sourceApkFile = File(applicationContext.applicationInfo.sourceDir)
        val installedSha256 = runCatching { sha256Hex(sourceApkFile) }.getOrNull()
        val expectedBaseSha256 = manifest.archivedSha256[currentVersionCode]
        val baseMatchesArchive = installedSha256 != null &&
            expectedBaseSha256 != null &&
            installedSha256.equals(expectedBaseSha256, ignoreCase = true)

        var reconstructed = false

        if (baseMatchesArchive) {
            // 1. Direct single-hop differential patch
            val directPatch = manifest.patches[currentVersionCode]
            if (directPatch != null) {
                reconstructed = applyDirectPatch(
                    baseUrl = baseUrl,
                    sourceApkPath = sourceApkFile.absolutePath,
                    patchInfo = directPatch,
                    updatesDir = updatesDir,
                    outApk = tmpOutApk,
                )
            }

            // 2. Sequential multi-hop patch chaining if no direct patch exists or direct patch failed
            if (!reconstructed) {
                val chainPath = manifest.findChainPath(currentVersionCode)
                if (chainPath != null) {
                    reconstructed = applyChainedPatches(
                        baseUrl = baseUrl,
                        sourceApkPath = sourceApkFile.absolutePath,
                        chainPath = chainPath,
                        updatesDir = updatesDir,
                        finalOutApk = tmpOutApk,
                    )
                }
            }
        } else {
            Log.i(
                TAG,
                "Base APK SHA-256 did not match archive for v$currentVersionCode; falling back to full APK",
            )
        }

        // 3. Full APK fallback
        if (!reconstructed) {
            tmpOutApk.delete()
            val fullUrl = UpdateManifestParser.resolveUrl(baseUrl, manifest.fullApkUrl)
            Log.i(TAG, "Downloading full universal APK from $fullUrl")
            val downloaded = downloadToFile(fullUrl, tmpOutApk)
            if (!downloaded) {
                tmpOutApk.delete()
                return@withContext Result.retry()
            }
        }

        // Final SHA-256 verification before exposing APK for installation
        if (!verifySha256(tmpOutApk, manifest.fullApkSha256)) {
            Log.e(TAG, "Final reconstructed APK failed SHA-256 verification; deleting artifact")
            tmpOutApk.delete()
            targetApk.delete()
            return@withContext Result.failure()
        }

        if (targetApk.exists()) {
            targetApk.delete()
        }
        if (!tmpOutApk.renameTo(targetApk)) {
            Log.e(TAG, "Failed to finalize verified APK to ${targetApk.absolutePath}")
            tmpOutApk.delete()
            return@withContext Result.failure()
        }

        emitReadyAndNotify(manifest, targetApk)
        Result.success()
    }

    private fun applyDirectPatch(
        baseUrl: String,
        sourceApkPath: String,
        patchInfo: DirectPatchInfo,
        updatesDir: File,
        outApk: File,
    ): Boolean {
        val patchFile = File(updatesDir, "direct_v${patchInfo.fromVersionCode}.patch")
        return try {
            val url = UpdateManifestParser.resolveUrl(baseUrl, patchInfo.patchUrl)
            Log.i(TAG, "Downloading direct patch: $url")
            if (!downloadToFile(url, patchFile)) {
                return false
            }
            if (!verifySha256(patchFile, patchInfo.patchSha256)) {
                Log.w(TAG, "Direct patch SHA-256 mismatch")
                return false
            }
            val rc = NativePatcher.applyPatch(
                oldApkPath = sourceApkPath,
                patchPath = patchFile.absolutePath,
                outApkPath = outApk.absolutePath,
            )
            if (rc != 0) {
                Log.w(TAG, "NativePatcher direct patch failed with code=$rc")
                outApk.delete()
                false
            } else {
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Direct patch application threw exception", t)
            outApk.delete()
            false
        } finally {
            patchFile.delete()
        }
    }

    private fun applyChainedPatches(
        baseUrl: String,
        sourceApkPath: String,
        chainPath: List<ChainPatchHop>,
        updatesDir: File,
        finalOutApk: File,
    ): Boolean {
        var currentInputPath = sourceApkPath
        var previousIntermediate: File? = null

        try {
            chainPath.forEachIndexed { index, hop ->
                val isLastHop = index == chainPath.lastIndex
                val hopPatchFile = File(updatesDir, "chain_v${hop.fromVersionCode}_to_v${hop.toVersionCode}.patch")
                val hopOutApk = if (isLastHop) {
                    finalOutApk
                } else {
                    File(updatesDir, "intermediate_v${hop.toVersionCode}.apk")
                }

                try {
                    val url = UpdateManifestParser.resolveUrl(baseUrl, hop.patchUrl)
                    Log.i(TAG, "Downloading chain hop ${index + 1}/${chainPath.size}: $url")
                    if (!downloadToFile(url, hopPatchFile)) {
                        return false
                    }
                    if (!verifySha256(hopPatchFile, hop.patchSha256)) {
                        Log.w(TAG, "Chain hop patch SHA-256 mismatch for v${hop.fromVersionCode}->v${hop.toVersionCode}")
                        return false
                    }
                    hopOutApk.delete()
                    val rc = NativePatcher.applyPatch(
                        oldApkPath = currentInputPath,
                        patchPath = hopPatchFile.absolutePath,
                        outApkPath = hopOutApk.absolutePath,
                    )
                    if (rc != 0) {
                        Log.w(TAG, "Chain hop patch failed (rc=$rc) for v${hop.fromVersionCode}->v${hop.toVersionCode}")
                        hopOutApk.delete()
                        return false
                    }
                } finally {
                    // Immediately delete each hop's .patch file
                    hopPatchFile.delete()
                }

                // Immediately delete previous intermediate APK once the next hop succeeds
                previousIntermediate?.delete()
                if (!isLastHop) {
                    previousIntermediate = hopOutApk
                    currentInputPath = hopOutApk.absolutePath
                } else {
                    previousIntermediate = null
                }
            }
            return true
        } catch (t: Throwable) {
            Log.w(TAG, "Chained patching failed", t)
            finalOutApk.delete()
            return false
        } finally {
            previousIntermediate?.delete()
        }
    }

    private fun emitReadyAndNotify(manifest: UpdateManifest, verifiedApk: File) {
        val ready = ReadyUpdate(
            versionCode = manifest.latestVersionCode,
            versionName = manifest.latestVersionName,
            apkFile = verifiedApk,
        )
        UpdateStateRepository.publishReadyUpdate(ready)
        UpdateNotificationHelper.showUpdateReadyNotification(applicationContext, ready)
    }

    private fun fetchString(url: String): String? {
        val request = Request.Builder().url(url).get().build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "HTTP ${response.code} fetching $url")
                return null
            }
            return response.body?.string()
        }
    }

    private fun downloadToFile(url: String, destFile: File): Boolean {
        val request = Request.Builder().url(url).get().build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "HTTP ${response.code} downloading $url")
                    return false
                }
                val body = response.body ?: return false
                destFile.parentFile?.mkdirs()
                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Download error for $url", t)
            destFile.delete()
            false
        }
    }

    private fun cleanAllArtifacts(updatesDir: File) {
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".patch") || file.name.endsWith(".apk") || file.name.endsWith(".tmp"))) {
                file.delete()
            }
        }
    }

    private fun cleanStaleArtifacts(updatesDir: File, keepFileName: String) {
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name != keepFileName) {
                file.delete()
            }
        }
    }

    private fun verifySha256(file: File, expectedHex: String): Boolean {
        if (!file.exists()) return false
        val actual = runCatching { sha256Hex(file) }.getOrNull() ?: return false
        return actual.equals(expectedHex, ignoreCase = true)
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TAG = "ApkUpdateWorker"
        private const val UNIQUE_WORK_NAME = "clepo_differential_apk_update"
        private const val FALLBACK_GITHUB_BASE_URL =
            "https://github.com/Kiritoodomoru/clepo/releases/latest/download"
        const val UPDATES_DIR_NAME = "updates"

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresStorageNotLow(true)
                .build()

            val request = OneTimeWorkRequestBuilder<ApkUpdateWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
