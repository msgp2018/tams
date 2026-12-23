package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.CallLogEntity
import com.example.data.local.QuickContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.security.CredentialCipher
import kotlinx.coroutines.flow.Flow

class VoipRepository(context: Context) {
    private val db = AppDatabase.getInstance(context)
    private val accountDao = db.sipAccountDao()
    private val callLogDao = db.callLogDao()
    private val contactDao = db.quickContactDao()
    private val prefs = context.getSharedPreferences("neda_private_prefs", Context.MODE_PRIVATE)

    val accounts: Flow<List<SipAccountEntity>> = accountDao.observeAll()
    val activeAccount: Flow<SipAccountEntity?> = accountDao.observeActive()
    val callLogs: Flow<List<CallLogEntity>> = callLogDao.observeAll()
    val quickContacts: Flow<List<QuickContactEntity>> = contactDao.observeAll()

    fun isDarkTheme(): Boolean = prefs.getBoolean(KEY_DARK_THEME, true)

    fun setDarkTheme(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, enabled).apply()
    }

    fun isPrivateDefault(): Boolean = prefs.getBoolean(KEY_PRIVATE_DEFAULT, true)

    fun setPrivateDefault(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PRIVATE_DEFAULT, enabled).apply()
    }

    suspend fun saveAccount(account: SipAccountEntity, plainPassword: String): Long {
        val encrypted = if (plainPassword.isNotBlank()) {
            CredentialCipher.encrypt(plainPassword)
        } else {
            account.encryptedPassword
        }
        val toSave = account.copy(encryptedPassword = encrypted)
        val savedId = if (toSave.id == 0L) {
            accountDao.insert(toSave)
        } else {
            accountDao.update(toSave)
            toSave.id
        }
        if (toSave.isActive) {
            accountDao.setActive(savedId)
        }
        return savedId
    }

    fun decryptPassword(account: SipAccountEntity): String {
        return CredentialCipher.decrypt(account.encryptedPassword)
    }

    suspend fun activateAccount(id: Long) {
        accountDao.setActive(id)
    }

    suspend fun deleteAccount(account: SipAccountEntity) {
        accountDao.delete(account)
    }

    suspend fun logCall(log: CallLogEntity): Long {
        return callLogDao.insert(log)
    }

    suspend fun deleteCallLog(id: Long) {
        callLogDao.deleteById(id)
    }

    suspend fun clearAllLogs() {
        callLogDao.clearAll()
    }

    suspend fun saveContact(contact: QuickContactEntity): Long {
        return contactDao.insert(contact)
    }

    suspend fun deleteContact(contact: QuickContactEntity) {
        contactDao.delete(contact)
    }

    companion object {
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_PRIVATE_DEFAULT = "private_default"
    }
}
