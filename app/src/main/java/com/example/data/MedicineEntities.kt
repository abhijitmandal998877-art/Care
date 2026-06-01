package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "medicine_reminders")
data class MedicineReminder(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val details: String,
    val timeString: String, // "HH:MM" e.g. "08:30"
    val datesList: String,  // List of comma-separated dates e.g. "2026-06-01,2026-06-02"
    val isEnabled: Boolean = true,
    val minutesBeforeNotification: Int = 10
)

@Entity(tableName = "medicine_history")
data class MedicineHistory(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val reminderId: Int,
    val medicineName: String,
    val scheduledTimeString: String,
    val dateString: String, // "YYYY-MM-DD"
    val status: String,     // "TAKEN" or "MISSED"
    val actionTimestamp: Long
)
