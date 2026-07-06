package com.jetcemetery.GPSLocationWhereIParked

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class OptionsActivity : AppCompatActivity() {

    private lateinit var rgGpsOptions: RadioGroup
    private val PREFS_NAME = "AppSettings"
    private val KEY_GPS_OPTION = "gps_option"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)

        rgGpsOptions = findViewById(R.id.rg_gps_options)
        val btnSave: Button = findViewById(R.id.btn_save_options)

        // Initial Selection based on current actual permissions
        updateSelectionFromPermissions()

        rgGpsOptions.setOnCheckedChangeListener { _, checkedId ->
            handleOptionSelected(checkedId)
        }

        btnSave.setOnClickListener {
            saveAndExit()
        }
    }

    private fun updateSelectionFromPermissions() {
        val hasFineLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasBackgroundLocation = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val sharedPref = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedOption = sharedPref.getInt(KEY_GPS_OPTION, 0)

        val optionToSelect = when {
            !hasFineLocation -> 0
            hasFineLocation && !hasBackgroundLocation -> 1
            hasFineLocation && hasBackgroundLocation -> {
                // If we have both, respect the user's saved preference between 2 and 3
                if (savedOption == 2 || savedOption == 3) savedOption else 2
            }
            else -> 0
        }

        when (optionToSelect) {
            0 -> findViewById<RadioButton>(R.id.rb_no_gps).isChecked = true
            1 -> findViewById<RadioButton>(R.id.rb_user_knows_best).isChecked = true
            2 -> findViewById<RadioButton>(R.id.rb_privacy).isChecked = true
            3 -> findViewById<RadioButton>(R.id.rb_big_brother).isChecked = true
        }
    }

    private fun handleOptionSelected(checkedId: Int) {
        when (checkedId) {
            R.id.rb_no_gps -> {
                // No action needed, user is opting out
            }
            R.id.rb_user_knows_best -> {
                if (!checkPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    openAppSettings("Location access is needed for this option.")
                }
            }
            R.id.rb_privacy, R.id.rb_big_brother -> {
                if (!checkPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    openAppSettings("Location access is needed.")
                } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && 
                           !checkPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
                    openAppSettings("Background Location access is needed to detect parking automatically.")
                }
            }
        }
    }

    private fun checkPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun openAppSettings(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        val uri = Uri.fromParts("package", packageName, null)
        intent.data = uri
        startActivity(intent)
    }

    private fun saveAndExit() {
        val selectedId = rgGpsOptions.checkedRadioButtonId
        val option = when (selectedId) {
            R.id.rb_no_gps -> 0
            R.id.rb_user_knows_best -> 1
            R.id.rb_privacy -> 2
            R.id.rb_big_brother -> 3
            else -> 0
        }

        val sharedPref = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPref.edit().putInt(KEY_GPS_OPTION, option).apply()
        
        // Notify service of option change
        val serviceIntent = Intent(this, ParkingService::class.java)
        startService(serviceIntent)

        finish()
    }

    override fun onResume() {
        super.onResume()
        // Refresh UI if user returned from Settings
        updateSelectionFromPermissions()
    }
}