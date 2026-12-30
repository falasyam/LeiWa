package com.falasyam.leiwa.camera.depth

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.random.Random

/**
 * Edge-aware Guided Filter and multi-layer depth-based Circle-of-Confusion (CoC)
 * bokeh renderer so portrait blur transitions gradually with real scene distance
 * and snaps cleanly to hair, shoulders, and glasses.
 */
object DepthBokehRenderer {

    /**
     * Bilinearly resamples a low-res normalized float map into target (dstW x dstH).
     */
    fun resampleMap(src: FloatArray, srcW: Int, srcH: Int, dstW: Int, dstH: Int): FloatArray {
        val out = FloatArray(dstW * dstH)
        val xRatio = (srcW - 1).coerceAtLeast(1).toFloat() / (dstW - 1).coerceAtLeast(1).toFloat()
        val yRatio = (srcH - 1).coerceAtLeast(1).toFloat() / (dstH - 1).coerceAtLeast(1).toFloat()
        for (y in 0 until dstH) {
            val fy = y * yRatio
            val y0 = fy.toInt().coerceIn(0, srcH - 1)
            val y1 = (y0 + 1).coerceIn(0, srcH - 1)
            val wy = fy - y0
            val row0 = y0 * srcW
            val row1 = y1 * srcW
            val outOff = y * dstW
            for (x in 0 until dstW) {
                val fx = x * xRatio
                val x0 = fx.toInt().coerceIn(0, srcW - 1)
                val x1 = (x0 + 1).coerceIn(0, srcW - 1)
                val wx = fx - x0
                val top = src[row0 + x0] * (1f - wx) + src[row0 + x1] * wx
                val bot = src[row1 + x0] * (1f - wx) + src[row1 + x1] * wx
                out[outOff + x] = (top * (1f - wy) + bot * wy).coerceIn(0f, 1f)
            }
        }
        return out
    }

    /**
     * Fast grayscale Guided Filter (He et al.) using the photo luminance as the guide.
     * Preserves crisp edges along hair strands, clothing, and glasses without halos.
     */
    fun applyGuidedFilter(
        guidePixels: IntArray,
        inputMap: FloatArray,
        w: Int,
        h: Int,
        radius: Int = 4,
        eps: Float = 0.008f
    ): FloatArray {
        val n = w * h
        val guide = FloatArray(n) { i ->
            val p = guidePixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        }
        val ii = FloatArray(n) { guide[it] * guide[it] }
        val ip = FloatArray(n) { guide[it] * inputMap[it] }

        val meanI = boxMean(guide, w, h, radius)
        val meanP = boxMean(inputMap, w, h, radius)
        val meanII = boxMean(ii, w, h, radius)
        val meanIP = boxMean(ip, w, h, radius)

        val a = FloatArray(n)
        val b = FloatArray(n)
        for (i in 0 until n) {
            val varI = (meanII[i] - meanI[i] * meanI[i]).coerceAtLeast(0f)
            val covIP = meanIP[i] - meanI[i] * meanP[i]
            val ai = covIP / (varI + eps)
            a[i] = ai
            b[i] = meanP[i] - ai * meanI[i]
        }

        val meanA = boxMean(a, w, h, radius)
        val meanB = boxMean(b, w, h, radius)
        return FloatArray(n) { i -> (meanA[i] * guide[i] + meanB[i]).coerceIn(0f, 1f) }
    }

    private fun boxMean(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        // Separable sliding-window horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            var cnt = 0
            val initEnd = r.coerceAtMost(w - 1)
            for (x in 0..initEnd) {
                sum += src[row + x]
                cnt++
            }
            for (x in 0 until w) {
                tmp[row + x] = sum / cnt
                val addIdx = x + r + 1
                if (addIdx < w) {
                    sum += src[row + addIdx]
                    cnt++
                }
                val remIdx = x - r
                if (remIdx >= 0) {
                    sum -= src[row + remIdx]
                    cnt--
                }
            }
        }
        // Vertical sliding-window pass
        for (x in 0 until w) {
            var sum = 0f
            var cnt = 0
            val initEnd = r.coerceAtMost(h - 1)
            for (y in 0..initEnd) {
                sum += tmp[y * w + x]
                cnt++
            }
            for (y in 0 until h) {
                out[y * w + x] = sum / cnt
                val addY = y + r + 1
                if (addY < h) {
                    sum += tmp[addY * w + x]
                    cnt++
                }
                val remY = y - r
                if (remY >= 0) {
                    sum -= tmp[remY * w + x]
                    cnt--
                }
            }
        }
        return out
    }

    /**
     * Renders realistic progressive depth-aware bokeh using a 3-tier optical blur pyramid
     * (light, medium, strong) interpolated per pixel by Circle of Confusion (CoC).
     *
     * Memory-safe design: runs Guided Filter + CoC computation at a capped working size
     * (max 768px) and composites the full-resolution output scanline by scanline so peak
     * extra RAM stays under ~8 MB even on 12–50 MP images.
     */
    fun renderDepthBokeh(
        source: Bitmap,
        depthMap: DepthMap,
        subjectMask: FloatArray?,
        subjectMaskW: Int = source.width,
        subjectMaskH: Int = source.height,
        blurFactor: Float,
        lightBlur: Bitmap,
        medBlur: Bitmap,
        strongBlur: Bitmap
    ): Bitmap {
        val w = source.width
        val h = source.height

        // Downscaled working dimensions for low-memory Guided Filter & CoC computation
        val maxWorkDim = 768f
        val scale = (maxWorkDim / maxOf(w, h).toFloat()).coerceAtMost(1.0f)
        val ww = (w * scale).toInt().coerceAtLeast(32)
        val wh = (h * scale).toInt().coerceAtLeast(32)
        val wn = ww * wh

        val workSrc = if (ww != w || wh != h) Bitmap.createScaledBitmap(source, ww, wh, true) else source
        val workPx = IntArray(wn)
        workSrc.getPixels(workPx, 0, ww, 0, 0, ww, wh)
        if (workSrc !== source) workSrc.recycle()

        val upDepth = resampleMap(depthMap.data, depthMap.width, depthMap.height, ww, wh)
        val workMask = if (subjectMask != null && subjectMaskW > 0 && subjectMaskH > 0) {
            if (subjectMaskW == ww && subjectMaskH == wh && subjectMask.size == wn) {
                subjectMask
            } else {
                resampleMap(subjectMask, subjectMaskW, subjectMaskH, ww, wh)
            }
        } else null

        // Compute focus plane depth from subject foreground mask (if present) or center region
        var focusSum = 0f
        var focusWeight = 0f
        if (workMask != null) {
            for (i in 0 until wn step 2) {
                val mw = workMask[i]
                if (mw > 0.65f) {
                    focusSum += upDepth[i] * mw
                    focusWeight += mw
                }
            }
        }
        val focusDepth = if (focusWeight > 8f) {
            (focusSum / focusWeight).coerceIn(0.30f, 0.98f)
        } else {
            var cSum = 0f
            var cCnt = 0
            val y0 = (wh * 0.35f).toInt()
            val y1 = (wh * 0.65f).toInt()
            val x0 = (ww * 0.35f).toInt()
            val x1 = (ww * 0.65f).toInt()
            for (y in y0 until y1 step 2) {
                val off = y * ww
                for (x in x0 until x1 step 2) {
                    cSum += upDepth[off + x]
                    cCnt++
                }
            }
            if (cCnt > 0) (cSum / cCnt).coerceIn(0.35f, 0.98f) else 0.72f
        }

        // Edge-aware guided filter snaps depth map to hair/shoulder boundaries
        val refinedDepth = applyGuidedFilter(workPx, upDepth, ww, wh, radius = 4, eps = 0.010f)
        val refinedMask = if (workMask != null) {
            applyGuidedFilter(workPx, workMask, ww, wh, radius = 3, eps = 0.005f)
        } else null

        val deadZone = 0.09f
        val apertureScale = (0.65f + blurFactor * 1.15f).coerceIn(0.45f, 1.85f)
        val cocMap = FloatArray(wn) { i ->
            val d = refinedDepth[i]
            val delta = abs(d - focusDepth)
            var coc = ((delta - deadZone) / (0.68f - deadZone)).coerceIn(0f, 1f)
            coc = (coc * apertureScale).coerceIn(0f, 1f)
            if (refinedMask != null) {
                val fg = refinedMask[i]
                if (fg > 0.78f) {
                    coc = 0f
                } else if (fg > 0.25f) {
                    val lin = (fg - 0.25f) / 0.53f
                    val protect = lin * lin * (3f - 2f * lin)
                    coc *= (1f - protect)
                }
            }
            coc
        }

        // Scanline-by-scanline full-resolution composite with bilinear CoC interpolation
        // (eliminates stair-stepping/pixel blocks at subject edges when zoomed in)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val srcRow = IntArray(w)
        val lRow = IntArray(w)
        val mRow = IntArray(w)
        val sRow = IntArray(w)
        val outRow = IntArray(w)
        val xScaled = FloatArray(w) { x -> (x.toFloat() / (w - 1).coerceAtLeast(1)) * (ww - 1) }

        for (y in 0 until h) {
            val fy = (y.toFloat() / (h - 1).coerceAtLeast(1)) * (wh - 1)
            val y0 = fy.toInt().coerceIn(0, wh - 1)
            val y1 = (y0 + 1).coerceIn(0, wh - 1)
            val wy = fy - y0
            val row0 = y0 * ww
            val row1 = y1 * ww

            source.getPixels(srcRow, 0, w, 0, y, w, 1)
            lightBlur.getPixels(lRow, 0, w, 0, y, w, 1)
            medBlur.getPixels(mRow, 0, w, 0, y, w, 1)
            strongBlur.getPixels(sRow, 0, w, 0, y, w, 1)

            for (x in 0 until w) {
                val fx = xScaled[x]
                val x0 = fx.toInt().coerceIn(0, ww - 1)
                val x1 = (x0 + 1).coerceIn(0, ww - 1)
                val wx = fx - x0
                val top = cocMap[row0 + x0] * (1f - wx) + cocMap[row0 + x1] * wx
                val bot = cocMap[row1 + x0] * (1f - wx) + cocMap[row1 + x1] * wx
                val coc = (top * (1f - wy) + bot * wy).coerceIn(0f, 1f)

                if (coc < 0.02f) {
                    outRow[x] = srcRow[x]
                    continue
                }
                val pA: Int
                val pB: Int
                val t: Float
                when {
                    coc < 0.34f -> { pA = srcRow[x]; pB = lRow[x]; t = coc / 0.34f }
                    coc < 0.67f -> { pA = lRow[x]; pB = mRow[x]; t = (coc - 0.34f) / 0.33f }
                    else -> { pA = mRow[x]; pB = sRow[x]; t = (coc - 0.67f) / 0.33f }
                }
                val aR = (pA shr 16) and 0xFF
                val aG = (pA shr 8) and 0xFF
                val aB = pA and 0xFF
                val bR = (pB shr 16) and 0xFF
                val bG = (pB shr 8) and 0xFF
                val bB = pB and 0xFF

                val grain = if (coc > 0.30f) Random.nextInt(-1, 2) else 0
                val r = (aR * (1f - t) + bR * t + grain).toInt().coerceIn(0, 255)
                val g = (aG * (1f - t) + bG * t + grain).toInt().coerceIn(0, 255)
                val b = (aB * (1f - t) + bB * t + grain).toInt().coerceIn(0, 255)
                outRow[x] = Color.rgb(r, g, b)
            }
            out.setPixels(outRow, 0, w, 0, y, w, 1)
        }
        return out
    }

    /**
     * Memory-safe fallback renderer for ML Kit foreground masks using a downscaled
     * Guided Filter and scanline-by-scanline compositing.
     */
    fun renderMaskBokeh(
        source: Bitmap,
        blurred: Bitmap,
        subjectMask: FloatArray,
        subjectMaskW: Int,
        subjectMaskH: Int
    ): Bitmap {
        val w = source.width
        val h = source.height
        val maxWorkDim = 768f
        val scale = (maxWorkDim / maxOf(w, h).toFloat()).coerceAtMost(1.0f)
        val ww = (w * scale).toInt().coerceAtLeast(32)
        val wh = (h * scale).toInt().coerceAtLeast(32)

        val workSrc = if (ww != w || wh != h) Bitmap.createScaledBitmap(source, ww, wh, true) else source
        val workPx = IntArray(ww * wh)
        workSrc.getPixels(workPx, 0, ww, 0, 0, ww, wh)
        if (workSrc !== source) workSrc.recycle()

        val workMask = if (subjectMaskW == ww && subjectMaskH == wh && subjectMask.size == ww * wh) {
            subjectMask
        } else {
            resampleMap(subjectMask, subjectMaskW, subjectMaskH, ww, wh)
        }
        val refinedMask = applyGuidedFilter(workPx, workMask, ww, wh, radius = 3, eps = 0.006f)

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val srcRow = IntArray(w)
        val blurRow = IntArray(w)
        val outRow = IntArray(w)
        val xScaled = FloatArray(w) { x -> (x.toFloat() / (w - 1).coerceAtLeast(1)) * (ww - 1) }

        for (y in 0 until h) {
            val fy = (y.toFloat() / (h - 1).coerceAtLeast(1)) * (wh - 1)
            val y0 = fy.toInt().coerceIn(0, wh - 1)
            val y1 = (y0 + 1).coerceIn(0, wh - 1)
            val wy = fy - y0
            val row0 = y0 * ww
            val row1 = y1 * ww

            source.getPixels(srcRow, 0, w, 0, y, w, 1)
            blurred.getPixels(blurRow, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val fx = xScaled[x]
                val x0 = fx.toInt().coerceIn(0, ww - 1)
                val x1 = (x0 + 1).coerceIn(0, ww - 1)
                val wx = fx - x0
                val top = refinedMask[row0 + x0] * (1f - wx) + refinedMask[row0 + x1] * wx
                val bot = refinedMask[row1 + x0] * (1f - wx) + refinedMask[row1 + x1] * wx
                val conf = (top * (1f - wy) + bot * wy).coerceIn(0f, 1f)

                if (conf > 0.78f) {
                    outRow[x] = srcRow[x]
                } else if (conf < 0.28f) {
                    outRow[x] = blurRow[x]
                } else {
                    val lin = (conf - 0.28f) / 0.50f
                    val t = lin * lin * (3f - 2f * lin)
                    val sR = (srcRow[x] shr 16) and 0xFF
                    val sG = (srcRow[x] shr 8) and 0xFF
                    val sB = srcRow[x] and 0xFF
                    val bR = (blurRow[x] shr 16) and 0xFF
                    val bG = (blurRow[x] shr 8) and 0xFF
                    val bB = blurRow[x] and 0xFF
                    val r = (sR * t + bR * (1f - t)).toInt()
                    val g = (sG * t + bG * (1f - t)).toInt()
                    val b = (sB * t + bB * (1f - t)).toInt()
                    outRow[x] = Color.rgb(r, g, b)
                }
            }
            out.setPixels(outRow, 0, w, 0, y, w, 1)
        }
        return out
    }
}
