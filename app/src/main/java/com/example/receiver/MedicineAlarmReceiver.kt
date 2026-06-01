package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.data.MedicineDatabase
import com.example.data.MedicineHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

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
        val action = intent.action
        
        // Handle Action buttons clicked directly from the notifications
        if (action == "com.example.action.TAKE_MED" || action == "com.example.action.SKIP_MED") {
            val rId = intent.getIntExtra("reminderId", 0)
            val name = intent.getStringExtra("medicineName") ?: "Medicine"
            val time = intent.getStringExtra("timeString") ?: ""
            val date = intent.getStringExtra("dateString") ?: ""

            // Clear exact alarm notification
            val notificationId = rId * 10 + 0
            val mManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            mManager?.cancel(notificationId)

            val status = if (action == "com.example.action.TAKE_MED") "TAKEN" else "MISSED"
            
            val statusTitle = if (status == "TAKEN") "Medication Taken ✅" else "Medication Missed ⚠️"
            val statusMsg = if (status == "TAKEN") "Excellent work! You took $name on time." else "Remember to stay healthy! You skipped or forgot $name."

            // Persist the history logs to Room DB
            val database = MedicineDatabase.getDatabase(context)
            val dao = database.medicineDao()
            
            CoroutineScope(Dispatchers.IO).launch {
                val historyItem = MedicineHistory(
                    reminderId = rId,
                    medicineName = name,
                    scheduledTimeString = time,
                    dateString = date,
                    status = status,
                    actionTimestamp = System.currentTimeMillis()
                )
                dao.insertHistory(historyItem)
                
                // Fire feedback notification
                NotificationHelper.sendNotification(context, statusTitle, statusMsg)
            }
            
            // Clean active alarm flow state if matching
            val curAlarm = ActiveAlarmState.activeAlarm.value
            if (curAlarm != null && curAlarm.reminderId == rId) {
                ActiveAlarmState.activeAlarm.value = null
            }
            return
        }

        val reminderId = intent.getIntExtra("reminderId", 0)
        val medicineName = intent.getStringExtra("medicineName") ?: "Medicine"
        val medicineDetails = intent.getStringExtra("medicineDetails") ?: ""
        val timeString = intent.getStringExtra("timeString") ?: ""
        val dateString = intent.getStringExtra("dateString") ?: ""
        val isExactAlarm = intent.getBooleanExtra("isExactAlarm", true)

        Log.d(TAG, "onReceive triggered for $medicineName (ID: $reminderId, Exact: $isExactAlarm)")

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        // Create Channel for exact alarm or pre-reminder
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelId = if (isExactAlarm) "exact_alarm_channel" else "reminder_before_channel"
            val channelName = if (isExactAlarm) "PillPulse Exact Alarm 🚨" else "PillPulse 5m Notification 🔔"
            val importance = if (isExactAlarm) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            
            val channel = NotificationChannel(channelId, channelName, importance).apply {
                description = if (isExactAlarm) "Fires exactly at medication time" else "Fires 5 minutes before medication"
                enableVibration(true)
                if (isExactAlarm) {
                    setBypassDnd(true)
                    setSound(alarmSound, AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                }
            }
            notificationManager.createNotificationChannel(channel)
        }

        val channelId = if (isExactAlarm) "exact_alarm_channel" else "reminder_before_channel"
        
        // Intent to launch MainActivity on click
        val openIntent = Intent(context, com.example.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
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
            "⏰ Meds in 5 mins: $medicineName"
        }

        val body = if (isExactAlarm) {
            "Exact scheduled time is $timeString. Be sure to mark as Taken!"
        } else {
            "Scheduled for $timeString. Prepare your dosage: $medicineDetails"
        }

        // Action receivers for clicks directly inside the notifications
        val takeActionIntent = Intent(context, MedicineAlarmReceiver::class.java).apply {
            setAction("com.example.action.TAKE_MED")
            putExtra("reminderId", reminderId)
            putExtra("medicineName", medicineName)
            putExtra("timeString", timeString)
            putExtra("dateString", dateString)
        }
        val takePendingIntent = PendingIntent.getBroadcast(
            context,
            reminderId * 10 + 3,
            takeActionIntent,
            pendingIntentFlags
        )

        val skipActionIntent = Intent(context, MedicineAlarmReceiver::class.java).apply {
            setAction("com.example.action.SKIP_MED")
            putExtra("reminderId", reminderId)
            putExtra("medicineName", medicineName)
            putExtra("timeString", timeString)
            putExtra("dateString", dateString)
        }
        val skipPendingIntent = PendingIntent.getBroadcast(
            context,
            reminderId * 10 + 4,
            skipActionIntent,
            pendingIntentFlags
        )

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
            .setVibrate(longArrayOf(0, 800, 300, 800, 300, 800))
            .setFullScreenIntent(contentPendingIntent, true) // Makes it display full-screen overlay over lockscreen immediately!

        if (isExactAlarm) {
            builder.setSound(alarmSound)
            // Inject Take & Skip action buttons directly inside the notification system drawers!
            builder.addAction(android.R.drawable.checkbox_on_background, "Taken ✅", takePendingIntent)
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Skip ❌", skipPendingIntent)
        }

        // Show Notification
        val notificationId = reminderId * 10 + (if (isExactAlarm) 0 else 1)
        notificationManager.notify(notificationId, builder.build())

        // If it's the exact alarm, trigger foreground alarm overlay state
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
