package com.example.hydroremind

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var tvGreeting: TextView
    private lateinit var tvDateTime: TextView
    private lateinit var tvTrackerTitle: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvPercent: TextView
    private lateinit var tvHistory: TextView
    private lateinit var tvGuidelineNote: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var etUsername: EditText
    private lateinit var spinnerProfile: Spinner
    private lateinit var spinnerInterval: Spinner

    private val intervals = listOf(15, 30, 45, 60, 90)
    private val profileLabels = listOf(
        "Indian Adult (Men) — 3000 mL",
        "Indian Adult (Women) — 2500 mL",
        "Hot Weather / Heavy Work — 4500 mL"
    )
    private val profileGoals = listOf(3000, 2500, 4500)
    private val profileNotes = listOf(
        "ICMR-NIN: 2.5–3 L plain water (total fluids ~3.2–3.7 L/day for men).",
        "ICMR-NIN: 2.5–3 L plain water (total fluids ~2.1–2.7 L/day for women).",
        "Hot/coastal climates or heavy physical work: ~4–5+ L/day recommended."
    )

    private val calendar = Calendar.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvGreeting = findViewById(R.id.tv_greeting)
        tvDateTime = findViewById(R.id.tv_date_time)
        tvTrackerTitle = findViewById(R.id.tv_tracker_title)
        tvStatus = findViewById(R.id.tv_status)
        tvPercent = findViewById(R.id.tv_percent)
        tvHistory = findViewById(R.id.tv_history)
        tvGuidelineNote = findViewById(R.id.tv_guideline_note)
        progressBar = findViewById(R.id.progress_water)
        etUsername = findViewById(R.id.et_username)
        spinnerProfile = findViewById(R.id.spinner_profile)
        spinnerInterval = findViewById(R.id.spinner_interval)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }

        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)

        // Setup profile spinner
        spinnerProfile.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, profileLabels)
        val savedProfileIdx = prefs.getInt("profile_idx", 0).coerceIn(0, profileGoals.lastIndex)
        spinnerProfile.setSelection(savedProfileIdx)
        etUsername.setText(prefs.getString("username", "") ?: "")

        // Setup interval spinner
        val intervalLabels = intervals.map { "Every $it minutes" }
        spinnerInterval.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, intervalLabels)
        val savedInterval = prefs.getInt("interval_min", 60)
        val savedIntervalIdx = intervals.indexOf(savedInterval).takeIf { it >= 0 } ?: 3
        spinnerInterval.setSelection(savedIntervalIdx)

        // Save profile & goal
        findViewById<Button>(R.id.btn_save_profile).setOnClickListener {
            val name = etUsername.text.toString().trim()
            val idx = spinnerProfile.selectedItemPosition
            prefs.edit()
                .putString("username", name)
                .putInt("profile_idx", idx)
                .putInt("goal_ml", profileGoals[idx])
                .apply()
            Toast.makeText(this, "Goal updated to ${profileGoals[idx]} mL", Toast.LENGTH_SHORT).show()
            updateUI()
            WaterWidget.updateAllWidgets(this)
        }

        // Quick log buttons
        findViewById<Button>(R.id.btn_150).setOnClickListener { addWater(150) }
        findViewById<Button>(R.id.btn_250).setOnClickListener { addWater(250) }
        findViewById<Button>(R.id.btn_500).setOnClickListener { addWater(500) }

        // Date picker (switches daily tracking view)
        findViewById<Button>(R.id.btn_pick_date).setOnClickListener {
            DatePickerDialog(
                this,
                { _, year, month, day ->
                    calendar.set(Calendar.YEAR, year)
                    calendar.set(Calendar.MONTH, month)
                    calendar.set(Calendar.DAY_OF_MONTH, day)
                    updateUI()
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        // Time picker
        findViewById<Button>(R.id.btn_pick_time).setOnClickListener {
            TimePickerDialog(
                this,
                { _, hour, minute ->
                    calendar.set(Calendar.HOUR_OF_DAY, hour)
                    calendar.set(Calendar.MINUTE, minute)
                    prefs.edit().putLong("schedule_time_ms", calendar.timeInMillis).apply()
                    updateUI()
                },
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE),
                false
            ).show()
        }

        // Apply reminder schedule
        findViewById<Button>(R.id.btn_save_schedule).setOnClickListener {
            val selectedMin = intervals[spinnerInterval.selectedItemPosition]
            prefs.edit().putInt("interval_min", selectedMin).apply()
            scheduleReminder(selectedMin)
            Toast.makeText(this, "Reminder set: every $selectedMin min", Toast.LENGTH_SHORT).show()
            updateUI()
        }

        // One-time 5-minute trial alarm
        findViewById<Button>(R.id.btn_trial_5min).setOnClickListener {
            val inputData = Data.Builder()
                .putBoolean("is_trial", true)
                .build()

            val trialRequest = OneTimeWorkRequestBuilder<WaterWorker>()
                .setInitialDelay(5, TimeUnit.MINUTES)
                .setInputData(inputData)
                .build()

            WorkManager.getInstance(this).enqueue(trialRequest)
            Toast.makeText(
                this,
                "Trial alarm set! You'll get a popup in 5 minutes.",
                Toast.LENGTH_LONG
            ).show()
        }

        // Reset selected day
        findViewById<Button>(R.id.btn_reset).setOnClickListener {
            val dateKey = getSelectedDateKey()
            prefs.edit()
                .putInt("consumed_$dateKey", 0)
                .putString("log_$dateKey", "")
                .apply()
            if (dateKey == getTodayKey()) {
                prefs.edit().putInt("consumed_ml", 0).apply()
            }
            updateUI()
            WaterWidget.updateAllWidgets(this)
        }

        scheduleReminder(savedInterval, ExistingPeriodicWorkPolicy.KEEP)
        updateUI()
    }

    override fun onResume() {
        super.onResume()
        updateUI()
    }

    private fun getSelectedDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

    private fun getTodayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun addWater(amount: Int) {
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val dateKey = getSelectedDateKey()
        val updated = prefs.getInt("consumed_$dateKey", 0) + amount

        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        val existingLog = prefs.getString("log_$dateKey", "") ?: ""
        val newEntry = "• $timeFmt — +$amount mL"
        val updatedLog = if (existingLog.isEmpty()) newEntry else "$newEntry\n$existingLog"

        val editor = prefs.edit()
            .putInt("consumed_$dateKey", updated)
            .putString("log_$dateKey", updatedLog)

        if (dateKey == getTodayKey()) {
            editor.putInt("consumed_ml", updated)
        }
        editor.apply()

        updateUI()
        WaterWidget.updateAllWidgets(this)
    }

    private fun scheduleReminder(
        intervalMinutes: Int,
        policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.UPDATE
    ) {
        val request = PeriodicWorkRequestBuilder<WaterWorker>(
            intervalMinutes.toLong(),
            TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "HydrationTimer",
            policy,
            request
        )
    }

    private fun updateUI() {
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val name = prefs.getString("username", "") ?: ""
        val profileIdx = prefs.getInt("profile_idx", 0).coerceIn(0, profileGoals.lastIndex)
        val goalMl = prefs.getInt("goal_ml", profileGoals[profileIdx])

        tvGreeting.text = if (name.isNotEmpty()) "Hi, $name" else "HydroRemind"
        tvGuidelineNote.text = profileNotes[profileIdx]

        val dateKey = getSelectedDateKey()
        val consumed = prefs.getInt("consumed_$dateKey", 0)
        val percent = ((consumed.toFloat() / goalMl) * 100).toInt().coerceAtMost(100)
        val glasses = consumed / 250

        val dateDisplay = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(calendar.time)
        val timeDisplay = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(calendar.time)
        val interval = prefs.getInt("interval_min", 60)

        tvTrackerTitle.text = if (dateKey == getTodayKey()) "Today's Hydration ($dateDisplay)" else "Tracker ($dateDisplay)"
        tvStatus.text = "$consumed / $goalMl mL"
        progressBar.max = goalMl
        progressBar.progress = consumed.coerceAtMost(goalMl)
        tvPercent.text = "$percent% of goal • ~$glasses glasses (250 mL)"
        tvDateTime.text = "$dateDisplay  •  Start: $timeDisplay  •  Every ${interval}m"

        val log = prefs.getString("log_$dateKey", "") ?: ""
        tvHistory.text = if (log.isEmpty()) "No entries logged for this date." else log
    }
}
