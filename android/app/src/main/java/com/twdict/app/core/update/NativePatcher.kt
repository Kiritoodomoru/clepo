package com.twdict.app.core.update

/**
 * JNI bridge to native HDiffPatch (`libhpatchz.so`) for applying binary differential APK patches.
 */
object NativePatcher {

    init {
        System.loadLibrary("hpatchz")
    }

    /**
     * Applies [patchPath] onto [oldApkPath], writing the reconstructed APK to [outApkPath].
     *
     * @return `0` on `HPATCH_SUCCESS`, or a non-zero HDiffPatch error code on failure.
     */
    external fun applyPatch(
        oldApkPath: String,
        patchPath: String,
        outApkPath: String,
    ): Int
}
