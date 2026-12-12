package com.nt.soundbox

import android.app.Notification
import android.content.Intent
import android.media.AudioAttributes
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import java.util.Locale

class SoundboxService : NotificationListenerService(), TextToSpeech.OnInitListener {

    companion object {
        const val ACTION_PAYMENT_UPDATED = "com.nt.soundbox.PAYMENT_UPDATED"
    }

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var lastPaymentKey = ""
    private var lastPaymentTime = 0L

    private val ignoreKeywords = listOf(
        "sent to", "paid to", "debited", "withdrawn", "requested",
        "request from", "collect", "otp", "failed", "declined",
        "cashback", "scratch card", "offer", "win up to", "recharge"
    )

    private val creditKeywords = listOf(
        "received", "credited", "paid you", "sent you",
        "deposited", "prapt", "payment of"
    )

    private val amountRegex =
        Regex("(?:rs\\.?|inr|₹)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)", RegexOption.IGNORE_CASE)

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            tts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!PaymentStorage.isEnabled(this)) return
        if (sbn.packageName == packageName) return

        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""

        val combined = "$title $text $bigText".trim()
        if (combined.isEmpty()) return

        val lower = combined.lowercase(Locale.getDefault())

        // Ignore debit, request, OTP, and promo notifications
        if (ignoreKeywords.any { lower.contains(it) }) return

        // Must indicate incoming payment
        if (creditKeywords.none { lower.contains(it) }) return

        val match = amountRegex.find(combined) ?: return
        val rawAmount = match.groupValues[1].replace(",", "")
        val amount = rawAmount.toDoubleOrNull() ?: return
        if (amount <= 0.0) return

        // Prevent duplicate announcement for same notification within 8 seconds
        val now = System.currentTimeMillis()
        val key = "${sbn.packageName}_$rawAmount"
        if (key == lastPaymentKey && (now - lastPaymentTime) < 8000L) return
        lastPaymentKey = key
        lastPaymentTime = now

        val appName = resolveAppName(sbn.packageName)
        PaymentStorage.addPayment(this, amount, appName)
        speakPayment(amount)

        val updateIntent = Intent(ACTION_PAYMENT_UPDATED).setPackage(packageName)
        sendBroadcast(updateIntent)
    }

    private fun resolveAppName(pkg: String): String {
        return when {
            pkg.contains("paisa") -> "Google Pay"
            pkg.contains("phonepe") -> "PhonePe"
            pkg.contains("paytm") -> "Paytm"
            pkg.contains("npci") -> "BHIM UPI"
            pkg.contains("bharatpe") -> "BharatPe"
            pkg.contains("amazon") -> "Amazon Pay"
            pkg.contains("whatsapp") -> "WhatsApp Pay"
            pkg.contains("cred") -> "CRED"
            pkg.contains("sms") || pkg.contains("messaging") -> "Bank SMS"
            else -> "UPI App"
        }
    }

    private fun speakPayment(amount: Double) {
        if (!isTtsReady) return
        val cleanAmt = PaymentStorage.formatAmount(amount)
        val lang = PaymentStorage.getLanguage(this)

        val (locale, message) = when (lang) {
            "en" -> Pair(Locale("en", "IN"), "Received $cleanAmt rupees")
            "gu" -> Pair(Locale("gu", "IN"), "$cleanAmt રૂપિયા પ્રાપ્ત થયા")
            else -> Pair(Locale("hi", "IN"), "$cleanAmt रुपये प्राप्त हुए")
        }

        tts?.language = locale
        tts?.setSpeechRate(0.95f)
        tts?.speak(message, TextToSpeech.QUEUE_ADD, null, "nt_pay_${System.currentTimeMillis()}")
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
