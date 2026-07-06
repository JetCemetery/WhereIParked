package com.jetcemetery.GPSLocationWhereIParked

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class HistoryActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private var historyList = mutableListOf<ParkingEntry>()

    data class ParkingEntry(val lat: Double, val lon: Double, val timestamp: Long)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        recyclerView = findViewById(R.id.rv_history)
        recyclerView.layoutManager = LinearLayoutManager(this)

        loadHistory()
        recyclerView.adapter = HistoryAdapter(historyList)
    }

    private fun loadHistory() {
        val sharedPref = getSharedPreferences("ParkedLocation", Context.MODE_PRIVATE)
        val historyJson = sharedPref.getString("history", "[]")
        try {
            val jsonArray = JSONArray(historyJson)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                historyList.add(ParkingEntry(
                    obj.getDouble("lat"),
                    obj.getDouble("lon"),
                    obj.getLong("timestamp")
                ))
            }
            // Sort by latest first
            historyList.sortByDescending { it.timestamp }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    inner class HistoryAdapter(private val entries: List<ParkingEntry>) :
        RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val button: Button = view.findViewById(R.id.btn_history_item)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_history, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val entry = entries[position]
            val sdf = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())
            
            val sharedPref = holder.itemView.context.getSharedPreferences("ParkedLocation", Context.MODE_PRIVATE)
            val historyJson = sharedPref.getString("history", "[]")
            val altitude = try {
                val arr = JSONArray(historyJson)
                // Find current entry's altitude
                arr.let {
                    var alt = 0.0
                    for (i in 0 until it.length()) {
                        val obj = it.getJSONObject(i)
                        if (obj.getLong("timestamp") == entry.timestamp) {
                            alt = obj.optDouble("alt", 0.0)
                            break
                        }
                    }
                    alt
                }
            } catch (e: Exception) { 0.0 }

            holder.button.text = "${sdf.format(Date(entry.timestamp))} (Alt: ${"%.1f".format(altitude)}m)"

            holder.button.setOnClickListener {
                openMapAndDirections(entry)
                showShareDialog(entry)
            }
        }

        override fun getItemCount() = entries.size
    }

    private fun openMapAndDirections(entry: ParkingEntry) {
        val uri = Uri.parse("google.navigation:q=${entry.lat},${entry.lon}&mode=w")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        intent.setPackage("com.google.android.apps.maps")
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
        } else {
            // Fallback to any map app
            val fallbackUri = Uri.parse("geo:${entry.lat},${entry.lon}?q=${entry.lat},${entry.lon}")
            startActivity(Intent(Intent.ACTION_VIEW, fallbackUri))
        }
    }

    private fun showShareDialog(entry: ParkingEntry) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_share_location, null)
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        val btnCopy = dialogView.findViewById<Button>(R.id.btn_copy_to_clip)
        val btnClose = dialogView.findViewById<Button>(R.id.btn_close_dialog)

        btnCopy.setOnClickListener {
            copyToClipboard(entry)
            dialog.dismiss()
        }

        btnClose.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()

        // Auto close after 10 seconds
        Handler(Looper.getMainLooper()).postDelayed({
            if (dialog.isShowing) {
                dialog.dismiss()
            }
        }, 10000)
    }

    private fun copyToClipboard(entry: ParkingEntry) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val mapLink = "https://www.google.com/maps/search/?api=1&query=${entry.lat},${entry.lon}"
        val clip = ClipData.newPlainText("Parked Location", mapLink)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(this, "Location link copied to clipboard", Toast.LENGTH_SHORT).show()
    }
}