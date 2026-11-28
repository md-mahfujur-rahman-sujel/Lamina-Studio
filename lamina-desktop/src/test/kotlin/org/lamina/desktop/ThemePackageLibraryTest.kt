package org.lamina.desktop

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThemePackageLibraryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `imports a v2 package with matching hashes and removes it safely`() {
        val library = ThemePackageLibrary(temp.newFolder("themes"))
        val archive = zipFor("org.lamina.theme.test_theme", "Test Theme", "1.2.0")
        val file = temp.newFile("theme.zip").apply { writeBytes(archive) }

        val imported = library.importPackage(file)

        assertEquals("Test Theme", imported.name)
        assertEquals("1.2.0", imported.version)
        assertTrue(imported.homeWallpaper!!.isFile)
        assertTrue(library.verifyAssetIntegrity(imported.id, imported.homeWallpaper))
        imported.homeWallpaper.appendText("tamper")
        assertFalse(library.verifyAssetIntegrity(imported.id, imported.homeWallpaper))
        assertEquals(1, library.listInstalled().size)
        assertTrue(library.remove(imported.id))
        assertFalse(imported.packageDirectory.exists())
    }

    @Test
    fun `imports the shared real Lamina Studio Cupertino Frost v2 package`() {
        val library = ThemePackageLibrary(temp.newFolder("real-studio-theme"))
        val fixture = javaClass.getResourceAsStream("/studio_cupertino_frost_v2.zip")!!.use { it.readBytes() }
        val archive = temp.newFile("studio-cupertino-frost.zip").apply { writeBytes(fixture) }

        val theme = library.importPackage(archive)

        assertEquals("org.lamina.theme.cupertino-frost", theme.id)
        assertEquals("Cupertino Frost", theme.name)
        assertEquals("1.0.0", theme.version)
        assertEquals(1, library.listInstalled().size)
        assertTrue(library.verifyAssetIntegrity(theme.id, theme.homeWallpaper!!))
    }

    @Test
    fun `reads theme preview metadata from hash verified Studio v2 configs`() {
        val library = ThemePackageLibrary(temp.newFolder("theme-preview"))
        val fixture = javaClass.getResourceAsStream("/studio_cupertino_frost_v2.zip")!!.use { it.readBytes() }
        val archive = temp.newFile("preview.zip").apply { writeBytes(fixture) }
        val theme = library.importPackage(archive)

        val preview = library.previewMetadata(theme.id)!!

        assertEquals("#007AFF", preview.accentHex)
        assertEquals("light", preview.appearance)
        assertEquals("subtle-frost", preview.glassPreset)
        assertEquals("sf-pro-style", preview.fontFamily)
        assertEquals("cupertino-glass", preview.iconPackStyle)
        assertEquals(12, preview.iconCount)
    }

    @Test
    fun `exports installed themes without changing their schema or payload hashes`() {
        val firstLibrary = ThemePackageLibrary(temp.newFolder("themes-export-source"))
        val input = temp.newFile("source.zip").apply { writeBytes(zipFor("org.lamina.theme.exported", "Exported Theme", "2.0.0")) }
        firstLibrary.importPackage(input)
        val output = File(temp.newFolder("export-destination"), "theme.zip")
        firstLibrary.exportPackage("org.lamina.theme.exported", output)

        val reimported = ThemePackageLibrary(temp.newFolder("themes-export-target")).importPackage(output)
        assertEquals("org.lamina.theme.exported", reimported.id)
        assertEquals("2.0.0", reimported.version)
    }

    @Test
    fun `export refuses tampered or unlisted installed assets`() {
        val library = ThemePackageLibrary(temp.newFolder("themes-export-integrity"))
        val source = temp.newFile("integrity-source.zip").apply {
            writeBytes(zipFor("org.lamina.theme.integrity", "Integrity", "1.0"))
        }
        val theme = library.importPackage(source)
        theme.homeWallpaper!!.appendText("tampered")
        val destination = File(temp.newFolder("integrity-export"), "tampered.zip")

        assertThrows(PackageValidationException::class.java) {
            library.exportPackage(theme.id, destination)
        }
        assertFalse(destination.exists())
    }

    @Test
    fun `export refuses an added payload omitted from the integrity table`() {
        val library = ThemePackageLibrary(temp.newFolder("themes-export-unlisted"))
        val source = temp.newFile("unlisted-source.zip").apply {
            writeBytes(zipFor("org.lamina.theme.unlisted", "Unlisted", "1.0"))
        }
        val theme = library.importPackage(source)
        File(theme.packageDirectory, "assets/extra.txt").apply {
            parentFile.mkdirs()
            writeText("not covered by manifest integrity metadata")
        }
        val destination = File(temp.newFolder("unlisted-export"), "unlisted.zip")

        assertThrows(PackageValidationException::class.java) {
            library.exportPackage(theme.id, destination)
        }
        assertFalse(destination.exists())
    }

    @Test
    fun `export refuses an edited package identity in the installed manifest`() {
        val library = ThemePackageLibrary(temp.newFolder("themes-export-identity"))
        val source = temp.newFile("identity-source.zip").apply {
            writeBytes(zipFor("org.lamina.theme.identity", "Identity", "1.0"))
        }
        val theme = library.importPackage(source)
        val manifest = File(theme.packageDirectory, "manifest.json")
        manifest.writeText(manifest.readText().replace(theme.id, "org.lamina.theme.changed"))
        val destination = File(temp.newFolder("identity-export"), "identity.zip")

        assertThrows(PackageValidationException::class.java) {
            library.exportPackage(theme.id, destination)
        }
        assertFalse(destination.exists())
    }

    @Test
    fun `rejects malicious paths unsupported schema hash mismatch and executable payloads`() {
        val library = ThemePackageLibrary(temp.newFolder("themes"))
        assertThrows(PackageValidationException::class.java) {
            library.importPackage(temp.newFile("traversal.zip").apply {
                writeBytes(zipEntries(mapOf("../escape.txt" to "bad".toByteArray())))
            })
        }
        assertThrows(PackageValidationException::class.java) {
            library.importPackage(temp.newFile("unsupported.zip").apply { writeBytes(zipFor("org.lamina.theme.bad", "Bad", "1", schema = 7)) })
        }
        assertThrows(PackageValidationException::class.java) {
            library.importPackage(temp.newFile("hash.zip").apply { writeBytes(zipFor("org.lamina.theme.hash", "Hash", "1", corruptHash = true)) })
        }
        assertThrows(PackageValidationException::class.java) {
            library.importPackage(temp.newFile("script.zip").apply {
                writeBytes(zipFor("org.lamina.theme.script", "Script", "1", extra = "assets/payload.sh" to "echo nope".toByteArray()))
            })
        }
    }

    @Test
    fun `rejects duplicate package identifiers and active svg content`() {
        val library = ThemePackageLibrary(temp.newFolder("themes"))
        val first = temp.newFile("first.zip").apply { writeBytes(zipFor("org.lamina.theme.duplicate", "First", "1")) }
        val second = temp.newFile("second.zip").apply { writeBytes(zipFor("org.lamina.theme.duplicate", "Second", "2")) }
        library.importPackage(first)
        assertThrows(PackageValidationException::class.java) { library.importPackage(second) }

        val malicious = temp.newFile("svg.zip").apply {
            writeBytes(zipFor("org.lamina.theme.svg", "SVG", "1", wallpaper = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"))
        }
        assertThrows(PackageValidationException::class.java) { library.importPackage(malicious) }
    }

    private fun zipFor(
        id: String,
        name: String,
        version: String,
        schema: Int = 2,
        corruptHash: Boolean = false,
        extra: Pair<String, ByteArray>? = null,
        wallpaper: String = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><rect width=\"10\" height=\"10\" fill=\"#123456\"/></svg>",
    ): ByteArray {
        val wallpaperBytes = wallpaper.toByteArray()
        val payloads = linkedMapOf("assets/wallpapers/home.svg" to wallpaperBytes)
        extra?.let { payloads[it.first] = it.second }
        val manifest = buildJsonObject {
            put("schemaVersion", schema)
            put("format", "lamina-theme-package")
            put("packageType", "standard-theme")
            put("id", id)
            put("name", name)
            put("version", version)
            put("category", "Minimal")
            putJsonObject("components") { putJsonArray("wallpapers") { add("assets/wallpapers/home.svg") } }
            putJsonObject("integrity") {
                put("algorithm", "SHA-256")
                putJsonObject("assets") {
                    payloads.forEach { (path, bytes) ->
                        val hash = sha256(bytes).let { if (corruptHash && path == payloads.keys.first()) "0".repeat(64) else it }
                        put(path, hash)
                    }
                }
            }
        }.toString().toByteArray()
        return zipEntries(payloads + ("manifest.json" to manifest))
    }

    private fun zipEntries(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().use { buffer ->
        ZipOutputStream(buffer).use { zip ->
            entries.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        buffer.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

