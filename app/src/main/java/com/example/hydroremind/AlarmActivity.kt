package com.example.hydroremind

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class AlarmActivity : AppCompatActivity() {

    private var ringtone: Ringtone? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Secondary safety guard: close immediately if triggered during sleep hours
        if (WaterWorker.isInSleepWindow(this)) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(101)
            manager.cancel(102)
            finish()
            return
        }

        // Show over lock screen and turn screen on
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        setContentView(R.layout.activity_alarm)

        val title = intent.getStringExtra("alarm_title") ?: "Drink Water! It's time"
        val message = intent.getStringExtra("alarm_message") ?: "Take a quick sip to stay hydrated."
        val isTrial = intent.getBooleanExtra("is_trial", false)

        findViewById<TextView>(R.id.tv_alarm_badge).text =
            if (isTrial) "TRIAL ALARM" else "HYDRATION ALARM"
        findViewById<TextView>(R.id.tv_alarm_time).text =
            SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        findViewById<TextView>(R.id.tv_alarm_title).text = title
        findViewById<TextView>(R.id.tv_alarm_message).text = message

        // Play alarm sound
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ringtone = RingtoneManager.getRingtone(applicationContext, uri)
            ringtone?.play()
        } catch (_: Exception) {
        }

        findViewById<Button>(R.id.btn_alarm_drink).setOnClickListener {
            logWaterAndDismiss()
        }

        findViewById<Button>(R.id.btn_alarm_snooze).setOnClickListener {
            val snoozeRequest = OneTimeWorkRequestBuilder<WaterWorker>()
                .setInitialDelay(10, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(this).enqueue(snoozeRequest)
            stopAndClose()
        }
    }

    private fun logWaterAndDismiss() {
        val prefs = getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val updated = prefs.getInt("consumed_$todayKey", prefs.getInt("consumed_ml", 0)) + 250

        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        val existingLog = prefs.getString("log_$todayKey", "") ?: ""
        val newEntry = "• $timeFmt — +250 mL (Alarm)"
        val updatedLog = if (existingLog.isEmpty()) newEntry else "$newEntry\n$existingLog"

        prefs.edit()
            .putInt("consumed_$todayKey", updated)
            .putInt("consumed_ml", updated)
            .putString("log_$todayKey", updatedLog)
            .apply()

        WaterWidget.updateAllWidgets(this)
        stopAndClose()
    }

    private fun stopAndClose() {
        ringtone?.stop()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(101)
        manager.cancel(102)
        finish()
    }

    override fun onDestroy() {
        ringtone?.stop()
        super.onDestroy()
    }
}
