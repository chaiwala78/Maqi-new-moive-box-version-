package com.example.data.moviebox

import android.net.Uri
import android.util.Base64
import org.json.JSONObject

/**
 * Decodes expiration timestamps from MovieBox / CloudFront / Edge-Cache signed URLs & cookies
 * so playback can proactively refresh expiring links before mid-stream HTTP 403 failures.
 */
object StreamUrlExpiry {

    private val EPOCH_PARAM_NAMES = listOf("expires", "exp", "validuntil", "e", "t")
    private val COOKIE_EXPIRES_REGEX = Regex("""(?i)(?:^|[;,~&\s])Expires\s*=\s*(\d{9,13})""")
    private val COOKIE_POLICY_REGEX = Regex("""(?i)(?:^|[;,~\s])(?:CloudFront-Policy|Policy)\s*=\s*([A-Za-z0-9+/=_\-~]+)""")
    private val URL_PREFIX_TOKEN_REGEX = Regex("""Expires=(\d{9,13})""", RegexOption.IGNORE_CASE)

    /**
     * Returns the earliest expiry timestamp in epoch seconds, or `null` if none can be decoded.
     */
    fun parseExpiryEpochSec(url: String, headers: Map<String, String>): Long? {
        val candidates = mutableListOf<Long>()

        // 1. Check URL query parameters & inline signed segments
        try {
            val uri = Uri.parse(url)
            for (name in uri.queryParameterNames) {
                if (EPOCH_PARAM_NAMES.any { it.equals(name, ignoreCase = true) }) {
                    val rawVal = uri.getQueryParameter(name)?.trim().orEmpty()
                    parseEpochSeconds(rawVal)?.let { candidates.add(it) }
                }
            }
            uri.getQueryParameter("Policy")?.let { policy ->
                decodeCloudFrontPolicyEpoch(policy)?.let { candidates.add(it) }
            }
        } catch (_: Exception) {}

        URL_PREFIX_TOKEN_REGEX.findAll(url).forEach { match ->
            parseEpochSeconds(match.groupValues[1])?.let { candidates.add(it) }
        }

        // 2. Check Cookie header (`Edge-Cache-Cookie`, `CloudFront-Policy`, `Expires=...`)
        val cookieHeader = headers.entries
            .firstOrNull { it.key.equals("Cookie", ignoreCase = true) }
            ?.value
            .orEmpty()
        if (cookieHeader.isNotBlank()) {
            COOKIE_EXPIRES_REGEX.findAll(cookieHeader).forEach { match ->
                parseEpochSeconds(match.groupValues[1])?.let { candidates.add(it) }
            }
            COOKIE_POLICY_REGEX.findAll(cookieHeader).forEach { match ->
                decodeCloudFrontPolicyEpoch(match.groupValues[1])?.let { candidates.add(it) }
            }
        }

        return candidates.minOrNull()
    }

    /**
     * Returns `true` if the stream URL/cookie is already expired or will expire within [bufferSeconds].
     */
    fun isExpiringSoon(
        url: String,
        headers: Map<String, String>,
        bufferSeconds: Long = 180L
    ): Boolean {
        if (url.isBlank() || url.startsWith("file://", ignoreCase = true) || url.startsWith("content://", ignoreCase = true)) {
            return false
        }
        val expirySec = parseExpiryEpochSec(url, headers) ?: return false
        val nowSec = System.currentTimeMillis() / 1000L
        return expirySec <= (nowSec + bufferSeconds)
    }

    private fun parseEpochSeconds(raw: String): Long? {
        val num = raw.toLongOrNull() ?: return null
        return when {
            num in 1_600_000_000L..4_102_444_800L -> num // already epoch seconds (2020..2100)
            num in 1_600_000_000_000L..4_102_444_800_000L -> num / 1000L // epoch millis
            else -> null
        }
    }

    private fun decodeCloudFrontPolicyEpoch(rawPolicy: String): Long? {
        return try {
            // CloudFront replaces +, =, / with -, _, ~
            val normalized = rawPolicy
                .trim()
                .replace('-', '+')
                .replace('_', '=')
                .replace('~', '/')
            val decodedBytes = Base64.decode(normalized, Base64.DEFAULT)
            val json = JSONObject(String(decodedBytes, Charsets.UTF_8))
            val statements = json.optJSONArray("Statement") ?: return null
            var earliest: Long? = null
            for (i in 0 until statements.length()) {
                val epoch = statements.optJSONObject(i)
                    ?.optJSONObject("Condition")
                    ?.optJSONObject("DateLessThan")
                    ?.optLong("AWS:EpochTime", -1L)
                    ?: -1L
                if (epoch > 1_600_000_000L) {
                    earliest = if (earliest == null) epoch else minOf(earliest, epoch)
                }
            }
            earliest
        } catch (_: Exception) {
            null
        }
    }
}
