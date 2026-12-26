package com.example.hydroremind

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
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

    private lateinit var tabProfile: View
    private lateinit var tabHome: View
    private lateinit var tabHistory: View
    private lateinit var navProfile: Button
    private lateinit var navHome: Button
    private lateinit var navHistory: Button

    private lateinit var tvGreeting: TextView
    private lateinit var tvDateTime: TextView
    private lateinit var tvTrackerBadge: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvPercent: TextView
    private lateinit var tvHistoryTitle: TextView
    private lateinit var tvHistory: TextView
    private lateinit var tvUserLockNote: TextView
    private lateinit var tvSleepWindow: TextView
    private lateinit var liquidTank: LiquidFillView
    private lateinit var etUsername: EditText
    private lateinit var etCustomMl: EditText
    private lateinit var spinnerProfile: Spinner
    private lateinit var spinnerInterval: Spinner
    private lateinit var chartContainer: LinearLayout

    private val intervals = listOf(15, 30, 45, 60, 90, 120)
    private val profileLabels = listOf(
        "Indian Adult (Men) — 3000 mL",
        "Indian Adult (Women) — 2500 mL",
        "Hot Weather / Heavy Work — 4500 mL"
    )
    private val profileGoals = listOf(3000, 2500, 4500)
    private val calendar = Calendar.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tabProfile = findViewById(R.id.tab_profile)
        tabHome = findViewById(R.id.tab_home)
        tabHistory = findViewById(R.id.tab_history)
        navProfile = findViewById(R.id.nav_profile)
        navHome = findViewById(R.id.nav_home)
        navHistory = findViewById(R.id.nav_history)

        tvGreeting = findViewById(R.id.tv_greeting)
        tvDateTime = findViewById(R.id.tv_date_time)
        tvTrackerBadge = findViewById(R.id.tv_tracker_badge)
        tvStatus = findViewById(R.id.tv_status)
        tvPercent = findViewById(R.id.tv_percent)
        tvHistoryTitle = findViewById(R.id.tv_history_title)
        tvHistory = findViewById(R.id.tv_history)
        tvUserLockNote = findViewById(R.id.tv_user_lock_note)
        tvSleepWindow = findViewById(R.id.tv_sleep_window)
        liquidTank = findViewById(R.id.liquid_tank)
        etUsername = findViewById(R.id.et_username)
        etCustomMl = findViewById(R.id.et_custom_ml)
        spinnerProfile = findViewById(R.id.spinner_profile)
        spinnerInterval = findViewById(R.id.spinner_interval)
        chartContainer = findViewById(R.id.chart_container)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }

        // Keep max 30 days of local data
        pruneOldData()

        // Tab Navigation (0 = Profile, 1 = Home, 2 = History)
        navProfile.setOnClickListener { switchTab(0) }
        navHome.setOnClickListener { switchTab(1) }
        navHistory.setOnClickListener { switchTab(2) }

        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)

        // Single-user lock check
        val savedName = prefs.getString("username", "") ?: ""
        if (savedName.isNotEmpty()) {
            etUsername.setText(savedName)
            etUsername.isEnabled = false
            etUsername.setTextColor(Color.parseColor("#B3B3B3"))
            tvUserLockNote.text = "Username locked to $savedName (single-user device)."
            switchTab(1)
        } else {
            switchTab(0)
        }

        // Profile Goal Spinner
        spinnerProfile.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, profileLabels)
        val savedProfileIdx = prefs.getInt("profile_idx", 0).coerceIn(0, profileGoals.lastIndex)
        spinnerProfile.setSelection(savedProfileIdx)

        // Reminder Interval Spinner (Default: 1 hour)
        val intervalLabels = intervals.map { if (it == 60) "Every 1 hour (Default)" else "Every $it minutes" }
        spinnerInterval.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, intervalLabels)
        val savedInterval = prefs.getInt("interval_min", 60)
        spinnerInterval.setSelection(intervals.indexOf(savedInterval).takeIf { it >= 0 } ?: 3)

        // Save Profile & Lock Username
        findViewById<Button>(R.id.btn_save_profile).setOnClickListener {
            val editor = prefs.edit()
            if (prefs.getString("username", "").isNullOrEmpty()) {
                val entered = etUsername.text.toString().trim()
                if (entered.isEmpty()) {
                    Toast.makeText(this, "Please enter a username first", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                editor.putString("username", entered)
                etUsername.isEnabled = false
                etUsername.setTextColor(Color.parseColor("#B3B3B3"))
                tvUserLockNote.text = "Username locked to $entered (single-user device)."
            }
            val idx = spinnerProfile.selectedItemPosition
            editor.putInt("profile_idx", idx).putInt("goal_ml", profileGoals[idx]).apply()
            Toast.makeText(this, "Saved! Daily goal: ${profileGoals[idx]} mL", Toast.LENGTH_SHORT).show()
            updateUI()
            WaterWidget.updateAllWidgets(this)
            switchTab(1)
        }

        // Sleep Mode Controls
        val switchSleep = findViewById<Switch>(R.id.switch_sleep)
        switchSleep.isChecked = prefs.getBoolean("sleep_enabled", true)
        switchSleep.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("sleep_enabled", isChecked).apply()
            updateUI()
        }

        findViewById<Button>(R.id.btn_sleep_start).setOnClickListener {
            val h = prefs.getInt("sleep_start_hour", 22)
            val m = prefs.getInt("sleep_start_min", 30)
            TimePickerDialog(this, { _, hour, minute ->
                prefs.edit().putInt("sleep_start_hour", hour).putInt("sleep_start_min", minute).apply()
                updateUI()
            }, h, m, false).show()
        }

        findViewById<Button>(R.id.btn_sleep_end).setOnClickListener {
            val h = prefs.getInt("sleep_end_hour", 6)
            val m = prefs.getInt("sleep_end_min", 30)
            TimePickerDialog(this, { _, hour, minute ->
                prefs.edit().putInt("sleep_end_hour", hour).putInt("sleep_end_min", minute).apply()
                updateUI()
            }, h, m, false).show()
        }

        // Reminder Schedule Update
        findViewById<Button>(R.id.btn_save_schedule).setOnClickListener {
            val selectedMin = intervals[spinnerInterval.selectedItemPosition]
            prefs.edit().putInt("interval_min", selectedMin).apply()
            scheduleReminder(selectedMin, ExistingPeriodicWorkPolicy.UPDATE)
            Toast.makeText(this, "Reminder updated: every $selectedMin min", Toast.LENGTH_SHORT).show()
            updateUI()
        }

        // 5-Minute Trial Alarm
        findViewById<Button>(R.id.btn_trial_5min).setOnClickListener {
            val data = Data.Builder().putBoolean("is_trial", true).build()
            val trial = OneTimeWorkRequestBuilder<WaterWorker>()
                .setInitialDelay(5, TimeUnit.MINUTES)
                .setInputData(data)
                .build()
            WorkManager.getInstance(this).enqueue(trial)
            Toast.makeText(this, "Trial alarm set for 5 minutes from now.", Toast.LENGTH_LONG).show()
        }

        // Quick Add, Custom Add & Undo
        findViewById<Button>(R.id.btn_150).setOnClickListener { addWater(150) }
        findViewById<Button>(R.id.btn_250).setOnClickListener { addWater(250) }
        findViewById<Button>(R.id.btn_500).setOnClickListener { addWater(500) }
        findViewById<Button>(R.id.btn_add_custom).setOnClickListener {
            val customVal = etCustomMl.text.toString().trim().toIntOrNull()
            if (customVal == null || customVal <= 0 || customVal > 5000) {
                Toast.makeText(this, "Enter an amount between 1 and 5000 mL", Toast.LENGTH_SHORT).show()
            } else {
                addWater(customVal)
                etCustomMl.text.clear()
            }
        }
        findViewById<Button>(R.id.btn_undo).setOnClickListener { undoLastWater() }

        // History Controls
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

        findViewById<Button>(R.id.btn_reset).setOnClickListener {
            val key = getSelectedDateKey()
            prefs.edit().putInt("consumed_$key", 0).putString("log_$key", "").apply()
            if (key == getTodayKey()) prefs.edit().putInt("consumed_ml", 0).putInt("last_added_ml", 0).apply()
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

    private fun switchTab(index: Int) {
        tabProfile.visibility = if (index == 0) View.VISIBLE else View.GONE
        tabHome.visibility = if (index == 1) View.VISIBLE else View.GONE
        tabHistory.visibility = if (index == 2) View.VISIBLE else View.GONE

        val active = Color.parseColor("#1DB954")
        val inactive = Color.parseColor("#737373")
        navProfile.setTextColor(if (index == 0) active else inactive)
        navHome.setTextColor(if (index == 1) active else inactive)
        navHistory.setTextColor(if (index == 2) active else inactive)
    }

    private fun getEffectiveTodayGoal(baseGoalMl: Int): Pair<Int, String> {
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val todayKey = getTodayKey()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        // Save first-launch timestamp once
        var firstStartMs = prefs.getLong("first_start_ms", -1L)
        if (firstStartMs <= 0L) {
            firstStartMs = System.currentTimeMillis()
            prefs.edit().putLong("first_start_ms", firstStartMs).apply()
        }

        val firstStartDayKey = fmt.format(Date(firstStartMs))
        return if (firstStartDayKey == todayKey) {
            val startCal = Calendar.getInstance().apply { timeInMillis = firstStartMs }
            val startMinutesOfDay = startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE)
            val remainingMinutes = (1440 - startMinutesOfDay).coerceAtLeast(1)
            val remainingHours = (remainingMinutes / 60f)
            val prorated = ((baseGoalMl * (remainingMinutes / 1440f)).toInt() / 50) * 50
            val finalGoal = prorated.coerceAtLeast(250)
            val hrsLabel = String.format(Locale.getDefault(), "%.1f", remainingHours)
            Pair(finalGoal, "PRO-RATED TODAY (~${hrsLabel}h left)")
        } else {
            Pair(baseGoalMl, "TODAY'S HYDRATION")
        }
    }

    private fun renderWeeklyChart(goalMl: Int) {
        chartContainer.removeAllViews()
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val density = resources.displayMetrics.density
        val maxBarPx = (100 * density).toInt()

        for (daysAgo in 6 downTo 0) {
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
            val key = keyFmt.format(cal.time)
            val consumed = prefs.getInt("consumed_$key", 0)
            val ratio = (consumed.toFloat() / goalMl.coerceAtLeast(1)).coerceIn(0f, 1f)
            val barHeightPx = (ratio * maxBarPx).toInt().coerceAtLeast((6 * density).toInt())

            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }

            val bar = View(this).apply {
                val widthPx = (22 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(widthPx, barHeightPx).apply {
                    bottomMargin = (6 * density).toInt()
                }
                setBackgroundColor(
                    when {
                        consumed >= goalMl -> Color.parseColor("#1DB954")
                        consumed > 0 -> Color.parseColor("#167938")
                        else -> Color.parseColor("#2A2F2C")
                    }
                )
            }

            val label = TextView(this).apply {
                text = if (daysAgo == 0) "Today" else dayFmt.format(cal.time).take(3)
                setTextColor(if (daysAgo == 0) Color.WHITE else Color.parseColor("#B3B3B3"))
                textSize = 10f
                gravity = Gravity.CENTER
            }

            column.addView(bar)
            column.addView(label)
            chartContainer.addView(column)
        }
    }

    private fun pruneOldData() {
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cutoff = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -30) }.time
        val editor = prefs.edit()
        for (key in prefs.all.keys) {
            if (key.startsWith("consumed_") || key.startsWith("log_")) {
                val datePart = key.substringAfter("_")
                if (datePart != "ml") {
                    try {
                        val entryDate = fmt.parse(datePart)
                        if (entryDate != null && entryDate.before(cutoff)) editor.remove(key)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        editor.apply()
    }

    private fun addWater(amount: Int) {
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val key = getTodayKey()
        val updated = prefs.getInt("consumed_$key", 0) + amount
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        val existingLog = prefs.getString("log_$key", "") ?: ""
        val entry = "• $timeFmt — +$amount mL"
        val newLog = if (existingLog.isEmpty()) entry else "$entry\n$existingLog"

        prefs.edit()
            .putInt("consumed_$key", updated)
            .putInt("consumed_ml", updated)
            .putInt("last_added_ml", amount)
            .putString("log_$key", newLog)
            .apply()

        calendar.time = Date()
        updateUI()
        WaterWidget.updateAllWidgets(this)
    }

    private fun undoLastWater() {
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val last = prefs.getInt("last_added_ml", 0)
        if (last <= 0) {
            Toast.makeText(this, "Nothing to undo", Toast.LENGTH_SHORT).show()
            return
        }
        val key = getTodayKey()
        val updated = (prefs.getInt("consumed_$key", 0) - last).coerceAtLeast(0)
        val existingLog = prefs.getString("log_$key", "") ?: ""
        val newLog = existingLog.lines().drop(1).joinToString("\n")

        prefs.edit()
            .putInt("consumed_$key", updated)
            .putInt("consumed_ml", updated)
            .putInt("last_added_ml", 0)
            .putString("log_$key", newLog)
            .apply()

        Toast.makeText(this, "Undid last +$last mL", Toast.LENGTH_SHORT).show()
        updateUI()
        WaterWidget.updateAllWidgets(this)
    }

    private fun scheduleReminder(intervalMinutes: Int, policy: ExistingPeriodicWorkPolicy) {
        val request = PeriodicWorkRequestBuilder<WaterWorker>(
            intervalMinutes.toLong(),
            TimeUnit.MINUTES
        ).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("HydrationTimer", policy, request)
    }

    private fun getSelectedDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

    private fun getTodayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun formatTime(hour: Int, minute: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }
        return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(cal.time)
    }

    private fun updateUI() {
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val name = prefs.getString("username", "") ?: ""
        val baseGoalMl = prefs.getInt("goal_ml", 3000)
        val interval = prefs.getInt("interval_min", 60)

        tvGreeting.text = if (name.isNotEmpty()) "Hi, $name" else "HydroRemind"

        val todayKey = getTodayKey()
        val (effectiveGoalMl, badgeText) = getEffectiveTodayGoal(baseGoalMl)
        val todayConsumed = prefs.getInt("consumed_$todayKey", 0)
        val percent = ((todayConsumed.toFloat() / effectiveGoalMl) * 100).toInt().coerceAtMost(100)
        val glasses = todayConsumed / 250

        tvDateTime.text = "${SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())} • Every ${interval}m"
        tvTrackerBadge.text = badgeText
        tvStatus.text = "$todayConsumed / $effectiveGoalMl mL"
        liquidTank.setProgress(todayConsumed, effectiveGoalMl)
        tvPercent.text = "$percent% of today's goal • ~$glasses glasses (250 mL)"

        val sleepOn = prefs.getBoolean("sleep_enabled", true)
        val sH = prefs.getInt("sleep_start_hour", 22)
        val sM = prefs.getInt("sleep_start_min", 30)
        val eH = prefs.getInt("sleep_end_hour", 6)
        val eM = prefs.getInt("sleep_end_min", 30)
        tvSleepWindow.text = if (sleepOn) {
            "Sleep: ${formatTime(sH, sM)} – ${formatTime(eH, eM)}"
        } else {
            "Sleep Mode: Off (alarms run 24/7)"
        }

        val selectedKey = getSelectedDateKey()
        val selectedDateDisplay = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(calendar.time)
        tvHistoryTitle.text = "Log for $selectedDateDisplay"
        val log = prefs.getString("log_$selectedKey", "") ?: ""
        tvHistory.text = if (log.isEmpty()) "No entries logged for this date." else log

        renderWeeklyChart(effectiveGoalMl)
    }
}
