package com.example.hydroremind

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tv_status)
        val btnDrink = findViewById<Button>(R.id.btn_drink)
        val btnReset = findViewById<Button>(R.id.btn_reset)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }

        val waterRequest = PeriodicWorkRequestBuilder<WaterWorker>(60, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "HydrationTimer",
            ExistingPeriodicWorkPolicy.KEEP,
            waterRequest
        )

        btnDrink.setOnClickListener {
            val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
            val updated = prefs.getInt("consumed_ml", 0) + 250
            prefs.edit().putInt("consumed_ml", updated).apply()
            updateUI()
            WaterWidget.updateAllWidgets(this)
        }

        btnReset.setOnClickListener {
            getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
                .edit().putInt("consumed_ml", 0).apply()
            updateUI()
            WaterWidget.updateAllWidgets(this)
        }

        updateUI()
    }

    override fun onResume() {
        super.onResume()
        updateUI()
    }

    private fun updateUI() {
        val consumed = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
            .getInt("consumed_ml", 0)
        tvStatus.text = "$consumed / 2000 mL"
    }
}
