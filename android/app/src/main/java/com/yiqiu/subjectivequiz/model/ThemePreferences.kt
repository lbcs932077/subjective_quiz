package com.yiqiu.subjectivequiz.model

const val DEFAULT_THEME_SEED: Int = -10006364 // #6750A4, opaque sRGB

data class ThemePreferences(val seedColor: Int = DEFAULT_THEME_SEED) {
    init { require(seedColor ushr 24 == 255) { "主题颜色必须是不透明的 RGB 颜色" } }
    val seedHex: String get() = "#%06X".format(seedColor and 0xFFFFFF)
    companion object {
        fun fromHex(value: String?): ThemePreferences = parseThemeSeed(value)?.let(::ThemePreferences) ?: ThemePreferences()
    }
}

fun parseThemeSeed(value: String?): Int? {
    val hex = value?.trim()?.removePrefix("#") ?: return null
    if (!hex.matches(Regex("[0-9a-fA-F]{6}"))) return null
    return hex.toInt(16) or (0xFF shl 24)
}

data class ThemePreset(val label: String, val seedColor: Int)
val THEME_PRESETS = listOf(
    ThemePreset("紫", DEFAULT_THEME_SEED), ThemePreset("靛蓝", 0xFF3F51B5.toInt()),
    ThemePreset("青蓝", 0xFF006D77.toInt()), ThemePreset("绿", 0xFF3F6B4F.toInt()),
    ThemePreset("暖橙", 0xFF9B5B30.toInt()), ThemePreset("莓红", 0xFF9C4158.toInt())
)
