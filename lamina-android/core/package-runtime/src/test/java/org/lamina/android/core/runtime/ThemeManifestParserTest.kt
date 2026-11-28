package org.lamina.android.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeManifestParserTest {

    private fun validManifestV2(id: String = "org.lamina.theme.cupertino-frost"): String = """
        {
          "schemaVersion": 2,
          "format": "lamina-theme-package",
          "packageType": "standard-theme",
          "authoredBy": "Lamina Studio (Authoring Workbench)",
          "targetRuntime": "Lamina Android (Kotlin + Jetpack Compose)",
          "id": "$id",
          "name": "Cupertino Frost",
          "version": "1.0.0",
          "category": "iOS-Inspired",
          "description": "Bright architectural glass ribbons.",
          "author": "Lamina Design System",
          "appearance": "light",
          "components": {
            "wallpapers": [
              "assets/wallpapers/home.svg",
              "assets/wallpapers/lock.svg"
            ],
            "iconPackConfig": "assets/icons/pack.json",
            "icons": [
              "assets/icons/messages.svg"
            ],
            "fontDescriptor": "assets/fonts/font_descriptor.json",
            "fonts": [],
            "launcher": "config/launcher.json",
            "typography": "config/typography.json",
            "surface": "config/surface.json",
            "animations": "config/animations.json",
            "compatibility": "config/compatibility.json",
            "systemSpec": "config/system_spec.json"
          },
          "requirements": {
            "rootRequired": false,
            "minimumAndroidApi": 35,
            "recommendedCapabilities": ["launcher-api", "wallpaper-manager"]
          }
        }
    """.trimIndent()

    @Test
    fun `accepts valid schemaVersion 2 standard theme manifest`() {
        val result = PackageValidator.validateManifestJson(validManifestV2())
        assertTrue(result.valid)
        assertNotNull(result.manifest)
        assertEquals(2, result.manifest?.schemaVersion)
        assertTrue(result.referencedPaths.contains("config/launcher.json"))
        assertTrue(result.referencedPaths.contains("assets/wallpapers/home.svg"))
    }

    @Test
    fun `rejects unsupported schemaVersion`() {
        val bad = validManifestV2().replace("\"schemaVersion\": 2", "\"schemaVersion\": 1")
        val result = PackageValidator.validateManifestJson(bad)
        assertFalse(result.valid)
        assertTrue(result.errors.any { it.contains("Unsupported schemaVersion") })
    }

    @Test
    fun `rejects duplicate package identifiers`() {
        val result = PackageValidator.validateManifestJson(
            rawJson = validManifestV2("org.lamina.theme.cupertino-frost"),
            existingPackageIds = setOf("org.lamina.theme.cupertino-frost"),
        )
        assertFalse(result.valid)
        assertTrue(result.errors.any { it.contains("Duplicate package identifier") })
    }

    @Test
    fun `rejects rootRequired true and root scaffold packageType`() {
        val bad = validManifestV2()
            .replace("\"rootRequired\": false", "\"rootRequired\": true")
            .replace("\"packageType\": \"standard-theme\"", "\"packageType\": \"root-development-scaffold\"")
        val result = PackageValidator.validateManifestJson(bad)
        assertFalse(result.valid)
        assertTrue(result.errors.any { it.contains("rootRequired: true") })
        assertTrue(result.errors.any { it.contains("Root development scaffolds") })
    }

    @Test
    fun `rejects top level root execution block and script paths`() {
        val malicious = """
            {
              "schemaVersion": 2,
              "format": "lamina-theme-package",
              "packageType": "standard-theme",
              "id": "org.evil.theme",
              "name": "Evil Theme",
              "version": "1.0.0",
              "components": {
                "wallpapers": ["../../system/build.prop"],
                "launcher": "scripts/install.sh",
                "scripts": ["payload.sh"]
              },
              "requirements": {
                "rootRequired": false,
                "minimumAndroidApi": 21
              },
              "root": { "autoRun": true }
            }
        """.trimIndent()

        val result = PackageValidator.validateManifestJson(malicious)
        assertFalse(result.valid)
        assertTrue(result.errors.any { it.contains("Top-level \"root\"") })
        assertTrue(result.errors.any { it.contains("Blocked path traversal") })
        assertTrue(result.errors.any { it.contains("Blocked executable or script") })
        assertTrue(result.errors.any { it.contains("Blocked unverified execution block \"scripts\"") })
        assertTrue(result.errors.any { it.contains("minimumAndroidApi") })
    }

    @Test
    fun `accepts valid schemaVersion 3 manifest with declarative systemModifications`() {
        val v3 = """
            {
              "schemaVersion": 3,
              "format": "lamina-theme-package",
              "packageType": "hybrid-theme",
              "id": "org.lamina.theme.cupertino-root-v3",
              "name": "Cupertino Hybrid",
              "version": "1.2.0",
              "components": {
                "wallpapers": ["assets/wallpapers/home.png"]
              },
              "requirements": {
                "rootRequired": true,
                "minimumAndroidApi": 33
              },
              "systemModifications": [
                {
                  "id": "mod.anim.cupertino",
                  "category": "SYSTEM_ANIMATION",
                  "manifestPath": "root_mods/anim_spec.json",
                  "description": "Reversible window animation scale preset"
                }
              ]
            }
        """.trimIndent()
        val result = PackageValidator.validateManifestJson(v3)
        assertTrue(result.valid)
        assertEquals(3, result.manifest?.schemaVersion)
        assertEquals(1, result.manifest?.systemModifications?.size)
        assertTrue(result.referencedPaths.contains("root_mods/anim_spec.json"))
    }

    @Test
    fun `rejects systemModifications in schemaVersion 2 and blocks shell scripts in v3`() {
        val v2WithMods = """
            {
              "schemaVersion": 2,
              "format": "lamina-theme-package",
              "packageType": "standard-theme",
              "id": "org.lamina.theme.bad-v2",
              "name": "Bad V2",
              "version": "1.0.0",
              "components": {
                "wallpapers": ["assets/wallpapers/home.png"]
              },
              "systemModifications": [
                {
                  "id": "mod.font",
                  "category": "SYSTEM_FONT",
                  "manifestPath": "root_mods/font.json"
                }
              ]
            }
        """.trimIndent()
        val res1 = PackageValidator.validateManifestJson(v2WithMods)
        assertFalse(res1.valid)
        assertTrue(res1.errors.any { it.contains("schemaVersion 3") })

        val v3WithScript = v2WithMods
            .replace("\"schemaVersion\": 2", "\"schemaVersion\": 3")
            .replace("root_mods/font.json", "root_mods/install.sh")
        val res2 = PackageValidator.validateManifestJson(v3WithScript)
        assertFalse(res2.valid)
        assertTrue(res2.errors.any { it.contains("Blocked executable or script") })
    }
}
