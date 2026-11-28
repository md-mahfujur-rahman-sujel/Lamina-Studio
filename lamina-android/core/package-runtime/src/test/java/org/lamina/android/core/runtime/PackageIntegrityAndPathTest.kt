package org.lamina.android.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageIntegrityAndPathTest {

    @Test
    fun `sha256Hex produces deterministic 64-char hex digest`() {
        val hash = Sha256IntegrityChecker.sha256Hex("lamina-theme".toByteArray(Charsets.UTF_8))
        assertEquals(64, hash.length)
        assertTrue(Sha256IntegrityChecker.isValidSha256Hex(hash))
    }

    @Test
    fun `validateFontAsset distinguishes TTF and OTF renderability from WOFF2 container and rejects corrupted headers`() {
        val ttf = byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x00, 0x08)
        val ttfResult = PackageValidator.validateFontAsset("Custom.ttf", ttf)
        assertTrue(ttfResult.valid)
        assertTrue(ttfResult.renderableOnAndroidTypeface)

        val otf = byteArrayOf(0x4F, 0x54, 0x54, 0x4F, 0x00, 0x08)
        val otfResult = PackageValidator.validateFontAsset("Editorial.otf", otf)
        assertTrue(otfResult.valid)
        assertTrue(otfResult.renderableOnAndroidTypeface)

        val woff2 = byteArrayOf(0x77, 0x4F, 0x46, 0x32, 0x00, 0x01, 0x00, 0x00)
        val woff2Result = PackageValidator.validateFontAsset("WebDisplay.woff2", woff2)
        assertTrue(woff2Result.valid)
        assertFalse(woff2Result.renderableOnAndroidTypeface)
        assertNotNull(woff2Result.warning)

        val zeroTableTtf = ByteArray(16).apply {
            this[1] = 0x01 // valid 0x00010000 magic, numTables = 0 (corrupted)
        }
        assertFalse(PackageValidator.validateFontAsset("ZeroTables.ttf", zeroTableTtf).valid)

        val mzExe = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00, 0x03)
        assertFalse(PackageValidator.validateFontBinary("Spoof.ttf", mzExe).first)
    }

    @Test
    fun `validateWallpaperAsset checks image headers and rejects truncated or corrupted images`() {
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A)
        assertTrue(PackageValidator.validateWallpaperAsset("home.png", pngMagic).first)

        val corruptedPng = ByteArray(24).apply {
            this[0] = 0x89.toByte(); this[1] = 0x50; this[2] = 0x4E; this[3] = 0x47
            this[4] = 0x0D; this[5] = 0x0A; this[6] = 0x1A; this[7] = 0x0A
            // Missing IHDR at 12..15
        }
        assertFalse(PackageValidator.validateWallpaperAsset("corrupt.png", corruptedPng).first)

        val truncatedJpeg = ByteArray(20).apply {
            this[0] = 0xFF.toByte(); this[1] = 0xD8.toByte(); this[2] = 0xFF.toByte()
            // Missing FF D9 EOI
        }
        assertFalse(PackageValidator.validateWallpaperAsset("truncated.jpg", truncatedJpeg).first)

        val validJpeg = ByteArray(20).apply {
            this[0] = 0xFF.toByte(); this[1] = 0xD8.toByte(); this[2] = 0xFF.toByte()
            this[18] = 0xFF.toByte(); this[19] = 0xD9.toByte()
        }
        assertTrue(PackageValidator.validateWallpaperAsset("valid.jpg", validJpeg).first)

        val corruptedWebp = "RIFF\u0000\u0000\u0000\u0000WEBPBAD!".toByteArray(Charsets.US_ASCII)
        assertFalse(PackageValidator.validateWallpaperAsset("bad.webp", corruptedWebp).first)
    }

    @Test
    fun `svg sanitization blocks scripts, event handlers, XXE, foreignObject, and external refs`() {
        val safeSvg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect width=\"10\" height=\"10\"/></svg>"
        assertTrue(PackageValidator.validateWallpaperAsset("home.svg", safeSvg.toByteArray()).first)
        assertTrue(PackageValidator.validateIconAsset("mail.svg", safeSvg.toByteArray()).first)

        val payloads = listOf(
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\" onload=\"fetch('x')\"></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><a href=\"javascript:alert(1)\">x</a></svg>",
            "<!DOCTYPE svg [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><svg>&xxe;</svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><foreignObject><body>hi</body></foreignObject></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><image href=\"https://evil.example/a.png\"/></svg>",
        )
        for (evil in payloads) {
            assertFalse("Expected rejection for: $evil", PackageValidator.validateIconAsset("evil.svg", evil.toByteArray()).first)
        }
    }

    @Test
    fun `isSafeArchiveEntryPath blocks path traversal, unnormalized segments, and executables`() {
        assertTrue(PackageValidator.isSafeArchiveEntryPath("assets/wallpapers/home.svg"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("./assets/wallpapers/home.svg"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("assets//wallpapers/home.svg"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("../../etc/passwd"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("/system/fonts/font.ttf"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("assets\\wallpapers\\home.svg"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("scripts/service.sh"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("overlay/app.apk"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("payload/run.ps1"))
        assertFalse(PackageValidator.isSafeArchiveEntryPath("payload/hook.js"))
    }
}
