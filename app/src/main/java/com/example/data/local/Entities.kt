package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class SipTransport(val label: String, val defaultPort: Int) {
    UDP("UDP", 5060),
    TCP("TCP", 5060),
    TLS("TLS (امن)", 5061)
}

enum class PrivacyMode(val titleFa: String, val headerSummary: String) {
    ANONYMOUS_PRIVACY_ID(
        "ناشناس کامل (Anonymous + Privacy: id)",
        "From: Anonymous + Privacy: id"
    ),
    PRIVACY_HEADER_ONLY(
        "هدر محدودیت استاندارد (Privacy: id)",
        "Privacy: id + P-Preferred-Identity"
    ),
    CLIR_PREFIX_STAR31(
        "پیش‌شماره CLIR (*31#)",
        "پیشوند *31# + Privacy: id"
    ),
    NORMAL(
        "شناسه عادی (نمایش شماره)",
        "بدون مخفی‌سازی شناسه"
    )
}

enum class CallOutcome(val titleFa: String) {
    CONNECTED("متصل شد"),
    NO_ANSWER("بی‌پاسخ / لغو"),
    BUSY("اشغال"),
    FAILED("خطای سرور"),
    ECHO_TEST("تست میکروفون")
}

@Entity(tableName = "sip_accounts")
data class SipAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val displayName: String,
    val providerKey: String,
    val serverHost: String,
    val port: Int,
    val transport: String, // SipTransport name
    val domain: String,
    val username: String,
    val encryptedPassword: String,
    val callerIdDisplay: String = "",
    val privacyMode: String = PrivacyMode.ANONYMOUS_PRIVACY_ID.name,
    val isActive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun transportEnum(): SipTransport =
        runCatching { SipTransport.valueOf(transport) }.getOrDefault(SipTransport.UDP)

    fun privacyModeEnum(): PrivacyMode =
        runCatching { PrivacyMode.valueOf(privacyMode) }.getOrDefault(PrivacyMode.ANONYMOUS_PRIVACY_ID)
}

@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dialedNumber: String,
    val contactName: String = "",
    val carrierLabel: String = "",
    val accountName: String,
    val serverHost: String,
    val wasPrivate: Boolean,
    val privacyModeLabel: String,
    val outcome: String, // CallOutcome name
    val statusDetail: String = "",
    val durationSeconds: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun outcomeEnum(): CallOutcome =
        runCatching { CallOutcome.valueOf(outcome) }.getOrDefault(CallOutcome.FAILED)
}

@Entity(tableName = "quick_contacts")
data class QuickContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val phoneNumber: String,
    val note: String = "",
    val preferPrivate: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
