package com.yiqiu.subjectivequiz.model

/** Display-only channel attenuation; never changes stored images or Markdown. */
data class EyeComfortPreferences(
    val enabled: Boolean = false,
    val warmth: Int = 50,
    val dimming: Int = 10
) {
    init { require(warmth in 0..100 && dimming in 0..30) }

    fun channelGains(): FloatArray {
        if (!enabled) return floatArrayOf(1f, 1f, 1f)
        val brightness = 1f - dimming / 100f
        val strength = warmth / 100f
        return floatArrayOf(brightness, brightness * (1f - .16f * strength), brightness * (1f - .72f * strength))
    }

    fun colorMatrix(): FloatArray {
        val gains = channelGains()
        return floatArrayOf(
            gains[0], 0f, 0f, 0f, 0f,
            0f, gains[1], 0f, 0f, 0f,
            0f, 0f, gains[2], 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    }
}
