package com.example.gps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.gps.ui.theme.GPSTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GPSTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    GpsLocationScreen(
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

fun hasInternetConnection(context: Context): Boolean {
    val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = connectivityManager.activeNetwork ?: return false
    val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

@Composable
fun GpsLocationScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val locationManager = remember {
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var coordinatesText by remember { mutableStateOf("Coordonnées : —") }
    var methodText by remember { mutableStateOf("Méthode : En attente") }
    var satelliteText by remember { mutableStateOf("Satellites : N/A") }
    var activeListener by remember { mutableStateOf<LocationListener?>(null) }
    var activeGnssCallback by remember { mutableStateOf<GnssStatus.Callback?>(null) }

    fun stopCurrentSearch() {
        activeListener?.let {
            locationManager.removeUpdates(it)
        }
        activeListener = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            activeGnssCallback?.let {
                locationManager.unregisterGnssStatusCallback(it)
            }
        }
        activeGnssCallback = null
    }

    fun startGnssTracking() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            satelliteText = "Satellites : Non supporté (Android < 7.0)"
            return
        }

        satelliteText = "Satellites : 0 utilisés / 0 détectés"

        val callback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                val total = status.satelliteCount
                var used = 0
                for (i in 0 until total) {
                    if (status.usedInFix(i)) {
                        used++
                    }
                }
                satelliteText = "Satellites : $used utilisés / $total détectés"
            }
        }

        activeGnssCallback = callback

        try {
            locationManager.registerGnssStatusCallback(callback, mainHandler)
        } catch (_: SecurityException) {
            satelliteText = "Satellites : Permission manquante"
            activeGnssCallback = null
        }
    }

    fun startLocationSearch() {
        stopCurrentSearch()

        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            methodText = "Méthode : Permission refusée"
            satelliteText = "Satellites : N/A"
            return
        }

        val useNetwork = hasInternetConnection(context)
        val provider = if (useNetwork) {
            LocationManager.NETWORK_PROVIDER
        } else {
            LocationManager.GPS_PROVIDER
        }

        methodText = if (useNetwork) {
            "Méthode : Bornes / Réseau (NETWORK_PROVIDER)"
        } else {
            "Méthode : Satellites (GPS_PROVIDER)"
        }

        if (!useNetwork) {
            startGnssTracking()
        } else {
            satelliteText = "Satellites : N/A (mode réseau)"
        }

        if (!locationManager.isProviderEnabled(provider)) {
            coordinatesText = "Coordonnées : Fournisseur indisponible"
            stopCurrentSearch()
            return
        }

        coordinatesText = "Coordonnées : Recherche en cours..."

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val lat = String.format(Locale.US, "%.6f", location.latitude)
                val lng = String.format(Locale.US, "%.6f", location.longitude)
                coordinatesText = "Coordonnées : $lat, $lng"
                locationManager.removeUpdates(this)
                activeListener = null
            }

            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {
                coordinatesText = "Coordonnées : Fournisseur désactivé"
            }
        }

        activeListener = listener

        try {
            locationManager.requestLocationUpdates(provider, 0L, 0f, listener)
        } catch (_: SecurityException) {
            methodText = "Méthode : Erreur de permission"
            stopCurrentSearch()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            startLocationSearch()
        } else {
            methodText = "Méthode : Permission refusée"
            satelliteText = "Satellites : N/A"
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopCurrentSearch()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = coordinatesText,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        Text(
            text = methodText,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        Text(
            text = satelliteText,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 24.dp)
        )

        Button(
            onClick = {
                val hasFine = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val hasCoarse = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                if (hasFine || hasCoarse) {
                    startLocationSearch()
                } else {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            }
        ) {
            Text("Lancer la recherche")
        }
    }
}

@Preview(showBackground = true)
@Composable
fun GpsLocationScreenPreview() {
    GPSTheme {
        GpsLocationScreen()
    }
}