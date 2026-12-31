package com.yiqiu.subjectivequiz.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yiqiu.subjectivequiz.model.DemoireMode
import com.yiqiu.subjectivequiz.model.ScanFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.OpenCVLoader
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class ImageProcessorTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun initOpenCv() {
            OpenCVLoader.initLocal()
        }
    }

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun documentBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(96, 96, 96))
        canvas.drawRect(60f, 80f, 840f, 1120f, Paint().apply { color = Color.WHITE })
        val line = Paint().apply { color = Color.BLACK; strokeWidth = 6f }
        var y = 180f
        while (y < 1060f) {
            canvas.drawLine(120f, y, 780f, y, line)
            y += 60f
        }
        return bitmap
    }

    private fun saveToCache(bitmap: Bitmap, name: String): File =
        File(context.cacheDir, name).also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Test
    fun detectsDocumentEdges() {
        val file = saveToCache(documentBitmap(), "doc-detect.png")
        val loaded = ImageProcessor.load(context, Uri.fromFile(file), 1600)
        val corners = ImageProcessor.detect(loaded)
        assertEquals(4, corners.size)
        val expected = listOf(
            60f / 900, 80f / 1200,
            840f / 900, 80f / 1200,
            840f / 900, 1120f / 1200,
            60f / 900, 1120f / 1200
        )
        corners.forEachIndexed { i, p ->
            assertEquals(expected[i * 2], p.x, 0.08f)
            assertEquals(expected[i * 2 + 1], p.y, 0.08f)
        }
    }

    @Test
    fun appliesEveryFilterAndRotationOnLocalFile() {
        val file = saveToCache(documentBitmap(), "doc-process.png")
        val uri = Uri.fromFile(file)
        val original = ImageProcessor.load(context, uri, 1600)
        val full = ImageProcessor.fullFrameNormalized()

        ScanFilter.entries.forEach { filter ->
            val image = ImageProcessor.processAndSave(context, uri, full, false, 0, filter)
            assertTrue("filter=$filter", File(image.localPath).isFile)
            assertTrue("filter=$filter", image.sizeBytes > 0)
            assertEquals(original.width, image.width ?: 0)
            assertEquals(original.height, image.height ?: 0)
            assertEquals(filter, image.scanFilter)
        }

        val rotated = ImageProcessor.processAndSave(context, uri, full, false, 1, ScanFilter.ORIGINAL)
        assertEquals(original.height, rotated.width ?: 0)
        assertEquals(original.width, rotated.height ?: 0)

        // Re-processing an already saved local file must work through the file:// source path.
        val reloaded = ImageProcessor.load(context, Uri.fromFile(File(rotated.localPath)), 1600)
        assertNotNull(reloaded)
        assertTrue(reloaded.width > 0 && reloaded.height > 0)
    }

    @Test
    fun untouchedImagesKeepTheirExactSourceBytes() {
        val opaque = saveToCache(documentBitmap(), "doc-opaque.png")
        val opaqueResult = ImageProcessor.processAndSave(context, Uri.fromFile(opaque), ImageProcessor.fullFrameNormalized(), false, 0, ScanFilter.ORIGINAL)
        assertArrayEquals(opaque.readBytes(), File(opaqueResult.localPath).readBytes())

        val transparentBitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.TRANSPARENT) }
        val transparent = saveToCache(transparentBitmap, "doc-transparent.png")
        val transparentResult = ImageProcessor.processAndSave(context, Uri.fromFile(transparent), ImageProcessor.fullFrameNormalized(), false, 0, ScanFilter.ORIGINAL)
        assertArrayEquals(transparent.readBytes(),File(transparentResult.localPath).readBytes())
    }

    @Test
    fun rectifiesScannedDocument() {
        val file = saveToCache(documentBitmap(), "doc-scan.png")
        val uri = Uri.fromFile(file)
        val loaded = ImageProcessor.load(context, uri, 1600)
        val corners = ImageProcessor.detect(loaded)
        val image = ImageProcessor.processAndSave(context, uri, corners, true, 0, ScanFilter.GRAYSCALE)
        assertTrue(File(image.localPath).isFile)
        val ratio = (image.width ?: 0).toFloat() / (image.height ?: 1)
        assertTrue("ratio=$ratio", abs(ratio - 780f / 1040f) < 0.12f)
    }

    @Test fun rectangleDragKeepsAxisAlignmentAndMinimumSize() {
        val original = CropBounds(0.2f, 0.25f, 0.8f, 0.75f)
        val corner = RectangleSelection.drag(original, CropHandle.TOP_LEFT, 0.1f, 0.1f)
        assertEquals(0.3f, corner.left, 0.001f)
        assertEquals(0.35f, corner.top, 0.001f)
        assertEquals(original.right, corner.right, 0.001f)
        assertTrue(ImageProcessor.validCorners(corner.corners()))
        val edge = RectangleSelection.drag(corner, CropHandle.RIGHT, -0.9f, 0f)
        assertTrue(edge.right - edge.left >= 0.06f - 0.001f)
        val moved = RectangleSelection.drag(original, CropHandle.MOVE, 0.5f, 0.5f)
        assertEquals(1f, moved.right, 0.001f)
        assertEquals(1f, moved.bottom, 0.001f)
        assertEquals(original.right - original.left, moved.right - moved.left, 0.001f)
        val rotated = ImageProcessor.rotate(original.corners())
        assertTrue(ImageProcessor.validCorners(rotated))
        assertEquals(original.bottom - original.top, rotated[1].x - rotated[0].x, 0.001f)
    }

    @Test fun normalRectangleCropAndRotationSaveSelectedPixels() {
        val uri = Uri.fromFile(saveToCache(documentBitmap(), "rect-crop.png"))
        val bounds = CropBounds(0.2f, 0.25f, 0.8f, 0.75f)
        val cropped = ImageProcessor.processAndSave(context, uri, bounds.corners(), false, 0, ScanFilter.BLACK_WHITE)
        assertEquals(540, cropped.width)
        assertEquals(600, cropped.height)
        assertEquals(ScanFilter.BLACK_WHITE, cropped.scanFilter)
        val rotatedBounds = ImageProcessor.rotate(bounds.corners())
        val rotated = ImageProcessor.processAndSave(context, uri, rotatedBounds, false, 1, ScanFilter.BLACK_WHITE)
        assertEquals(600, rotated.width)
        assertEquals(540, rotated.height)
    }

    @Test fun rotatingScanKeepsClockwiseCornerOrderAndRotatedAspectRatio() {
        val corners = ImageProcessor.rotate(ImageProcessor.fullFrameNormalized())
        assertEquals(ImageProcessor.fullFrameNormalized(), corners)
        val uri = Uri.fromFile(saveToCache(documentBitmap(), "rotate-scan.png"))
        val result = ImageProcessor.processAndSave(context, uri, corners, true, 1, ScanFilter.ORIGINAL)
        assertTrue(result.width!! > result.height!!)
    }

    @Test fun rejectsCrossedAndCollapsedScanCorners() {
        val full = ImageProcessor.fullFrameNormalized()
        assertTrue(ImageProcessor.validCorners(full))
        org.junit.Assert.assertFalse(ImageProcessor.validCorners(listOf(full[0], full[2], full[1], full[3])))
        org.junit.Assert.assertFalse(ImageProcessor.validCorners(List(4) { full[0] }))
    }
    @Test fun allNewImageKindsUseV13AndNeverModifyTheLegacyArea() {
        check(context.packageName.endsWith(".qa"))
        val legacy = File(context.filesDir, "v12/question_assets/image210-sentinel.bin").apply { parentFile!!.mkdirs(); writeText("legacy-image") }
        val before = legacy.readBytes()
        val source = Uri.fromFile(saveToCache(documentBitmap(), "namespace210.png"))
        val question = ImageProcessor.processAndSave(context, source, ImageProcessor.fullFrameNormalized(), false, 0, ScanFilter.ORIGINAL)
        val avatar = ImageProcessor.saveAvatar(context, source)
        val background = ImageProcessor.saveProfileBackground(context, source)
        listOf(question.localPath to com.yiqiu.subjectivequiz.state.StorageNames.ASSETS,
            avatar to com.yiqiu.subjectivequiz.state.StorageNames.PROFILE,
            background to com.yiqiu.subjectivequiz.state.StorageNames.BACKGROUND).forEach { (path, directory) ->
            assertEquals(File(context.filesDir, directory).canonicalFile, File(path).canonicalFile.parentFile)
            assertTrue(File(path).isFile)
        }
        assertTrue(before.contentEquals(legacy.readBytes()))
    }


    @Test fun savedBlackWhiteCropMatchesPreviewPixelsAndKeepsDiagramStrokes() {
        val source = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(source); canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = Color.rgb(130, 130, 130); strokeWidth = 18f; isAntiAlias = true }
        canvas.drawLine(400f, 800f, 2000f, 800f, paint)
        canvas.drawLine(900f, 400f, 900f, 1400f, paint)
        canvas.drawRect(1200f, 600f, 1500f, 900f, Paint(paint).apply { style = Paint.Style.STROKE; strokeWidth = 8f })
        val uri = Uri.fromFile(saveToCache(source, "faint-diagram.png")); source.recycle()
        val loaded = ImageProcessor.load(context, uri, ImageProcessor.WORKING_MAX_SIDE)
        val preview = ImageProcessor.applyScanFilter(loaded, ScanFilter.BLACK_WHITE)
        val bounds = CropBounds(.2f, .2f, .8f, .8f)
        val saved = ImageProcessor.savePrepared(context, uri, preview, bounds.corners(), false, ScanFilter.BLACK_WHITE)
        val actual = android.graphics.BitmapFactory.decodeFile(saved.localPath)
        val expected = Bitmap.createBitmap(preview, 480, 360, 1440, 1080)
        assertTrue("B&W output must use lossless encoding", saved.localPath.endsWith(".png"))
        assertTrue("Saved crop must contain the exact preview pixels", expected.sameAs(actual))
        assertTrue("Diagram line center must stay dark", Color.red(preview.getPixel(1300,800)) < 40)
        val reprocessed = ImageProcessor.processAndSave(context, uri, bounds.corners(), false, 0, ScanFilter.BLACK_WHITE)
        val second = android.graphics.BitmapFactory.decodeFile(reprocessed.localPath)
        assertTrue("Preview and direct processing use the same pixel pipeline", expected.sameAs(second))
        second.recycle(); actual.recycle(); expected.recycle(); preview.recycle(); loaded.recycle()
    }

    @Test fun screenDemoireReducesChromaAndPeriodicLumaMoireWhilePreservingTextAndRecipe() {
        val w = 640
        val h = 800
        val clean = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val corrupted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cleanPx = IntArray(w * h)
        val moirePx = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val base = 236
                cleanPx[y * w + x] = Color.rgb(base, base, base)
                val lumaRipple = (28.0 * kotlin.math.sin(2.0 * kotlin.math.PI * (x * 0.085 + y * 0.045))).toInt()
                val chromaR = (26.0 * kotlin.math.sin(2.0 * kotlin.math.PI * (x * 0.022 - y * 0.016))).toInt()
                val chromaG = (26.0 * kotlin.math.sin(2.0 * kotlin.math.PI * (x * 0.022 - y * 0.016) + 2.094)).toInt()
                val chromaB = (26.0 * kotlin.math.sin(2.0 * kotlin.math.PI * (x * 0.022 - y * 0.016) + 4.188)).toInt()
                moirePx[y * w + x] = Color.rgb(
                    (base + lumaRipple + chromaR).coerceIn(0, 255),
                    (base + lumaRipple + chromaG).coerceIn(0, 255),
                    (base + lumaRipple + chromaB).coerceIn(0, 255)
                )
            }
        }
        clean.setPixels(cleanPx, 0, w, 0, 0, w, h)
        corrupted.setPixels(moirePx, 0, w, 0, 0, w, h)

        val drawContent: (Bitmap) -> Unit = { bmp ->
            val c = Canvas(bmp)
            val textPaint = Paint().apply { color = Color.rgb(20, 24, 30); strokeWidth = 7f; isAntiAlias = true }
            for (y in 180..620 step 72) c.drawLine(90f, y.toFloat(), 540f, y.toFloat(), textPaint)
            val blueInk = Paint().apply { color = Color.rgb(30, 105, 220); strokeWidth = 10f; isAntiAlias = true }
            c.drawLine(90f, 680f, 540f, 680f, blueInk)
        }
        drawContent(clean)
        drawContent(corrupted)

        val stdOut = ScreenDemoire.apply(corrupted, DemoireMode.STANDARD)
        val strongOut = ScreenDemoire.apply(corrupted, DemoireMode.STRONG)

        fun backgroundRmse(bmp: Bitmap): Double {
            var sumSq = 0.0
            var count = 0
            // Measure on pure screen background region (y in 40..140, away from text lines)
            for (y in 40 until 140) {
                for (x in 40 until w - 40) {
                    val p = bmp.getPixel(x, y)
                    val c = clean.getPixel(x, y)
                    val dr = Color.red(p) - Color.red(c)
                    val dg = Color.green(p) - Color.green(c)
                    val db = Color.blue(p) - Color.blue(c)
                    sumSq += (dr * dr + dg * dg + db * db) / 3.0
                    count++
                }
            }
            return kotlin.math.sqrt(sumSq / count)
        }

        val rawErr = backgroundRmse(corrupted)
        val stdErr = backgroundRmse(stdOut)
        val strongErr = backgroundRmse(strongOut)
        assertTrue("Expected STANDARD ($stdErr) << raw ($rawErr)", stdErr < rawErr * 0.55)
        assertTrue("Expected STRONG ($strongErr) << raw ($rawErr)", strongErr < rawErr * 0.45)

        // Verify printed dark text stroke remains crisp & dark (high contrast)
        val strokePixel = strongOut.getPixel(300, 180)
        assertTrue("Text stroke must stay dark, got red=${Color.red(strokePixel)}", Color.red(strokePixel) < 80)

        // Verify vivid blue ink retains distinct blue channel dominance
        val inkPixel = stdOut.getPixel(300, 680)
        assertTrue("Blue ink should remain blue (B=${Color.blue(inkPixel)}, R=${Color.red(inkPixel)})",
            Color.blue(inkPixel) - Color.red(inkPixel) > 80)

        // Verify processAndSave + QuestionJsonCodec round-trip & non-untouched behavior
        val file = saveToCache(corrupted, "screen-moire-sample.png")
        val saved = ImageProcessor.processAndSave(
            context = context,
            uri = Uri.fromFile(file),
            corners = ImageProcessor.fullFrameNormalized(),
            scan = false,
            rotationQuarterTurns = 0,
            filter = ScanFilter.ORIGINAL,
            demoire = DemoireMode.STANDARD
        )
        assertTrue("Demoired image must be written as PNG (not skipped as untouched)", saved.localPath.endsWith(".png"))
        val recipe = org.json.JSONObject(requireNotNull(saved.editRecipe))
        assertEquals("STANDARD", recipe.getString("demoire"))
        val parsed = com.yiqiu.subjectivequiz.state.QuestionJsonCodec.parseImages(
            org.json.JSONArray().put(
                org.json.JSONObject()
                    .put("id", saved.id)
                    .put("localPath", saved.localPath)
                    .put("scanFilter", saved.scanFilter.name)
                    .put("editRecipe", saved.editRecipe)
            )
        )
        assertEquals(1, parsed.size)
        assertEquals(saved.editRecipe, parsed.single().editRecipe)

        clean.recycle(); corrupted.recycle(); stdOut.recycle(); strongOut.recycle()
    }

    @Test fun screenDemoireEliminatesCurvedConcentricMoireInColorAndBlackWhite() {
        val w = 720
        val h = 540
        val clean = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val corrupted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cleanPx = IntArray(w * h)
        val moirePx = IntArray(w * h)

        for (y in 0 until h) {
            val ny = (y - h * 0.56) / (h * 0.5)
            for (x in 0 until w) {
                val nx = (x - w * 0.48) / (w * 0.5)
                val base = (242.0 - 18.0 * (nx * nx * 0.35 + ny * ny * 0.35)).toInt().coerceIn(200, 248)
                cleanPx[y * w + x] = Color.rgb(base, base, base)

                // Curved concentric/hyperbolic optical perspective moiré (the pattern global FFT misses)
                val rCurved = kotlin.math.sqrt((nx * 1.15) * (nx * 1.15) + (ny * 0.85) * (ny * 0.85) + 0.04)
                val phaseMain = 2.0 * kotlin.math.PI * (12.0 * rCurved + 2.6 * nx * ny + 2.0 * ny)
                val phaseCross = 2.0 * kotlin.math.PI * (18.0 * (nx * 0.72 + ny * 0.69) + 3.5 * (nx * nx - 0.5 * ny * ny))
                val lumaWave = 16.0 * kotlin.math.sin(phaseMain) +
                    8.5 * kotlin.math.sin(2.0 * phaseMain + 0.4) +
                    6.5 * kotlin.math.sin(phaseCross)
                val cR = 11.0 * kotlin.math.sin(phaseMain * 0.55 + 0.8)
                val cG = 11.0 * kotlin.math.sin(phaseMain * 0.55 + 2.9)
                val cB = 11.0 * kotlin.math.sin(phaseMain * 0.55 + 5.0)
                moirePx[y * w + x] = Color.rgb(
                    (base + lumaWave + cR).toInt().coerceIn(0, 255),
                    (base + lumaWave + cG).toInt().coerceIn(0, 255),
                    (base + lumaWave + cB).toInt().coerceIn(0, 255)
                )
            }
        }
        clean.setPixels(cleanPx, 0, w, 0, 0, w, h)
        corrupted.setPixels(moirePx, 0, w, 0, 0, w, h)

        val drawNotes: (Bitmap) -> Unit = { bmp ->
            val c = Canvas(bmp)
            val box = Paint().apply { color = Color.rgb(24, 26, 30); style = Paint.Style.STROKE; strokeWidth = 4f; isAntiAlias = true }
            c.drawRect(160f, 60f, 560f, 108f, box)
            val text = Paint().apply { color = Color.rgb(22, 24, 28); textSize = 36f; isAntiAlias = true; strokeWidth = 3f }
            c.drawText("front  rear  (front+1)%MAXSIZE", 95f, 225f, text)
            c.drawText("enqueue: (rear+1)%MAXSIZE", 115f, 325f, text)
            val redInk = Paint().apply { color = Color.rgb(212, 34, 34); strokeWidth = 6f; isAntiAlias = true }
            c.drawLine(110f, 415f, 340f, 415f, redInk)
        }
        drawNotes(clean)
        drawNotes(corrupted)

        val colorOut = ImageProcessor.applyProcessing(corrupted, ScanFilter.ORIGINAL, DemoireMode.STRONG)
        val bwOff = ImageProcessor.applyProcessing(corrupted, ScanFilter.BLACK_WHITE, DemoireMode.OFF)
        val bwStrong = ImageProcessor.applyProcessing(corrupted, ScanFilter.BLACK_WHITE, DemoireMode.STRONG)
        val enhancedStrong = ImageProcessor.applyProcessing(corrupted, ScanFilter.ENHANCED, DemoireMode.STRONG)

        // 1. Color mode must strongly suppress curved concentric moiré in empty background band (y in 445..520)
        fun bgRmse(bmp: Bitmap): Double {
            var sumSq = 0.0
            var n = 0
            for (y in 445 until 520) {
                for (x in 40 until w - 40) {
                    val p = bmp.getPixel(x, y)
                    val c = clean.getPixel(x, y)
                    val dr = Color.red(p) - Color.red(c)
                    val dg = Color.green(p) - Color.green(c)
                    val db = Color.blue(p) - Color.blue(c)
                    sumSq += (dr * dr + dg * dg + db * db) / 3.0
                    n++
                }
            }
            return kotlin.math.sqrt(sumSq / n)
        }
        val rawErr = bgRmse(corrupted)
        val cleanErr = bgRmse(colorOut)
        assertTrue("Curved moiré color RMSE ($cleanErr) must be < 45% of raw ($rawErr)", cleanErr < rawErr * 0.45)

        // Red ink stroke must stay vivid red in Color mode
        val redPx = colorOut.getPixel(220, 415)
        assertTrue("Red ink should retain saturation (R=${Color.red(redPx)}, B=${Color.blue(redPx)})",
            Color.red(redPx) - Color.blue(redPx) > 90)

        // 2. B&W + Demoiré STRONG must eliminate curved moiré stipples in background (<0.5% black vs >10% raw)
        fun blackRatioInBg(bmp: Bitmap): Double {
            var dark = 0
            var n = 0
            for (y in 445 until 520) {
                for (x in 40 until w - 40) {
                    if (Color.red(bmp.getPixel(x, y)) < 128) dark++
                    n++
                }
            }
            return dark.toDouble() / n
        }
        val rawBwNoise = blackRatioInBg(bwOff)
        val cleanBwNoise = blackRatioInBg(bwStrong)
        assertTrue("Raw B&W should show heavy curved moiré noise ($rawBwNoise)", rawBwNoise > 0.10)
        assertTrue("Demoired B&W background noise ($cleanBwNoise) must be < 0.5%", cleanBwNoise < 0.005)

        // Diagram box stroke must stay solid black in B&W + Demoiré STRONG
        assertTrue("Diagram border must stay crisp black in B&W", Color.red(bwStrong.getPixel(360, 60)) < 40)
        assertEquals(w, enhancedStrong.width)
        assertEquals(h, enhancedStrong.height)

        clean.recycle(); corrupted.recycle(); colorOut.recycle(); bwOff.recycle(); bwStrong.recycle(); enhancedStrong.recycle()
    }
}
