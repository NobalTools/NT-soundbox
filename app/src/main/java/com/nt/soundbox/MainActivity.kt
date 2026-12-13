package com.nt.soundbox

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvPermissionStatus: TextView
    private lateinit var btnPermission: Button
    private lateinit var tvTodayTotal: TextView
    private lateinit var tvPerDeviceTotals: TextView
    private lateinit var switchSoundbox: Switch
    private lateinit var btnReset: Button

    private lateinit var btnFemaleSection: Button
    private lateinit var btnMaleSection: Button
    private lateinit var spinnerVoices: Spinner
    private lateinit var btnTestVoice: Button

    private lateinit var etShopCode: EditText
    private lateinit var etDeviceName: EditText
    private lateinit var btnSaveSettings: Button
    private lateinit var tvRecentPayments: TextView

    private var currentVoiceList: List<VoiceOption> = VoicePlayer.FEMALE_VOICES
    private var ignoreSpinnerEvent = false

    private val paymentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshDashboard()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        btnPermission = findViewById(R.id.btnPermission)
        tvTodayTotal = findViewById(R.id.tvTodayTotal)
        tvPerDeviceTotals = findViewById(R.id.tvPerDeviceTotals)
        switchSoundbox = findViewById(R.id.switchSoundbox)
        btnReset = findViewById(R.id.btnReset)

        btnFemaleSection = findViewById(R.id.btnFemaleSection)
        btnMaleSection = findViewById(R.id.btnMaleSection)
        spinnerVoices = findViewById(R.id.spinnerVoices)
        btnTestVoice = findViewById(R.id.btnTestVoice)

        etShopCode = findViewById(R.id.etShopCode)
        etDeviceName = findViewById(R.id.etDeviceName)
        btnSaveSettings = findViewById(R.id.btnSaveSettings)
        tvRecentPayments = findViewById(R.id.tvRecentPayments)

        // Load saved settings
        switchSoundbox.isChecked = PaymentStorage.isEnabled(this)
        etShopCode.setText(PaymentStorage.getShopCode(this))
        etDeviceName.setText(PaymentStorage.getDeviceName(this))

        // Soundbox ON/OFF switch
        switchSoundbox.setOnCheckedChangeListener { _, isChecked ->
            PaymentStorage.setEnabled(this, isChecked)
        }

        // Permission button
        btnPermission.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        // Reset button
        btnReset.setOnClickListener {
            PaymentStorage.resetTodayTotal(this)
            refreshDashboard()
            Toast.makeText(this, "Today's total reset!", Toast.LENGTH_SHORT).show()
        }

        // Voice Section setup
        val savedVoiceId = PaymentStorage.getVoiceId(this)
        setupVoiceSection(VoicePlayer.isFemaleVoice(savedVoiceId), savedVoiceId)

        btnFemaleSection.setOnClickListener {
            val saved = PaymentStorage.getVoiceId(this)
            val target = if (VoicePlayer.isFemaleVoice(saved)) saved else VoicePlayer.FEMALE_VOICES.first().id
            PaymentStorage.setVoiceId(this, target)
            setupVoiceSection(true, target)
        }

        btnMaleSection.setOnClickListener {
            val saved = PaymentStorage.getVoiceId(this)
            val target = if (!VoicePlayer.isFemaleVoice(saved)) saved else VoicePlayer.MALE_VOICES.first().id
            PaymentStorage.setVoiceId(this, target)
            setupVoiceSection(false, target)
        }

        spinnerVoices.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignoreSpinnerEvent) {
                    ignoreSpinnerEvent = false
                    return
                }
                if (position in currentVoiceList.indices) {
                    val chosen = currentVoiceList[position]
                    PaymentStorage.setVoiceId(this@MainActivity, chosen.id)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        btnTestVoice.setOnClickListener {
            val name = etDeviceName.text.toString().trim().ifEmpty {
                PaymentStorage.getDeviceName(this)
            }
            VoicePlayer.announce(this, 500.0, name)
        }

        // Save shop settings
        btnSaveSettings.setOnClickListener {
            PaymentStorage.setShopCode(this, etShopCode.text.toString())
            PaymentStorage.setDeviceName(this, etDeviceName.text.toString())
            etShopCode.setText(PaymentStorage.getShopCode(this))
            etDeviceName.setText(PaymentStorage.getDeviceName(this))
            Toast.makeText(this, "Settings saved!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupVoiceSection(isFemale: Boolean, selectVoiceId: String) {
        val activeColor = ColorStateList.valueOf(Color.parseColor("#7C3AED"))
        val inactiveColor = ColorStateList.valueOf(Color.parseColor("#334155"))

        btnFemaleSection.backgroundTintList = if (isFemale) activeColor else inactiveColor
        btnMaleSection.backgroundTintList = if (isFemale) inactiveColor else activeColor

        currentVoiceList = if (isFemale) VoicePlayer.FEMALE_VOICES else VoicePlayer.MALE_VOICES
        val labels = currentVoiceList.map { it.label }

        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Color.WHITE)
                v.textSize = 15f
                return v
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent) as TextView
                v.setBackgroundColor(Color.parseColor("#1E293B"))
                v.setTextColor(Color.WHITE)
                v.setPadding(24, 24, 24, 24)
                return v
            }
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)

        ignoreSpinnerEvent = true
        spinnerVoices.adapter = adapter

        val idx = currentVoiceList.indexOfFirst { it.id == selectVoiceId }.coerceAtLeast(0)
        spinnerVoices.setSelection(idx, false)
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
        refreshDashboard()
        val filter = IntentFilter(SoundboxService.ACTION_PAYMENT_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(paymentReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(paymentReceiver, filter)
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(paymentReceiver)
        } catch (_: Exception) {
        }
    }

    private fun updatePermissionStatus() {
        val enabled = isNotificationAccessGranted()
        if (enabled) {
            tvPermissionStatus.text = "Permission Status: Active (Listening to UPI)"
            tvPermissionStatus.setTextColor(Color.parseColor("#34D399"))
            btnPermission.visibility = View.GONE
        } else {
            tvPermissionStatus.text = "Permission Status: Not Granted (Tap below)"
            tvPermissionStatus.setTextColor(Color.parseColor("#FBBF24"))
            btnPermission.visibility = View.VISIBLE
        }
    }

    private fun isNotificationAccessGranted(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return !flat.isNullOrBlank() && flat.contains(packageName)
    }

    private fun refreshDashboard() {
        val total = PaymentStorage.getTodayTotal(this)
        tvTodayTotal.text = "₹ ${PaymentStorage.formatAmount(total)}"

        val perDevice = PaymentStorage.getPerDeviceTotals(this)
        if (perDevice.isEmpty()) {
            tvPerDeviceTotals.text = "No payments yet today"
        } else {
            tvPerDeviceTotals.text = perDevice.joinToString("\n") { (name, amt) ->
                "• $name: ₹ ${PaymentStorage.formatAmount(amt)}"
            }
        }

        val recent = PaymentStorage.getRecentPayments(this)
        if (recent.isEmpty()) {
            tvRecentPayments.text = "No recent payments"
        } else {
            tvRecentPayments.text = recent.take(20).joinToString("\n") { item ->
                "₹ ${PaymentStorage.formatAmount(item.amount)}  |  ${item.deviceName} (${item.appName})  •  ${item.time}"
            }
        }
    }
}
