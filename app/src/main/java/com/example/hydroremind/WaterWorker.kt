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
        val isTrial = inputData.getBoolean("is_trial", false)
        showAlarmPopup(isTrial)
        return Result.success()
    }

    private fun showAlarmPopup(isTrial: Boolean) {
        val channelId = "water_alarm_channel"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val audioAttr = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                channelId,
                "Water Alarm Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alarm-style hydration alerts"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400)
                setSound(alarmSound, audioAttr)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val openAppIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prefs = applicationContext.getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
        val name = prefs.getString("username", "")?.trim().orEmpty()
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val consumed = prefs.getInt("consumed_$todayKey", prefs.getInt("consumed_ml", 0))
        val goal = prefs.getInt("goal_ml", 3000)

        val title = if (isTrial) "Trial Alarm: Drink Water!" else "Drink Water! It's time"
        val aptMessage = getAptMessageForHour(name, consumed, goal)

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(aptMessage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(aptMessage))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setSound(alarmSound)
            .setVibrate(longArrayOf(0, 400, 200, 400))
            .setContentIntent(pendingIntent)
            .setFullScreenIntent(pendingIntent, true)
            .setAutoCancel(true)
            .build()

        manager.notify(if (isTrial) 102 else 101, notification)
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
}
