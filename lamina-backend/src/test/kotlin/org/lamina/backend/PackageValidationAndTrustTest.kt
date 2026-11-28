package org.lamina.backend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lamina.backend.model.PublisherSigningKeyEntity
import org.lamina.backend.security.PublisherTrustService
import org.lamina.backend.service.PackageValidationService
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PackageValidationAndTrustTest {

    private val validator = PackageValidationService(maxPackageBytes = 10 * 1024 * 1024)
    private val trustService = PublisherTrustService()

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `rejects uploaded theme archives containing shell scripts`() {
        val manifest = """
            {"schemaVersion":2,"packageType":"standard-theme","id":"org.lamina.bad","name":"Bad Theme","version":"1.0.0"}
        """.trimIndent().toByteArray()
        val zip = buildZip(mapOf("manifest.json" to manifest, "scripts/install.sh" to "#!/bin/sh\nid".toByteArray()))
        val scan = validator.validateStandardPackageZip(zip)
        assertFalse(scan.valid)
        assertTrue(scan.errors.any { it.contains("executable/script") })
    }

    @Test
    fun `distinguishes sha256 integrity from cryptographic publisher signature and enforces key revocation`() {
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val shaHex = MessageDigest.getInstance("SHA-256").digest("hello".toByteArray())
            .joinToString("") { "%02x".format(it) }

        // Unsigned root package fails rootTrustSatisfied despite valid SHA-256
        val payload = "hello".toByteArray()
        val unsignedRoot = trustService.verifyPackageTrust(shaHex, payload, null, null, requiresRoot = true)
        assertTrue(unsignedRoot.sha256IntegrityValid)
        assertFalse(unsignedRoot.publisherSignatureValid)
        assertFalse(unsignedRoot.rootTrustSatisfied)

        val sig = Signature.getInstance("SHA256withECDSA").apply {
            initSign(kp.private)
            update(payload)
        }.sign()
        val sigB64 = Base64.getEncoder().encodeToString(sig)
        val activeKey = PublisherSigningKeyEntity(
            keyId = "key-1",
            ownerUserId = UUID.randomUUID(),
            algorithm = "SHA256withECDSA",
            publicKeySpkiBase64 = pubB64,
            keyVersion = 1,
            revoked = false,
        )

        val verified = trustService.verifyPackageTrust(shaHex, payload, sigB64, activeKey, requiresRoot = true)
        assertTrue(verified.publisherSignatureValid)
        assertTrue(verified.rootTrustSatisfied)
        assertEquals(false, verified.keyRevoked)

        activeKey.revoked = true
        activeKey.revocationReason = "Compromised key"
        val revoked = trustService.verifyPackageTrust(shaHex, payload, sigB64, activeKey, requiresRoot = true)
        assertFalse(revoked.publisherSignatureValid)
        assertTrue(revoked.keyRevoked)
        assertFalse(revoked.rootTrustSatisfied)
    }
}
