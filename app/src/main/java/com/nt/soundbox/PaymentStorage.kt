package com.nt.soundbox

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class PaymentItem(
    val id: String,
    val amount: Double,
    val appName: String,
    val deviceName: String,
    val time: String,
    val timestamp: Long
)

object PaymentStorage {

    private const val PREF_NAME = "nt_soundbox_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_VOICE_ID = "voice_id"
    private const val KEY_SHOP_CODE = "shop_code"
    private const val KEY_DEVICE_NAME = "device_name"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_LAST_DATE = "last_date"
    private const val KEY_PAYMENTS = "payments_json"
    private const val KEY_ANNOUNCED = "announced_ids"

    private const val DEFAULT_VOICE_ID = "ishita_hi_numbers"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getTodayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun checkNewDay(context: Context) {
        val p = prefs(context)
        val today = getTodayDateKey()
        if (p.getString(KEY_LAST_DATE, "") != today) {
            p.edit()
                .putString(KEY_LAST_DATE, today)
                .putString(KEY_PAYMENTS, "[]")
                .putStringSet(KEY_ANNOUNCED, emptySet())
                .apply()
        }
    }

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getVoiceId(context: Context): String {
        val saved = prefs(context).getString(KEY_VOICE_ID, DEFAULT_VOICE_ID) ?: DEFAULT_VOICE_ID
        val valid = VoicePlayer.ALL_VOICES.any { it.id == saved }
        return if (valid) saved else DEFAULT_VOICE_ID
    }

    fun setVoiceId(context: Context, voiceId: String) {
        val valid = VoicePlayer.ALL_VOICES.any { it.id == voiceId }
        val clean = if (valid) voiceId else DEFAULT_VOICE_ID
        prefs(context).edit().putString(KEY_VOICE_ID, clean).apply()
    }

    fun getShopCode(context: Context): String =
        prefs(context).getString(KEY_SHOP_CODE, "") ?: ""

    fun setShopCode(context: Context, code: String) {
        val clean = code.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_]"), "")
        prefs(context).edit().putString(KEY_SHOP_CODE, clean).apply()
    }

    fun getDeviceName(context: Context): String =
        prefs(context).getString(KEY_DEVICE_NAME, "Nobal Tools") ?: "Nobal Tools"

    fun setDeviceName(context: Context, name: String) {
        val clean = name.trim().ifEmpty { "Nobal Tools" }
        prefs(context).edit().putString(KEY_DEVICE_NAME, clean).apply()
    }

    fun getDeviceId(context: Context): String {
        val p = prefs(context)
        var id = p.getString(KEY_DEVICE_ID, null)
        if (id.isNullOrBlank()) {
            id = UUID.randomUUID().toString().take(6)
            p.edit().putString(KEY_DEVICE_ID, id).apply()
        }
        return id
    }

    @Synchronized
    fun addLocalPayment(context: Context, item: PaymentItem) {
        checkNewDay(context)
        val current = getRecentPayments(context).toMutableList()
        if (current.none { it.id == item.id }) {
            current.add(0, item)
            savePayments(context, current)
        }
    }

    @Synchronized
    fun mergeSyncedPayments(context: Context, remoteList: List<PaymentItem>) {
        checkNewDay(context)
        val map = LinkedHashMap<String, PaymentItem>()
        for (item in getRecentPayments(context)) {
            map[item.id] = item
        }
        for (item in remoteList) {
            map[item.id] = item
        }
        val merged = map.values.sortedByDescending { it.timestamp }
        savePayments(context, merged)
    }

    private fun savePayments(context: Context, list: List<PaymentItem>) {
        val arr = JSONArray()
        for (item in list.take(200)) {
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("amount", item.amount)
                put("appName", item.appName)
                put("deviceName", item.deviceName)
                put("time", item.time)
                put("timestamp", item.timestamp)
            })
        }
        prefs(context).edit().putString(KEY_PAYMENTS, arr.toString()).apply()
    }

    @Synchronized
    fun getRecentPayments(context: Context): List<PaymentItem> {
        checkNewDay(context)
        val raw = prefs(context).getString(KEY_PAYMENTS, "[]") ?: "[]"
        val list = mutableListOf<PaymentItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    PaymentItem(
                        id = obj.optString("id", "$i"),
                        amount = obj.optDouble("amount", 0.0),
                        appName = obj.optString("appName", "UPI"),
                        deviceName = obj.optString("deviceName", "Nobal Tools"),
                        time = obj.optString("time", ""),
                        timestamp = obj.optLong("timestamp", 0L)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list.sortedByDescending { it.timestamp }
    }

    fun getTodayTotal(context: Context): Double =
        getRecentPayments(context).sumOf { it.amount }

    fun getPerDeviceTotals(context: Context): List<Pair<String, Double>> {
        val grouped = mutableMapOf<String, Double>()
        for (item in getRecentPayments(context)) {
            val name = item.deviceName.ifBlank { "Nobal Tools" }
            grouped[name] = (grouped[name] ?: 0.0) + item.amount
        }
        return grouped.entries
            .sortedByDescending { it.value }
            .map { Pair(it.key, it.value) }
    }

    @Synchronized
    fun isAnnounced(context: Context, id: String): Boolean {
        checkNewDay(context)
        val set = prefs(context).getStringSet(KEY_ANNOUNCED, emptySet()) ?: emptySet()
        return set.contains(id)
    }

    @Synchronized
    fun markAnnounced(context: Context, id: String) {
        checkNewDay(context)
        val p = prefs(context)
        val set = (p.getStringSet(KEY_ANNOUNCED, emptySet()) ?: emptySet()).toMutableSet()
        set.add(id)
        p.edit().putStringSet(KEY_ANNOUNCED, set).apply()
    }

    @Synchronized
    fun resetTodayTotal(context: Context) {
        prefs(context).edit()
            .putString(KEY_LAST_DATE, getTodayDateKey())
            .putString(KEY_PAYMENTS, "[]")
            .putStringSet(KEY_ANNOUNCED, emptySet())
            .apply()
    }

    fun formatAmount(amount: Double): String {
        return if (amount % 1.0 == 0.0) {
            String.format(Locale.US, "%,.0f", amount)
        } else {
            String.format(Locale.US, "%,.2f", amount)
        }
    }
}
