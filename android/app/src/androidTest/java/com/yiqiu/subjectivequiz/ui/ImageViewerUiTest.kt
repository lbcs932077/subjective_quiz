package com.yiqiu.subjectivequiz.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.MainActivity
import com.yiqiu.subjectivequiz.model.QuestionImage
import com.yiqiu.subjectivequiz.model.ScanFilter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class ImageViewerUiTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun writeSamplePng(name: String, width: Int, height: Int, color: Int): File {
        val file = File(context.cacheDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(color)
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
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

    private fun visibleContaining(fragment: String) = nodes().any {
        it.isVisibleToUser && (it.text?.toString()?.contains(fragment) == true || it.contentDescription?.toString()?.contains(fragment) == true)
    }

    private fun dismissImmersiveClingIfPresent() {
        val cling = nodes().firstOrNull {
            it.isVisibleToUser && it.text?.toString() in setOf("Got it", "知道了", "OK")
        } ?: return
        var target: AccessibilityNodeInfo? = cling
        while (target != null && !target.isClickable) target = target.parent
        target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        instrumentation.waitForIdleSync()
        SystemClock.sleep(150)
    }

    private fun await(label: String) {
        val end = SystemClock.uptimeMillis() + 12000
        do {
            instrumentation.waitForIdleSync()
            if (visible(label)) return
            dismissImmersiveClingIfPresent()
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < end)
        error("Timed out waiting for '$label'; visible=" + nodes().filter { it.isVisibleToUser }.map { "${it.text}/${it.contentDescription}" })
    }

    private fun awaitGone(label: String) {
        val end = SystemClock.uptimeMillis() + 8000
        do {
            instrumentation.waitForIdleSync()
            if (!visible(label)) return
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < end)
        error("Expected '$label' to hide")
    }

    private fun click(label: String) {
        await(label)
        var target = nodes().first { it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label) }
        while (!target.isClickable) target = target.parent ?: error("Cannot click $label")
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync()
        SystemClock.sleep(220)
    }

    @Test
    fun immersiveImageViewerSupportsGalleryControlsRotationSourceSwitchAndClose() {
        val scan1 = writeSamplePng("viewer_scan_1.png", 960, 1280, Color.rgb(245, 243, 238))
        val orig1 = writeSamplePng("viewer_orig_1.png", 1200, 1600, Color.rgb(220, 226, 232))
        val scan2 = writeSamplePng("viewer_scan_2.png", 800, 1000, Color.rgb(235, 240, 245))
        val img1 = QuestionImage(
            id = "img-1",
            localPath = scan1.absolutePath,
            sourceName = "高数第1题.png",
            width = 960,
            height = 1280,
            sizeBytes = scan1.length(),
            order = 0,
            originalPath = orig1.absolutePath,
            scanFilter = ScanFilter.ENHANCED
        )
        val img2 = QuestionImage(
            id = "img-2",
            localPath = scan2.absolutePath,
            sourceName = "高数第2题.png",
            width = 800,
            height = 1000,
            sizeBytes = scan2.length(),
            order = 1,
            scanFilter = ScanFilter.ORIGINAL
        )
        ImageSources.rememberGallery(listOf(img1, img2))
        var closed = false

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        AppTheme {
                            OriginalImageViewer(path = scan1.absolutePath, onClose = { closed = true })
                        }
                    }
                }
                await("关闭图片")
                await("1 / 2")
                await("图片信息")
                await("适屏")
                await("1:1")
                await("旋转")
                await("扫描件")
                await("原图")

                // Toggle image metadata overlay
                click("图片信息")
                await("高数第1题.png")
                assertTrue(visibleContaining("960 × 1280"))

                // Switch from scan to original photo
                click("原图")
                SystemClock.sleep(250)
                assertTrue(visibleContaining("1200 × 1600"))
                click("扫描件")
                SystemClock.sleep(200)

                // Rotate 90 degrees clockwise
                click("旋转")
                await("90°")
                click("90°")
                await("180°")

                // Close cleanly
                click("关闭图片")
                val end = SystemClock.uptimeMillis() + 5000
                while (!closed && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
                assertTrue(closed)
            }
        } finally {
            scan1.delete(); orig1.delete(); scan2.delete()
        }
    }
}
