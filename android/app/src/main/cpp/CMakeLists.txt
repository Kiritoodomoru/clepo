cmake_minimum_required(VERSION 3.22.1)
project(hpatchz LANGUAGES C CXX)

set(HDIFFPATCH_DIR "${CMAKE_CURRENT_SOURCE_DIR}/HDiffPatch")

add_library(
    hpatchz
    SHARED
    patch_jni.cpp
    "${HDIFFPATCH_DIR}/builds/android_ndk_jni_mk/hpatch.c"
    "${HDIFFPATCH_DIR}/file_for_patch.c"
    "${HDIFFPATCH_DIR}/libHDiffPatch/HPatch/patch.c"
    "${HDIFFPATCH_DIR}/libHDiffPatch/HDiff/private_diff/limit_mem_diff/adler_roll.c"
)

target_include_directories(
    hpatchz
    PRIVATE
    "${HDIFFPATCH_DIR}"
    "${HDIFFPATCH_DIR}/builds/android_ndk_jni_mk"
    "${HDIFFPATCH_DIR}/libHDiffPatch/HPatch"
)

target_compile_definitions(
    hpatchz
    PRIVATE
    ANDROID_NDK
    NDEBUG
    _LARGEFILE_SOURCE
    _IS_NEED_MAIN=0
    _IS_NEED_DIR_DIFF_PATCH=0
    _IS_NEED_SFX=0
    _IS_NEED_DEFAULT_CompressPlugin=0
    _IS_NEED_DEFAULT_ChecksumPlugin=0
    _IS_USED_MULTITHREAD=0
    _IS_NEED_BSDIFF=0
    _IS_NEED_VCDIFF=0
    _IS_NEED_CACHE_OLD_BY_COVERS=0
    _IS_NEED_CACHE_OLD_ALL=1
    _ChecksumPlugin_fadler64
    _ChecksumPlugin_crc32
    _CompressPlugin_zlib
)

target_compile_options(
    hpatchz
    PRIVATE
    -Os
)

find_library(log-lib log)
find_library(z-lib z)

target_link_libraries(
    hpatchz
    ${log-lib}
    ${z-lib}
)
