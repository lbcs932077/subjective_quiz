package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.testfixture.*

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.ui.themeColorScheme
import com.yiqiu.subjectivequiz.ui.photoOverlayColor
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.*

@RunWith(AndroidJUnit4::class)
class ThemeRepositoryTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var repo: QuizRepository
    @Before fun setup() {
        context.getSharedPreferences("subjective_quiz_native_v13", Context.MODE_PRIVATE).edit().clear().commit()
        repo = QuizRepository(context)
    }
    private fun archive(root: JSONObject): Uri {
        val file = File.createTempFile("theme-", ".zip", context.cacheDir)
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json")); zip.write(root.toString().toByteArray()); zip.closeEntry()
        }
        return Uri.fromFile(file)
    }
    @Test fun themesPersistAndDoNotResetBackgroundOrSession() {
        repo.updateProfileBackground(ProfileBackground.Preset(BackgroundPreset.MINT))
        val bank = repo.fixtureBank("保留题库")
        repo.saveQuestion(bank.id, Question(prompt = QuestionContent.Markdown("题面"), answer = QuestionContent.Markdown("答案")))
        repo.startPractice(setOf(bank.id), 1, false)
        val session = repo.practiceSession
        THEME_PRESETS.forEach {
            repo.updateThemePreferences(ThemePreferences(it.seedColor))
            assertEquals(repo.themePreferences, QuizRepository(context).themePreferences)
            assertEquals(session, repo.practiceSession)
            assertEquals(ProfileBackground.Preset(BackgroundPreset.MINT), repo.profileBackground)
        }
        repo.updateThemePreferences(ThemePreferences())
        assertEquals(ProfileBackground.Preset(BackgroundPreset.MINT), repo.profileBackground)
    }
    @Test fun v12RoundTripIncludesOptionalTheme() {
        repo.updateThemePreferences(ThemePreferences.fromHex("#AABBCC"))
        val bytes = ByteArrayOutputStream().also(repo::exportBackup).toByteArray()
        ZipInputStream(bytes.inputStream()).use { zip ->
            zip.nextEntry
            val json = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
            assertEquals("subjective-v13", json.getString("format"))
            assertEquals("#AABBCC", json.getJSONObject("state").getJSONObject("theme_seed_color").getString("value"))
        }
        repo.updateThemePreferences(ThemePreferences())
        val file = File.createTempFile("theme-roundtrip", ".zip", context.cacheDir).apply { writeBytes(bytes) }
        repo.importBackup(Uri.fromFile(file))
        assertEquals(ThemePreferences.fromHex("#AABBCC"), QuizRepository(context).themePreferences)
    }
    @Test fun oldBackupsCannotReplaceTheme() {
        (2..6).forEach { version ->
            listOf<Any?>(null, JSONObject().put("seedColor", "#GG0123"), "broken").forEach { theme ->
                repo.updateThemePreferences(ThemePreferences.fromHex("#006D77"))
                val bank = QuizBank(name = "旧备份", questions = listOf(Question(prompt = QuestionContent.Markdown("保留题面"), answer = QuestionContent.Markdown("答案"))))
                val profile = JSONObject(); if (theme != null) profile.put("theme", theme)
                val root = JSONObject().put("format", "subjective-v$version").put("banks", JSONArray().put(QuestionJsonCodec.bankToJson(bank))).put("profile", profile)
                assertTrue(runCatching { repo.importBackup(archive(root)) }.isFailure)
                assertEquals(ThemePreferences.fromHex("#006D77"), repo.themePreferences)
            }
        }
    }
    @Test fun presetsAndExtremeSeedsHaveAccessibleTextRoles() {
        val seeds = THEME_PRESETS.map { it.seedColor } + listOf("#FFFFFF", "#000000", "#FFFF00", "#0000FF", "#FFCC99").map { parseThemeSeed(it)!! }
        seeds.forEach { seed -> listOf(false, true).forEach { dark ->
            val colors = themeColorScheme(seed, dark)
            listOf(colors.onPrimary to colors.primary, colors.onPrimaryContainer to colors.primaryContainer,
                colors.onSurface to colors.surface, colors.onBackground to colors.background,
                colors.primary to colors.surface, colors.onSurfaceVariant to colors.surfaceVariant).forEach { (fg, bg) ->
                val ratio = ColorUtils.calculateContrast(fg.toArgb(), bg.toArgb())
                assertTrue("$seed dark=$dark contrast=$ratio", ratio >= 4.5)
            }
        } }
    }
    @Test fun textOverPhotosKeepsContrastEvenOnBlackAndWhitePixels() {
        listOf(false, true).forEach { dark ->
            val colors = themeColorScheme(DEFAULT_THEME_SEED, dark)
            listOf(android.graphics.Color.BLACK, android.graphics.Color.WHITE, 0xFF32579E.toInt()).forEach { pixel ->
                val protectedPixel = ColorUtils.compositeColors(photoOverlayColor(dark), pixel)
                assertTrue(ColorUtils.calculateContrast(colors.onSurface.toArgb(), protectedPixel) >= 4.5)
            }
        }
    }
}
