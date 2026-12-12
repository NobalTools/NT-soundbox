package com.nt.soundbox

import android.app.Notification
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SoundboxService : NotificationListenerService(), TextToSpeech.OnInitListener {

    companion object {
        const val ACTION_PAYMENT_UPDATED = "com.nt.soundbox.PAYMENT_UPDATED"
    }

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var lastLocalAmount = -1.0
    private var lastLocalTime = 0L

    @Volatile
    private var isSyncRunning = false
    private var syncThread: Thread? = null

    private val allowedPackages = mapOf(
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "com.google.android.apps.nbu.paisa.merchant" to "GPay Business",
        "com.phonepe.app" to "PhonePe",
        "com.phonepe.app.business" to "PhonePe Business",
        "net.one97.paytm" to "Paytm",
        "com.paytm.business" to "Paytm Business",
        "com.bharatpe.app" to "BharatPe",
        "in.org.npci.upiapp" to "BHIM UPI",
        "in.amazon.mShop.android.shopping" to "Amazon Pay",
        "com.dreamplug.androidapp" to "CRED",
        "com.whatsapp" to "WhatsApp Pay",
        "com.samsung.android.messaging" to "Bank SMS",
        "com.google.android.apps.messaging" to "Bank SMS"
    )

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        startCloudSyncLoop()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        val appName = allowedPackages[pkg] ?: return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        val fullText = "$title $text $bigText".trim()
        if (fullText.isBlank()) return

        val lower = fullText.lowercase(Locale.US)

        val ignoreWords = listOf(
            "paid to", "sent to", "debited", "withdrawn", "request", "requested",
            "otp", "failed", "declined", "expired", "autopay", "mandate", "cashback"
        )
        if (ignoreWords.any { lower.contains(it) }) return

        val creditWords = listOf(
            "received", "credited", "paid you", "sent you", "deposited", "prapt"
        )
        if (creditWords.none { lower.contains(it) }) return

        val amount = extractAmount(fullText) ?: return
        if (amount <= 0.0) return

        val now = System.currentTimeMillis()
        if (amount == lastLocalAmount && (now - lastLocalTime) < 10_000L) return
        lastLocalAmount = amount
        lastLocalTime = now

        val deviceName = PaymentStorage.getDeviceName(this)
        val deviceId = PaymentStorage.getDeviceId(this)
        val timeStr = SimpleDateFormat("hh:mm a", Locale.US).format(Date(now))
        val item = PaymentItem(
            id = "${now}_$deviceId",
            amount = amount,
            appName = appName,
            deviceName = deviceName,
            time = timeStr,
            timestamp = now
        )

        PaymentStorage.markAnnounced(this, item.id)
        PaymentStorage.addLocalPayment(this, item)

        if (PaymentStorage.isEnabled(this)) {
            speakPayment(amount, deviceName)
        }

        sendBroadcast(Intent(ACTION_PAYMENT_UPDATED).setPackage(packageName))

        val shopCode = PaymentStorage.getShopCode(this)
        if (shopCode.isNotBlank()) {
            val dateKey = PaymentStorage.getTodayDateKey()
            Thread {
                CloudSync.uploadPayment(shopCode, dateKey, item)
            }.start()
        }
    }

    private fun startCloudSyncLoop() {
        if (isSyncRunning) return
        isSyncRunning = true
        syncThread = Thread {
            while (isSyncRunning) {
                try {
                    val shopCode = PaymentStorage.getShopCode(this)
                    if (shopCode.isNotBlank()) {
                        val dateKey = PaymentStorage.getTodayDateKey()
                        val remoteList = CloudSync.fetchTodayPayments(shopCode, dateKey)
                        if (remoteList != null) {
                            PaymentStorage.mergeSyncedPayments(this, remoteList)
                            val now = System.currentTimeMillis()
                            for (item in remoteList) {
                                if (!PaymentStorage.isAnnounced(this, item.id)) {
                                    PaymentStorage.markAnnounced(this, item.id)
                                    val isRecent = (now - item.timestamp) <= 120_000L
                                    if (isRecent && PaymentStorage.isEnabled(this)) {
                                        speakPayment(item.amount, item.deviceName)
                                    }
                                }
                            }
                            sendBroadcast(Intent(ACTION_PAYMENT_UPDATED).setPackage(packageName))
                        }
                    }
                    Thread.sleep(3500)
                } catch (_: InterruptedException) {
                    break
                } catch (_: Exception) {
                    try {
                        Thread.sleep(5000)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        }
        syncThread?.start()
    }

    private fun extractAmount(text: String): Double? {
        val regex = Regex("(?:rs\\.?|inr|₹)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)", RegexOption.IGNORE_CASE)
        val match = regex.find(text) ?: return null
        val numStr = match.groupValues[1].replace(",", "")
        return numStr.toDoubleOrNull()
    }

    private fun speakPayment(amount: Double, deviceName: String) {
        if (!isTtsReady) return
        val amtText = if (amount % 1.0 == 0.0) {
            amount.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", amount)
        }
        val lang = PaymentStorage.getLanguage(this)
        val (locale, msg) = when (lang) {
            "en" -> Pair(Locale("en", "IN"), "Received $amtText rupees on $deviceName")
            "gu" -> Pair(Locale("gu", "IN"), "$deviceName પર $amtText રૂપિયા પ્રાપ્ત થયા")
            else -> Pair(Locale("hi", "IN"), "$deviceName पर $amtText रुपये प्राप्त हुए")
        }
        tts?.language = locale
        tts?.setSpeechRate(0.95f)
        tts?.speak(msg, TextToSpeech.QUEUE_ADD, null, "nt_${System.currentTimeMillis()}")
    }

    override fun onDestroy() {
        isSyncRunning = false
        syncThread?.interrupt()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

