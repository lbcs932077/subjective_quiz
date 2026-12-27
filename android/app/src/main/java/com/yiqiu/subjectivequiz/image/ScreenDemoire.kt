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
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG = "ScreenDemoire"

internal data class DemoireParams(
    val chromaScale: Double,
    val chromaMedianKernel: Int,
    val chromaBilateralD: Int,
    val chromaSigmaColor: Double,
    val chromaSigmaSpace: Double,
    val neutralGateLow: Float,
    val neutralGateHigh: Float,
    val neutralPullStrength: Float,
    val fftDcGuardFraction: Double,
    val fftAxisGuardFraction: Double,
    val fftPeakSigma: Double,
    val fftAxisPeakMultiplier: Double,
    val fftMinProminence: Double,
    val fftMaxPeaks: Int,
    val fftNotchSigmaFraction: Double,
    val fftNotchDepth: Float,
    val lumaBilateralD: Int,
    val lumaSigmaColor: Double,
    val lumaSigmaSpace: Double,
    val sharpenAmount: Double
)

internal data class SpectralPeak(val u: Int, val v: Int, val strength: Float)

internal object DemoireProfiles {
    fun forMode(mode: DemoireMode): DemoireParams? = when (mode) {
        DemoireMode.OFF -> null
        DemoireMode.STANDARD -> DemoireParams(
            chromaScale = 0.5,
            chromaMedianKernel = 3,
            chromaBilateralD = 9,
            chromaSigmaColor = 42.0,
            chromaSigmaSpace = 28.0,
            neutralGateLow = 10f,
            neutralGateHigh = 24f,
            neutralPullStrength = 0.45f,
            fftDcGuardFraction = 0.055,
            fftAxisGuardFraction = 0.018,
            fftPeakSigma = 4.2,
            fftAxisPeakMultiplier = 1.85,
            fftMinProminence = 1.35,
            fftMaxPeaks = 12,
            fftNotchSigmaFraction = 0.015,
            fftNotchDepth = 0.90f,
            lumaBilateralD = 5,
            lumaSigmaColor = 12.0,
            lumaSigmaSpace = 14.0,
            sharpenAmount = 0.30
        )
        DemoireMode.STRONG -> DemoireParams(
            chromaScale = 0.35,
            chromaMedianKernel = 5,
            chromaBilateralD = 11,
            chromaSigmaColor = 68.0,
            chromaSigmaSpace = 44.0,
            neutralGateLow = 16f,
            neutralGateHigh = 34f,
            neutralPullStrength = 0.72f,
            fftDcGuardFraction = 0.048,
            fftAxisGuardFraction = 0.018,
            fftPeakSigma = 3.5,
            fftAxisPeakMultiplier = 1.95,
            fftMinProminence = 1.05,
            fftMaxPeaks = 22,
            fftNotchSigmaFraction = 0.020,
            fftNotchDepth = 0.96f,
            lumaBilateralD = 5,
            lumaSigmaColor = 17.0,
            lumaSigmaSpace = 18.0,
            sharpenAmount = 0.42
        )
    }

    /** Smooth Gaussian notch gain in [1 - depth, 1], with 1 - depth at center (distSq == 0). */
    fun gaussianNotchGain(distSq: Double, sigma: Double, depth: Float): Float {
        if (sigma <= 0.0 || depth <= 0f) return 1f
        val d = depth.coerceIn(0f, 1f)
        val g = exp(-distSq / (2.0 * sigma * sigma))
        return (1.0 - d * g).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Smooth soft-threshold attenuation for weak rainbow chroma tints near neutral gray (128).
     * Strong real ink/diagram colors above [gateHigh] pass through 100% unaltered.
     */
    fun neutralChromaRetention(chromaMag: Float, gateLow: Float, gateHigh: Float, pullStrength: Float): Float {
        if (pullStrength <= 0f || chromaMag >= gateHigh) return 1f
        val minKeep = (1f - pullStrength.coerceIn(0f, 1f))
        if (chromaMag <= gateLow || gateHigh <= gateLow) return minKeep
        val t = ((chromaMag - gateLow) / (gateHigh - gateLow)).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        return minKeep + (1f - minKeep) * smooth
    }

    /**
     * Pure non-maximum suppression selector for upper-half-plane spectral peaks,
     * keeping the strongest isolated moiré harmonics separated by [nmsRadius].
     */
    fun selectIsolatedPeaks(candidates: List<SpectralPeak>, maxPeaks: Int, nmsRadius: Int): List<SpectralPeak> {
        if (candidates.isEmpty() || maxPeaks <= 0) return emptyList()
        val r2 = nmsRadius * nmsRadius
        val sorted = candidates.sortedByDescending { it.strength }
        val chosen = ArrayList<SpectralPeak>(min(maxPeaks, sorted.size))
        for (c in sorted) {
            if (chosen.size >= maxPeaks) break
            val tooClose = chosen.any { existing ->
                val du = c.u - existing.u
                val dv = c.v - existing.v
                du * du + dv * dv <= r2
            }
            if (!tooClose) chosen.add(c)
        }
        return chosen
    }
}

/**
 * Offline OpenCV screen-photo demoiré pipeline inspired by open-source frequency-domain notch
 * filtering (silentMoire / Periodic_Noise_Removal) and multi-scale YCrCb chroma separation
 * (RawTherapee / OpenCV bilateral chroma filtering):
 *
 * 1. Multi-scale YCrCb chroma demoiré (downsampled median + bilateral + soft neutral-background
 *    rainbow suppression) removes false magenta/green/cyan waves while keeping colored strokes.
 * 2. Automatic 2D-FFT spectral peak detection (with DC & central text-axis protection) + smooth
 *    Gaussian notch-reject mask removes periodic screen grid, zebra ripples, and OLED scanlines.
 * 3. Gentle edge-preserving spatial bilateral + unsharp mask removes curved residual micro-mesh
 *    and restores razor-sharp text and math formula strokes.
 */
object ScreenDemoire {

    fun apply(source: Bitmap, mode: DemoireMode): Bitmap {
        val params = DemoireProfiles.forMode(mode) ?: return source
        if (source.width < 16 || source.height < 16) return source
        val startNs = System.nanoTime()

        val rgba = Mat()
        val bgr = Mat()
        val ycrcb = Mat()
        val channels = ArrayList<Mat>(3)
        var yClean: Mat? = null
        var crClean: Mat? = null
        var cbClean: Mat? = null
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

            // Stage 1: Multi-scale chroma demoiré (Cr & Cb)
            crClean = filterChromaChannel(crMat, params)
            cbClean = filterChromaChannel(cbMat, params)
            applyNeutralChromaGate(crClean, cbClean, params)

            // Stage 2: Automatic 2D-FFT spectral notch filter on luminance Y
            val yFft = applyAutomaticFftNotch(yMat, params)

            // Stage 3: Residual curved micro-mesh suppression + text crispness recovery
            yClean = refineLuminance(yFft, params)
            if (yFft !== yMat && yFft !== yClean) yFft.release()

            Core.merge(listOf(yClean, crClean, cbClean), merged)
            Imgproc.cvtColor(merged, outBgr, Imgproc.COLOR_YCrCb2BGR)
            Imgproc.cvtColor(outBgr, outRgba, Imgproc.COLOR_BGR2RGBA)

            val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(outRgba, result)
            val ms = (System.nanoTime() - startNs) / 1_000_000.0
            Log.d(TAG, "apply(mode=$mode, ${source.width}x${source.height}): %.1f ms".format(ms))
            result
        } finally {
            rgba.release()
            bgr.release()
            ycrcb.release()
            channels.forEach { it.release() }
            yClean?.release()
            crClean?.release()
            cbClean?.release()
            merged.release()
            outBgr.release()
            outRgba.release()
        }
    }

    private fun filterChromaChannel(channel: Mat, params: DemoireParams): Mat {
        val smallW = max(16, (channel.cols() * params.chromaScale).roundToInt())
        val smallH = max(16, (channel.rows() * params.chromaScale).roundToInt())
        val down = Mat()
        val med = Mat()
        val bilat = Mat()
        val up = Mat()
        return try {
            Imgproc.resize(channel, down, Size(smallW.toDouble(), smallH.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            val k = params.chromaMedianKernel.coerceAtLeast(3) or 1
            Imgproc.medianBlur(down, med, k)
            Imgproc.bilateralFilter(med, bilat, params.chromaBilateralD, params.chromaSigmaColor, params.chromaSigmaSpace)
            Imgproc.resize(bilat, up, channel.size(), 0.0, 0.0, Imgproc.INTER_CUBIC)
            up
        } catch (e: Exception) {
            up.release()
            throw e
        } finally {
            down.release()
            med.release()
            bilat.release()
        }
    }

    private fun applyNeutralChromaGate(cr: Mat, cb: Mat, params: DemoireParams) {
        if (params.neutralPullStrength <= 0f) return
        val total = cr.rows() * cr.cols()
        if (total <= 0) return
        val crBuf = ByteArray(total)
        val cbBuf = ByteArray(total)
        cr.get(0, 0, crBuf)
        cb.get(0, 0, cbBuf)
        val low = params.neutralGateLow
        val high = params.neutralGateHigh
        val strength = params.neutralPullStrength
        for (i in 0 until total) {
            val dCr = (crBuf[i].toInt() and 0xFF) - 128
            val dCb = (cbBuf[i].toInt() and 0xFF) - 128
            val mag = max(kotlin.math.abs(dCr), kotlin.math.abs(dCb)).toFloat()
            if (mag > 0f && mag < high) {
                val keep = DemoireProfiles.neutralChromaRetention(mag, low, high, strength)
                crBuf[i] = (128 + (dCr * keep).roundToInt()).coerceIn(0, 255).toByte()
                cbBuf[i] = (128 + (dCb * keep).roundToInt()).coerceIn(0, 255).toByte()
            }
        }
        cr.put(0, 0, crBuf)
        cb.put(0, 0, cbBuf)
    }

    /**
     * Automatic 2D-FFT spectral notch filter on the luminance plane.
     * Uses BORDER_REFLECT_101 to avoid border cross artifacts and DFT_SCALE to preserve exact exposure.
     */
    private fun applyAutomaticFftNotch(yMat: Mat, params: DemoireParams): Mat {
        val origH = yMat.rows()
        val origW = yMat.cols()
        val optH = Core.getOptimalDFTSize(origH)
        val optW = Core.getOptimalDFTSize(origW)

        val padded8u = Mat()
        val paddedF = Mat()
        val zeros = Mat()
        val complex = Mat()
        val planes = ArrayList<Mat>(2)
        val mag = Mat()
        val logMag = Mat()
        val bg = Mat()
        val residual = Mat()
        val dilated = Mat()
        val mask = Mat()
        val idftReal = Mat()

        return try {
            Core.copyMakeBorder(
                yMat, padded8u,
                0, optH - origH,
                0, optW - origW,
                Core.BORDER_REFLECT_101
            )
            padded8u.convertTo(paddedF, CvType.CV_32F)
            zeros.create(paddedF.size(), CvType.CV_32F)
            zeros.setTo(Scalar(0.0))
            Core.merge(listOf(paddedF, zeros), complex)

            Core.dft(complex, complex)
            fftShift(complex)

            Core.split(complex, planes)
            Core.magnitude(planes[0], planes[1], mag)
            Core.add(mag, Scalar(1.0), mag)
            Core.log(mag, logMag)

            // Fast local spectral trend estimation (O(1) box filter)
            val trendKernel = ((min(optW, optH) * 0.025).roundToInt().coerceIn(15, 35)) or 1
            Imgproc.boxFilter(logMag, bg, CvType.CV_32F, Size(trendKernel.toDouble(), trendKernel.toDouble()))
            Core.subtract(logMag, bg, residual)
            Core.max(residual, Scalar(0.0), residual)

            val cx = optW / 2
            val cy = optH / 2
            val minDim = min(optW, optH).toDouble()
            val dcRadius = max(14.0, minDim * params.fftDcGuardFraction)
            val axisGuard = max(4, (minDim * params.fftAxisGuardFraction).roundToInt())

            // Mask out DC circle before global residual stats
            val statsMask = Mat.ones(residual.size(), CvType.CV_8U)
            try {
                Imgproc.circle(statsMask, org.opencv.core.Point(cx.toDouble(), cy.toDouble()), dcRadius.roundToInt(), Scalar(0.0), -1)
                val meanMat = MatOfDouble()
                val stdMat = MatOfDouble()
                try {
                    Core.meanStdDev(residual, meanMat, stdMat, statsMask)
                    val meanVal = meanMat.get(0, 0)?.firstOrNull() ?: 0.0
                    val stdVal = stdMat.get(0, 0)?.firstOrNull() ?: 0.0
                    val baseThreshold = max(params.fftMinProminence, meanVal + params.fftPeakSigma * stdVal)
                    val axisThreshold = max(params.fftMinProminence * params.fftAxisPeakMultiplier, meanVal + params.fftPeakSigma * params.fftAxisPeakMultiplier * stdVal)

                    val nmsKernelSize = max(9, ((minDim * 0.015).roundToInt() or 1))
                    val kernel = Imgproc.getStructuringElement(
                        Imgproc.MORPH_RECT,
                        Size(nmsKernelSize.toDouble(), nmsKernelSize.toDouble())
                    )
                    try {
                        Imgproc.dilate(residual, dilated, kernel)
                    } finally {
                        kernel.release()
                    }

                    // Scan upper half-plane (v <= cy) to collect isolated local maxima
                    val resRow = FloatArray(optW)
                    val dilRow = FloatArray(optW)
                    val candidates = ArrayList<SpectralPeak>()
                    val dcRadiusSq = dcRadius * dcRadius
                    val axisTextProtectRadiusSq = (minDim * 0.22) * (minDim * 0.22)
                    for (v in 0..cy) {
                        residual.get(v, 0, resRow)
                        dilated.get(v, 0, dilRow)
                        val maxU = if (v == cy) cx - 1 else optW - 1
                        val nearHorizAxis = kotlin.math.abs(v - cy) <= axisGuard
                        for (u in 0..maxU) {
                            val valHere = resRow[u]
                            if (valHere <= baseThreshold.toFloat()) continue
                            if (valHere < dilRow[u] - 1e-5f) continue
                            val du = (u - cx).toDouble()
                            val dv = (v - cy).toDouble()
                            val distSq = du * du + dv * dv
                            if (distSq < dcRadiusSq) continue
                            val nearVertAxis = kotlin.math.abs(u - cx) <= axisGuard
                            // Protect printed text-line / table-border harmonics along central axes at low/mid frequencies.
                            if ((nearHorizAxis || nearVertAxis) && distSq < axisTextProtectRadiusSq) continue
                            val needed = if (nearHorizAxis || nearVertAxis) axisThreshold else baseThreshold
                            if (valHere >= needed) {
                                candidates.add(SpectralPeak(u, v, valHere))
                            }
                        }
                    }

                    val nmsDist = max(10, (minDim * 0.022).roundToInt())
                    val peaks = DemoireProfiles.selectIsolatedPeaks(candidates, params.fftMaxPeaks, nmsDist)
                    if (peaks.isEmpty()) {
                        return yMat.clone()
                    }

                    // Build smooth Gaussian notch mask using fast local ROI patches
                    mask.create(optH, optW, CvType.CV_32F)
                    mask.setTo(Scalar(1.0))
                    val notchSigma = max(3.5, minDim * params.fftNotchSigmaFraction)
                    val patchR = ceil(notchSigma * 3.2).toInt()
                    val maskData = FloatArray(optH * optW) { 1f }

                    fun stampNotch(pu: Int, pv: Int) {
                        val u0 = max(0, pu - patchR)
                        val u1 = min(optW - 1, pu + patchR)
                        val v0 = max(0, pv - patchR)
                        val v1 = min(optH - 1, pv + patchR)
                        for (vv in v0..v1) {
                            val dv = (vv - pv).toDouble()
                            val dv2 = dv * dv
                            val rowOff = vv * optW
                            for (uu in u0..u1) {
                                val du = (uu - pu).toDouble()
                                val gain = DemoireProfiles.gaussianNotchGain(du * du + dv2, notchSigma, params.fftNotchDepth)
                                maskData[rowOff + uu] *= gain
                            }
                        }
                    }

                    for (peak in peaks) {
                        stampNotch(peak.u, peak.v)
                        val conjU = (2 * cx - peak.u).coerceIn(0, optW - 1)
                        val conjV = (2 * cy - peak.v).coerceIn(0, optH - 1)
                        stampNotch(conjU, conjV)
                    }
                    mask.put(0, 0, maskData)

                    Core.multiply(planes[0], mask, planes[0])
                    Core.multiply(planes[1], mask, planes[1])
                    Core.merge(planes, complex)
                    fftShift(complex)

                    Core.idft(complex, idftReal, Core.DFT_INVERSE or Core.DFT_SCALE or Core.DFT_REAL_OUTPUT)
                    val cropped = Mat(idftReal, Rect(0, 0, origW, origH))
                    val out8u = Mat()
                    cropped.convertTo(out8u, CvType.CV_8U)
                    cropped.release()
                    out8u
                } finally {
                    meanMat.release()
                    stdMat.release()
                }
            } finally {
                statsMask.release()
            }
        } finally {
            padded8u.release()
            paddedF.release()
            zeros.release()
            complex.release()
            planes.forEach { it.release() }
            mag.release()
            logMag.release()
            bg.release()
            residual.release()
            dilated.release()
            mask.release()
            idftReal.release()
        }
    }

    private fun refineLuminance(yMat: Mat, params: DemoireParams): Mat {
        val smoothed = Mat()
        val blurred = Mat()
        val sharpened = Mat()
        return try {
            Imgproc.bilateralFilter(yMat, smoothed, params.lumaBilateralD, params.lumaSigmaColor, params.lumaSigmaSpace)
            if (params.sharpenAmount > 0.0) {
                Imgproc.GaussianBlur(smoothed, blurred, Size(0.0, 0.0), 1.1)
                Core.addWeighted(smoothed, 1.0 + params.sharpenAmount, blurred, -params.sharpenAmount, 0.0, sharpened)
                sharpened
            } else {
                sharpened.release()
                smoothed.clone()
            }
        } catch (e: Exception) {
            sharpened.release()
            throw e
        } finally {
            smoothed.release()
            blurred.release()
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
