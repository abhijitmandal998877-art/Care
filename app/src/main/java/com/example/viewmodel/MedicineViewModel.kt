package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.receiver.ActiveAlarmData
import com.example.receiver.ActiveAlarmState
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MedicineViewModel(
    application: Application,
    private val repository: MedicineRepository
) : AndroidViewModel(application) {

    private val context = application.applicationContext

    // UI state flows
    val reminders: StateFlow<List<MedicineReminder>> = repository.allReminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<MedicineHistory>> = repository.allHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Flow representing currently active/ringing alarm
    val activeAlarm: StateFlow<ActiveAlarmData?> = ActiveAlarmState.activeAlarm
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun addReminder(
        name: String,
        details: String,
        timeString: String,
        datesList: String,
        minutesBefore: Int = 5
    ) {
        viewModelScope.launch {
            val reminder = MedicineReminder(
                name = name,
                details = details,
                timeString = timeString,
                datesList = datesList,
                minutesBeforeNotification = minutesBefore
            )
            val newId = repository.insertReminder(reminder)
            // Schedule the alarm using the generated ID
            val scheduledReminder = reminder.copy(id = newId.toInt())
            MedicineAlarmScheduler.scheduleAlarmsForReminder(context, scheduledReminder)
            com.example.receiver.NotificationHelper.sendNotification(
                context,
                "Medication Scheduled 📅",
                "Successfully set reminders for $name at $timeString"
            )
        }
    }

    fun updateReminder(
        id: Int,
        name: String,
        details: String,
        timeString: String,
        datesList: String,
        isEnabled: Boolean,
        minutesBefore: Int = 5
    ) {
        viewModelScope.launch {
            val oldReminder = reminders.value.find { it.id == id }
            if (oldReminder != null) {
                MedicineAlarmScheduler.cancelAlarmsForReminder(context, oldReminder)
            }
            val updatedReminder = MedicineReminder(
                id = id,
                name = name,
                details = details,
                timeString = timeString,
                datesList = datesList,
                isEnabled = isEnabled,
                minutesBeforeNotification = minutesBefore
            )
            repository.updateReminder(updatedReminder)
            if (isEnabled) {
                MedicineAlarmScheduler.scheduleAlarmsForReminder(context, updatedReminder)
            }
            com.example.receiver.NotificationHelper.sendNotification(
                context,
                "Medication Updated 📅",
                "Successfully updated reminders for $name"
            )
        }
    }

    fun toggleReminder(reminder: MedicineReminder) {
        viewModelScope.launch {
            val updated = reminder.copy(isEnabled = !reminder.isEnabled)
            repository.updateReminder(updated)
            if (updated.isEnabled) {
                MedicineAlarmScheduler.scheduleAlarmsForReminder(context, updated)
            } else {
                MedicineAlarmScheduler.cancelAlarmsForReminder(context, updated)
            }
        }
    }

    fun deleteReminder(reminder: MedicineReminder) {
        viewModelScope.launch {
            MedicineAlarmScheduler.cancelAlarmsForReminder(context, reminder)
            repository.deleteReminder(reminder)
        }
    }

    fun recordHistory(
        reminderId: Int,
        medicineName: String,
        scheduledTimeString: String,
        dateString: String,
        status: String
    ) {
        viewModelScope.launch {
            val historyItem = MedicineHistory(
                reminderId = reminderId,
                medicineName = medicineName,
                scheduledTimeString = scheduledTimeString,
                dateString = dateString,
                status = status,
                actionTimestamp = System.currentTimeMillis()
            )
            repository.insertHistory(historyItem)
            if (status == "TAKEN") {
                com.example.receiver.NotificationHelper.sendNotification(
                    context,
                    "Medication Taken ✅",
                    "Excellent work! You took $medicineName on time."
                )
            } else if (status == "MISSED") {
                com.example.receiver.NotificationHelper.sendNotification(
                    context,
                    "Medication Missed ⚠️",
                    "Remember to stay healthy! You skipped or forgot $medicineName."
                )
            }
        }
    }

    fun deleteHistory(historyId: Int) {
        viewModelScope.launch {
            repository.deleteHistoryById(historyId)
        }
    }

    // Dismiss active alarm
    fun dismissAlarm() {
        ActiveAlarmState.activeAlarm.value = null
    }

    // Triggers a 2-second simulation alarm in the app
    fun simulateAlarm(medicineName: String, details: String) {
        viewModelScope.launch {
            val sdfTime = SimpleDateFormat("HH:mm", Locale.getDefault())
            val sdfDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val timeNow = sdfTime.format(Date())
            val dateNow = sdfDate.format(Date())

            // Update after 1 sec delay to simulate immediate firing
            kotlinx.coroutines.delay(1000)
            
            // Set state flow to trigger overlay
            ActiveAlarmState.activeAlarm.value = ActiveAlarmData(
                reminderId = 9999, // simulation ID
                medicineName = medicineName,
                medicineDetails = details,
                timeString = timeNow,
                dateString = dateNow
            )
            Log.d("MedicineViewModel", "Simulated system alarm triggered for $medicineName")
        }
    }

    // Factory Class
    companion object {
        fun provideFactory(application: Application): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val database = MedicineDatabase.getDatabase(application)
                    val repository = MedicineRepository(database.medicineDao())
                    return MedicineViewModel(application, repository) as T
                }
            }
        }
    }
}
