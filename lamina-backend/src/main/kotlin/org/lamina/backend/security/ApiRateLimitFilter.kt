package org.lamina.backend.security

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.web.filter.OncePerRequestFilter
import java.security.MessageDigest
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class RateLimitDecision(
    val allowed: Boolean,
    val limit: Int = 0,
    val remaining: Int = 0,
    val retryAfterMillis: Long = 0,
    val unavailable: Boolean = false,
)

interface SharedRateLimitStore {
    fun consume(bucketKey: String, maximum: Int, windowMillis: Long): RateLimitDecision
}

@Service
@ConditionalOnProperty(name = ["lamina.rate-limit.redis.enabled"], havingValue = "true")
class RedisSharedRateLimitStore(private val redis: StringRedisTemplate) : SharedRateLimitStore {
    override fun consume(bucketKey: String, maximum: Int, windowMillis: Long): RateLimitDecision {
        require(maximum > 0 && windowMillis > 0)
        val key = "lamina:rate-limit:$bucketKey"
        val count = redis.execute(INCREMENT_WITH_WINDOW, listOf(key), windowMillis.toString())
            ?: throw IllegalStateException("Redis did not return a rate-limit counter.")
        val remainingMillis = redis.getExpire(key, TimeUnit.MILLISECONDS).coerceAtLeast(1_000L)
        val current = count.toInt()
        return RateLimitDecision(
            allowed = current <= maximum,
            limit = maximum,
            remaining = (maximum - current).coerceAtLeast(0),
            retryAfterMillis = if (current <= maximum) 0 else remainingMillis,
        )
    }

    companion object {
        private val INCREMENT_WITH_WINDOW = DefaultRedisScript(
            "local n = redis.call('INCR', KEYS[1]); if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]); end; return n",
            Long::class.java,
        )
    }
}

@Service
class ApiRateLimitService(private val stores: ObjectProvider<SharedRateLimitStore>) {
    fun consume(bucketKey: String, maximum: Int, windowMillis: Long): RateLimitDecision = try {
        stores.ifAvailable?.consume(bucketKey, maximum, windowMillis)
            ?: RateLimitDecision(allowed = false, unavailable = true)
    } catch (_: Exception) {
        RateLimitDecision(allowed = false, unavailable = true)
    }
}

@Component
class ApiRateLimitFilter(
    private val rateLimits: ApiRateLimitService,
    @Value("\${lamina.rate-limit.enabled:true}") private val enabled: Boolean,
    @Value("\${lamina.rate-limit.trusted-proxy-cidrs:}") trustedProxyCidrs: String,
) : OncePerRequestFilter() {
    private val clientAddresses = TrustedClientAddressResolver(trustedProxyCidrs)
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val path = request.requestURI
        if (!enabled || !path.startsWith("/api/v1/") || request.method == "OPTIONS") {
            filterChain.doFilter(request, response)
            return
        }
        val policy = policyFor(request.method, path)
        val clientAddress = clientAddresses.resolve(request.remoteAddr.orEmpty(), request.getHeader("X-Forwarded-For"))
        val bucket = digest("${policy.scope}|$clientAddress")
        val decision = rateLimits.consume(bucket, policy.maximum, policy.windowMillis)
        if (decision.unavailable) {
            response.status = HttpServletResponse.SC_SERVICE_UNAVAILABLE
            response.contentType = "application/json"
            response.writer.write("{\"error\":\"Request protection service is temporarily unavailable.\"}")
            return
        }
        response.setHeader("X-RateLimit-Limit", decision.limit.toString())
        response.setHeader("X-RateLimit-Remaining", decision.remaining.toString())
        if (!decision.allowed) {
            val seconds = ((decision.retryAfterMillis + 999) / 1_000).coerceAtLeast(1)
            response.status = 429
            response.setHeader("Retry-After", seconds.toString())
            response.contentType = "application/json"
            response.writer.write("{\"error\":\"Too many requests. Try again later.\"}")
            return
        }
        filterChain.doFilter(request, response)
    }

    private fun policyFor(method: String, path: String): RatePolicy = when {
        method == "POST" && path == "/api/v1/auth/login" -> RatePolicy("login", 10, 5 * MINUTE)
        method == "POST" && path == "/api/v1/auth/register" -> RatePolicy("register", 5, HOUR)
        method == "POST" && path.startsWith("/api/v1/auth/password-reset/") -> RatePolicy("password-recovery", 5, HOUR)
        method == "POST" && path == "/api/v1/themes/publish" -> RatePolicy("publish", 10, HOUR)
        else -> RatePolicy("api-general", 120, MINUTE)
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private data class RatePolicy(val scope: String, val maximum: Int, val windowMillis: Long)

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
    }
}

class TrustedClientAddressResolver(trustedProxyCidrs: String) {
    private val trustedRanges = trustedProxyCidrs.split(',').mapNotNull { raw ->
        val parts = raw.trim().split('/', limit = 2)
        val address = parseAddress(parts[0]) ?: return@mapNotNull null
        val prefix = parts.getOrNull(1)?.toIntOrNull() ?: address.address.size * 8
        if (prefix !in 0..(address.address.size * 8)) return@mapNotNull null
        TrustedAddressRange(address.address, prefix)
    }

    fun resolve(remoteAddress: String, forwardedFor: String?): String {
        val remote = parseAddress(remoteAddress) ?: return remoteAddress
        if (!isTrusted(remote.address) || forwardedFor.isNullOrBlank()) return remote.hostAddress
        val chain = forwardedFor.split(',').mapNotNull { parseAddress(it.trim()) } + remote
        return chain.asReversed().firstOrNull { !isTrusted(it.address) }?.hostAddress
            ?: chain.firstOrNull()?.hostAddress
            ?: remote.hostAddress
    }

    private fun isTrusted(address: ByteArray): Boolean = trustedRanges.any { it.matches(address) }

    private fun parseAddress(raw: String): InetAddress? {
        val value = raw.trim().removePrefix("[").removeSuffix("]")
        if (value.isEmpty() || value.any { !(it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == '.' || it == ':') }) return null
        return runCatching { InetAddress.getByName(value) }.getOrNull()
    }

    private data class TrustedAddressRange(val network: ByteArray, val prefixBits: Int) {
        fun matches(candidate: ByteArray): Boolean {
            if (network.size != candidate.size) return false
            val wholeBytes = prefixBits / 8
            val remainingBits = prefixBits % 8
            for (index in 0 until wholeBytes) if (network[index] != candidate[index]) return false
            if (remainingBits == 0) return true
            val mask = (0xff shl (8 - remainingBits)) and 0xff
            return (network[wholeBytes].toInt() and mask) == (candidate[wholeBytes].toInt() and mask)
        }
    }
}
