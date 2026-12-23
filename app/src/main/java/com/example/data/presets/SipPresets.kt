package com.example.data.presets

import com.example.data.local.PrivacyMode
import com.example.data.local.SipTransport

data class SipProviderPreset(
    val key: String,
    val name: String,
    val badge: String,
    val serverHost: String,
    val port: Int,
    val transport: SipTransport,
    val domain: String,
    val privacyMode: PrivacyMode,
    val descriptionFa: String,
    val costFa: String,
    val clirNoteFa: String,
    val officialUrl: String,
    val isFreeVoipOnly: Boolean = false
)

data class CountryCode(
    val nameFa: String,
    val code: String,
    val iso: String
)

object SipPresets {
    val providers: List<SipProviderPreset> = listOf(
        SipProviderPreset(
            key = "linphone",
            name = "Linphone SIP",
            badge = "۱۰۰٪ رایگان (VoIP)",
            serverHost = "sip.linphone.org",
            port = 5061,
            transport = SipTransport.TLS,
            domain = "sip.linphone.org",
            privacyMode = PrivacyMode.ANONYMOUS_PRIVACY_ID,
            descriptionFa = "بهترین گزینه کاملاً رایگان برای تماس اینترنتی بین دو کاربر SIP بدون نیاز به سیم‌کارت یا پرداخت هزینه. روی پورت TLS 5061 پایدارتر است.",
            costFa = "رایگان برای تماس SIP به SIP (بدون تماس به موبایل عادی)",
            clirNoteFa = "هدر Privacy: id و Anonymous را پشتیبانی می‌کند، اما به شبکه مخابراتی ایران وصل نمی‌شود.",
            officialUrl = "https://subscribe.linphone.org/",
            isFreeVoipOnly = true
        ),
        SipProviderPreset(
            key = "zadarma",
            name = "Zadarma",
            badge = "اعتبار اولیه + ارزان",
            serverHost = "sip.zadarma.com",
            port = 5060,
            transport = SipTransport.TCP,
            domain = "sip.zadarma.com",
            privacyMode = PrivacyMode.ANONYMOUS_PRIVACY_ID,
            descriptionFa = "از پنل my.zadarma.com ← Settings ← SIP Connection: شناسه ۶ رقمی (Username) و رمز SIP (متفاوت از رمز سایت!) را وارد کنید. برای سازگاری صدا بدون SRTP از TCP/UDP پورت 5060 استفاده می‌شود.",
            costFa = "پرداخت به ازای هر دقیقه (برای شروع فقط شارژ کم تست بزنید)",
            clirNoteFa = "نمایش «Private Number» روی موبایل ایران به پذیرش اپراتور مقصد (همراه اول/ایرانسل) بستگی دارد.",
            officialUrl = "https://my.zadarma.com/",
            isFreeVoipOnly = false
        ),
        SipProviderPreset(
            key = "voipms",
            name = "VoIP.ms",
            badge = "کنترل کامل هدر SIP",
            serverHost = "amsterdam.voip.ms",
            port = 5061,
            transport = SipTransport.TLS,
            domain = "amsterdam.voip.ms",
            privacyMode = PrivacyMode.PRIVACY_HEADER_ONLY,
            descriptionFa = "گزینه محبوب کاربران حرفه‌ای با تنظیمات دقیق Caller ID و سرورهای متعدد در اروپا (هلند، آلمان، لندن) با پینگ مناسب به ایران.",
            costFa = "شارژ اعتباری (Pay-as-you-go)؛ مناسب برای تماس بین‌المللی ارزان",
            clirNoteFa = "در پنل وب می‌توانید Caller ID را روی Anonymous/Blocked بگذارید (در برخی مسیرها فعال است).",
            officialUrl = "https://voip.ms/",
            isFreeVoipOnly = false
        ),
        SipProviderPreset(
            key = "telnyx",
            name = "Telnyx SIP Trunk",
            badge = "کیفیت بالا + TLS",
            serverHost = "sip.telnyx.com",
            port = 5061,
            transport = SipTransport.TLS,
            domain = "sip.telnyx.com",
            privacyMode = PrivacyMode.PRIVACY_HEADER_ONLY,
            descriptionFa = "زیرساخت مخابراتی حرفه‌ای با پشتیبانی کامل از SIP over TLS و تنظیمات دقیق RFC 3323 Privacy برای برقراری تماس اینترنتی.",
            costFa = "معمولاً با اعتبار تست کوچک اولیه؛ پس از آن پرداخت دقیقه‌ای",
            clirNoteFa = "نیازمند تأیید هویت حساب کاربری در سایت برای فعال‌سازی تماس خروجی بین‌المللی است.",
            officialUrl = "https://telnyx.com/",
            isFreeVoipOnly = false
        ),
        SipProviderPreset(
            key = "iptel",
            name = "IPTel.org",
            badge = "رایگان و ساده",
            serverHost = "sip.iptel.org",
            port = 5060,
            transport = SipTransport.UDP,
            domain = "sip.iptel.org",
            privacyMode = PrivacyMode.ANONYMOUS_PRIVACY_ID,
            descriptionFa = "سرویس قدیمی و سبک برای ساخت حساب SIP رایگان جهت تست شبکه، یادگیری و تماس صوتی اینترنتی با سایر کاربران SIP.",
            costFa = "کاملاً رایگان (فقط SIP به SIP)",
            clirNoteFa = "فقط برای تماس بین حساب‌های اینترنتی کاربرد دارد و به شماره موبایل زنگ نمی‌زند.",
            officialUrl = "https://www.iptel.org/service",
            isFreeVoipOnly = true
        ),
        SipProviderPreset(
            key = "custom",
            name = "سرور SIP دلخواه",
            badge = "تنظیم دستی",
            serverHost = "",
            port = 5060,
            transport = SipTransport.UDP,
            domain = "",
            privacyMode = PrivacyMode.ANONYMOUS_PRIVACY_ID,
            descriptionFa = "اگر از سرور شخصی (Asterisk / FreePBX) یا شرکت VoIP دیگری حساب دارید، آدرس، پورت و مشخصات را دستی وارد کنید.",
            costFa = "بسته به سرویس‌دهنده شما",
            clirNoteFa = "در سرور شخصی Asterisk می‌توانید گزینه sendrpid=pai و callerid=Anonymous را تنظیم کنید.",
            officialUrl = "",
            isFreeVoipOnly = false
        )
    )

    val countryCodes: List<CountryCode> = listOf(
        CountryCode("ایران", "+98", "IR"),
        CountryCode("ترکیه", "+90", "TR"),
        CountryCode("امارات", "+971", "AE"),
        CountryCode("آلمان", "+49", "DE"),
        CountryCode("انگلستان", "+44", "GB"),
        CountryCode("کانادا", "+1", "CA"),
        CountryCode("ارمنستان", "+374", "AM")
    )
}

object IranPhoneHelper {

    fun cleanDigits(input: String): String {
        return input.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
    }

    /**
     * Converts Iranian local formats (0912..., 021..., 0098...) to E.164 (+98912...).
     */
    fun normalizeForSip(rawInput: String, defaultCountryCode: String = "+98"): String {
        val cleaned = cleanDigits(rawInput)
        if (cleaned.isEmpty()) return ""
        if (cleaned.startsWith("+")) return cleaned
        if (cleaned.startsWith("00")) return "+" + cleaned.drop(2)
        if (cleaned.startsWith("0") && !cleaned.startsWith("00") && cleaned.length >= 10) {
            return defaultCountryCode + cleaned.drop(1)
        }
        if (defaultCountryCode == "+98" && cleaned.length == 10 && cleaned.startsWith("9")) {
            return "+98$cleaned"
        }
        return cleaned
    }

    fun formatForDisplay(rawInput: String): String {
        val cleaned = cleanDigits(rawInput)
        if (cleaned.startsWith("+98") && cleaned.length >= 6) {
            val rest = cleaned.removePrefix("+98")
            val chunk1 = rest.take(3)
            val chunk2 = rest.drop(3).take(3)
            val chunk3 = rest.drop(6)
            return listOf("+98", chunk1, chunk2, chunk3).filter { it.isNotEmpty() }.joinToString(" ")
        }
        if (cleaned.startsWith("09") && cleaned.length >= 5) {
            val p1 = cleaned.take(4)
            val p2 = cleaned.drop(4).take(3)
            val p3 = cleaned.drop(7)
            return listOf(p1, p2, p3).filter { it.isNotEmpty() }.joinToString(" ")
        }
        return cleaned
    }

    /**
     * Detects common Iranian mobile operators and major city area codes for quick visual clarity.
     */
    fun detectCarrierOrCity(rawInput: String): String? {
        val e164 = normalizeForSip(rawInput)
        if (!e164.startsWith("+98")) return null
        val local = e164.removePrefix("+98")
        if (local.length < 2) return "ایران"

        return when {
            local.startsWith("91") || local.startsWith("990") || local.startsWith("991") ||
                local.startsWith("992") || local.startsWith("993") || local.startsWith("994") ||
                local.startsWith("996") -> "همراه اول"
            local.startsWith("93") || local.startsWith("90") -> "ایرانسل"
            local.startsWith("92") -> "رایتل"
            local.startsWith("998") -> "شاتل موبایل"
            local.startsWith("999") -> "سامانتل"
            local.startsWith("21") -> "تلفن ثابت تهران"
            local.startsWith("26") -> "تلفن ثابت البرز"
            local.startsWith("31") -> "تلفن ثابت اصفهان"
            local.startsWith("51") -> "تلفن ثابت مشهد"
            local.startsWith("71") -> "تلفن ثابت شیراز"
            local.startsWith("41") -> "تلفن ثابت تبریز"
            local.startsWith("11") -> "تلفن ثابت مازندران"
            local.startsWith("13") -> "تلفن ثابت گیلان"
            local.startsWith("61") -> "تلفن ثابت خوزستان"
            local.startsWith("25") -> "تلفن ثابت قم"
            local.startsWith("35") -> "تلفن ثابت یزد"
            local.startsWith("34") -> "تلفن ثابت کرمان"
            else -> "شماره ایران (+98)"
        }
    }

    fun formatDuration(seconds: Int): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return "%02d:%02d".format(mins, secs)
    }
}
