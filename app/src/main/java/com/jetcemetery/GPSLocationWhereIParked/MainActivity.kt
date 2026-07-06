package com.jetcemetery.GPSLocationWhereIParked

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.preference.PreferenceManager
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

class MainActivity : AppCompatActivity() {

    private lateinit var map: MapView
    private val DEFAULT_LAT = 29.8947
    private val DEFAULT_LON = -81.3145

    private val locationUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            displayLastLocation()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // OSMDroid configuration
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this))
        Configuration.getInstance().userAgentValue = packageName
        
        setContentView(R.layout.activity_main)

        map = findViewById(R.id.map)
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)

        val btnOptions: Button = findViewById(R.id.btn_options)
        val btnInfo: Button = findViewById(R.id.btn_info)
        val btnBluetooth: Button = findViewById(R.id.btn_bluetooth)

        btnOptions.setOnClickListener {
            // TODO: Start Options Activity/Dialog
            startActivity(Intent(this, OptionsActivity::class.java))
        }

        btnInfo.setOnClickListener {
            Toast.makeText(this, "Info clicked", Toast.LENGTH_SHORT).show()
        }

        btnBluetooth.setOnClickListener {
            checkBluetoothPermissionAndStart()
        }

        val btnHistory: Button = findViewById(R.id.btn_history)
        btnHistory.setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        checkPermissions()
        displayLastLocation()
    }

    private fun checkBluetoothPermissionAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                AlertDialog.Builder(this)
                    .setTitle("Bluetooth Permission Needed")
                    .setMessage("This app needs Bluetooth access to detect when you disconnect from your car. Would you like to allow it?")
                    .setPositiveButton("Yes") { _, _ ->
                        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 2)
                    }
                    .setNegativeButton("No") { _, _ ->
                        Toast.makeText(this, "Need Bluetooth Access to Work", Toast.LENGTH_LONG).show()
                    }
                    .show()
            } else {
                startActivity(Intent(this, BluetoothActivity::class.java))
            }
        } else {
            // Below Android 12, Bluetooth permissions are granted at install time
            startActivity(Intent(this, BluetoothActivity::class.java))
        }
    }

    private fun startParkingService() {
        val intent = Intent(this, ParkingService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun checkPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            permissions.add(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
            permissions.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        
        val missingPermissions = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missingPermissions.toTypedArray(), 1)
        } else {
            startParkingService()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            1 -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    startParkingService()
                } else {
                    Toast.makeText(this, "Location permission is required for this app to work", Toast.LENGTH_LONG).show()
                }
            }
            2 -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    startActivity(Intent(this, BluetoothActivity::class.java))
                } else {
                    Toast.makeText(this, "Need Bluetooth Access to Work", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun displayLastLocation() {
        val sharedPref = getSharedPreferences("ParkedLocation", Context.MODE_PRIVATE)
        val lat = sharedPref.getFloat("lat", DEFAULT_LAT.toFloat()).toDouble()
        val lon = sharedPref.getFloat("lon", DEFAULT_LON.toFloat()).toDouble()

        val startPoint = GeoPoint(lat, lon)
        map.controller.setZoom(15.0)
        map.controller.setCenter(startPoint)

        map.overlays.clear()
        val startMarker = Marker(map)
        startMarker.position = startPoint
        startMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        startMarker.title = "Last Parked Location"
        map.overlays.add(startMarker)
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
        
        ContextCompat.registerReceiver(
            this,
            locationUpdateReceiver,
            IntentFilter("com.jetcemetery.PARKED_LOCATION_UPDATED"),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        displayLastLocation() // Refresh location if it changed
    }

    override fun onPause() {
        super.onPause()
        map.onPause()
        unregisterReceiver(locationUpdateReceiver)
    }
}