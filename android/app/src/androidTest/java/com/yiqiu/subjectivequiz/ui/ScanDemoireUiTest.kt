package com.yiqiu.subjectivequiz.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.MainActivity
import com.yiqiu.subjectivequiz.model.QuestionImage
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class ScanDemoireUiTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun writeMoirePhoto(name: String): File {
        val w = 480
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val lumaWave = (22.0 * sin(2.0 * PI * (x * 0.08 + y * 0.05))).toInt()
                val chromaR = (24.0 * sin(2.0 * PI * (x * 0.025 - y * 0.018))).toInt()
                val chromaG = (24.0 * sin(2.0 * PI * (x * 0.025 - y * 0.018) + 2.1)).toInt()
                val chromaB = (24.0 * sin(2.0 * PI * (x * 0.025 - y * 0.018) + 4.2)).toInt()
                val r = (232 + lumaWave + chromaR).coerceIn(0, 255)
                val g = (232 + lumaWave + chromaG).coerceIn(0, 255)
                val b = (232 + lumaWave + chromaB).coerceIn(0, 255)
                pixels[y * w + x] = Color.rgb(r, g, b)
            }
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        val canvas = Canvas(bmp)
        val p = Paint().apply { color = Color.rgb(24, 28, 36); strokeWidth = 5f }
        for (y in 120..520 step 56) canvas.drawLine(60f, y.toFloat(), 400f, y.toFloat(), p)
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return file
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node != null) {
                node.refresh()
                result += node
                for (i in 0 until node.childCount) walk(node.getChild(i))
            }
        }
        walk(instrumentation.uiAutomation.rootInActiveWindow)
        return result
    }

    private fun visible(label: String) = nodes().any {
        it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
    }

    private fun scrollToLabel(label: String) {
        if (visible(label)) return
        for (action in listOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            repeat(10) {
                if (!visible(label)) {
                    nodes().filter { it.isVisibleToUser && it.isScrollable }.forEach { it.performAction(action) }
                    instrumentation.waitForIdleSync()
                    SystemClock.sleep(100)
                }
            }
            if (visible(label)) return
        }
    }

    private fun await(label: String) {
        val end = SystemClock.uptimeMillis() + 15000
        do {
            instrumentation.waitForIdleSync()
            if (visible(label)) return
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < end)
        error("Timed out waiting for '$label'; visible=" + nodes().filter { it.isVisibleToUser }.map { "${it.text}/${it.contentDescription}" })
    }

    private fun click(label: String) {
        scrollToLabel(label)
        await(label)
        var target = nodes().first { it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label) }
        while (!target.isClickable) target = target.parent ?: error("Cannot click $label")
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync()
        SystemClock.sleep(250)
    }

    @Test
    fun scanScreenSupportsDemoireModesCompareToggleAndRecipePersistence() {
        val file = writeMoirePhoto("scan_demoire_ui.png")
        var completed: QuestionImage? = null
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        AppTheme {
                            ScanScreen(
                                uri = Uri.fromFile(file),
                                onCancel = {},
                                onComplete = { completed = it }
                            )
                        }
                    }
                }
                await("拍屏去摩尔纹")
                scrollToLabel("强力")
                await("关闭")
                await("标准")
                await("强力")

                click("标准")
                await("已开启 · 标准")
                scrollToLabel("对比原图")
                click("对比原图")
                await("原图预览中")
                click("原图预览中")
                await("对比原图")

                click("强力")
                await("已开启 · 强力")
                await("确认使用")
                click("确认使用")

                val end = SystemClock.uptimeMillis() + 10000
                while (completed == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(80)
                assertNotNull(completed)
                val recipe = JSONObject(requireNotNull(completed!!.editRecipe))
                assertEquals("STRONG", recipe.getString("demoire"))
                assertTrue(File(completed!!.localPath).isFile)
            }
        } finally {
            file.delete()
        }
    }
}
