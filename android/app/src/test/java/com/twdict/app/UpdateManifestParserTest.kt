package com.twdict.app

import com.twdict.app.core.update.ChainPatchHop
import com.twdict.app.core.update.UpdateManifest
import com.twdict.app.core.update.UpdateManifestParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateManifestParserTest {

    @Test
    fun `resolveUrl handles relative and absolute URLs`() {
        assertEquals(
            "https://updates.clepo.app/patches/v4_to_v5.patch",
            UpdateManifestParser.resolveUrl("https://updates.clepo.app/", "patches/v4_to_v5.patch"),
        )
        assertEquals(
            "https://cdn.example.com/clepo-v5.apk",
            UpdateManifestParser.resolveUrl("https://updates.clepo.app", "https://cdn.example.com/clepo-v5.apk"),
        )
    }

    @Test
    fun `findChainPath traverses multi-hop chain to latest version`() {
        val manifest = UpdateManifest(
            appSlug = "clepo",
            latestVersionCode = 7,
            latestVersionName = "2.1.0",
            fullApkUrl = "clepo-v7.apk",
            fullApkSha256 = "aaa",
            archivedSha256 = emptyMap(),
            patches = emptyMap(),
            chainPatches = mapOf(
                4 to ChainPatchHop(4, 5, "patches/v4_to_v5.patch", "h45"),
                5 to ChainPatchHop(5, 6, "patches/v5_to_v6.patch", "h56"),
                6 to ChainPatchHop(6, 7, "patches/v6_to_v7.patch", "h67"),
            ),
        )

        val hops = manifest.findChainPath(4)
        assertEquals(listOf(5, 6, 7), hops?.map { it.toVersionCode })
    }

    @Test
    fun `findChainPath returns null when chain is broken or cyclic`() {
        val broken = UpdateManifest(
            appSlug = "clepo",
            latestVersionCode = 7,
            latestVersionName = "2.1.0",
            fullApkUrl = "clepo-v7.apk",
            fullApkSha256 = "aaa",
            archivedSha256 = emptyMap(),
            patches = emptyMap(),
            chainPatches = mapOf(
                4 to ChainPatchHop(4, 5, "patches/v4_to_v5.patch", "h45"),
                6 to ChainPatchHop(6, 7, "patches/v6_to_v7.patch", "h67"),
            ),
        )
        assertNull(broken.findChainPath(4))

        val cyclic = broken.copy(
            chainPatches = mapOf(
                4 to ChainPatchHop(4, 5, "p1", "h1"),
                5 to ChainPatchHop(5, 4, "p2", "h2"),
            ),
        )
        assertNull(cyclic.findChainPath(4))
    }
}
