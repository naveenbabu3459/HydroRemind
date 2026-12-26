package com.example.hydroremind

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class WaterWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        // Strictly block ALL alarms (regular, snooze, and trial) during sleep hours
        if (isInSleepWindow(applicationContext)) {
            return Result.success()
        }

        val isTrial = inputData.getBoolean("is_trial", false)
        showAlarmPopup(isTrial)
        return Result.success()
    }

    private fun showAlarmPopup(isTrial: Boolean) {
        val channelId = "water_alarm_fullscreen_channel"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val audioAttr = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                channelId,
                "Full-Screen Water Alarms",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Full-screen hydration alarms"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500)
                setSound(alarmSound, audioAttr)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val prefs = applicationContext.getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val name = prefs.getString("username", "")?.trim().orEmpty()
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val consumed = prefs.getInt("consumed_$todayKey", prefs.getInt("consumed_ml", 0))
        val goal = prefs.getInt("goal_ml", 3000)

        val title = if (isTrial) "Trial Alarm: Drink Water!" else "Drink Water! It's time"
        val aptMessage = getAptMessageForHour(name, consumed, goal)

        val alarmIntent = Intent(applicationContext, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("alarm_title", title)
            putExtra("alarm_message", aptMessage)
            putExtra("is_trial", isTrial)
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            applicationContext,
            if (isTrial) 2 else 1,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(aptMessage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(aptMessage))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(alarmSound)
            .setVibrate(longArrayOf(0, 500, 200, 500))
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setAutoCancel(true)
            .build()

        manager.notify(if (isTrial) 102 else 101, notification)

        try {
            applicationContext.startActivity(alarmIntent)
        } catch (_: Exception) {
        }
    }

    private fun getAptMessageForHour(name: String, consumed: Int, goal: Int): String {
        val prefix = if (name.isNotEmpty()) "$name, " else ""
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        val timeMsg = when (hour) {
            in 5..8 -> "good morning! Start your day hydrated."
            in 9..11 -> "morning boost time — take a glass of water."
            in 12..14 -> "midday check-in — hydrate around lunch."
            in 15..17 -> "beat the afternoon slump with a sip of water."
            in 18..20 -> "evening refresh — keep your intake steady."
            in 21..22 -> "night wind-down — a small sip before bed."
            else -> "take a quick sip if you're awake."
        }

        return "${prefix}$timeMsg ($consumed / $goal mL today)"
    }

    companion object {
        fun isInSleepWindow(context: Context): Boolean {
            val prefs = context.getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("sleep_enabled", true)) return false

            val startHour = prefs.getInt("sleep_start_hour", 22)
            val startMin = prefs.getInt("sleep_start_min", 30)
            val endHour = prefs.getInt("sleep_end_hour", 6)
            val endMin = prefs.getInt("sleep_end_min", 30)

            val now = Calendar.getInstance()
            val nowTotal = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val startTotal = startHour * 60 + startMin
            val endTotal = endHour * 60 + endMin

            return when {
                startTotal == endTotal -> false
                startTotal < endTotal -> nowTotal in startTotal until endTotal
                else -> nowTotal >= startTotal || nowTotal < endTotal
            }
        }
    }
}
