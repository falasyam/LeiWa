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
     */
    fun renderDepthBokeh(
        source: Bitmap,
        depthMap: DepthMap,
        subjectMask: FloatArray?,
        blurFactor: Float,
        lightBlur: Bitmap,
        medBlur: Bitmap,
        strongBlur: Bitmap
    ): Bitmap {
        val w = source.width
        val h = source.height
        val n = w * h

        val srcPx = IntArray(n)
        val lPx = IntArray(n)
        val mPx = IntArray(n)
        val sPx = IntArray(n)
        source.getPixels(srcPx, 0, w, 0, 0, w, h)
        lightBlur.getPixels(lPx, 0, w, 0, 0, w, h)
        medBlur.getPixels(mPx, 0, w, 0, 0, w, h)
        strongBlur.getPixels(sPx, 0, w, 0, 0, w, h)

        val upDepth = resampleMap(depthMap.data, depthMap.width, depthMap.height, w, h)

        // Compute focus plane depth from subject foreground mask (if present) or center region
        var focusSum = 0f
        var focusWeight = 0f
        if (subjectMask != null && subjectMask.size == n) {
            for (i in 0 until n step 4) {
                val mw = subjectMask[i]
                if (mw > 0.65f) {
                    focusSum += upDepth[i] * mw
                    focusWeight += mw
                }
            }
        }
        val focusDepth = if (focusWeight > 10f) {
            (focusSum / focusWeight).coerceIn(0.30f, 0.98f)
        } else {
            var cSum = 0f
            var cCnt = 0
            val y0 = (h * 0.35f).toInt()
            val y1 = (h * 0.65f).toInt()
            val x0 = (w * 0.35f).toInt()
            val x1 = (w * 0.65f).toInt()
            for (y in y0 until y1 step 3) {
                val off = y * w
                for (x in x0 until x1 step 3) {
                    cSum += upDepth[off + x]
                    cCnt++
                }
            }
            if (cCnt > 0) (cSum / cCnt).coerceIn(0.35f, 0.98f) else 0.72f
        }

        // Edge-aware guided filter snaps depth map to hair/shoulder boundaries
        val refinedDepth = applyGuidedFilter(srcPx, upDepth, w, h, radius = 4, eps = 0.010f)
        val refinedMask = if (subjectMask != null && subjectMask.size == n) {
            applyGuidedFilter(srcPx, subjectMask, w, h, radius = 3, eps = 0.005f)
        } else null

        val outPx = IntArray(n)
        val deadZone = 0.09f
        val apertureScale = (0.65f + blurFactor * 1.15f).coerceIn(0.45f, 1.85f)

        for (i in 0 until n) {
            val d = refinedDepth[i]
            val delta = abs(d - focusDepth)
            var coc = ((delta - deadZone) / (0.68f - deadZone)).coerceIn(0f, 1f)
            coc = (coc * apertureScale).coerceIn(0f, 1f)

            // Guarantee foreground subject remains tack sharp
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

            if (coc < 0.02f) {
                outPx[i] = srcPx[i]
                continue
            }

            val (pA, pB, t) = when {
                coc < 0.34f -> Triple(srcPx[i], lPx[i], coc / 0.34f)
                coc < 0.67f -> Triple(lPx[i], mPx[i], (coc - 0.34f) / 0.33f)
                else -> Triple(mPx[i], sPx[i], (coc - 0.67f) / 0.33f)
            }
            val aR = (pA shr 16) and 0xFF
            val aG = (pA shr 8) and 0xFF
            val aB = pA and 0xFF
            val bR = (pB shr 16) and 0xFF
            val bG = (pB shr 8) and 0xFF
            val bB = pB and 0xFF

            // Tiny consistent sensor micro-grain inside blurred areas prevents "plastic" look
            val grain = if (coc > 0.25f) Random.nextInt(-2, 3) else 0
            val r = (aR * (1f - t) + bR * t + grain).toInt().coerceIn(0, 255)
            val g = (aG * (1f - t) + bG * t + grain).toInt().coerceIn(0, 255)
            val b = (aB * (1f - t) + bB * t + grain).toInt().coerceIn(0, 255)
            outPx[i] = Color.rgb(r, g, b)
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPx, 0, w, 0, 0, w, h)
        }
    }
}
