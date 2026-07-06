package com.jetcemetery.GPSLocationWhereIParked

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class BluetoothActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyView: TextView
    private val selectedDevices = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bluetooth)

        recyclerView = findViewById(R.id.rv_bluetooth_devices)
        emptyView = findViewById(R.id.tv_empty_bluetooth)

        recyclerView.layoutManager = LinearLayoutManager(this)

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val btAdapter = bluetoothManager.adapter

        if (btAdapter == null) {
            Toast.makeText(this, "Bluetooth is not supported on this device", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val sharedPref = getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
        selectedDevices.addAll(sharedPref.getStringSet("selected_bt_devices", emptySet()) ?: emptySet())

        loadDevices(btAdapter)

        findViewById<Button>(R.id.btn_save_bluetooth).setOnClickListener {
            sharedPref.edit().putStringSet("selected_bt_devices", selectedDevices).apply()
            finish()
        }
    }

    private fun loadDevices(btAdapter: BluetoothAdapter) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            
            emptyView.text = "Need Bluetooth Access to Work"
            emptyView.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
            return
        }

        try {
            val pairedDevices: Set<BluetoothDevice>? = btAdapter.bondedDevices
            val deviceList = pairedDevices?.toList() ?: emptyList()

            if (deviceList.isEmpty()) {
                emptyView.visibility = View.VISIBLE
                recyclerView.visibility = View.GONE
            } else {
                emptyView.visibility = View.GONE
                recyclerView.visibility = View.VISIBLE
                recyclerView.adapter = DeviceAdapter(deviceList, selectedDevices)
            }
        } catch (e: SecurityException) {
            Toast.makeText(this, "Security error: Bluetooth permission missing", Toast.LENGTH_LONG).show()
        }
    }

    inner class DeviceAdapter(
        private val devices: List<BluetoothDevice>,
        private val selected: MutableSet<String>
    ) : RecyclerView.Adapter<DeviceAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val checkBox: CheckBox = view.findViewById(R.id.cb_device)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_bluetooth_device, parent, false)
            return ViewHolder(view)
        }

        @SuppressLint("MissingPermission")
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val device = devices[position]
            
            val deviceName = try {
                if (ContextCompat.checkSelfPermission(holder.itemView.context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) {
                    device.name ?: "Unknown Device"
                } else {
                    "Unknown Device (No Permission)"
                }
            } catch (e: SecurityException) {
                "Unknown Device (Security Error)"
            }

            holder.checkBox.text = "$deviceName (${device.address})"
            holder.checkBox.isChecked = selected.contains(device.address)

            holder.checkBox.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    selected.add(device.address)
                } else {
                    selected.remove(device.address)
                }
            }
        }

        override fun getItemCount() = devices.size
    }
}