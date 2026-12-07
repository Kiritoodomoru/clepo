#include <jni.h>
#include <android/log.h>
#include "hpatch.h"

#define LOG_TAG "ClepoNativePatcher"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
constexpr int kInvalidArgsError = 1;
constexpr int64_t kDefaultCacheMemory = -1; // Uses HDiffPatch's 4 MiB default I/O cache
constexpr size_t kSingleThread = 1;
constexpr unsigned int kEnableChecksum = 1;
} // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_twdict_app_core_update_NativePatcher_applyPatch(
    JNIEnv *env,
    jobject /* thiz */,
    jstring oldApkPath,
    jstring patchPath,
    jstring outApkPath
) {
    if (oldApkPath == nullptr || patchPath == nullptr || outApkPath == nullptr) {
        LOGE("applyPatch called with null path argument");
        return kInvalidArgsError;
    }

    const char *cOldApkPath = env->GetStringUTFChars(oldApkPath, nullptr);
    const char *cPatchPath = env->GetStringUTFChars(patchPath, nullptr);
    const char *cOutApkPath = env->GetStringUTFChars(outApkPath, nullptr);

    int result = kInvalidArgsError;
    if (cOldApkPath != nullptr && cPatchPath != nullptr && cOutApkPath != nullptr) {
        LOGI("Applying HDiffPatch: old=%s patch=%s out=%s", cOldApkPath, cPatchPath, cOutApkPath);
        result = hpatchz(
            cOldApkPath,
            cPatchPath,
            cOutApkPath,
            kDefaultCacheMemory,
            kSingleThread,
            kEnableChecksum
        );
        if (result == 0) {
            LOGI("HDiffPatch succeeded (result=0)");
        } else {
            LOGE("HDiffPatch failed with error code %d", result);
        }
    } else {
        LOGE("Failed to acquire UTF chars from JNI string arguments");
    }

    if (cOutApkPath != nullptr) {
        env->ReleaseStringUTFChars(outApkPath, cOutApkPath);
    }
    if (cPatchPath != nullptr) {
        env->ReleaseStringUTFChars(patchPath, cPatchPath);
    }
    if (cOldApkPath != nullptr) {
        env->ReleaseStringUTFChars(oldApkPath, cOldApkPath);
    }

    return static_cast<jint>(result);
}
