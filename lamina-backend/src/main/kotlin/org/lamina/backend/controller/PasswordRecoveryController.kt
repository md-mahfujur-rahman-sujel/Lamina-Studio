package org.lamina.backend.controller

import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.lamina.backend.service.PasswordRecoveryService
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class PasswordResetRequest(
    @field:Email @field:NotBlank @field:Size(max = 255) val email: String,
)

data class PasswordResetConfirmation(
    @field:NotBlank @field:Size(max = 64) val token: String,
    @field:Size(min = 8, max = 128) val newPassword: String,
)

@RestController
@RequestMapping("/api/v1/auth/password-reset")
class PasswordRecoveryController(
    private val recovery: PasswordRecoveryService,
) {
    @PostMapping("/request")
    fun request(@Valid @RequestBody request: PasswordResetRequest): ResponseEntity<Any> {
        runCatching { recovery.requestReset(request.email) }
            .onFailure { logger.warn("Password recovery delivery failed.") }
        // Always return the same response, regardless of account existence or email delivery state.
        return ResponseEntity.accepted().body(mapOf("message" to GENERIC_RESPONSE))
    }

    @PostMapping("/confirm")
    fun confirm(@Valid @RequestBody request: PasswordResetConfirmation): ResponseEntity<Any> =
        if (recovery.resetPassword(request.token, request.newPassword)) {
            ResponseEntity.ok(mapOf("message" to "Password updated. Sign in again with your new password."))
        } else {
            ResponseEntity.status(HttpStatus.BAD_REQUEST).body(mapOf("error" to "Reset link is invalid, expired, or already used."))
        }

    companion object {
        private const val GENERIC_RESPONSE = "If the address belongs to an account and recovery email is configured, a reset link will arrive shortly."
        private val logger = LoggerFactory.getLogger(PasswordRecoveryController::class.java)
    }
}
