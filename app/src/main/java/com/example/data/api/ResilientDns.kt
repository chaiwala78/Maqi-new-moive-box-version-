package com.example.data.api

import android.util.Log
import okhttp3.Dns
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * Resilient DNS resolver for OkHttp.
 * Automatically falls back to DNS-over-HTTPS (Cloudflare 1.1.1.1 & Google 8.8.8.8) and
 * known Anycast edge IP addresses if local ISP DNS blocking / sinkholing (common on
 * Indian 4G networks like Jio/Airtel) or temporary network DNS resolution fails.
 */
object ResilientDns : Dns {
    private const val TAG = "ResilientDns"
    private const val DOH_CACHE_TTL_MS = 10 * 60 * 1000L

    private data class CachedDnsEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    )

    private val dohCache = ConcurrentHashMap<String, CachedDnsEntry>()

    // Cloudflare Edge Anycast IPs (serve *.workers.dev with TLS SNI routing)
    private val CLOUDFLARE_EDGE_IPS = listOf(
        "104.21.70.77",
        "172.67.221.163",
        "104.21.70.78",
        "172.67.221.164"
    )

    // TMDB AWS CloudFront Edge IPs
    private val TMDB_EDGE_IPS = listOf(
        "18.161.156.25",
        "18.161.156.92",
        "18.161.156.100",
        "18.161.156.50"
    )

    // GitHub Fastly CDN Edge IPs
    private val GITHUB_EDGE_IPS = listOf(
        "185.199.108.133",
        "185.199.109.133",
        "185.199.110.133",
        "185.199.111.133"
    )

    // AniList Cloudflare IPs
    private val ANILIST_EDGE_IPS = listOf(
        "104.26.12.193",
        "104.26.13.193",
        "172.67.74.88"
    )

    private fun isValidPublicAddress(addr: InetAddress): Boolean {
        val hostAddr = addr.hostAddress ?: return false
        return !addr.isAnyLocalAddress &&
            !addr.isLoopbackAddress &&
            !addr.isLinkLocalAddress &&
            !addr.isSiteLocalAddress &&
            hostAddr != "0.0.0.0" &&
            hostAddr != "::" &&
            hostAddr != "::1"
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val lowerHost = hostname.lowercase()

        // Step 1: Attempt standard System DNS lookup
        try {
            val systemAddresses = Dns.SYSTEM.lookup(hostname)
            // Verify addresses are not sinkholed (e.g. 0.0.0.0, 127.0.0.1, or private ISP block-page IPs)
            val validAddresses = systemAddresses.filter(::isValidPublicAddress)
            if (validAddresses.isNotEmpty()) {
                return validAddresses
            }
            Log.w(TAG, "System DNS returned sinkholed IP(s) for $hostname. Falling back to DoH.")
        } catch (e: UnknownHostException) {
            Log.w(TAG, "System DNS lookup failed for $hostname (${e.message}). Applying resilient fallback.")
        } catch (e: Exception) {
            Log.w(TAG, "DNS resolution warning for $hostname: ${e.message}")
        }

        // Step 2: Encrypted DNS-over-HTTPS fallback (direct IP endpoints: 1.1.1.1 & 8.8.8.8)
        val dohResolved = resolveViaDoH(lowerHost)
        if (dohResolved.isNotEmpty()) {
            return dohResolved
        }

        // Step 3: Resilient Anycast Fallbacks for known critical endpoints
        try {
            when {
                com.example.data.security.AppSecurityUtil.isWorkerHost(lowerHost) -> {
                    Log.d(TAG, "Routing $hostname via Cloudflare Edge Anycast")
                    return CLOUDFLARE_EDGE_IPS.map { InetAddress.getByName(it) }
                }
                lowerHost.contains("themoviedb.org") -> {
                    Log.d(TAG, "Routing $hostname via TMDB CloudFront Anycast")
                    return TMDB_EDGE_IPS.map { InetAddress.getByName(it) }
                }
                lowerHost.contains("githubusercontent.com") -> {
                    Log.d(TAG, "Routing $hostname via GitHub Fastly Anycast")
                    return GITHUB_EDGE_IPS.map { InetAddress.getByName(it) }
                }
                lowerHost.contains("anilist.co") -> {
                    Log.d(TAG, "Routing $hostname via AniList Cloudflare Anycast")
                    return ANILIST_EDGE_IPS.map { InetAddress.getByName(it) }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in resilient fallback DNS for $hostname", e)
        }

        // If not matched, re-throw system lookup to let OkHttp handle or report the original failure
        return Dns.SYSTEM.lookup(hostname)
    }

    private fun resolveViaDoH(hostname: String): List<InetAddress> {
        val now = System.currentTimeMillis()
        dohCache[hostname]?.let { cached ->
            if (cached.expiresAtMs > now && cached.addresses.isNotEmpty()) {
                return cached.addresses
            }
        }

        val encoded = runCatching { URLEncoder.encode(hostname, "UTF-8") }.getOrDefault(hostname)
        // Try direct IPv4 DoH FIRST (never depends on failing System DNS, matching v1.5.1),
        // then direct IPv6 literals (for IPv6-only Indian 4G/5G), then hostname DoH (for NAT64).
        val queries = listOf(
            "https://1.1.1.1/dns-query?name=$encoded&type=A" to 1,
            "https://8.8.8.8/resolve?name=$encoded&type=A" to 1,
            "https://[2606:4700:4700::1111]/dns-query?name=$encoded&type=AAAA" to 28,
            "https://[2001:4860:4860::8888]/resolve?name=$encoded&type=AAAA" to 28,
            "https://cloudflare-dns.com/dns-query?name=$encoded&type=A" to 1,
            "https://dns.google/resolve?name=$encoded&type=A" to 1,
            "https://cloudflare-dns.com/dns-query?name=$encoded&type=AAAA" to 28,
            "https://dns.google/resolve?name=$encoded&type=AAAA" to 28
        )

        val resolvedAll = mutableListOf<InetAddress>()
        for ((endpoint, recordType) in queries) {
            if (resolvedAll.isNotEmpty() && recordType == 28) break
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 2500
                    readTimeout = 2500
                    setRequestProperty("Accept", "application/dns-json")
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val answers = json.optJSONArray("Answer") ?: continue
                    val resolved = mutableListOf<InetAddress>()
                    for (i in 0 until answers.length()) {
                        val ans = answers.optJSONObject(i) ?: continue
                        // Type 1 = A (IPv4), Type 28 = AAAA (IPv6)
                        val ansType = ans.optInt("type", 0)
                        if (ansType == 1 || ansType == 28) {
                            val ip = ans.optString("data").trim()
                            if (ip.isNotBlank()) {
                                runCatching { InetAddress.getByName(ip) }
                                    .getOrNull()
                                    ?.takeIf(::isValidPublicAddress)
                                    ?.let { resolved.add(it) }
                            }
                        }
                    }
                    if (resolved.isNotEmpty()) {
                        resolvedAll.addAll(resolved)
                        break
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "DoH lookup failed on $endpoint for $hostname: ${e.message}")
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        if (resolvedAll.isNotEmpty()) {
            val distinct = resolvedAll.distinctBy { it.hostAddress }
            dohCache[hostname] = CachedDnsEntry(distinct, now + DOH_CACHE_TTL_MS)
            Log.d(TAG, "DoH resolved $hostname -> ${distinct.map { it.hostAddress }}")
            return distinct
        }
        return emptyList()
    }
}

