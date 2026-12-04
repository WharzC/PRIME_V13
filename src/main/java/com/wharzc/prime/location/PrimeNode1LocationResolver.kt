package com.wharzc.prime.location

import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

data class RtdbCoordinates(
    val latitude: Double?,
    val longitude: Double?,
    val barangay: String? = null,
    val city: String? = null
)

object PrimeNode1LocationResolver {
    private val cache = ConcurrentHashMap<String, String>()

    fun hasValidCoordinates(lat: Double?, lon: Double?): Boolean {
        if (lat == null || lon == null) return false
        if (lat.isNaN() || lon.isNaN()) return false
        if (lat == 0.0 && lon == 0.0) return false
        return lat in -90.0..90.0 && lon in -180.0..180.0
    }

    private fun cacheKey(lat: Double, lon: Double): String {
        val rLat = String.format(Locale.US, "%.4f", lat)
        val rLon = String.format(Locale.US, "%.4f", lon)
        return "$rLat,$rLon"
    }

    suspend fun fetchPrimeNode1Coordinates(): RtdbCoordinates =
        suspendCancellableCoroutine { cont ->
            val ref = FirebaseDatabase.getInstance()
                .getReference("devices/PrimeNode1/location")
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!cont.isActive) return
                    val lat = (snapshot.child("latitude").value as? Number)?.toDouble()
                        ?: (snapshot.child("lat").value as? Number)?.toDouble()
                    val lon = (snapshot.child("longitude").value as? Number)?.toDouble()
                        ?: (snapshot.child("lng").value as? Number)?.toDouble()
                        ?: (snapshot.child("lon").value as? Number)?.toDouble()
                    val brgy = snapshot.child("barangay").getValue(String::class.java)
                        ?.trim()?.takeIf { it.isNotBlank() }
                    val city = snapshot.child("city").getValue(String::class.java)
                        ?.trim()?.takeIf { it.isNotBlank() }
                    cont.resume(RtdbCoordinates(lat, lon, brgy, city))
                }

                override fun onCancelled(error: DatabaseError) {
                    if (!cont.isActive) return
                    cont.resume(RtdbCoordinates(null, null))
                }
            }
            ref.addListenerForSingleValueEvent(listener)
            cont.invokeOnCancellation { ref.removeEventListener(listener) }
        }

    suspend fun resolvePrimeNode1BarangayAndCity(
        context: Context,
        fallbackLat: Double? = null,
        fallbackLon: Double? = null,
        fallbackBarangay: String? = null,
        fallbackCity: String? = null
    ): Pair<String, RtdbCoordinates> {
        val rtdbCoords = fetchPrimeNode1Coordinates()
        val lat = if (hasValidCoordinates(rtdbCoords.latitude, rtdbCoords.longitude)) {
            rtdbCoords.latitude
        } else {
            fallbackLat
        }
        val lon = if (hasValidCoordinates(rtdbCoords.latitude, rtdbCoords.longitude)) {
            rtdbCoords.longitude
        } else {
            fallbackLon
        }
        val brgy = rtdbCoords.barangay ?: fallbackBarangay?.trim()?.takeIf { it.isNotBlank() && it != "Loading..." }
        val city = rtdbCoords.city ?: fallbackCity?.trim()?.takeIf { it.isNotBlank() && it != "Loading..." }

        val label = resolveFromCoordinates(
            context = context,
            lat = lat,
            lon = lon,
            directBarangay = brgy,
            directCity = city
        )
        return label to RtdbCoordinates(lat, lon, brgy, city)
    }

    suspend fun resolveFromCoordinates(
        context: Context,
        lat: Double?,
        lon: Double?,
        directBarangay: String? = null,
        directCity: String? = null
    ): String {
        val directFormatted = buildBarangayCityString(directBarangay, directCity)
        if (!hasValidCoordinates(lat, lon)) {
            return directFormatted ?: "Location unavailable"
        }

        val validLat = lat!!
        val validLon = lon!!
        val key = cacheKey(validLat, validLon)
        cache[key]?.let { return it }

        val coordText = String.format(Locale.US, "%.5f, %.5f", validLat, validLon)

        val androidResult = reverseGeocodeAndroid(context, validLat, validLon)
        if (androidResult != null && androidResult.contains(",")) {
            cache[key] = androidResult
            return androidResult
        }

        val nominatimResult = reverseGeocodeNominatim(validLat, validLon)
        val finalText = nominatimResult ?: androidResult ?: directFormatted ?: coordText
        cache[key] = finalText
        return finalText
    }

    private suspend fun reverseGeocodeAndroid(
        context: Context,
        lat: Double,
        lon: Double
    ): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        val addr = withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lon, 1) { list ->
                        if (cont.isActive) cont.resume(list.firstOrNull())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
            }
        } ?: return null

        val brgy = addr.subLocality?.trim()?.takeIf { it.isNotBlank() }
        val city = (addr.locality ?: addr.subAdminArea ?: addr.adminArea)
            ?.trim()?.takeIf { it.isNotBlank() }
        return buildBarangayCityString(brgy, city)
    }

    private suspend fun reverseGeocodeNominatim(
        lat: Double,
        lon: Double
    ): String? = withContext(Dispatchers.IO) {
        try {
            val url =
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=$lat&lon=$lon&zoom=16&addressdetails=1"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "PRIME-IoT-App/4.0 (com.wharzc.prime)")
                setRequestProperty("Accept-Language", "en")
            }
            conn.inputStream.bufferedReader().use { reader ->
                val json = JSONObject(reader.readText())
                val address = json.optJSONObject("address") ?: return@withContext null

                val brgy = listOf("suburb", "village", "neighbourhood", "quarter", "hamlet")
                    .firstNotNullOfOrNull { key ->
                        address.optString(key).trim().takeIf { it.isNotBlank() }
                    }

                val city = listOf("city", "town", "municipality", "county", "state")
                    .firstNotNullOfOrNull { key ->
                        address.optString(key).trim().takeIf { it.isNotBlank() }
                    }

                buildBarangayCityString(brgy, city)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildBarangayCityString(barangay: String?, city: String?): String? {
        val cleanBrgy = barangay?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            if (raw.startsWith("Brgy.", ignoreCase = true) || raw.startsWith("Barangay", ignoreCase = true)) {
                raw
            } else {
                "Brgy. $raw"
            }
        }
        val cleanCity = city?.trim()?.takeIf { it.isNotBlank() }

        return when {
            !cleanBrgy.isNullOrBlank() && !cleanCity.isNullOrBlank() -> {
                if (cleanBrgy.contains(cleanCity, ignoreCase = true)) cleanBrgy
                else "$cleanBrgy, $cleanCity"
            }
            !cleanCity.isNullOrBlank() -> cleanCity
            !cleanBrgy.isNullOrBlank() -> cleanBrgy
            else -> null
        }
    }
}
