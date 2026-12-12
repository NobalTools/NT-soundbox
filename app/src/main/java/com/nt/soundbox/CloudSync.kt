package com.nt.soundbox

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object CloudSync {

    private const val DB_URL =
        "https://nt-soundbox-default-rtdb.asia-southeast1.firebasedatabase.app"

    fun uploadPayment(shopCode: String, dateKey: String, item: PaymentItem): Boolean {
        if (shopCode.isBlank()) return false
        return try {
            val url = URL("$DB_URL/shops/$shopCode/$dateKey/${item.id}.json")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = 6000
                readTimeout = 6000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val payload = JSONObject().apply {
                put("id", item.id)
                put("amount", item.amount)
                put("appName", item.appName)
                put("deviceName", item.deviceName)
                put("time", item.time)
                put("timestamp", item.timestamp)
            }
            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..299
        } catch (_: Exception) {
            false
        }
    }

    fun fetchTodayPayments(shopCode: String, dateKey: String): List<PaymentItem>? {
        if (shopCode.isBlank()) return null
        return try {
            val url = URL("$DB_URL/shops/$shopCode/$dateKey.json")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
            }
            if (conn.responseCode != 200) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
            conn.disconnect()

            if (body.isEmpty() || body == "null") return emptyList()

            val root = JSONObject(body)
            val result = mutableListOf<PaymentItem>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                result.add(
                    PaymentItem(
                        id = obj.optString("id", key),
                        amount = obj.optDouble("amount", 0.0),
                        appName = obj.optString("appName", "UPI"),
                        deviceName = obj.optString("deviceName", "Shop QR"),
                        time = obj.optString("time", ""),
                        timestamp = obj.optLong("timestamp", 0L)
                    )
                )
            }
            result.sortedByDescending { it.timestamp }
        } catch (_: Exception) {
            null
        }
    }

    fun deleteTodayPayments(shopCode: String, dateKey: String): Boolean {
        if (shopCode.isBlank()) return false
        return try {
            val url = URL("$DB_URL/shops/$shopCode/$dateKey.json")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 6000
                readTimeout = 6000
            }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..299
        } catch (_: Exception) {
            false
        }
    }
}

