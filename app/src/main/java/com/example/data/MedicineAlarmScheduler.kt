package com.example.data

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.receiver.MedicineAlarmReceiver
import java.util.*

object MedicineAlarmScheduler {
    private const val TAG = "MedicineAlarmScheduler"

    @SuppressLint("ScheduleExactAlarm")
    fun scheduleAlarmsForReminder(context: Context, reminder: MedicineReminder) {
        if (!reminder.isEnabled) {
            cancelAlarmsForReminder(context, reminder)
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val dates = reminder.datesList.split(",").filter { it.isNotBlank() }

        dates.forEachIndexed { index, dateStr ->
            try {
                // Parse Date "YYYY-MM-DD"
                val dateParts = dateStr.split("-")
                if (dateParts.size != 3) return@forEachIndexed
                val year = dateParts[0].toIntOrNull() ?: return@forEachIndexed
                val month = (dateParts[1].toIntOrNull() ?: return@forEachIndexed) - 1 // Calendar months are 0-indexed
                val day = dateParts[2].toIntOrNull() ?: return@forEachIndexed

                // Parse Time "HH:MM"
                val timeParts = reminder.timeString.split(":")
                if (timeParts.size != 2) return@forEachIndexed
                val hour = timeParts[0].toIntOrNull() ?: return@forEachIndexed
                val minute = timeParts[1].toIntOrNull() ?: return@forEachIndexed

                // Create Calendar instance
                val calendar = Calendar.getInstance().apply {
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, day)
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }

                val exactMillis = calendar.timeInMillis
                val now = System.currentTimeMillis()

                // 1. Schedule Exact Time Alarm
                if (exactMillis > now) {
                    val exactCode = reminder.id * 1000 + index * 2
                    val exactIntent = Intent(context, MedicineAlarmReceiver::class.java).apply {
                        putExtra("reminderId", reminder.id)
                        putExtra("medicineName", reminder.name)
                        putExtra("medicineDetails", reminder.details)
                        putExtra("timeString", reminder.timeString)
                        putExtra("dateString", dateStr)
                        putExtra("isExactAlarm", true)
                    }

                    val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    } else {
                        PendingIntent.FLAG_UPDATE_CURRENT
                    }

                    val exactPendingIntent = PendingIntent.getBroadcast(
                        context,
                        exactCode,
                        exactIntent,
                        pendingIntentFlags
                    )

                    // Fallback try-catch for exact alarms API differences
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            alarmManager.setExactAndAllowWhileIdle(
                                AlarmManager.RTC_WAKEUP,
                                exactMillis,
                                exactPendingIntent
                            )
                        } else {
                            alarmManager.setExact(
                                AlarmManager.RTC_WAKEUP,
                                exactMillis,
                                exactPendingIntent
                            )
                        }
                        Log.d(TAG, "Scheduled exact alarm for ${reminder.name} at $dateStr ${reminder.timeString} (Code: $exactCode)")
                    } catch (e: SecurityException) {
                        // Log and fallback to approximate set
                        Log.e(TAG, "SecurityException scheduling exact alarm. Falling back to approximate alarm.", e)
                        alarmManager.set(
                            AlarmManager.RTC_WAKEUP,
                            exactMillis,
                            exactPendingIntent
                        )
                    }
                }

                // 2. Schedule N Minutes Before Notification
                val beforeMillis = exactMillis - reminder.minutesBeforeNotification * 60 * 1000
                if (beforeMillis > now) {
                    val beforeCode = reminder.id * 1000 + index * 2 + 1
                    val beforeIntent = Intent(context, MedicineAlarmReceiver::class.java).apply {
                        putExtra("reminderId", reminder.id)
                        putExtra("medicineName", reminder.name)
                        putExtra("medicineDetails", reminder.details)
                        putExtra("timeString", reminder.timeString)
                        putExtra("dateString", dateStr)
                        putExtra("isExactAlarm", false)
                    }

                    val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    } else {
                        PendingIntent.FLAG_UPDATE_CURRENT
                    }

                    val beforePendingIntent = PendingIntent.getBroadcast(
                        context,
                        beforeCode,
                        beforeIntent,
                        pendingIntentFlags
                    )

                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            alarmManager.setExactAndAllowWhileIdle(
                                AlarmManager.RTC_WAKEUP,
                                beforeMillis,
                                beforePendingIntent
                            )
                        } else {
                            alarmManager.setExact(
                                AlarmManager.RTC_WAKEUP,
                                beforeMillis,
                                beforePendingIntent
                            )
                        }
                        Log.d(TAG, "Scheduled ${reminder.minutesBeforeNotification}m-before reminder for ${reminder.name} at $dateStr ${reminder.timeString} offset (Code: $beforeCode)")
                    } catch (e: SecurityException) {
                        Log.e(TAG, "SecurityException scheduling ${reminder.minutesBeforeNotification}m-before exact alarm. Falling back.", e)
                        alarmManager.set(
                            AlarmManager.RTC_WAKEUP,
                            beforeMillis,
                            beforePendingIntent
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error scheduling alarms for ${reminder.name} on date $dateStr", e)
            }
        }
    }

    fun cancelAlarmsForReminder(context: Context, reminder: MedicineReminder) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        
        // We will cancel a broad range of possible dates (e.g., up to 30 selected dates) to be absolutely safe
        val maxDatesToCancel = 31 
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_NO_CREATE
        }

        for (index in 0 until maxDatesToCancel) {
            // Cancel exact alarm
            val exactCode = reminder.id * 1000 + index * 2
            val exactIntent = Intent(context, MedicineAlarmReceiver::class.java)
            val exactPendingIntent = PendingIntent.getBroadcast(
                context,
                exactCode,
                exactIntent,
                pendingIntentFlags
            )
            if (exactPendingIntent != null) {
                alarmManager.cancel(exactPendingIntent)
                exactPendingIntent.cancel()
            }

            // Cancel 10m before Alarm
            val beforeCode = reminder.id * 1000 + index * 2 + 1
            val beforeIntent = Intent(context, MedicineAlarmReceiver::class.java)
            val beforePendingIntent = PendingIntent.getBroadcast(
                context,
                beforeCode,
                beforeIntent,
                pendingIntentFlags
            )
            if (beforePendingIntent != null) {
                alarmManager.cancel(beforePendingIntent)
                beforePendingIntent.cancel()
            }
        }
        Log.d(TAG, "Cancelled all registered alarms for ${reminder.name} (ID: ${reminder.id})")
    }
}
