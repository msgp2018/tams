package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SipAccountDao {
    @Query("SELECT * FROM sip_accounts ORDER BY isActive DESC, createdAt DESC")
    fun observeAll(): Flow<List<SipAccountEntity>>

    @Query("SELECT * FROM sip_accounts WHERE isActive = 1 LIMIT 1")
    fun observeActive(): Flow<SipAccountEntity?>

    @Query("SELECT * FROM sip_accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SipAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: SipAccountEntity): Long

    @Update
    suspend fun update(account: SipAccountEntity)

    @Delete
    suspend fun delete(account: SipAccountEntity)

    @Query("UPDATE sip_accounts SET isActive = 0")
    suspend fun clearAllActive()

    @Query("UPDATE sip_accounts SET isActive = 1 WHERE id = :id")
    suspend fun markActive(id: Long)

    @Transaction
    suspend fun setActive(id: Long) {
        clearAllActive()
        markActive(id)
    }
}

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<CallLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: CallLogEntity): Long

    @Query("DELETE FROM call_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM call_logs")
    suspend fun clearAll()
}

@Dao
interface QuickContactDao {
    @Query("SELECT * FROM quick_contacts ORDER BY name ASC")
    fun observeAll(): Flow<List<QuickContactEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(contact: QuickContactEntity): Long

    @Delete
    suspend fun delete(contact: QuickContactEntity)
}
