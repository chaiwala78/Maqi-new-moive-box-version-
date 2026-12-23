package com.example.data.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class NetworkCompany(
    val id: Int? = null,
    val name: String,
    val logoPath: String? = null
) {
    val fullLogoUrl: String?
        get() = when {
            !logoPath.isNullOrBlank() -> {
                if (logoPath.startsWith("http://") || logoPath.startsWith("https://")) {
                    logoPath
                } else {
                    "https://image.tmdb.org/t/p/w500${if (logoPath.startsWith("/")) "" else "/"}$logoPath"
                }
            }
            else -> NetworkBrandHelper.getKnownLogoUrl(name)
        }
}

object NetworkBrandHelper {

    private val KNOWN_LOGOS = mapOf(
        "walt disney pictures" to "https://image.tmdb.org/t/p/w500/wdrCwmRnLFJhEoH8GSfymY85KHT.png",
        "walt disney" to "https://image.tmdb.org/t/p/w500/wdrCwmRnLFJhEoH8GSfymY85KHT.png",
        "disney" to "https://image.tmdb.org/t/p/w500/wdrCwmRnLFJhEoH8GSfymY85KHT.png",
        "paramount pictures" to "https://image.tmdb.org/t/p/w500/fycMZt242LVjagMByZOLUGbCvv3.png",
        "paramount" to "https://image.tmdb.org/t/p/w500/fycMZt242LVjagMByZOLUGbCvv3.png",
        "paramount+" to "https://image.tmdb.org/t/p/w500/fi83B1oztoS47xxcemFdPMhIzK.png",
        "20th century studios" to "https://image.tmdb.org/t/p/w500/h0rjX5vjW5r8yEnUBStFarjcLT4.png",
        "20th century fox" to "https://image.tmdb.org/t/p/w500/h0rjX5vjW5r8yEnUBStFarjcLT4.png",
        "netflix" to "https://image.tmdb.org/t/p/w500/wwemzKWzjKYJFfCeiB57q3r4Bcm.png"
    )

    fun getKnownLogoUrl(name: String): String? {
        val clean = name.trim().lowercase()
        // Exact match
        KNOWN_LOGOS[clean]?.let { return it }
        // Prefix/contains match
        for ((key, url) in KNOWN_LOGOS) {
            if (clean.contains(key) || key.contains(clean)) {
                return url
            }
        }
        return null
    }

    fun getKnownLogoPath(name: String): String? {
        return getKnownLogoUrl(name)
    }
}
