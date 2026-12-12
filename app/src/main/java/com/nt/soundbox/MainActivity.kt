package com.nt.soundbox

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private val updateJsonUrl =
        "https://raw.githubusercontent.com/NobalTools/NT-soundbox/main/version.json"

    private lateinit var tvStatus: TextView
    private lateinit var switchActive: SwitchMaterial
    private lateinit var tvTodayTotal: TextView
    private lateinit var btnSyncNow: MaterialButton
    private lateinit var btnResetTotal: MaterialButton
    private lateinit var llDeviceTotalsContainer: LinearLayout
    private lateinit var etShopCode: EditText
    private lateinit var etDeviceName: EditText
    private lateinit var btnSaveSync: MaterialButton
    private lateinit var tvSyncStatus: TextView
    private lateinit var btnNotifPerm: MaterialButton
    private lateinit var btnBatteryPerm: MaterialButton
    private lateinit var rgLanguage: RadioGroup
    private lateinit var btnTestSound: MaterialButton
    private lateinit var btnCheckUpdate: MaterialButton
    private lateinit var llPaymentsContainer: LinearLayout
    private lateinit var tvVersion: TextView

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val paymentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshDashboard()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        switchActive = findViewById(R.id.switchActive)
        tvTodayTotal = findViewById(R.id.tvTodayTotal)
        btnSyncNow = findViewById(R.id.btnSyncNow)
        btnResetTotal = findViewById(R.id.btnResetTotal)
        llDeviceTotalsContainer = findViewById(R.id.llDeviceTotalsContainer)
        etShopCode = findViewById(R.id.etShopCode)
        etDeviceName = findViewById(R.id.etDeviceName)
        btnSaveSync = findViewById(R.id.btnSaveSync)
        tvSyncStatus = findViewById(R.id.tvSyncStatus)
        btnNotifPerm = findViewById(R.id.btnNotifPerm)
        btnBatteryPerm = findViewById(R.id.btnBatteryPerm)
        rgLanguage = findViewById(R.id.rgLanguage)
        btnTestSound = findViewById(R.id.btnTestSound)
        btnCheckUpdate = findViewById(R.id.btnCheckUpdate)
        llPaymentsContainer = findViewById(R.id.llPaymentsContainer)
        tvVersion = findViewById(R.id.tvVersion)

        tts = TextToSpeech(this, this)
        tvVersion.text = "NT Soundbox v2.0 (Shop Sync)"

        val enabled = PaymentStorage.isEnabled(this)
        switchActive.isChecked = enabled
        updateStatusLabel(enabled)
        switchActive.setOnCheckedChangeListener { _, isChecked ->
            PaymentStorage.setEnabled(this, isChecked)
            updateStatusLabel(isChecked)
        }

        etShopCode.setText(PaymentStorage.getShopCode(this))
        etDeviceName.setText(PaymentStorage.getDeviceName(this))
        updateSyncStatusLabel()

        btnSaveSync.setOnClickListener {
            val code = etShopCode.text.toString().trim()
            val name = etDeviceName.text.toString().trim().ifEmpty { "My QR" }
            PaymentStorage.setShopCode(this, code)
            PaymentStorage.setDeviceName(this, name)
            etShopCode.setText(PaymentStorage.getShopCode(this))
            etDeviceName.setText(PaymentStorage.getDeviceName(this))
            updateSyncStatusLabel()
            Toast.makeText(this, "Shop Sync Settings Saved!", Toast.LENGTH_SHORT).show()
            manualSyncNow()
        }

        btnSyncNow.setOnClickListener {
            manualSyncNow()
        }

        btnResetTotal.setOnClickListener {
            val shopCode = PaymentStorage.getShopCode(this)
            val msg = if (shopCode.isNotBlank()) {
                "Isse aaj ka total aur sabhi phones ka cloud hisab (Shop: $shopCode) zero ho jayega."
            } else {
                "Aaj ka total aur recent payments list clear ho jayegi."
            }
            AlertDialog.Builder(this)
                .setTitle("Reset Today's Data?")
                .setMessage(msg)
                .setPositiveButton("Reset") { _, _ ->
                    PaymentStorage.resetTodayTotal(this)
                    refreshDashboard()
                    if (shopCode.isNotBlank()) {
                        val dateKey = PaymentStorage.getTodayDateKey()
                        Thread {
                            CloudSync.deleteTodayPayments(shopCode, dateKey)
                        }.start()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        btnNotifPerm.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        btnBatteryPerm.setOnClickListener {
            openBatterySettings()
        }

        when (PaymentStorage.getLanguage(this)) {
            "en" -> rgLanguage.check(R.id.rbEnglish)
            "gu" -> rgLanguage.check(R.id.rbGujarati)
            else -> rgLanguage.check(R.id.rbHindi)
        }
        rgLanguage.setOnCheckedChangeListener { _, checkedId ->
            val lang = when (checkedId) {
                R.id.rbEnglish -> "en"
                R.id.rbGujarati -> "gu"
                else -> "hi"
            }
            PaymentStorage.setLanguage(this, lang)
        }

        btnTestSound.setOnClickListener {
            speakTestSound()
        }

        btnCheckUpdate.setOnClickListener {
            Toast.makeText(this, "Checking for updates...", Toast.LENGTH_SHORT).show()
            checkForUpdate(silent = false)
        }

        checkForUpdate(silent = true)
    }

    override fun onResume() {
        super.onResume()
        ContextCompat.registerReceiver(
            this,
            paymentReceiver,
            IntentFilter(SoundboxService.ACTION_PAYMENT_UPDATED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        refreshPermissionsUI()
        refreshDashboard()
        if (PaymentStorage.getShopCode(this).isNotBlank()) {
            manualSyncNow(silent = true)
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(paymentReceiver)
        } catch (_: Exception) {
        }
    }

    private fun updateStatusLabel(active: Boolean) {
        if (active) {
            tvStatus.text = "● Soundbox Active"
            tvStatus.setTextColor(Color.parseColor("#2E7D32"))
        } else {
            tvStatus.text = "● Soundbox Paused"
            tvStatus.setTextColor(Color.parseColor("#C62828"))
        }
    }

    private fun updateSyncStatusLabel() {
        val code = PaymentStorage.getShopCode(this)
        val name = PaymentStorage.getDeviceName(this)
        if (code.isNotBlank()) {
            tvSyncStatus.text = "✓ Connected: Shop [$code] • QR: $name"
            tvSyncStatus.setTextColor(Color.parseColor("#00695C"))
        } else {
            tvSyncStatus.text = "Status: Single Phone Mode (Shop Code daalein)"
            tvSyncStatus.setTextColor(Color.parseColor("#757575"))
        }
    }

    private fun manualSyncNow(silent: Boolean = false) {
        val shopCode = PaymentStorage.getShopCode(this)
        if (shopCode.isBlank()) {
            if (!silent) {
                Toast.makeText(this, "Pehle Shop Code daal kar Save karein.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val dateKey = PaymentStorage.getTodayDateKey()
        Thread {
            val remote = CloudSync.fetchTodayPayments(shopCode, dateKey)
            runOnUiThread {
                if (remote != null) {
                    PaymentStorage.mergeSyncedPayments(this, remote)
                    refreshDashboard()
                    if (!silent) {
                        Toast.makeText(this, "Synced! (${remote.size} payments)", Toast.LENGTH_SHORT).show()
                    }
                } else if (!silent) {
                    Toast.makeText(this, "Sync failed. Internet check karein.", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun refreshPermissionsUI() {
        val notifGranted = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        if (notifGranted) {
            btnNotifPerm.text = "✓ Notification Access Allowed"
            btnNotifPerm.setBackgroundColor(Color.parseColor("#2E7D32"))
        } else {
            btnNotifPerm.text = "1. Allow Notification Access"
            btnNotifPerm.setBackgroundColor(Color.parseColor("#E65100"))
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryIgnored = pm.isIgnoringBatteryOptimizations(packageName)
        if (batteryIgnored) {
            btnBatteryPerm.text = "✓ Battery Unrestricted"
            btnBatteryPerm.setBackgroundColor(Color.parseColor("#2E7D32"))
        } else {
            btnBatteryPerm.text = "2. Set Battery Unrestricted"
            btnBatteryPerm.setBackgroundColor(Color.parseColor("#1565C0"))
        }
    }

    @SuppressLint("BatteryLife")
    private fun openBatterySettings() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun refreshDashboard() {
        val total = PaymentStorage.getTodayTotal(this)
        tvTodayTotal.text = "₹ ${PaymentStorage.formatAmount(total)}"

        // 1. QR / Member Wise Totals
        llDeviceTotalsContainer.removeAllViews()
        val deviceTotals = PaymentStorage.getPerDeviceTotals(this)
        if (deviceTotals.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Aaj kisi bhi QR par payment nahi aaya hai."
                setTextColor(Color.parseColor("#757575"))
                textSize = 13f
                setPadding(0, 6, 0, 6)
            }
            llDeviceTotalsContainer.addView(emptyTv)
        } else {
            for ((devName, devTotal) in deviceTotals) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 10, 0, 10)
                }
                val nameTv = TextView(this).apply {
                    text = "• $devName"
                    setTextColor(Color.parseColor("#212121"))
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val amtTv = TextView(this).apply {
                    text = "₹ ${PaymentStorage.formatAmount(devTotal)}"
                    setTextColor(Color.parseColor("#1A237E"))
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                }
                row.addView(nameTv)
                row.addView(amtTv)
                llDeviceTotalsContainer.addView(row)
            }
        }

        // 2. Recent Payments List (with QR Name)
        llPaymentsContainer.removeAllViews()
        val list = PaymentStorage.getRecentPayments(this)
        if (list.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Abhi tak koi payment nahi aaya hai."
                setTextColor(Color.parseColor("#757575"))
                textSize = 14f
                setPadding(0, 12, 0, 12)
            }
            llPaymentsContainer.addView(emptyTv)
            return
        }

        for (item in list) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 12, 0, 12)
            }

            val leftCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val titleTv = TextView(this).apply {
                text = "${item.deviceName} (${item.appName})"
                setTextColor(Color.parseColor("#212121"))
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
            }

            val timeTv = TextView(this).apply {
                text = item.time
                setTextColor(Color.parseColor("#757575"))
                textSize = 12f
            }

            leftCol.addView(titleTv)
            leftCol.addView(timeTv)

            val amountTv = TextView(this).apply {
                text = "+ ₹${PaymentStorage.formatAmount(item.amount)}"
                setTextColor(Color.parseColor("#2E7D32"))
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
            }

            row.addView(leftCol)
            row.addView(amountTv)
            llPaymentsContainer.addView(row)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
        }
    }

    private fun speakTestSound() {
        if (!isTtsReady) {
            Toast.makeText(this, "Voice engine ready ho raha hai...", Toast.LENGTH_SHORT).show()
            return
        }
        val devName = PaymentStorage.getDeviceName(this)
        val lang = PaymentStorage.getLanguage(this)
        val (locale, msg) = when (lang) {
            "en" -> Pair(Locale("en", "IN"), "Received 500 rupees on $devName")
            "gu" -> Pair(Locale("gu", "IN"), "$devName પર 500 રૂપિયા પ્રાપ્ત થયા")
            else -> Pair(Locale("hi", "IN"), "$devName पर 500 रुपये प्राप्त हुए")
        }
        tts?.language = locale
        tts?.setSpeechRate(0.95f)
        tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "nt_test")
    }

    private fun checkForUpdate(silent: Boolean) {
        Thread {
            try {
                val conn = URL(updateJsonUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val latestCode = json.optLong("versionCode", 1L)
                    val latestName = json.optString("versionName", "2.0")
                    val apkUrl = json.optString("apkUrl", "")
                    val notes = json.optString("notes", "Naya update available hai.")

                    val pInfo = packageManager.getPackageInfo(packageName, 0)
                    val currentCode = PackageInfoCompat.getLongVersionCode(pInfo)

                    runOnUiThread {
                        if (latestCode > currentCode && apkUrl.isNotEmpty()) {
                            AlertDialog.Builder(this)
                                .setTitle("Update Available (v$latestName)")
                                .setMessage(notes)
                                .setPositiveButton("Update Now") { _, _ ->
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)))
                                }
                                .setNegativeButton("Baad mein", null)
                                .show()
                        } else if (!silent) {
                            Toast.makeText(this, "Aapke paas latest version hai!", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else if (!silent) {
                    runOnUiThread {
                        Toast.makeText(this, "Update check failed.", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                if (!silent) {
                    runOnUiThread {
                        Toast.makeText(this, "Internet ya update file check karein.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
