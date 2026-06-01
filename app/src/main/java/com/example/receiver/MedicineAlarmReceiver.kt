package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.flow.MutableStateFlow

data class ActiveAlarmData(
    val reminderId: Int,
    val medicineName: String,
    val medicineDetails: String,
    val timeString: String,
    val dateString: String
)

object ActiveAlarmState {
    val activeAlarm = MutableStateFlow<ActiveAlarmData?>(null)
}

class MedicineAlarmReceiver : BroadcastReceiver() {
    private val TAG = "MedicineAlarmReceiver"

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getIntExtra("reminderId", 0)
        val medicineName = intent.getStringExtra("medicineName") ?: "Medicine"
        val medicineDetails = intent.getStringExtra("medicineDetails") ?: ""
        val timeString = intent.getStringExtra("timeString") ?: ""
        val dateString = intent.getStringExtra("dateString") ?: ""
        val isExactAlarm = intent.getBooleanExtra("isExactAlarm", true)

        Log.d(TAG, "onReceive triggered for $medicineName (ID: $reminderId, Exact: $isExactAlarm)")

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        // Create Channel for exact alarm
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelId = if (isExactAlarm) "exact_alarm_channel" else "reminder_before_channel"
            val channelName = if (isExactAlarm) "PillPulse Exact Alarm 🚨" else "PillPulse 10m Notification 🔔"
            val importance = if (isExactAlarm) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            
            val channel = NotificationChannel(channelId, channelName, importance).apply {
                description = if (isExactAlarm) "Fires exactly at medication time" else "Fires 10 minutes before medication"
                enableVibration(true)
                if (isExactAlarm) {
                    setBypassDnd(true)
                }
            }
            notificationManager.createNotificationChannel(channel)
        }

        val channelId = if (isExactAlarm) "exact_alarm_channel" else "reminder_before_channel"
        
        // Intent to launch MainActivity on click
        val openIntent = Intent(context, com.example.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            // Pass extras so we can handle it if needed
            putExtra("action", "ALARM_TRIGGER")
            putExtra("reminderId", reminderId)
            putExtra("medicineName", medicineName)
            putExtra("medicineDetails", medicineDetails)
            putExtra("timeString", timeString)
            putExtra("dateString", dateString)
        }

        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        val contentPendingIntent = PendingIntent.getActivity(
            context,
            reminderId * 10 + (if (isExactAlarm) 0 else 1),
            openIntent,
            pendingIntentFlags
        )

        val title = if (isExactAlarm) {
            "🚨 Time to take: $medicineName"
        } else {
            "⏰ Meds in 10 mins: $medicineName"
        }

        val body = if (isExactAlarm) {
            "Exact scheduled time is $timeString. Be sure to log it as Taken!"
        } else {
            "Scheduled for $timeString. Prepare your dosage: $medicineDetails"
        }

        // Build notification
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setSubText(medicineDetails)
            .setPriority(if (isExactAlarm) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (isExactAlarm) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)

        // Show Notification
        val notificationId = reminderId * 10 + (if (isExactAlarm) 0 else 1)
        notificationManager.notify(notificationId, builder.build())

        // If it's the exact alarm, trigger foreground alarm overlay immediately
        if (isExactAlarm) {
            val alarmData = ActiveAlarmData(
                reminderId = reminderId,
                medicineName = medicineName,
                medicineDetails = medicineDetails,
                timeString = timeString,
                dateString = dateString
            )
            ActiveAlarmState.activeAlarm.value = alarmData
            Log.d(TAG, "Sent ActiveAlarm to state flow")
        }
    }
}
