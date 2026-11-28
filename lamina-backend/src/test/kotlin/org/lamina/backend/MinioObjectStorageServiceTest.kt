package org.lamina.backend

import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.lamina.backend.service.MinioObjectStorageService

class MinioObjectStorageServiceTest {
    @Test
    fun `rejects unsafe object keys before contacting MinIO`() {
        val storage = MinioObjectStorageService(
            "http://127.0.0.1:9000",
            "local-access",
            "local-secret",
            "lamina-marketplace",
            1_024,
        )
        assertThrows(IllegalArgumentException::class.java) { storage.getPackageBytes("../../private/key") }
        assertThrows(IllegalArgumentException::class.java) { storage.deletePackageBytes("themes//empty.zip") }
        assertThrows(IllegalArgumentException::class.java) { storage.putPackageBytes("themes/test.zip", ByteArray(1_025)) }
    }

    @Test
    fun `rejects malformed MinIO bucket configuration`() {
        assertThrows(IllegalArgumentException::class.java) {
            MinioObjectStorageService("http://127.0.0.1:9000", "local-access", "local-secret", "Bad/Bucket", 1_024)
        }
    }
}
