package com.example.data

import kotlinx.coroutines.flow.Flow

class MedicineRepository(private val medicineDao: MedicineDao) {
    val allReminders: Flow<List<MedicineReminder>> = medicineDao.getReminders()
    val allHistory: Flow<List<MedicineHistory>> = medicineDao.getHistory()

    suspend fun getReminderById(id: Int): MedicineReminder? {
        return medicineDao.getReminderById(id)
    }

    suspend fun insertReminder(reminder: MedicineReminder): Long {
        return medicineDao.insertReminder(reminder)
    }

    suspend fun updateReminder(reminder: MedicineReminder) {
        medicineDao.updateReminder(reminder)
    }

    suspend fun deleteReminder(reminder: MedicineReminder) {
        medicineDao.deleteReminder(reminder)
    }

    suspend fun insertHistory(history: MedicineHistory): Long {
        return medicineDao.insertHistory(history)
    }

    suspend fun deleteHistoryById(id: Int) {
        medicineDao.deleteHistoryById(id)
    }
}
