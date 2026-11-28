package org.lamina.android.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TransactionalPackageImporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildZipArchive(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((path, data) in entries) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun buildValidStudioPackageEntries(
        packageId: String = "org.lamina.theme.cupertino-frost",
        tamperHomeAssetAfterHash: Boolean = false,
        omitLockWallpaper: Boolean = false,
        evilIconSvg: Boolean = false,
        bundledFontEntry: Pair<String, ByteArray>? = null,
    ): List<Pair<String, ByteArray>> {
        val iconSvg = if (evilIconSvg) {
            """<svg xmlns="http://www.w3.org/2000/svg"><foreignObject><iframe src="https://evil.test"/></foreignObject></svg>"""
        } else {
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><rect width="92" height="92" rx="24" fill="#34C759"/></svg>"""
        }

        val assets = linkedMapOf(
            "config/launcher.json" to """{"gridColumns":4,"iconSizePx":48,"maskShape":"squircle","squircleCurvature":24}""".toByteArray(),
            "config/surface.json" to """{"appearance":"light","glassPreset":"subtle-frost","glassBlurPx":22,"glassOpacity":0.72,"accentTintHex":"#007AFF"}""".toByteArray(),
            "config/typography.json" to """{"fontFamily":"sf-pro-style","displayWeight":600,"bodyWeight":400,"scale":1.0}""".toByteArray(),
            "config/animations.json" to """{"stiffness":340,"damping":28,"speedScale":1.0,"reducedMotion":false}""".toByteArray(),
            "config/compatibility.json" to """{"verificationTier":"declared","isDeviceScan":false,"manufacturer":"Google","minimumAndroidApi":35}""".toByteArray(),
            "config/system_spec.json" to """{"operatingMode":"standard","requiresRoot":false}""".toByteArray(),
            "assets/wallpapers/home.svg" to """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><rect width="100" height="100" fill="#e0f2fe"/></svg>""".toByteArray(),
            "assets/wallpapers/lock.svg" to """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><rect width="100" height="100" fill="#cbd5e1"/></svg>""".toByteArray(),
            "assets/icons/pack.json" to """{"packStyle":"cupertino-glass","maskShape":"squircle","squircleCurvature":24,"iconCount":1,"icons":[{"id":"messages","label":"Messages","asset":"assets/icons/messages.svg"}]}""".toByteArray(),
            "assets/icons/messages.svg" to iconSvg.toByteArray(),
            "assets/fonts/font_descriptor.json" to """{"familyId":"sf-pro-style","displayName":"San Francisco Pro","androidFallbackFamily":"sans-serif"}""".toByteArray(),
        )
        if (bundledFontEntry != null) {
            assets[bundledFontEntry.first] = bundledFontEntry.second
        }

        val hashJsonEntries = assets.entries.joinToString(",\n") { (path, bytes) ->
            "\"$path\": \"${Sha256IntegrityChecker.sha256Hex(bytes)}\""
        }
        val fontsArrayJson = if (bundledFontEntry != null) "[\"${bundledFontEntry.first}\"]" else "[]"

        val manifestJson = """
            {
              "schemaVersion": 2,
              "format": "lamina-theme-package",
              "packageType": "standard-theme",
              "id": "$packageId",
              "name": "Cupertino Frost",
              "version": "1.0.0",
              "category": "iOS-Inspired",
              "author": "Lamina Design System",
              "description": "Clean glass package.",
              "appearance": "light",
              "components": {
                "wallpapers": ["assets/wallpapers/home.svg", "assets/wallpapers/lock.svg"],
                "iconPackConfig": "assets/icons/pack.json",
                "icons": ["assets/icons/messages.svg"],
                "fontDescriptor": "assets/fonts/font_descriptor.json",
                "fonts": $fontsArrayJson,
                "launcher": "config/launcher.json",
                "typography": "config/typography.json",
                "surface": "config/surface.json",
                "animations": "config/animations.json",
                "compatibility": "config/compatibility.json",
                "systemSpec": "config/system_spec.json"
              },
              "requirements": {
                "rootRequired": false,
                "minimumAndroidApi": 35
              },
              "integrity": {
                "algorithm": "SHA-256",
                "signed": false,
                "assets": {
                  $hashJsonEntries
                }
              }
            }
        """.trimIndent().toByteArray()

        val result = mutableListOf<Pair<String, ByteArray>>("manifest.json" to manifestJson)
        for ((k, v) in assets) {
            if (omitLockWallpaper && k == "assets/wallpapers/lock.svg") continue
            val value = if (tamperHomeAssetAfterHash && k == "assets/wallpapers/home.svg") {
                """<svg xmlns="http://www.w3.org/2000/svg"><rect fill="#000000"/></svg>""".toByteArray()
            } else {
                v
            }
            result.add(k to value)
        }
        return result
    }

    @Test
    fun `valid package is verified in staging, writes commit marker, and cleans staging`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val zipBytes = buildZipArchive(buildValidStudioPackageEntries())
        val result = extractor.importFromStream(ByteArrayInputStream(zipBytes))

        assertTrue(result is PackageImportResult.Success)
        val success = result as PackageImportResult.Success
        assertEquals("org.lamina.theme.cupertino-frost", success.installedTheme.packageId)
        assertEquals(11, success.verifiedAssetCount)
        assertTrue(File(success.installedTheme.installRootPath, "manifest.json").exists())
        assertTrue(File(success.installedTheme.installRootPath, TransactionalPackageExtractor.COMMIT_MARKER_FILE).exists())
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `tampered asset fails SHA-256 verification and leaves nothing committed`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val zipBytes = buildZipArchive(buildValidStudioPackageEntries(tamperHomeAssetAfterHash = true))
        val result = extractor.importFromStream(ByteArrayInputStream(zipBytes))

        assertTrue(result is PackageImportResult.Failure)
        val failure = result as PackageImportResult.Failure
        assertTrue(failure.errors.any { it.contains("SHA-256 mismatch") })
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `missing referenced asset aborts import cleanly`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val zipBytes = buildZipArchive(buildValidStudioPackageEntries(omitLockWallpaper = true))
        val result = extractor.importFromStream(ByteArrayInputStream(zipBytes))

        assertTrue(result is PackageImportResult.Failure)
        val failure = result as PackageImportResult.Failure
        assertTrue(failure.errors.any { it.contains("Missing referenced asset") })
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `zip slip traversal entry is blocked before extraction`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val evilZip = buildZipArchive(
            listOf("../outside.txt" to "pwn".toByteArray()),
        )
        val result = extractor.importFromStream(ByteArrayInputStream(evilZip))

        assertTrue(result is PackageImportResult.Failure)
        assertFalse(File(stagingDir.parentFile, "outside.txt").exists())
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `oversized archive exceeding extracted and compressed limits is rejected cleanly`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val tinyExtractLimits = PackageArchiveLimits(maxSingleEntryBytes = 64, maxTotalExtractedBytes = 128)
        val extractor1 = TransactionalPackageExtractor(installedDir, stagingDir, tinyExtractLimits)

        val zipBytes = buildZipArchive(buildValidStudioPackageEntries())
        assertTrue(extractor1.importFromStream(ByteArrayInputStream(zipBytes)) is PackageImportResult.Failure)
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)

        val tinyCompressedLimits = PackageArchiveLimits(maxCompressedArchiveBytes = 128)
        val extractor2 = TransactionalPackageExtractor(installedDir, stagingDir, tinyCompressedLimits)
        val result2 = extractor2.importFromStream(ByteArrayInputStream(zipBytes))
        assertTrue(result2 is PackageImportResult.Failure)
        assertEquals("archive-limits", (result2 as PackageImportResult.Failure).stage)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `zip bomb with extreme compression ratio is blocked cleanly`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val strictRatioLimits = PackageArchiveLimits(
            maxCompressionRatio = 25.0,
            ratioCheckMinUncompressedBytes = 32L * 1024L,
        )
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir, strictRatioLimits)

        // 256 KB of zeros compresses to < 1 KB (>250:1 ratio)
        val highlyCompressible = ByteArray(256 * 1024)
        val bombZip = buildZipArchive(listOf("assets/bomb.svg" to highlyCompressible))
        val result = extractor.importFromStream(ByteArrayInputStream(bombZip))

        assertTrue(result is PackageImportResult.Failure)
        assertEquals("archive-zip-bomb", (result as PackageImportResult.Failure).stage)
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `duplicate case-colliding paths and malformed manifest are rejected`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val dupZip = buildZipArchive(
            listOf(
                "assets/Icon.svg" to "<svg/>".toByteArray(),
                "assets/icon.svg" to "<svg/>".toByteArray(),
            ),
        )
        val dupResult = extractor.importFromStream(ByteArrayInputStream(dupZip))
        assertTrue(dupResult is PackageImportResult.Failure)
        assertEquals("archive-duplicate", (dupResult as PackageImportResult.Failure).stage)

        val badManifestZip = buildZipArchive(listOf("manifest.json" to "{not valid json".toByteArray()))
        val badResult = extractor.importFromStream(ByteArrayInputStream(badManifestZip))
        assertTrue(badResult is PackageImportResult.Failure)
        assertEquals("manifest", (badResult as PackageImportResult.Failure).stage)
    }

    private fun locateEocdIndex(zipBytes: ByteArray): Int {
        for (i in zipBytes.size - 22 downTo 0) {
            if (zipBytes[i] == 0x50.toByte() &&
                zipBytes[i + 1] == 0x4B.toByte() &&
                zipBytes[i + 2] == 0x05.toByte() &&
                zipBytes[i + 3] == 0x06.toByte()
            ) {
                return i
            }
        }
        error("EOCD not found in test fixture")
    }

    private fun patchCentralDirectoryHostAndAttrs(
        zipBytes: ByteArray,
        hostOs: Int,
        externalAttributes: Int,
    ): ByteArray {
        val patched = zipBytes.copyOf()
        val buf = ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN)
        val eocdIdx = locateEocdIndex(patched)
        val cdSize = buf.getInt(eocdIdx + 12)
        val cdOffset = buf.getInt(eocdIdx + 16)
        var pos = cdOffset
        var count = 0
        while (pos < cdOffset + cdSize) {
            assertEquals(0x02014B50, buf.getInt(pos))
            buf.putShort(pos + 4, ((hostOs shl 8) or 20).toShort())
            buf.putInt(pos + 38, externalAttributes)
            val fnLen = buf.getShort(pos + 28).toInt() and 0xFFFF
            val exLen = buf.getShort(pos + 30).toInt() and 0xFFFF
            val cmLen = buf.getShort(pos + 32).toInt() and 0xFFFF
            pos += 46 + fnLen + exLen + cmLen
            count++
        }
        assertTrue(count > 0)
        return patched
    }

    @Test
    fun `zip entry carrying unix symlink external attribute is blocked`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val baseZip = buildZipArchive(listOf("assets/link.txt" to "/etc/passwd".toByteArray()))
        val patched = patchCentralDirectoryHostAndAttrs(baseZip, hostOs = 3, externalAttributes = (0xA1FF shl 16))

        val result = extractor.importFromStream(ByteArrayInputStream(patched))
        assertTrue(result is PackageImportResult.Failure)
        assertEquals("archive-symlink", (result as PackageImportResult.Failure).stage)
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `regular unix files and windows-dos host zip entries import cleanly`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val unixZip = patchCentralDirectoryHostAndAttrs(
            zipBytes = buildZipArchive(buildValidStudioPackageEntries("org.lamina.theme.unix-regular")),
            hostOs = 3,
            externalAttributes = (0x81A4 shl 16), // S_IFREG 0100644
        )
        val unixResult = extractor.importFromStream(ByteArrayInputStream(unixZip))
        assertTrue(unixResult is PackageImportResult.Success)

        val dosZip = patchCentralDirectoryHostAndAttrs(
            zipBytes = buildZipArchive(buildValidStudioPackageEntries("org.lamina.theme.dos-host")),
            hostOs = 0, // MS-DOS / Windows
            externalAttributes = 0x00000020, // FILE_ATTRIBUTE_ARCHIVE
        )
        val dosResult = extractor.importFromStream(ByteArrayInputStream(dosZip))
        assertTrue(dosResult is PackageImportResult.Success)
    }

    @Test
    fun `malformed EOCD records and trailing garbage are rejected cleanly`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val notAZip = "not-a-zip-archive-payload-at-all".toByteArray()
        val nonZipRes = extractor.importFromStream(ByteArrayInputStream(notAZip))
        assertTrue(nonZipRes is PackageImportResult.Failure)
        assertEquals("archive-central-directory", (nonZipRes as PackageImportResult.Failure).stage)

        val validZip = buildZipArchive(buildValidStudioPackageEntries())
        val withBadComment = validZip.copyOf()
        val eocdIdx = locateEocdIndex(withBadComment)
        ByteBuffer.wrap(withBadComment).order(ByteOrder.LITTLE_ENDIAN).putShort(eocdIdx + 20, 42.toShort())

        val badCommentRes = extractor.importFromStream(ByteArrayInputStream(withBadComment))
        assertTrue(badCommentRes is PackageImportResult.Failure)
        assertEquals("archive-central-directory", (badCommentRes as PackageImportResult.Failure).stage)
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `invalid central directory offsets and truncated central directory entries are rejected`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val validZip = buildZipArchive(buildValidStudioPackageEntries())

        // Invalid central-directory offset past EOCD
        val badOffsetZip = validZip.copyOf()
        val eocdIdx = locateEocdIndex(badOffsetZip)
        ByteBuffer.wrap(badOffsetZip).order(ByteOrder.LITTLE_ENDIAN).putInt(eocdIdx + 16, eocdIdx + 100)
        val badOffsetRes = extractor.importFromStream(ByteArrayInputStream(badOffsetZip))
        assertTrue(badOffsetRes is PackageImportResult.Failure)
        assertEquals("archive-central-directory", (badOffsetRes as PackageImportResult.Failure).stage)

        // Truncated central-directory size
        val truncatedCdZip = validZip.copyOf()
        val buf = ByteBuffer.wrap(truncatedCdZip).order(ByteOrder.LITTLE_ENDIAN)
        val origCdSize = buf.getInt(eocdIdx + 12)
        buf.putInt(eocdIdx + 12, origCdSize - 10)
        val truncatedRes = extractor.importFromStream(ByteArrayInputStream(truncatedCdZip))
        assertTrue(truncatedRes is PackageImportResult.Failure)
        assertEquals("archive-central-directory", (truncatedRes as PackageImportResult.Failure).stage)
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `unsupported ZIP64 and multi-disk markers are rejected explicitly`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val validZip = buildZipArchive(buildValidStudioPackageEntries())

        val zip64MarkerZip = validZip.copyOf()
        val eocdIdx = locateEocdIndex(zip64MarkerZip)
        ByteBuffer.wrap(zip64MarkerZip).order(ByteOrder.LITTLE_ENDIAN).putInt(eocdIdx + 16, -1) // 0xFFFFFFFF
        val zip64Res = extractor.importFromStream(ByteArrayInputStream(zip64MarkerZip))
        assertTrue(zip64Res is PackageImportResult.Failure)
        assertEquals("archive-central-directory", (zip64Res as PackageImportResult.Failure).stage)
        assertTrue(zip64Res.errors.any { it.contains("ZIP64", ignoreCase = true) })

        val multiDiskZip = validZip.copyOf()
        ByteBuffer.wrap(multiDiskZip).order(ByteOrder.LITTLE_ENDIAN).putShort(eocdIdx + 4, 1.toShort())
        val multiDiskRes = extractor.importFromStream(ByteArrayInputStream(multiDiskZip))
        assertTrue(multiDiskRes is PackageImportResult.Failure)
        assertEquals("archive-central-directory", (multiDiskRes as PackageImportResult.Failure).stage)
        assertTrue(multiDiskRes.errors.any { it.contains("multi-disk", ignoreCase = true) })
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `unsafe icon SVG markup aborts import cleanly`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val zipBytes = buildZipArchive(buildValidStudioPackageEntries(evilIconSvg = true))
        val result = extractor.importFromStream(ByteArrayInputStream(zipBytes))

        assertTrue(result is PackageImportResult.Failure)
        assertEquals("asset-integrity", (result as PackageImportResult.Failure).stage)
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `woff2 font sets renderableOnAndroid false with warning while ttf sets true`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        val woff2Bytes = byteArrayOf(0x77, 0x4F, 0x46, 0x32, 0x00, 0x01, 0x00, 0x00)
        val woff2Res = extractor.importFromStream(
            ByteArrayInputStream(
                buildZipArchive(
                    buildValidStudioPackageEntries(
                        packageId = "org.lamina.theme.woff2-check",
                        bundledFontEntry = "assets/fonts/display.woff2" to woff2Bytes,
                    ),
                ),
            ),
        ) as PackageImportResult.Success
        assertFalse(woff2Res.installedTheme.fontRenderableOnAndroid)
        assertTrue(woff2Res.warnings.any { it.contains("WOFF2") })

        val ttfBytes = byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x00, 0x08, 0x00, 0x10, 0x00, 0x03, 0x00, 0x20)
        val ttfRes = extractor.importFromStream(
            ByteArrayInputStream(
                buildZipArchive(
                    buildValidStudioPackageEntries(
                        packageId = "org.lamina.theme.ttf-check",
                        bundledFontEntry = "assets/fonts/display.ttf" to ttfBytes,
                    ),
                ),
            ),
        ) as PackageImportResult.Success
        assertTrue(ttfRes.installedTheme.fontRenderableOnAndroid)
    }

    @Test
    fun `malformed config JSON and unsafe system_spec flags abort import cleanly`() {
        val installedDir = tempFolder.newFolder("installed")
        val stagingDir = tempFolder.newFolder("staging")
        val extractor = TransactionalPackageExtractor(installedDir, stagingDir)

        // Malformed config/surface.json with valid SHA-256 hash
        val baseEntries = buildValidStudioPackageEntries("org.lamina.theme.bad-config").toMap(LinkedHashMap())
        val badSurface = "{not valid json".toByteArray()
        baseEntries["config/surface.json"] = badSurface
        val updatedManifest = baseEntries["manifest.json"]!!.toString(Charsets.UTF_8).replace(
            Regex("\"config/surface\\.json\": \"[0-9a-f]{64}\""),
            "\"config/surface.json\": \"${Sha256IntegrityChecker.sha256Hex(badSurface)}\"",
        ).toByteArray()
        baseEntries["manifest.json"] = updatedManifest

        val badConfigRes = extractor.importFromStream(
            ByteArrayInputStream(buildZipArchive(baseEntries.entries.map { it.key to it.value })),
        )
        assertTrue(badConfigRes is PackageImportResult.Failure)
        assertEquals("asset-integrity", (badConfigRes as PackageImportResult.Failure).stage)
        assertTrue(badConfigRes.errors.any { it.contains("Malformed JSON") })
        assertEquals(0, installedDir.listFiles()?.size ?: 0)

        // system_spec.json claiming requiresRoot: true despite manifest rootRequired: false
        val rootSpecEntries = buildValidStudioPackageEntries("org.lamina.theme.bad-spec").toMap(LinkedHashMap())
        val unsafeSpec = """{"operatingMode":"root","requiresRoot":true,"modifiesSystemPartition":true,"modifiesLockScreenSecurity":true}""".toByteArray()
        rootSpecEntries["config/system_spec.json"] = unsafeSpec
        val specManifest = rootSpecEntries["manifest.json"]!!.toString(Charsets.UTF_8).replace(
            Regex("\"config/system_spec\\.json\": \"[0-9a-f]{64}\""),
            "\"config/system_spec.json\": \"${Sha256IntegrityChecker.sha256Hex(unsafeSpec)}\"",
        ).toByteArray()
        rootSpecEntries["manifest.json"] = specManifest

        val badSpecRes = extractor.importFromStream(
            ByteArrayInputStream(buildZipArchive(rootSpecEntries.entries.map { it.key to it.value })),
        )
        assertTrue(badSpecRes is PackageImportResult.Failure)
        assertEquals("asset-integrity", (badSpecRes as PackageImportResult.Failure).stage)
        assertTrue(badSpecRes.errors.any { it.contains("requiresRoot") })
        assertTrue(badSpecRes.errors.any { it.contains("modifiesSystemPartition") })
        assertTrue(badSpecRes.errors.any { it.contains("modifiesLockScreenSecurity") })
        assertEquals(0, installedDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }
}
