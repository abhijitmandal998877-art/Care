package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicineDao {
    @Query("SELECT * FROM medicine_reminders ORDER BY timeString ASC")
    fun getReminders(): Flow<List<MedicineReminder>>

    @Query("SELECT * FROM medicine_reminders WHERE id = :id")
    suspend fun getReminderById(id: Int): MedicineReminder?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: MedicineReminder): Long

    @Update
    suspend fun updateReminder(reminder: MedicineReminder)

    @Delete
    suspend fun deleteReminder(reminder: MedicineReminder)

    @Query("SELECT * FROM medicine_history ORDER BY actionTimestamp DESC")
    fun getHistory(): Flow<List<MedicineHistory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: MedicineHistory): Long

    @Query("DELETE FROM medicine_history WHERE id = :id")
    suspend fun deleteHistoryById(id: Int)
}
