package org.lamina.backend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.lamina.backend.security.JwtTokenService
import org.lamina.backend.model.UserEntity
import org.lamina.backend.repository.UserRepository
import org.mockito.Mockito
import java.util.Optional
import java.util.UUID

class JwtTokenServiceTest {
    @Test
    fun `refuses to start with a missing or undersized jwt secret`() {
        assertThrows(IllegalArgumentException::class.java) { JwtTokenService("", 60_000) }
        assertThrows(IllegalArgumentException::class.java) { JwtTokenService("too-short", 60_000) }
    }

    @Test
    fun `signed token round trips the account id and rejects tampering`() {
        val service = JwtTokenService("test-only-secret-with-at-least-32-bytes", 60_000)
        val userId = UUID.randomUUID()
        val token = service.issueToken(userId, "creator@example.com", "CREATOR")

        assertEquals(userId, service.parseUserId("Bearer $token"))
        assertNull(service.parseUserId("Bearer ${token.dropLast(2)}xx"))
        assertNull(service.parseUserId("$token"))
    }

    @Test
    fun `credential version revokes JWTs issued before password recovery`() {
        val users = Mockito.mock(UserRepository::class.java)
        val userId = UUID.randomUUID()
        val user = UserEntity(id = userId, email = "creator@example.com", authTokenVersion = 2)
        Mockito.`when`(users.findById(userId)).thenReturn(Optional.of(user))
        val service = JwtTokenService("test-only-secret-with-at-least-32-bytes", 60_000, users)
        val token = service.issueToken(userId, user.email, user.role, user.authTokenVersion)

        assertEquals(userId, service.parseUserId("Bearer $token"))
        user.authTokenVersion += 1
        assertNull(service.parseUserId("Bearer $token"))
    }
}
