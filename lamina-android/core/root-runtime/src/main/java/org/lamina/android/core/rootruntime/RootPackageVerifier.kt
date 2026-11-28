package org.lamina.android.core.rootruntime

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.lamina.android.core.model.ModificationCompatibilityDeclaration
import org.lamina.android.core.model.ModificationCompatibilityEvaluation
import org.lamina.android.core.model.RootCapabilityReport
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.SystemIconTargetScope
import org.lamina.android.core.model.SystemModificationCategory
import org.lamina.android.core.model.SystemModificationPackageManifest
import org.lamina.android.core.model.TrustVerificationResult
import org.lamina.android.core.runtime.PackageValidator
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import java.io.File
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class TrustedRootPublisher(
    val sourceId: String,
    val publisherName: String,
    val algorithm: String,
    val publicKeySpkiBase64: String,
)

interface TrustedRootSourceRegistry {
    fun findPublisher(sourceId: String): TrustedRootPublisher?
    fun listPublishers(): List<TrustedRootPublisher> = emptyList()
    fun registerTrustedPublisher(publisher: TrustedRootPublisher) {}
    fun removePublisher(sourceId: String) {}
}

@Singleton
class DefaultTrustedRootSourceRegistry(
    private val storageFile: File? = null,
) : TrustedRootSourceRegistry {

    @Inject
    constructor(@dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context) : this(
        File(File(context.filesDir, "root_runtime").apply { mkdirs() }, "trusted_publishers.json"),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val publishers = mutableMapOf<String, TrustedRootPublisher>().apply {
        if (storageFile != null && storageFile.isFile) {
            runCatching {
                json.decodeFromString<List<TrustedRootPublisher>>(storageFile.readText())
            }.getOrNull()?.forEach { put(it.sourceId, it) }
        }
    }

    override fun registerTrustedPublisher(publisher: TrustedRootPublisher) {
        publishers[publisher.sourceId] = publisher
        persist()
    }

    override fun removePublisher(sourceId: String) {
        if (publishers.remove(sourceId) != null) {
            persist()
        }
    }

    override fun findPublisher(sourceId: String): TrustedRootPublisher? = publishers[sourceId]

    override fun listPublishers(): List<TrustedRootPublisher> =
        publishers.values.sortedBy { it.sourceId }

    private fun persist() {
        val target = storageFile ?: return
        runCatching {
            target.parentFile?.mkdirs()
            target.writeText(json.encodeToString(publishers.values.toList()))
        }
    }
}

@Singleton
class RootPackageVerifier @Inject constructor(
    private val registry: TrustedRootSourceRegistry,
) {
    private val canonicalJson = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val scriptTokenRegex = Regex(
        "(\\bsh\\b|\\bbash\\b|#!/|\\bsu\\b\\s+-c|post-fs-data\\.sh|service\\.sh|setenforce|avbctl|\\.sh$|\\.elf$|\\.so$|\\.dex$)",
        RegexOption.IGNORE_CASE,
    )

    fun canonicalPayloadForSigning(manifest: SystemModificationPackageManifest): ByteArray {
        val unsignedCopy = manifest.copy(signatureBase64 = "")
        return canonicalJson.encodeToString(unsignedCopy).toByteArray(Charsets.UTF_8)
    }

    /**
     * Verifies:
     * 1. Absence of author shell scripts or unsafe resource paths.
     * 2. SHA-256 digests of every payload asset (corrupted payloads fail immediately).
     * 3. Cryptographic publisher signature against [TrustedRootSourceRegistry] —
     *    SHA-256 integrity hashes alone NEVER satisfy trusted publisher identity.
     */
    fun verifyPackageTrustAndAssets(
        manifest: SystemModificationPackageManifest,
        assetBytesByPath: Map<String, ByteArray>,
    ): TrustVerificationResult {
        val errors = mutableListOf<String>()

        // 1. Block any embedded script / executable paths or shell fragments in declarative specs.
        for (target in manifest.targetResources) {
            if (scriptTokenRegex.containsMatchIn(target)) {
                errors.add("Blocked unsafe or script-like target resource \"$target\".")
            }
        }
        val serializedPayload = canonicalJson.encodeToString(manifest.payload)
        if (scriptTokenRegex.containsMatchIn(serializedPayload)) {
            errors.add("Blocked disallowed executable or script reference inside declarative modification payload.")
        }
        if (manifest.category == SystemModificationCategory.SYSTEM_ICON_RESOURCES &&
            manifest.payload.systemIconSpec?.targetScope == SystemIconTargetScope.THIRD_PARTY_INTERNAL
        ) {
            errors.add("Third-party application internal icon patching is permanently unsupported.")
        }

        // Validate referenced asset paths inside payload
        val referencedAssets = collectReferencedAssetPaths(manifest)
        for (assetPath in referencedAssets) {
            if (!PackageValidator.isSafeArchiveEntryPath(assetPath)) {
                errors.add("Unsafe asset path \"$assetPath\" inside modification package.")
            }
        }

        // 2. Verify SHA-256 integrity of every declared asset.
        var shaValid = true
        if (referencedAssets.isNotEmpty()) {
            for (assetPath in referencedAssets) {
                if (assetPath !in manifest.sha256Assets) {
                    shaValid = false
                    errors.add("Modification package omits SHA-256 integrity digest for referenced asset \"$assetPath\".")
                }
            }
        }
        for ((path, expectedHex) in manifest.sha256Assets) {
            val bytes = assetBytesByPath[path]
            if (bytes == null) {
                shaValid = false
                errors.add("Missing referenced asset \"$path\" for SHA-256 verification.")
            } else if (!Sha256IntegrityChecker.isValidSha256Hex(expectedHex)) {
                shaValid = false
                errors.add("Malformed SHA-256 digest for \"$path\".")
            } else {
                val actual = Sha256IntegrityChecker.sha256Hex(bytes)
                if (!actual.equals(expectedHex, ignoreCase = true)) {
                    shaValid = false
                    errors.add("Corrupted payload: SHA-256 mismatch for \"$path\".")
                }
            }
        }

        // 3. Verify trusted publisher & cryptographic signature (integrity hash != publisher identity).
        val publisher = registry.findPublisher(manifest.trustedSourceId)
        val trustedSourceMatched = publisher != null && publisher.publisherName == manifest.publisherName
        if (!trustedSourceMatched) {
            errors.add(
                "Untrusted source \"${manifest.trustedSourceId}\". SHA-256 integrity hashes alone do not prove publisher identity.",
            )
        }

        var signatureValid = false
        if (manifest.signatureBase64.isBlank()) {
            errors.add(
                "Missing cryptographic package signature. Integrity digests alone cannot authorize root modification installation.",
            )
        } else if (publisher != null) {
            signatureValid = verifyCryptographicSignature(
                canonicalData = canonicalPayloadForSigning(manifest),
                signatureBase64 = manifest.signatureBase64,
                algorithm = publisher.algorithm,
                publicKeySpkiBase64 = publisher.publicKeySpkiBase64,
            )
            if (!signatureValid) {
                errors.add("Cryptographic signature verification failed against pinned key for \"${publisher.sourceId}\".")
            }
        }

        val trusted = errors.isEmpty() && shaValid && trustedSourceMatched && signatureValid
        val identityNote = when {
            trusted -> "Cryptographically signed by trusted publisher ${manifest.publisherName} (${manifest.trustedSourceId}) with valid SHA-256 asset digests."
            shaValid && !signatureValid -> "Asset SHA-256 matched, but cryptographic publisher signature failed or is missing (untrusted for root execution)."
            else -> "Package failed integrity and/or cryptographic trust verification."
        }

        return TrustVerificationResult(
            trusted = trusted,
            signatureValid = signatureValid,
            trustedSourceMatched = trustedSourceMatched,
            sha256Valid = shaValid,
            errors = errors,
            identityNote = identityNote,
        )
    }

    fun evaluateCompatibility(
        declaration: ModificationCompatibilityDeclaration,
        capabilities: RootCapabilityReport,
        installedResourcePackageVersions: Map<String, String> = emptyMap(),
    ): ModificationCompatibilityEvaluation {
        val matched = mutableListOf<String>()
        val failed = mutableListOf<String>()

        if (capabilities.apiLevel !in declaration.minApiLevel..declaration.maxApiLevel) {
            failed.add("Android API ${capabilities.apiLevel} is outside declared range ${declaration.minApiLevel}..${declaration.maxApiLevel}.")
        } else {
            matched.add("Android API ${capabilities.apiLevel} within ${declaration.minApiLevel}..${declaration.maxApiLevel}")
        }

        if (capabilities.primaryManager == RootEnvironmentType.NONE ||
            capabilities.primaryManager !in declaration.requiredRootEnvironments
        ) {
            failed.add("Root environment ${capabilities.primaryManager.displayName} is not in supported list (${declaration.requiredRootEnvironments.joinToString { it.name }}).")
        } else {
            matched.add("Root manager ${capabilities.primaryManager.name} supported")
        }

        if (declaration.requireExactDeviceMatch) {
            val mfgMatch = declaration.manufacturers.any { it.equals(capabilities.deviceManufacturer, ignoreCase = true) }
            val modelMatch = declaration.models.any { it.equals(capabilities.deviceModel, ignoreCase = true) }
            val fpMatch = declaration.firmwareFingerprints.any { it == capabilities.buildFingerprint }
            if (!mfgMatch) {
                failed.add("Manufacturer \"${capabilities.deviceManufacturer}\" not in declared list.")
            } else {
                matched.add("Manufacturer matched (${capabilities.deviceManufacturer})")
            }
            if (!modelMatch) {
                failed.add("Device model \"${capabilities.deviceModel}\" does not match declared models (manufacturer-only match rejected).")
            } else {
                matched.add("Model matched (${capabilities.deviceModel})")
            }
            if (!fpMatch) {
                failed.add("Firmware fingerprint \"${capabilities.buildFingerprint}\" is not verified in modification compatibility declaration.")
            } else {
                matched.add("Firmware build fingerprint matched")
            }
        } else {
            if (declaration.manufacturers.isNotEmpty() &&
                declaration.manufacturers.none { it.equals(capabilities.deviceManufacturer, ignoreCase = true) }
            ) {
                failed.add("Manufacturer \"${capabilities.deviceManufacturer}\" not supported.")
            }
            if (declaration.models.isNotEmpty() &&
                declaration.models.none { it.equals(capabilities.deviceModel, ignoreCase = true) }
            ) {
                failed.add("Model \"${capabilities.deviceModel}\" not supported.")
            }
            if (declaration.firmwareFingerprints.isNotEmpty() &&
                capabilities.buildFingerprint !in declaration.firmwareFingerprints
            ) {
                failed.add("Firmware fingerprint mismatch.")
            }
        }

        for ((pkg, expectedVer) in declaration.requiredResourcePackageVersions) {
            val actual = installedResourcePackageVersions[pkg]
            if (actual == null || actual != expectedVer) {
                failed.add("Resource package $pkg version mismatch (expected $expectedVer, actual ${actual ?: "unknown"}).")
            } else {
                matched.add("Package $pkg version $expectedVer verified")
            }
        }

        for (cap in declaration.requiredCapabilities) {
            val satisfied = when (cap) {
                "systemless_module_mount" -> capabilities.filesystemCapabilities.systemlessModuleSupported
                "cmd_overlay" -> capabilities.filesystemCapabilities.overlayCmdAvailable
                "aapt2" -> capabilities.filesystemCapabilities.aapt2Available
                "bootanimation_zip" -> capabilities.filesystemCapabilities.systemlessModuleSupported
                else -> false
            }
            if (satisfied) matched.add("Capability $cap available") else failed.add("Missing required capability: $cap")
        }

        val compatible = failed.isEmpty()
        return ModificationCompatibilityEvaluation(
            compatible = compatible,
            matchedChecks = matched,
            failedChecks = failed,
            summary = if (compatible) {
                "Compatible with ${capabilities.deviceManufacturer} ${capabilities.deviceModel} (API ${capabilities.apiLevel}, ${capabilities.primaryManager.name})."
            } else {
                failed.first()
            },
        )
    }

    private fun collectReferencedAssetPaths(manifest: SystemModificationPackageManifest): List<String> = buildList {
        manifest.payload.fontSpec?.fontFiles?.let(::addAll)
        manifest.payload.overlaySpec?.drawableAssetPaths?.values?.let(::addAll)
        manifest.payload.bootAnimationSpec?.archiveRelativePath?.let(::add)
        manifest.payload.statusNavSpec?.overlaySpec?.drawableAssetPaths?.values?.let(::addAll)
        manifest.payload.systemIconSpec?.overlaySpec?.drawableAssetPaths?.values?.let(::addAll)
    }

    private fun verifyCryptographicSignature(
        canonicalData: ByteArray,
        signatureBase64: String,
        algorithm: String,
        publicKeySpkiBase64: String,
    ): Boolean = runCatching {
        val keyBytes = Base64.getDecoder().decode(publicKeySpkiBase64)
        val sigBytes = Base64.getDecoder().decode(signatureBase64)
        val keyAlgo = if (algorithm.contains("ECDSA", ignoreCase = true)) "EC" else "RSA"
        val keySpec = X509EncodedKeySpec(keyBytes)
        val publicKey: PublicKey = KeyFactory.getInstance(keyAlgo).generatePublic(keySpec)
        val signature = Signature.getInstance(algorithm)
        signature.initVerify(publicKey)
        signature.update(canonicalData)
        signature.verify(sigBytes)
    }.getOrDefault(false)
}
