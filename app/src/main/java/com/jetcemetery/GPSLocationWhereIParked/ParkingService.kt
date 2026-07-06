package com.jetcemetery.GPSLocationWhereIParked

import android.Manifest
import android.app.*
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject

class ParkingService : Service() {

    private lateinit var locationManager: LocationManager
    private lateinit var bluetoothManager: BluetoothManager
    private var lastLocation: Location? = null
    private val CHANNEL_ID = "ParkingServiceChannel"
    private val handler = Handler(Looper.getMainLooper())
    private var isConnectedToCar = false
    private var isGpsRunning = false
    
    private val watchdogRunnable = object : Runnable {
        override fun run() {
            checkStatus()
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            lastLocation = location
        }
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        
        createNotificationChannel()
        startForeground(1, createNotification())
        
        // Start the watchdog
        handler.post(watchdogRunnable)
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Parking Watchdog Active")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun checkStatus() {
        val sharedPref = getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
        val selectedDevices = sharedPref.getStringSet("selected_bt_devices", emptySet()) ?: emptySet()
        val gpsOption = sharedPref.getInt("gps_option", 0)

        val connectedDevices = getConnectedBluetoothDevices()
        val currentlyConnectedToCar = connectedDevices.any { selectedDevices.contains(it.address) }

        if (currentlyConnectedToCar) {
            if (!isConnectedToCar) {
                // Just connected
                isConnectedToCar = true
            }
            handleCarConnected(gpsOption)
        } else {
            if (isConnectedToCar) {
                // Just disconnected
                isConnectedToCar = false
                handleCarDisconnected(gpsOption)
            }
            // Default 5 minute check when not connected
            scheduleNextCheck(300000)
        }
    }

    private fun handleCarConnected(gpsOption: Int) {
        val isCharging = isPhoneCharging()
        
        if (isCharging) {
            // Requirement: If charging, turn on GPS and check every 10 seconds
            if (gpsOption == 2 || gpsOption == 3) {
                startGps()
            }
            scheduleNextCheck(10000)
        } else {
            // Requirement: If not charging, do not toggle GPS, check every 30 seconds
            scheduleNextCheck(30000)
        }
    }

    private fun handleCarDisconnected(gpsOption: Int) {
        // Record current location immediately
        val locationToSave = lastLocation ?: getImmediateLocation()
        
        // Wait 30 seconds to see if it's a false alarm (reconnection)
        handler.postDelayed({
            if (isStillDisconnected()) {
                locationToSave?.let {
                    saveLocation(it.latitude, it.longitude, it.altitude)
                }
                
                if (gpsOption == 2) {
                    stopGps()
                }
            } else {
                // Reconnected within 30 seconds - "delete history recording false alarm"
                // (Since we didn't save it to persistent storage yet, we just don't save it)
            }
        }, 30000)
    }

    private fun isStillDisconnected(): Boolean {
        val sharedPref = getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
        val selectedDevices = sharedPref.getStringSet("selected_bt_devices", emptySet()) ?: emptySet()
        val connectedDevices = getConnectedBluetoothDevices()
        return !connectedDevices.any { selectedDevices.contains(it.address) }
    }

    private fun getConnectedBluetoothDevices(): List<BluetoothDevice> {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return emptyList()
        }
        
        // Use reflection or hidden APIs for specific connection checks if needed, 
        // but standard bonded devices check is a good start. 
        // Better: get actual connected profiles.
        val adapter = bluetoothManager.adapter ?: return emptyList()
        val bondedDevices = adapter.bondedDevices
        
        // Note: Bonded != Connected. To get truly connected devices:
        // We'd ideally use BluetoothProfile.ServiceListener
        // For simplicity in this watchdog, we'll assume "selected" implies we check connection state.
        // Actually, the best way is to check the state of the specific addresses.
        return bondedDevices.filter { device ->
            try {
                val isConnectedMethod = device.javaClass.getMethod("isConnected")
                isConnectedMethod.invoke(device) as Boolean
            } catch (e: Exception) {
                false
            }
        }
    }

    private fun isPhoneCharging(): Boolean {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun startGps() {
        if (isGpsRunning) return
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 0f, locationListener)
            isGpsRunning = true
        }
    }

    private fun stopGps() {
        locationManager.removeUpdates(locationListener)
        isGpsRunning = false
    }

    private fun getImmediateLocation(): Location? {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?:
               locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
    }

    private fun scheduleNextCheck(delayMillis: Long) {
        handler.removeCallbacks(watchdogRunnable)
        handler.postDelayed(watchdogRunnable, delayMillis)
    }

    private fun saveLocation(lat: Double, lon: Double, alt: Double) {
        val sharedPref = getSharedPreferences("ParkedLocation", Context.MODE_PRIVATE)
        val timestamp = System.currentTimeMillis()
        
        sharedPref.edit()
            .putFloat("lat", lat.toFloat())
            .putFloat("lon", lon.toFloat())
            .putLong("timestamp", timestamp)
            .apply()

        val historyJson = sharedPref.getString("history", "[]")
        try {
            val jsonArray = JSONArray(historyJson)
            val newEntry = JSONObject().apply {
                put("lat", lat)
                put("lon", lon)
                put("alt", alt) // Including altitude
                put("timestamp", timestamp)
            }
            jsonArray.put(newEntry)
            
            val startIdx = if (jsonArray.length() > 50) jsonArray.length() - 50 else 0
            val truncatedArray = JSONArray()
            for (i in startIdx until jsonArray.length()) {
                truncatedArray.put(jsonArray.get(i))
            }
            
            sharedPref.edit().putString("history", truncatedArray.toString()).apply()
        } catch (e: Exception) { e.printStackTrace() }
        
        val intent = Intent("com.jetcemetery.PARKED_LOCATION_UPDATED").apply {
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Parking Watchdog Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Handle immediate toggle if options changed
        checkStatus()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(watchdogRunnable)
        stopGps()
    }
}