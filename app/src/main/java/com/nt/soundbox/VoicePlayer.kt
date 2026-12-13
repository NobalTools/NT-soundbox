package com.nt.soundbox

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class VoiceOption(
    val id: String,
    val label: String,
    val isFemale: Boolean
)

object VoicePlayer {

    val FEMALE_VOICES = listOf(
        VoiceOption("ishita_hi_numbers", "Ishita (Numbers)", true),
        VoiceOption("simran_hi_sales", "Simran (Sales)", true)
    )

    val MALE_VOICES = listOf(
        VoiceOption("aditya_hi_conversational", "Aditya (Conversational)", false),
        VoiceOption("aryaman_hi_ads", "Aryaman (Ads)", false),
        VoiceOption("girish_en_devotional", "Girish (EN Devotional)", false),
        VoiceOption("girish_hi_devotional", "Girish (HI Devotional)", false),
        VoiceOption("kabir_hi_conversational", "Kabir (Conversational)", false),
        VoiceOption("mahesh_hi_documentary", "Mahesh (Documentary)", false),
        VoiceOption("ratan_hi_customer_expressive", "Ratan (Customer)", false),
        VoiceOption("ratan_hi_social", "Ratan (Social)", false),
        VoiceOption("sunny_hi_ads", "Sunny (Ads)", false),
        VoiceOption("sunny_hi_reels", "Sunny (Reels)", false)
    )

    val ALL_VOICES = FEMALE_VOICES + MALE_VOICES

    private val executor = Executors.newSingleThreadExecutor()

    fun isFemaleVoice(voiceId: String): Boolean =
        FEMALE_VOICES.any { it.id == voiceId }

    fun announce(context: Context, amount: Double, deviceName: String) {
        val rupees = amount.toLong()
        if (rupees <= 0L || rupees > 99_99_999L) return

        val appCtx = context.applicationContext
        val voiceId = PaymentStorage.getVoiceId(appCtx)
        val clips = mutableListOf<String>()

        // 1. Ting-Tong Chime
        clips.add("voices/chime.mp3")

        // 2. QR / Person Name
        val lower = deviceName.lowercase(Locale.US)
        val nameClip = when {
            lower.contains("kalpesh") -> "voices/$voiceId/name_kalpesh.mp3"
            lower.contains("rohit") -> "voices/$voiceId/name_rohit.mp3"
            lower.contains("nobal") || lower.contains("nobel") -> "voices/$voiceId/name_nobal_tools.mp3"
            lower.contains("mahesh") -> "voices/$voiceId/name_mahesh.mp3"
            else -> null
        }
        if (nameClip != null) {
            clips.add(nameClip)
        }

        // 3. Amount Breakdown (Indian Number System)
        val lakhs = (rupees / 100_000L).toInt()
        if (lakhs in 1..99) {
            clips.add("voices/$voiceId/n_$lakhs.mp3")
            clips.add("voices/$voiceId/lakh.mp3")
        }

        val afterLakh = (rupees % 100_000L).toInt()
        val thousands = afterLakh / 1000
        if (thousands in 1..99) {
            clips.add("voices/$voiceId/n_$thousands.mp3")
            clips.add("voices/$voiceId/hazaar.mp3")
        }

        val afterThousand = afterLakh % 1000
        val hundreds = afterThousand / 100
        if (hundreds in 1..9) {
            clips.add("voices/$voiceId/n_$hundreds.mp3")
            clips.add("voices/$voiceId/sau.mp3")
        }

        val tensUnits = afterThousand % 100
        if (tensUnits in 1..99) {
            clips.add("voices/$voiceId/n_$tensUnits.mp3")
        }

        // 4. "रुपये प्राप्त हुए"
        clips.add("voices/$voiceId/received.mp3")

        executor.execute {
            for (path in clips) {
                playAssetSync(appCtx, path)
            }
        }
    }

    private fun playAssetSync(context: Context, assetPath: String) {
        var mp: MediaPlayer? = null
        try {
            val afd = context.assets.openFd(assetPath)
            val latch = CountDownLatch(1)
            mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setOnCompletionListener { latch.countDown() }
                setOnErrorListener { _, _, _ ->
                    latch.countDown()
                    true
                }
                prepare()
                start()
            }
            latch.await(5, TimeUnit.SECONDS)
        } catch (_: Exception) {
        } finally {
            try {
                mp?.stop()
            } catch (_: Exception) {
            }
            try {
                mp?.release()
            } catch (_: Exception) {
            }
        }
    }
}
