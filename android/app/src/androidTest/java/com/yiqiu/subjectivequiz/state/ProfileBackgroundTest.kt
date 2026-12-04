package com.yiqiu.subjectivequiz.state

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yiqiu.subjectivequiz.image.ImageProcessor
import com.yiqiu.subjectivequiz.model.BackgroundPreset
import com.yiqiu.subjectivequiz.model.ProfileBackground
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class ProfileBackgroundTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var repo: QuizRepository

    @Before fun setup() {
        context.getSharedPreferences("subjective_quiz_native_v13", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "v13/profile_background").deleteRecursively()
        repo = QuizRepository(context)
    }

    private fun sourceImage(): Uri {
        val file = File.createTempFile("background-source", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(2500, 1000, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.rgb(112, 74, 190))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return Uri.fromFile(file)
    }

    @Test fun presetPersistsAndResetRemovesReplacedPrivateImage() {
        repo.updateProfileBackground(ProfileBackground.Preset(BackgroundPreset.MINT))
        assertEquals(ProfileBackground.Preset(BackgroundPreset.MINT), QuizRepository(context).profileBackground)
        val firstPath = ImageProcessor.saveProfileBackground(context, sourceImage())
        repo.updateProfileBackground(ProfileBackground.Image(firstPath))
        val saved = BitmapFactory.decodeFile(firstPath)
        assertNotNull(saved)
        assertTrue(maxOf(saved.width, saved.height) <= 1920)
        saved.recycle()
        val secondPath = ImageProcessor.saveProfileBackground(context, sourceImage())
        repo.updateProfileBackground(ProfileBackground.Image(secondPath))
        assertFalse(File(firstPath).exists())
        repo.updateProfileBackground(ProfileBackground.Default)
        assertFalse(File(secondPath).exists())
        assertEquals(ProfileBackground.Default, QuizRepository(context).profileBackground)
    }

    @Test fun v12ImageBackupRestoresIntoPrivateDirectory() {
        val image = ImageProcessor.saveProfileBackground(context, sourceImage())
        repo.updateProfileBackground(ProfileBackground.Image(image))
        val bytes = ByteArrayOutputStream().also(repo::exportBackup).toByteArray()
        ZipInputStream(bytes.inputStream()).use { zip ->
            val entry = zip.nextEntry
            assertEquals("backup.json", entry.name)
            val json = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
            assertEquals("subjective-v13", json.getString("format"))
            assertEquals("image", json.getJSONObject("state").getJSONObject("profile_background").getJSONObject("value").getString("type"))
        }
        repo.updateProfileBackground(ProfileBackground.Default)
        val archive = File.createTempFile("background-backup", ".zip", context.cacheDir).apply { writeBytes(bytes) }
        repo.importBackup(Uri.fromFile(archive))
        val restored = repo.profileBackground as ProfileBackground.Image
        assertTrue(File(restored.localPath).isFile)
        assertTrue(restored.localPath.contains("v13/question_assets"))
        assertEquals(restored, QuizRepository(context).profileBackground)
    }

    @Test fun oldBackupDoesNotReplaceCurrentBackground() {
        repo.updateProfileBackground(ProfileBackground.Preset(BackgroundPreset.DUSK))
        val archive = File.createTempFile("background-v4", ".zip", context.cacheDir)
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(JSONObject().put("format", "subjective-v4").put("banks", JSONArray()).toString().toByteArray())
            zip.closeEntry()
        }
        assertTrue(runCatching { repo.importBackup(Uri.fromFile(archive)) }.isFailure)
        assertEquals(ProfileBackground.Preset(BackgroundPreset.DUSK), repo.profileBackground)
        assertEquals(ProfileBackground.Preset(BackgroundPreset.DUSK), QuizRepository(context).profileBackground)
    }
}
