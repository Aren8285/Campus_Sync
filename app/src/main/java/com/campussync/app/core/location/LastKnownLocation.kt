package com.campussync.app.core.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The last location the phone already recorded, read with the platform
 * LocationManager so no new library is needed.
 *
 * Only used at the moment a student holds the SOS button, after the app asked for
 * location permission. There is no background tracking. A missing fix is normal
 * and the alert then carries only the typed location note.
 */
@Singleton
class LastKnownLocation @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    suspend fun read(): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext null

        val manager = context.getSystemService(LocationManager::class.java)
            ?: return@withContext null

        val fixes = PROVIDERS.mapNotNull { provider ->
            try {
                if (manager.isProviderEnabled(provider)) {
                    manager.getLastKnownLocation(provider)
                } else {
                    null
                }
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        val newest = fixes.maxByOrNull { it.time } ?: return@withContext null
        newest.latitude to newest.longitude
    }

    fun hasPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private companion object {
        val PROVIDERS = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
    }
}
