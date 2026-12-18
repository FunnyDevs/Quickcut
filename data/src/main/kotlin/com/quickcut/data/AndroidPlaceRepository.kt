package com.quickcut.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.LocationManager
import com.quickcut.domain.model.Place
import com.quickcut.domain.repository.PlaceRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

class AndroidPlaceRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : PlaceRepository {
    private val geocoder get() = Geocoder(context, Locale.getDefault())

    private fun Address.toPlace() =
        Place(latitude, longitude, getAddressLine(0) ?: featureName ?: "$latitude, $longitude")

    @Suppress("DEPRECATION") // the replacement only exists from Android 13
    override suspend fun search(query: String): List<Place> = withContext(Dispatchers.IO) {
        geocoder.getFromLocationName(query, 5).orEmpty().map { it.toPlace() }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    override suspend fun current(): Place? = withContext(Dispatchers.IO) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return@withContext null
        }
        val manager = context.getSystemService(LocationManager::class.java)
        val location = manager.getProviders(true)
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time } ?: return@withContext null
        val address = runCatching { geocoder.getFromLocation(location.latitude, location.longitude, 1) }
            .getOrNull()?.firstOrNull()?.getAddressLine(0)
        Place(location.latitude, location.longitude, address ?: context.getString(R.string.my_location))
    }
}
