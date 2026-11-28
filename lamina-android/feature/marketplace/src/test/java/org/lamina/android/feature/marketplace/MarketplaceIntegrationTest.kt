package org.lamina.android.feature.marketplace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class MarketplaceIntegrationTest {
    @Test
    fun `ecdsa signature verification separates valid, tampered, and revoked keys`() {
        val keyGen = KeyPairGenerator.getInstance("EC")
        keyGen.initialize(256)
        val pair = keyGen.generateKeyPair()
        val payload = "lamina-standard-theme-archive".toByteArray(Charsets.UTF_8)

        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(pair.private)
        signer.update(payload)
        val signatureB64 = Base64.getEncoder().encodeToString(signer.sign())
        val spkiB64 = Base64.getEncoder().encodeToString(pair.public.encoded)

        val activeKey = MarketplacePublisherKey(
            keyId = "key-1",
            algorithm = "SHA256withECDSA",
            publicKeySpkiBase64 = spkiB64,
            revoked = false,
        )

        assertEquals(
            PublisherKeyTrustStatus.VERIFIED_ACTIVE,
            MarketplacePackageSignatureVerifier.verifyPublisherSignature(payload, signatureB64, activeKey),
        )

        val tamperedPayload = "tampered-archive".toByteArray(Charsets.UTF_8)
        assertEquals(
            PublisherKeyTrustStatus.SIGNATURE_MISMATCH,
            MarketplacePackageSignatureVerifier.verifyPublisherSignature(tamperedPayload, signatureB64, activeKey),
        )

        val revokedKey = activeKey.copy(revoked = true, revokedReason = "Key rotated")
        assertEquals(
            PublisherKeyTrustStatus.REVOKED,
            MarketplacePackageSignatureVerifier.verifyPublisherSignature(payload, signatureB64, revokedKey),
        )

        assertEquals(
            PublisherKeyTrustStatus.UNVERIFIED_UNSIGNED,
            MarketplacePackageSignatureVerifier.verifyPublisherSignature(payload, null, activeKey),
        )
    }

    @Test
    fun `all 10 required marketplace categories exist`() {
        assertEquals(10, MarketplaceCategory.entries.size)
        val slugs = MarketplaceCategory.entries.map { it.slug }.toSet()
        assertTrue("ios-inspired" in slugs)
        assertTrue("macos-inspired" in slugs)
        assertTrue("custom-collections" in slugs)
    }
}
