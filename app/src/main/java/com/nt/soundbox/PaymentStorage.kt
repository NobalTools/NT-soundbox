package com.nt.soundbox

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PaymentRecord(
    val amount: Double,
    val appName: String,
    val time: String
)

object PaymentStorage {
    private const val PREF_NAME = "nt_soundbox_prefs"
    private const val KEY_ENABLED = "is_enabled"
    private const val KEY_LANG = "voice_lang"
    private const val KEY_DATE = "today_date"
    private const val KEY_TOTAL = "today_total"
    private const val KEY_HISTORY = "payment_history"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private fun currentDate(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    private fun currentTime(): String =
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getLanguage(context: Context): String =
        prefs(context).getString(KEY_LANG, "hi") ?: "hi"

    fun setLanguage(context: Context, lang: String) {
        prefs(context).edit().putString(KEY_LANG, lang).apply()
    }

    fun getTodayTotal(context: Context): Double {
        val p = prefs(context)
        val savedDate = p.getString(KEY_DATE, "")
        if (savedDate != currentDate()) {
            p.edit().putString(KEY_DATE, currentDate()).putFloat(KEY_TOTAL, 0f).apply()
            return 0.0
        }
        return p.getFloat(KEY_TOTAL, 0f).toDouble()
    }

    fun resetTodayTotal(context: Context) {
        prefs(context).edit()
            .putString(KEY_DATE, currentDate())
            .putFloat(KEY_TOTAL, 0f)
            .putString(KEY_HISTORY, "[]")
            .apply()
    }

    fun addPayment(context: Context, amount: Double, appName: String) {
        val newTotal = getTodayTotal(context) + amount
        val historyArray = try {
            JSONArray(prefs(context).getString(KEY_HISTORY, "[]"))
        } catch (e: Exception) {
            JSONArray()
        }

        val item = JSONObject().apply {
            put("amount", amount)
            put("app", appName)
            put("time", currentTime())
        }

        val updatedArray = JSONArray()
        updatedArray.put(item)
        for (i in 0 until minOf(historyArray.length(), 29)) {
            updatedArray.put(historyArray.getJSONObject(i))
        }

        prefs(context).edit()
            .putString(KEY_DATE, currentDate())
            .putFloat(KEY_TOTAL, newTotal.toFloat())
            .putString(KEY_HISTORY, updatedArray.toString())
            .apply()
    }

    fun getRecentPayments(context: Context): List<PaymentRecord> {
        val list = mutableListOf<PaymentRecord>()
        val raw = prefs(context).getString(KEY_HISTORY, "[]") ?: "[]"
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    PaymentRecord(
                        amount = obj.optDouble("amount", 0.0),
                        appName = obj.optString("app", "UPI"),
                        time = obj.optString("time", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun formatAmount(amount: Double): String {
        return if (amount % 1.0 == 0.0) {
            amount.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", amount)
        }
    }
}
