package com.yiqiu.subjectivequiz.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.docshot.cv.PostProcessFilter
import com.docshot.cv.applyFilter
import com.docshot.cv.applyScreenDemoireBW
import com.docshot.cv.applyScreenDemoireEnhanced
import com.docshot.cv.detectDocument
import com.docshot.cv.rectify
import com.yiqiu.subjectivequiz.state.StorageNames
import com.yiqiu.subjectivequiz.model.DemoireMode
import com.yiqiu.subjectivequiz.model.QuestionImage
import com.yiqiu.subjectivequiz.model.ScanFilter
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.ceil
import kotlin.math.roundToInt

data class NormalizedPoint(val x: Float, val y: Float)

object ImageProcessor {
    const val WORKING_MAX_SIDE = 2400
    fun load(context: Context, uri: Uri, maxSide: Int = 2400): Bitmap {
        require(maxSide > 0)
        val decoded = decode(context, uri, maxSide)
        return downscale(decoded, maxSide).also { if (it !== decoded) decoded.recycle() }
    }

    private fun decode(context: Context, uri: Uri, maxSide: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) {
            val source = if (uri.scheme == "file") {
                val file = uri.path?.let(::File) ?: error("无法读取本地图片：$uri")
                ImageDecoder.createSource(file)
            } else ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val largest = max(info.size.width, info.size.height)
                if (largest > maxSide) {
                    val scale = maxSide.toFloat() / largest
                    decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取图片" }
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > maxSide * 2L) options.inSampleSize *= 2
        return context.contentResolver.openInputStream(uri)!!.use { requireNotNull(BitmapFactory.decodeStream(it, null, options)) { "无法读取图片" } }
    }

    fun detect(bitmap: Bitmap): List<NormalizedPoint> = runCatching {
        val mat = Mat()
        Utils.bitmapToMat(bitmap, mat)
        try {
            (detectDocument(mat)?.corners ?: fullFrame(bitmap)).map {
                NormalizedPoint((it.x / bitmap.width).toFloat().coerceIn(0f, 1f), (it.y / bitmap.height).toFloat().coerceIn(0f, 1f))
            }
        } finally { mat.release() }
    }.getOrElse { fullFrameNormalized() }

    fun fullFrameNormalized() = listOf(NormalizedPoint(0f, 0f), NormalizedPoint(1f, 0f), NormalizedPoint(1f, 1f), NormalizedPoint(0f, 1f))

    fun rotate(points: List<NormalizedPoint>): List<NormalizedPoint> {
        require(points.size == 4)
        val rotated = points.map { NormalizedPoint(1f - it.y, it.x) }
        // Rectifier requires TL, TR, BR, BL even after rotating the source bitmap.
        return listOf(rotated[3], rotated[0], rotated[1], rotated[2])
    }

    fun validCorners(points: List<NormalizedPoint>): Boolean {
        if (points.size != 4 || points.any { !it.x.isFinite() || !it.y.isFinite() || it.x !in 0f..1f || it.y !in 0f..1f }) return false
        return points.indices.all { i ->
            val a = points[i]; val b = points[(i + 1) % 4]; val c = points[(i + 2) % 4]
            (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) > 0.00001f
        }
    }

    /** Shared by the live preview and the final save so both always look the same. */
    fun applyScanFilter(source: Bitmap, filter: ScanFilter): Bitmap = when (filter) {
        ScanFilter.ORIGINAL -> source
        ScanFilter.ENHANCED -> {
            val corrected = applyFilter(source, PostProcessFilter.COLOR_CORRECT)
            val contrasted = applyFilter(corrected, PostProcessFilter.CONTRAST)
            corrected.recycle()
            contrasted
        }
        ScanFilter.GRAYSCALE -> grayscale(source)
        ScanFilter.BLACK_WHITE -> applyFilter(source, PostProcessFilter.BLACK_WHITE)
    }

    /**
     * Runs optional screen-demoiré before document scan filtering.
     * When demoiré is enabled, B&W uses morphological background normalization + Sauvola thresholding
     * (and skips pre-threshold sharpening) so faint curved moiré waves never bake into black speckles.
     */
    fun applyProcessing(source: Bitmap, filter: ScanFilter, demoire: DemoireMode = DemoireMode.OFF): Bitmap {
        if (demoire == DemoireMode.OFF) return applyScanFilter(source, filter)
        val sharpenStrokes = filter != ScanFilter.BLACK_WHITE
        val demoired = ScreenDemoire.apply(source, demoire, sharpenStrokes = sharpenStrokes)
        val filtered = try {
            when (filter) {
                ScanFilter.ORIGINAL -> demoired
                ScanFilter.ENHANCED -> applyScreenDemoireEnhanced(demoired)
                ScanFilter.GRAYSCALE -> grayscale(demoired)
                ScanFilter.BLACK_WHITE -> applyScreenDemoireBW(demoired, strong = demoire == DemoireMode.STRONG)
            }
        } catch (e: Exception) {
            if (demoired !== source) demoired.recycle()
            throw e
        }
        if (demoired !== source && demoired !== filtered) demoired.recycle()
        return filtered
    }

    fun processAndSave(
        context: Context,
        uri: Uri,
        corners: List<NormalizedPoint>,
        scan: Boolean,
        rotationQuarterTurns: Int,
        filter: ScanFilter,
        demoire: DemoireMode = DemoireMode.OFF
    ): QuestionImage {
        require(!scan || validCorners(corners)) { "请将四角调整为不交叉的四边形" }
        var bitmap = load(context, uri, WORKING_MAX_SIDE)
        val turns = (rotationQuarterTurns % 4 + 4) % 4
        if (turns != 0) {
            val matrix = android.graphics.Matrix().apply { postRotate(90f * turns) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            bitmap = rotated
        }
        val filtered = applyProcessing(bitmap, filter, demoire)
        if (filtered !== bitmap) bitmap.recycle()
        val recipe = org.json.JSONObject()
            .put("rotation", turns)
            .put("scan", scan)
            .put("filter", filter.name)
            .put("demoire", demoire.name)
            .put("corners", org.json.JSONArray().apply { corners.forEach { put(org.json.JSONObject().put("x", it.x).put("y", it.y)) } })
            .toString()
        return try { savePrepared(context, uri, filtered, corners, scan, filter, editRecipe = recipe, demoire = demoire) } finally { filtered.recycle() }
    }

    /** Saves exactly the preview pixels; geometry never runs the document filter a second time. */
    fun savePrepared(context: Context, uri: Uri, prepared: Bitmap, corners: List<NormalizedPoint>, scan: Boolean, filter: ScanFilter, originalPath:String?=null, editRecipe:String?=null,retainOriginal:Boolean=true, demoire: DemoireMode = DemoireMode.OFF): QuestionImage {
        require(validCorners(corners)) { "请将四角调整为不交叉的四边形" }
        var bitmap = prepared.copy(Bitmap.Config.ARGB_8888, false)
        try {
        if (scan) {
            val src = Mat()
            Utils.bitmapToMat(bitmap, src)
            val pts = corners.map {
                Point((it.x * bitmap.width).coerceIn(0f, bitmap.width - 1f).toDouble(), (it.y * bitmap.height).coerceIn(0f, bitmap.height - 1f).toDouble())
            }
            val warped = runCatching { rectify(src, pts) }.getOrNull()
            src.release()
            check(warped != null) { "裁剪失败，请重新调整裁剪框" }
            if (warped != null) {
                val rectified = Bitmap.createBitmap(warped.cols(), warped.rows(), Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(warped, rectified)
                warped.release()
                bitmap.recycle()
                bitmap = rectified
            }
        } else {
            val bounds = RectangleSelection.from(corners)
            if (bounds.left > 0f || bounds.top > 0f || bounds.right < 1f || bounds.bottom < 1f) {
                val left = (bounds.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                val top = (bounds.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
                val right = ceil(bounds.right * bitmap.width).toInt().coerceIn(left + 1, bitmap.width)
                val bottom = ceil(bounds.bottom * bitmap.height).toInt().coerceIn(top + 1, bitmap.height)
                val cropped = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
                if (cropped !== bitmap) bitmap.recycle()
                bitmap = cropped
            }
        }
        val id = UUID.randomUUID().toString()
        val dir=File(context.filesDir,StorageNames.ASSETS).apply {mkdirs()}
        val original=originalPath?.let(::File)?.takeIf {it.isFile} ?: dir.resolve("$id-source").also { target ->
            try {context.contentResolver.openInputStream(uri)!!.use {input -> target.outputStream().use {out ->
                val buffer=ByteArray(65536);var total=0L
                while(true){val n=input.read(buffer);if(n<0)break;total+=n;require(total<=128L*1024*1024){"原图超过备份单文件上限"};out.write(buffer,0,n)}
            }}}catch(e:Exception){target.delete();throw e}
        }
        val untouched=!scan && filter==ScanFilter.ORIGINAL && demoire==DemoireMode.OFF && editRecipe?.let {val r=org.json.JSONObject(it); r.optInt("rotation")==0 && DemoireMode.fromNameOrDefault(r.optString("demoire"))==DemoireMode.OFF}!=false && corners==fullFrameNormalized()
        val file=if(untouched) original else dir.resolve("$id.png").also {f -> f.outputStream().use {check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)){"图片保存失败"}}}
        return QuestionImage(id = id, localPath = file.absolutePath, sourceName = displayName(context, uri), width = if(untouched)BitmapFactory.Options().apply{inJustDecodeBounds=true;BitmapFactory.decodeFile(file.path,this)}.outWidth else bitmap.width, height = if(untouched)BitmapFactory.Options().apply{inJustDecodeBounds=true;BitmapFactory.decodeFile(file.path,this)}.outHeight else bitmap.height, sizeBytes = file.length(), originalPath=if(retainOriginal)original.path else null,editRecipe=editRecipe,scanFilter = filter)
        } finally { bitmap.recycle() }
    }

    /** Saves a gallery image as the profile avatar (downscaled, private directory). */
    fun saveAvatar(context: Context, uri: Uri): String {
        var bitmap = load(context, uri, 512)
        val transparent = hasTransparency(bitmap)
        val id = UUID.randomUUID().toString()
        val file = File(context.filesDir, StorageNames.PROFILE).apply { mkdirs() }.resolve("$id.${if (transparent) "png" else "webp"}")
        file.outputStream().use { out ->
            val format = if (transparent) Bitmap.CompressFormat.PNG else if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            bitmap.compress(format, 90, out)
        }
        bitmap.recycle()
        return file.absolutePath
    }

    /** A bounded, private copy of a selected background; never writes to MediaStore. */
    fun saveProfileBackground(context: Context, uri: Uri): String {
        val bitmap = load(context, uri, 1920)
        val transparent = hasTransparency(bitmap)
        val dir = File(context.filesDir, StorageNames.BACKGROUND).apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.${if (transparent) "png" else "webp"}")
        try {
            file.outputStream().use { out ->
                val format = if (transparent) Bitmap.CompressFormat.PNG else if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                check(bitmap.compress(format, 88, out)) { "背景图片保存失败" }
            }
            return file.absolutePath
        } catch (error: Exception) {
            file.delete()
            throw error
        } finally { bitmap.recycle() }
    }

    private fun hasTransparency(bitmap: Bitmap): Boolean {
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            for (pixel in row) if (pixel ushr 24 != 0xFF) return true
        }
        return false
    }

    private fun grayscale(source: Bitmap): Bitmap {
        val rgba = Mat(); Utils.bitmapToMat(source, rgba)
        val gray = Mat(); Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY); rgba.release()
        return Bitmap.createBitmap(gray.cols(), gray.rows(), Bitmap.Config.ARGB_8888).also { Utils.matToBitmap(gray, it); gray.release() }
    }

    private fun downscale(source: Bitmap, maxSide: Int): Bitmap {
        val largest = max(source.width, source.height)
        if (largest <= maxSide) return source
        val scale = maxSide.toFloat() / largest
        return Bitmap.createScaledBitmap(source, (source.width * scale).roundToInt().coerceAtLeast(1), (source.height * scale).roundToInt().coerceAtLeast(1), true)
    }

    private fun fullFrame(bitmap: Bitmap) = listOf(Point(0.0, 0.0), Point(bitmap.width - 1.0, 0.0), Point(bitmap.width - 1.0, bitmap.height - 1.0), Point(0.0, bitmap.height - 1.0))

    private fun displayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) return it.getString(0)
            }
        }
        return uri.lastPathSegment.orEmpty()
    }
}
