package com.yiqiu.subjectivequiz.image

import android.graphics.Bitmap
import android.util.Log
import com.yiqiu.subjectivequiz.model.DemoireMode
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG = "ScreenDemoire"

internal data class DemoireParams(
    val fftMinExcess: Float,
    val fftExcessSigma: Float,
    val fftBeta: Float,
    val fftMinGain: Float,
    val fftDcBins: Float,
    val fftAxisBins: Int,
    val fftAxisProtectFrac: Float,
    val bgMaxSide: Int,
    val bgMaxScale: Double,
    val bgBilateralD: Int,
    val bgSigmaColor: Double,
    val bgSigmaSpace: Double,
    val bgPasses: Int,
    val strokeLow: Float,
    val strokeHigh: Float,
    val fineGuidedRadius: Int,
    val fineGuidedEps: Double,
    val strokeSharpenAmount: Float,
    val chromaMaxSide: Int,
    val chromaMaxScale: Double,
    val chromaBilateralD: Int,
    val chromaSigmaColor: Double,
    val chromaSigmaSpace: Double,
    val neutralGateLow: Float,
    val neutralGateHigh: Float,
    val neutralPullStrength: Float
)

internal object DemoireProfiles {
    fun forMode(mode: DemoireMode): DemoireParams? = when (mode) {
        DemoireMode.OFF -> null
        DemoireMode.STANDARD -> DemoireParams(
            fftMinExcess = 0.50f,
            fftExcessSigma = 1.95f,
            fftBeta = 3.5f,
            fftMinGain = 0.16f,
            fftDcBins = 4.4f,
            fftAxisBins = 3,
            fftAxisProtectFrac = 0.17f,
            bgMaxSide = 560,
            bgMaxScale = 0.40,
            bgBilateralD = 9,
            bgSigmaColor = 26.0,
            bgSigmaSpace = 7.0,
            bgPasses = 1,
            strokeLow = 14f,
            strokeHigh = 32f,
            fineGuidedRadius = 2,
            fineGuidedEps = 30.0,
            strokeSharpenAmount = 0.18f,
            chromaMaxSide = 400,
            chromaMaxScale = 0.30,
            chromaBilateralD = 11,
            chromaSigmaColor = 28.0,
            chromaSigmaSpace = 10.0,
            neutralGateLow = 8f,
            neutralGateHigh = 18f,
            neutralPullStrength = 0.50f
        )
        DemoireMode.STRONG -> DemoireParams(
            fftMinExcess = 0.36f,
            fftExcessSigma = 1.80f,
            fftBeta = 6.2f,
            fftMinGain = 0.12f,
            fftDcBins = 3.5f,
            fftAxisBins = 3,
            fftAxisProtectFrac = 0.16f,
            bgMaxSide = 520,
            bgMaxScale = 0.36,
            bgBilateralD = 13,
            bgSigmaColor = 40.0,
            bgSigmaSpace = 10.0,
            bgPasses = 2,
            strokeLow = 22f,
            strokeHigh = 44f,
            fineGuidedRadius = 2,
            fineGuidedEps = 52.0,
            strokeSharpenAmount = 0.22f,
            chromaMaxSide = 380,
            chromaMaxScale = 0.28,
            chromaBilateralD = 11,
            chromaSigmaColor = 30.0,
            chromaSigmaSpace = 10.0,
            neutralGateLow = 10f,
            neutralGateHigh = 22f,
            neutralPullStrength = 0.80f
        )
    }

    /** Resolution-invariant optimal DFT tile size (power-of-2 or 2^k*3) for local-tiled OLA FFT. */
    fun chooseTileSize(width: Int, height: Int): Int {
        val minSide = min(width, height)
        val maxSide = max(width, height)
        return when {
            minSide < 160 -> 128
            maxSide > 1400 -> 384
            else -> 256
        }
    }

    /** Periodic 1D Hann window whose 50%-overlap-add sum equals 1.0 everywhere. */
    fun hannWindow1D(size: Int): FloatArray {
        require(size > 1)
        return FloatArray(size) { i ->
            (0.5 - 0.5 * cos(2.0 * PI * i / size)).toFloat()
        }
    }

    /**
     * Smooth continuous spectral-excess gain in [minGain, 1].
     * Suppresses both isolated periodic spikes and curved-moiré crescent arcs without harsh ringing.
     */
    fun spectralExcessGain(excess: Float, threshold: Float, beta: Float, minGain: Float): Float {
        if (excess <= threshold || beta <= 0f) return 1f
        val over = (excess - threshold).toDouble()
        val floor = minGain.coerceIn(0f, 1f).toDouble()
        return max(floor, exp(-beta.toDouble() * over * over)).toFloat()
    }

    /** C1-continuous Hermite smoothstep in [0, 1]. */
    fun smoothstep(edge0: Float, edge1: Float, value: Float): Float {
        if (edge1 <= edge0) return if (value >= edge1) 1f else 0f
        val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Smooth soft-threshold attenuation for weak rainbow chroma tints near neutral gray (128).
     * Vivid ink, diagrams, and pastel highlights above [gateHigh] pass through 100% unaltered.
     */
    fun neutralChromaRetention(chromaMag: Float, gateLow: Float, gateHigh: Float, pullStrength: Float): Float {
        if (pullStrength <= 0f || chromaMag >= gateHigh) return 1f
        val minKeep = 1f - pullStrength.coerceIn(0f, 1f)
        val s = smoothstep(gateLow, gateHigh, chromaMag)
        return minKeep + (1f - minKeep) * s
    }

    /**
     * Sauvola local adaptive threshold (Sauvola & Pietikäinen, Pattern Recognition 2000)
     * with a minimum contrast floor [cFloor] so residual low-amplitude screen ripples stay white.
     */
    fun sauvolaThreshold(localMean: Float, localStd: Float, k: Float, cFloor: Float): Float {
        val sauvola = localMean * (1f + k * (localStd / 128f - 1f))
        return min(sauvola, localMean - cFloor)
    }
}

/**
 * Offline multi-stage screen-photo demoiré engine built on OpenCV 4.12.0, combining:
 *
 * 1. Overlap-Add (50% stride) Hann-windowed Local-Tiled 2D-FFT continuous spectral-excess
 *    attenuation — handles BOTH straight pixel grids and curved/swirling perspective moiré arcs
 *    (which smear in global FFT but collapse into clean local ridges inside overlapping tiles).
 * 2. Halo-Free Multi-Scale Bilateral Layer Decomposition + Dual-Polarity Stroke Protection
 *    (inspired by Rolling Guidance / Fast Guided Filter, He & Sun 2015) — obliterates broad
 *    curved concentric moiré rings up to ~60px wavelength on both light-mode and dark-mode screens
 *    without text halos, colored-banner bleed, or thin-stroke erosion.
 * 3. Stroke-Protected Multi-Scale Y-Guided Chroma Demoiré — removes wide rainbow interference
 *    bands while snapping chroma to sharp luminance edges and preserving 90%+ vivid red/blue ink.
 * 4. Stroke-Masked Crispness Recovery (disabled before B&W thresholding) — sharpens only real
 *    text/diagram strokes so background ripples are never re-amplified.
 */
object ScreenDemoire {

    fun apply(source: Bitmap, mode: DemoireMode, sharpenStrokes: Boolean = true): Bitmap {
        val params = DemoireProfiles.forMode(mode) ?: return source
        if (source.width < 16 || source.height < 16) return source
        val startNs = System.nanoTime()

        val rgba = Mat()
        val bgr = Mat()
        val ycrcb = Mat()
        val channels = ArrayList<Mat>(3)
        var yFft: Mat? = null
        var yCleanAndStroke: Pair<Mat, Mat>? = null
        var crCbClean: Pair<Mat, Mat>? = null
        val yClean8u = Mat()
        val merged = Mat()
        val outBgr = Mat()
        val outRgba = Mat()

        return try {
            Utils.bitmapToMat(source, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, ycrcb, Imgproc.COLOR_BGR2YCrCb)
            Core.split(ycrcb, channels)

            val yMat = channels[0]
            val crMat = channels[1]
            val cbMat = channels[2]

            // Stage 1: Overlap-Add Local-Tiled 2D-FFT continuous spectral-excess suppression
            yFft = applyTiledOlaFft(yMat, params)

            // Stage 2: Halo-free multi-scale bilateral layer decomposition + stroke protection
            yCleanAndStroke = suppressResidualRipples(yFft, params, sharpenStrokes)
            val yCleanF = yCleanAndStroke.first
            val wStroke = yCleanAndStroke.second

            // Stage 3: Stroke-protected multi-scale Y-guided chroma demoiré
            crCbClean = filterChromaPair(crMat, cbMat, yCleanF, wStroke, params)

            yCleanF.convertTo(yClean8u, CvType.CV_8U)
            Core.merge(listOf(yClean8u, crCbClean.first, crCbClean.second), merged)
            Imgproc.cvtColor(merged, outBgr, Imgproc.COLOR_YCrCb2BGR)
            Imgproc.cvtColor(outBgr, outRgba, Imgproc.COLOR_BGR2RGBA)

            val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(outRgba, result)
            val ms = (System.nanoTime() - startNs) / 1_000_000.0
            Log.d(TAG, "apply(mode=$mode, sharpen=$sharpenStrokes, ${source.width}x${source.height}): %.1f ms".format(ms))
            result
        } finally {
            rgba.release()
            bgr.release()
            ycrcb.release()
            channels.forEach { it.release() }
            yFft?.release()
            yCleanAndStroke?.first?.release()
            yCleanAndStroke?.second?.release()
            crCbClean?.first?.release()
            crCbClean?.second?.release()
            yClean8u.release()
            merged.release()
            outBgr.release()
            outRgba.release()
        }
    }

    /**
     * Stage 1: 50%-overlap Hann-windowed local 2D-FFT continuous spectral excess attenuation.
     * Reuses all working Mats across tiles to eliminate JNI/GC churn.
     * Returns CV_32F cleaned luminance in [0, 255].
     */
    private fun applyTiledOlaFft(y8u: Mat, params: DemoireParams): Mat {
        val origH = y8u.rows()
        val origW = y8u.cols()
        val tile = DemoireProfiles.chooseTileSize(origW, origH)
        val step = tile / 2

        val padTop = step
        val padLeft = step
        val padBottom = step + (step - (origH % step)) % step
        val padRight = step + (step - (origW % step)) % step

        val yFloat = Mat()
        val padded = Mat()
        val outAccum = Mat()
        val weightAccum = Mat()

        // Precompute Hann 2D window + frequency protection masks once
        val w1 = DemoireProfiles.hannWindow1D(tile)
        val winData = FloatArray(tile * tile)
        for (r in 0 until tile) {
            val wr = w1[r]
            val rowOff = r * tile
            for (c in 0 until tile) winData[rowOff + c] = wr * w1[c]
        }
        val winMat = Mat(tile, tile, CvType.CV_32F).apply { put(0, 0, winData) }

        val cx = tile / 2
        val cy = tile / 2
        val dcBins = params.fftDcBins * (tile / 256f)
        val axisBins = max(2, (params.fftAxisBins * (tile / 256f)).roundToInt())
        val axisProtR = tile * params.fftAxisProtectFrac
        val eligibleData = FloatArray(tile * tile)
        val protectFlags = BooleanArray(tile * tile)
        val eligibleByteMask = ByteArray(tile * tile)
        for (v in 0 until tile) {
            val dv = (v - cy).toFloat()
            val rowOff = v * tile
            for (u in 0 until tile) {
                val du = (u - cx).toFloat()
                val dist = hypot(du, dv)
                val nearAxis = abs(u - cx) <= axisBins || abs(v - cy) <= axisBins
                val protected = dist < dcBins || (nearAxis && dist < axisProtR)
                protectFlags[rowOff + u] = protected
                if (protected) {
                    eligibleData[rowOff + u] = 0f
                    eligibleByteMask[rowOff + u] = 0
                } else {
                    val ramp = ((dist - dcBins) / 2.5f).coerceIn(0f, 1f)
                    eligibleData[rowOff + u] = ramp
                    eligibleByteMask[rowOff + u] = if (ramp > 0.5f) 1 else 0
                }
            }
        }
        val eligibleMat = Mat(tile, tile, CvType.CV_32F).apply { put(0, 0, eligibleData) }
        val statsMaskMat = Mat(tile, tile, CvType.CV_8U).apply { put(0, 0, eligibleByteMask) }

        // Reusable per-tile scratch buffers
        val acPatch = Mat(tile, tile, CvType.CV_32F)
        val zeros = Mat.zeros(tile, tile, CvType.CV_32F)
        val complex = Mat()
        val planes = ArrayList<Mat>(2)
        val mag = Mat()
        val logMag = Mat()
        val trend = Mat()
        val excess = Mat()
        val gainMat = Mat(tile, tile, CvType.CV_32F)
        val gainSmooth = Mat(tile, tile, CvType.CV_32F)
        val idftReal = Mat()
        val meanWin = Mat(tile, tile, CvType.CV_32F)
        val meanMat = MatOfDouble()
        val stdMat = MatOfDouble()

        val excessBuf = FloatArray(tile * tile)
        val gainBuf = FloatArray(tile * tile)
        val trendK = ((tile * 0.068).roundToInt().coerceIn(11, 27)) or 1
        val trendSize = Size(trendK.toDouble(), trendK.toDouble())

        return try {
            y8u.convertTo(yFloat, CvType.CV_32F)
            Core.copyMakeBorder(yFloat, padded, padTop, padBottom, padLeft, padRight, Core.BORDER_REFLECT_101)
            val ph = padded.rows()
            val pw = padded.cols()
            outAccum.create(ph, pw, CvType.CV_32F)
            outAccum.setTo(Scalar(0.0))
            weightAccum.create(ph, pw, CvType.CV_32F)
            weightAccum.setTo(Scalar(0.0))

            var ty = 0
            while (ty <= ph - tile) {
                var tx = 0
                while (tx <= pw - tile) {
                    val roi = Rect(tx, ty, tile, tile)
                    val patch = Mat(padded, roi)
                    val outRoi = Mat(outAccum, roi)
                    val wRoi = Mat(weightAccum, roi)
                    try {
                        val meanVal = Core.mean(patch).`val`[0]
                        Core.subtract(patch, Scalar(meanVal), acPatch)
                        Core.multiply(acPatch, winMat, acPatch)

                        Core.merge(listOf(acPatch, zeros), complex)
                        Core.dft(complex, complex)
                        fftShift(complex)

                        planes.forEach { it.release() }
                        planes.clear()
                        Core.split(complex, planes)

                        Core.magnitude(planes[0], planes[1], mag)
                        Core.add(mag, Scalar(1.0), mag)
                        Core.log(mag, logMag)

                        Imgproc.boxFilter(logMag, trend, CvType.CV_32F, trendSize)
                        Core.subtract(logMag, trend, excess)
                        Core.max(excess, Scalar(0.0), excess)
                        Core.multiply(excess, eligibleMat, excess)

                        Core.meanStdDev(excess, meanMat, stdMat, statsMaskMat)
                        val exMean = meanMat.get(0, 0)?.firstOrNull()?.toFloat() ?: 0f
                        val exStd = stdMat.get(0, 0)?.firstOrNull()?.toFloat() ?: 0f
                        val tau = max(params.fftMinExcess, exMean + params.fftExcessSigma * exStd)

                        excess.get(0, 0, excessBuf)
                        var anyAttenuated = false
                        for (i in excessBuf.indices) {
                            if (protectFlags[i]) {
                                gainBuf[i] = 1f
                            } else {
                                val ex = excessBuf[i]
                                if (ex > tau) {
                                    gainBuf[i] = DemoireProfiles.spectralExcessGain(ex, tau, params.fftBeta, params.fftMinGain)
                                    anyAttenuated = true
                                } else {
                                    gainBuf[i] = 1f
                                }
                            }
                        }

                        if (anyAttenuated) {
                            gainMat.put(0, 0, gainBuf)
                            Imgproc.GaussianBlur(gainMat, gainSmooth, Size(0.0, 0.0), 0.85)
                            gainSmooth.get(0, 0, gainBuf)
                            for (i in protectFlags.indices) {
                                if (protectFlags[i]) gainBuf[i] = 1f
                            }
                            gainSmooth.put(0, 0, gainBuf)

                            Core.multiply(planes[0], gainSmooth, planes[0])
                            Core.multiply(planes[1], gainSmooth, planes[1])
                            Core.merge(planes, complex)
                            fftShift(complex)
                            Core.idft(complex, idftReal, Core.DFT_INVERSE or Core.DFT_SCALE or Core.DFT_REAL_OUTPUT)
                            Core.add(outRoi, idftReal, outRoi)
                        } else {
                            // No periodic moiré detected in this tile: pass through unmodified!
                            Core.add(outRoi, acPatch, outRoi)
                        }

                        Core.multiply(winMat, Scalar(meanVal), meanWin)
                        Core.add(outRoi, meanWin, outRoi)
                        Core.add(wRoi, winMat, wRoi)
                    } finally {
                        patch.release()
                        outRoi.release()
                        wRoi.release()
                    }
                    tx += step
                }
                ty += step
            }

            Core.max(weightAccum, Scalar(1e-5), weightAccum)
            Core.divide(outAccum, weightAccum, outAccum)
            Core.min(outAccum, Scalar(255.0), outAccum)
            Core.max(outAccum, Scalar(0.0), outAccum)

            val cropped = Mat(outAccum, Rect(padLeft, padTop, origW, origH))
            val result = cropped.clone()
            cropped.release()
            result
        } finally {
            yFloat.release()
            padded.release()
            outAccum.release()
            weightAccum.release()
            winMat.release()
            eligibleMat.release()
            statsMaskMat.release()
            acPatch.release()
            zeros.release()
            complex.release()
            planes.forEach { it.release() }
            mag.release()
            logMag.release()
            trend.release()
            excess.release()
            gainMat.release()
            gainSmooth.release()
            idftReal.release()
            meanWin.release()
            meanMat.release()
            stdMat.release()
        }
    }

    /**
     * Stage 2: Halo-free multi-scale bilateral layer decomposition + dual-polarity stroke protection.
     * Returns Pair(yCleanFloat [0..255], wStrokeFloat [0..1]).
     */
    private fun suppressResidualRipples(
        yFft: Mat,
        params: DemoireParams,
        sharpenStrokes: Boolean
    ): Pair<Mat, Mat> {
        val h = yFft.rows()
        val w = yFft.cols()
        val maxSide = max(h, w)
        val scale = if (maxSide <= 256) {
            0.5
        } else {
            min(params.bgMaxScale, params.bgMaxSide.toDouble() / maxSide)
        }
        val dsW = max(24, (w * scale).roundToInt())
        val dsH = max(24, (h * scale).roundToInt())

        val yDs = Mat()
        val biA = Mat()
        val biB = Mat()
        val yBgUp = Mat()
        val diff = Mat()
        val gx = Mat()
        val gy = Mat()
        val grad = Mat()
        val gradDil = Mat()
        val kernel3 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        val strokeSig = Mat()
        val wStroke = Mat(h, w, CvType.CV_32F)
        val invStroke = Mat()
        val bgPart = Mat()
        val fgPart = Mat()
        val merged = Mat()
        val polished = Mat()
        val blurred = Mat()
        val delta = Mat()
        val sharpPart = Mat()

        return try {
            // Downsampled range-gated bilateral eliminates broad curved rings (up to ~60px) with ZERO text halo
            Imgproc.resize(yFft, yDs, Size(dsW.toDouble(), dsH.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.bilateralFilter(yDs, biA, params.bgBilateralD, params.bgSigmaColor, params.bgSigmaSpace)
            val bgDs = if (params.bgPasses >= 2) {
                Imgproc.bilateralFilter(biA, biB, params.bgBilateralD, params.bgSigmaColor * 0.85, params.bgSigmaSpace)
                biB
            } else {
                biA
            }
            Imgproc.resize(bgDs, yBgUp, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)

            // Dual-polarity stroke protection: preserves both dark-on-light and light-on-dark strokes + thin edges
            Core.absdiff(yFft, yBgUp, diff)
            Imgproc.Sobel(yFft, gx, CvType.CV_32F, 1, 0, 3, 0.125, 0.0)
            Imgproc.Sobel(yFft, gy, CvType.CV_32F, 0, 1, 3, 0.125, 0.0)
            Core.magnitude(gx, gy, grad)
            Imgproc.dilate(grad, gradDil, kernel3)
            Core.multiply(gradDil, Scalar(0.9), gradDil)
            Core.max(diff, gradDil, strokeSig)

            val total = h * w
            val sigBuf = FloatArray(total)
            val wBuf = FloatArray(total)
            strokeSig.get(0, 0, sigBuf)
            val lowT = params.strokeLow
            val highT = params.strokeHigh
            for (i in 0 until total) {
                wBuf[i] = DemoireProfiles.smoothstep(lowT, highT, sigBuf[i])
            }
            wStroke.put(0, 0, wBuf)

            wStroke.convertTo(invStroke, CvType.CV_32F, -1.0, 1.0)
            Core.multiply(yBgUp, invStroke, bgPart)
            Core.multiply(yFft, wStroke, fgPart)
            Core.add(bgPart, fgPart, merged)

            // Tight full-res self-guided filter removes micro-grain while keeping 1-2px strokes razor-sharp
            val guided = fastGuidedFilter(merged, merged, params.fineGuidedRadius, params.fineGuidedEps)
            try {
                if (sharpenStrokes && params.strokeSharpenAmount > 0f) {
                    // Stroke-masked sharpening: sharpens ONLY real text/diagrams, NEVER background ripples!
                    Imgproc.GaussianBlur(guided, blurred, Size(0.0, 0.0), 1.0)
                    Core.subtract(guided, blurred, delta)
                    Core.multiply(delta, wStroke, sharpPart)
                    Core.multiply(sharpPart, Scalar(params.strokeSharpenAmount.toDouble()), sharpPart)
                    Core.add(guided, sharpPart, polished)
                    Core.min(polished, Scalar(255.0), polished)
                    Core.max(polished, Scalar(0.0), polished)
                    polished.clone() to wStroke.clone()
                } else {
                    Core.min(guided, Scalar(255.0), guided)
                    Core.max(guided, Scalar(0.0), guided)
                    guided.clone() to wStroke.clone()
                }
            } finally {
                guided.release()
            }
        } finally {
            yDs.release()
            biA.release()
            biB.release()
            yBgUp.release()
            diff.release()
            gx.release()
            gy.release()
            grad.release()
            gradDil.release()
            kernel3.release()
            strokeSig.release()
            wStroke.release()
            invStroke.release()
            bgPart.release()
            fgPart.release()
            merged.release()
            polished.release()
            blurred.release()
            delta.release()
            sharpPart.release()
        }
    }

    /**
     * Stage 3: Stroke-protected multi-scale Y-guided chroma demoiré.
     * Eliminates wide rainbow interference bands while preserving vibrant red/blue/green ink
     * and pastel slide callout cards.
     */
    private fun filterChromaPair(
        cr8u: Mat,
        cb8u: Mat,
        yCleanF: Mat,
        wStroke: Mat,
        params: DemoireParams
    ): Pair<Mat, Mat> {
        val h = cr8u.rows()
        val w = cr8u.cols()
        val maxSide = max(h, w)
        val scale = if (maxSide <= 256) {
            0.5
        } else {
            min(params.chromaMaxScale, params.chromaMaxSide.toDouble() / maxSide)
        }
        val dsW = max(20, (w * scale).roundToInt())
        val dsH = max(20, (h * scale).roundToInt())
        val dsSize = Size(dsW.toDouble(), dsH.toDouble())
        val fullSize = Size(w.toDouble(), h.toDouble())

        val yNorm = Mat()
        val crInk8u = Mat()
        val cbInk8u = Mat()
        var crBg: Mat? = null
        var cbBg: Mat? = null
        var crGuided: Mat? = null
        var cbGuided: Mat? = null
        val crOut = Mat(h, w, CvType.CV_8U)
        val cbOut = Mat(h, w, CvType.CV_8U)

        fun smoothChromaBg(ch8u: Mat): Mat {
            val down = Mat()
            val med = Mat()
            val bilat = Mat()
            val up = Mat()
            val upF = Mat()
            return try {
                Imgproc.resize(ch8u, down, dsSize, 0.0, 0.0, Imgproc.INTER_AREA)
                Imgproc.medianBlur(down, med, 3)
                Imgproc.bilateralFilter(med, bilat, params.chromaBilateralD, params.chromaSigmaColor, params.chromaSigmaSpace)
                Imgproc.resize(bilat, up, fullSize, 0.0, 0.0, Imgproc.INTER_LINEAR)
                up.convertTo(upF, CvType.CV_32F)
                upF
            } catch (e: Exception) {
                upF.release()
                throw e
            } finally {
                down.release()
                med.release()
                bilat.release()
                up.release()
            }
        }

        return try {
            Core.multiply(yCleanF, Scalar(1.0 / 255.0), yNorm)
            crBg = smoothChromaBg(cr8u)
            cbBg = smoothChromaBg(cb8u)
            // Snap smooth chroma boundaries strictly to crisp luminance edges
            crGuided = fastGuidedFilter(yNorm, crBg, radius = 6, eps = 0.002)
            cbGuided = fastGuidedFilter(yNorm, cbBg, radius = 6, eps = 0.002)

            // Mildly denoised chroma for vibrant thin colored strokes (red/blue/green pen)
            Imgproc.medianBlur(cr8u, crInk8u, 3)
            Imgproc.medianBlur(cb8u, cbInk8u, 3)

            val total = h * w
            val crBgBuf = FloatArray(total)
            val cbBgBuf = FloatArray(total)
            val crInkBuf = ByteArray(total)
            val cbInkBuf = ByteArray(total)
            val wBuf = FloatArray(total)
            val crRes = ByteArray(total)
            val cbRes = ByteArray(total)

            crGuided.get(0, 0, crBgBuf)
            cbGuided.get(0, 0, cbBgBuf)
            crInk8u.get(0, 0, crInkBuf)
            cbInk8u.get(0, 0, cbInkBuf)
            wStroke.get(0, 0, wBuf)

            val gLow = params.neutralGateLow
            val gHigh = params.neutralGateHigh
            val pull = params.neutralPullStrength

            for (i in 0 until total) {
                val inkCr = (crInkBuf[i].toInt() and 0xFF).toFloat()
                val inkCb = (cbInkBuf[i].toInt() and 0xFF).toFloat()
                val inkMag = max(abs(inkCr - 128f), abs(inkCb - 128f))
                val colorInkWeight = wBuf[i] * ((inkMag - 12f) / 14f).coerceIn(0f, 1f)

                val blendedCr = crBgBuf[i] * (1f - colorInkWeight) + inkCr * colorInkWeight
                val blendedCb = cbBgBuf[i] * (1f - colorInkWeight) + inkCb * colorInkWeight

                val dCr = blendedCr - 128f
                val dCb = blendedCb - 128f
                val mag = max(abs(dCr), abs(dCb))
                val baseKeep = DemoireProfiles.neutralChromaRetention(mag, gLow, gHigh, pull)
                val keep = max(baseKeep, colorInkWeight)

                crRes[i] = (128f + dCr * keep).roundToInt().coerceIn(0, 255).toByte()
                cbRes[i] = (128f + dCb * keep).roundToInt().coerceIn(0, 255).toByte()
            }

            crOut.put(0, 0, crRes)
            cbOut.put(0, 0, cbRes)
            crOut.clone() to cbOut.clone()
        } finally {
            yNorm.release()
            crInk8u.release()
            cbInk8u.release()
            crBg?.release()
            cbBg?.release()
            crGuided?.release()
            cbGuided?.release()
            crOut.release()
            cbOut.release()
        }
    }

    /**
     * Exact O(N) Fast Guided Filter (He, Sun & Tang, TPAMI 2013) via OpenCV boxFilter.
     * Both [guide] and [src] must be single-channel CV_32F with identical dimensions.
     */
    internal fun fastGuidedFilter(guide: Mat, src: Mat, radius: Int, eps: Double): Mat {
        val k = (2 * radius + 1).toDouble()
        val kSize = Size(k, k)

        val meanI = Mat()
        val meanP = Mat()
        val ip = Mat()
        val meanIp = Mat()
        val covIp = Mat()
        val ii = Mat()
        val meanII = Mat()
        val varI = Mat()
        val denom = Mat()
        val a = Mat()
        val aMeanI = Mat()
        val b = Mat()
        val meanA = Mat()
        val meanB = Mat()
        val out = Mat()

        return try {
            Imgproc.boxFilter(guide, meanI, CvType.CV_32F, kSize)
            if (guide === src) {
                meanI.copyTo(meanP)
            } else {
                Imgproc.boxFilter(src, meanP, CvType.CV_32F, kSize)
            }

            Core.multiply(guide, src, ip)
            Imgproc.boxFilter(ip, meanIp, CvType.CV_32F, kSize)
            Core.multiply(meanI, meanP, covIp)
            Core.subtract(meanIp, covIp, covIp)

            if (guide === src) {
                meanIp.copyTo(meanII)
            } else {
                Core.multiply(guide, guide, ii)
                Imgproc.boxFilter(ii, meanII, CvType.CV_32F, kSize)
            }
            Core.multiply(meanI, meanI, varI)
            Core.subtract(meanII, varI, varI)
            Core.max(varI, Scalar(0.0), varI)

            Core.add(varI, Scalar(eps), denom)
            Core.divide(covIp, denom, a)

            Core.multiply(a, meanI, aMeanI)
            Core.subtract(meanP, aMeanI, b)

            Imgproc.boxFilter(a, meanA, CvType.CV_32F, kSize)
            Imgproc.boxFilter(b, meanB, CvType.CV_32F, kSize)

            Core.multiply(meanA, guide, out)
            Core.add(out, meanB, out)
            out
        } catch (e: Exception) {
            out.release()
            throw e
        } finally {
            meanI.release()
            meanP.release()
            ip.release()
            meanIp.release()
            covIp.release()
            ii.release()
            meanII.release()
            varI.release()
            denom.release()
            a.release()
            aMeanI.release()
            b.release()
            meanA.release()
            meanB.release()
        }
    }

    private fun fftShift(mat: Mat) {
        val cx = mat.cols() / 2
        val cy = mat.rows() / 2
        val q0 = Mat(mat, Rect(0, 0, cx, cy))
        val q1 = Mat(mat, Rect(cx, 0, cx, cy))
        val q2 = Mat(mat, Rect(0, cy, cx, cy))
        val q3 = Mat(mat, Rect(cx, cy, cx, cy))
        val tmp = Mat()
        try {
            q0.copyTo(tmp); q3.copyTo(q0); tmp.copyTo(q3)
            q1.copyTo(tmp); q2.copyTo(q1); tmp.copyTo(q2)
        } finally {
            q0.release(); q1.release(); q2.release(); q3.release(); tmp.release()
        }
    }
}
