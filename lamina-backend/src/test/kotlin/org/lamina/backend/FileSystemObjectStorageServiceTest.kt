package org.lamina.backend

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.lamina.backend.service.FileSystemObjectStorageService
import java.nio.file.Files
import java.nio.file.Path

class FileSystemObjectStorageServiceTest {
    @TempDir lateinit var temp: Path

    @Test
    fun `filesystem storage confines object keys and enforces size limit`() {
        val root = temp.resolve("objects")
        val storage = FileSystemObjectStorageService(root.toString(), 8)
        val payload = byteArrayOf(1, 2, 3, 4)

        assertTrue(storage.putPackageBytes("themes/example/1.0.zip", payload).endsWith("1.0.zip"))
        assertArrayEquals(payload, storage.getPackageBytes("themes/example/1.0.zip"))
        assertTrue(storage.deletePackageBytes("themes/example/1.0.zip"))
        assertNull(storage.getPackageBytes("themes/example/1.0.zip"))
        assertThrows(IllegalArgumentException::class.java) {
            storage.putPackageBytes("themes/example/oversized.zip", ByteArray(9))
        }
        assertThrows(IllegalArgumentException::class.java) {
            storage.putPackageBytes("themes/../escape.zip", payload)
        }
    }

    @Test
    fun `filesystem storage rejects symlinked parent directories and object files`() {
        val root = temp.resolve("objects")
        val outside = temp.resolve("outside")
        Files.createDirectories(outside)
        val storage = FileSystemObjectStorageService(root.toString(), 1_024)
        val outsideObject = outside.resolve("outside.zip")
        Files.write(outsideObject, byteArrayOf(9, 8, 7))
        val linkResult = runCatching { Files.createSymbolicLink(root.resolve("linked"), outside) }
        assumeTrue(linkResult.isSuccess, "Symbolic links are not available for this test user/platform.")

        assertThrows(IllegalArgumentException::class.java) {
            storage.putPackageBytes("linked/upload.zip", byteArrayOf(1))
        }
        assertNull(storage.getPackageBytes("linked/outside.zip"))
        assertFalse(storage.deletePackageBytes("linked/outside.zip"))

        val fileLink = root.resolve("themes/file-link.zip")
        Files.createDirectories(fileLink.parent)
        val fileLinkResult = runCatching { Files.createSymbolicLink(fileLink, outsideObject) }
        assumeTrue(fileLinkResult.isSuccess, "File symbolic links are not available for this test user/platform.")
        assertNull(storage.getPackageBytes("themes/file-link.zip"))
        assertFalse(storage.deletePackageBytes("themes/file-link.zip"))
        assertThrows(IllegalArgumentException::class.java) {
            storage.putPackageBytes("themes/file-link.zip", byteArrayOf(1))
        }
        assertTrue(Files.exists(outsideObject))
    }
}
