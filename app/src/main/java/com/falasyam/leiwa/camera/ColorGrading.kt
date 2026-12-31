package com.falasyam.leiwa.camera

import android.content.Context
import android.graphics.*
import androidx.exifinterface.media.ExifInterface
import com.falasyam.leiwa.model.BlackMistFilter
import com.falasyam.leiwa.model.LeitzLookProfile
import com.falasyam.leiwa.model.LensSimulation
import com.falasyam.leiwa.model.MonochromOpticalFilter
import com.falasyam.leiwa.model.MonochromToning
import com.falasyam.leiwa.model.WatermarkFontStyle
import com.falasyam.leiwa.model.WatermarkFrameColor
import com.falasyam.leiwa.model.WatermarkPosition
import com.falasyam.leiwa.model.WatermarkStyle
import java.io.ByteArrayInputStream
import kotlin.random.Random

object ColorGrading {
    fun buildColorMatrix(
        look: LeitzLookProfile,
        monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
        monochromToning: MonochromToning = MonochromToning.NEUTRAL
    ): ColorMatrix {
        val (bwR, bwG, bwB) = when (monochromFilter) {
            MonochromOpticalFilter.NONE -> Triple(0.30f, 0.59f, 0.11f)
            MonochromOpticalFilter.YELLOW -> Triple(0.40f, 0.50f, 0.10f)
            MonochromOpticalFilter.ORANGE -> Triple(0.48f, 0.42f, 0.10f)
            MonochromOpticalFilter.RED -> Triple(0.66f, 0.28f, 0.06f)
        }
        val (tonR, tonG, tonB) = when (monochromToning) {
            MonochromToning.NEUTRAL -> Triple(1.0f, 1.0f, 1.0f)
            MonochromToning.WARM_SILVER -> Triple(1.06f, 1.01f, 0.92f)
            MonochromToning.SELENIUM -> Triple(0.99f, 0.96f, 1.05f)
        }
        val cm = when (look) {
            LeitzLookProfile.AUTHENTIC -> {
                // Signature Leica Authentic: rich deep blacks, warm-neutral skin, slight cool shadows
                ColorMatrix().apply { setSaturation(0.92f) }.also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.13f, 0f, 0f, 0f, -15f,
                                0f, 1.12f, 0f, 0f, -16f,
                                0f, 0f, 1.10f, 0f, -10f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.VIBRANT -> {
                // Leica Vibrant: deeper blues/reds, natural warm skin without orange cast
                ColorMatrix().apply { setSaturation(1.16f) }.also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.17f, 0f, 0f, 0f, -20f,
                                0f, 1.15f, 0f, 0f, -19f,
                                0f, 0f, 1.20f, 0f, -22f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.LEICA_BLUE -> {
                // Leica Blue: crisp Ektachrome-inspired cool blue shadows & restrained highlights
                ColorMatrix().apply { setSaturation(0.95f) }.also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.04f, 0f, 0f, 0f, -10f,
                                0f, 1.08f, 0f, 0f, -6f,
                                0f, 0f, 1.18f, 0f, 6f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.LEICA_CHROME -> {
                // Leica Chrome: softly desaturated warm film-chrome slide aesthetic
                ColorMatrix().apply { setSaturation(0.72f) }.also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.16f, 0f, 0f, 0f, -10f,
                                0f, 1.13f, 0f, 0f, -12f,
                                0f, 0f, 1.06f, 0f, -18f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.BW_NAT -> {
                // Leica BW NAT: natural tonal B&W with open shadows and gentle highlight roll-off
                ColorMatrix(
                    floatArrayOf(
                        bwR, bwG, bwB, 0f, 0f,
                        bwR, bwG, bwB, 0f, 0f,
                        bwR, bwG, bwB, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                ).also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.12f * tonR, 0f, 0f, 0f, -12f,
                                0f, 1.12f * tonG, 0f, 0f, -12f,
                                0f, 0f, 1.12f * tonB, 0f, -12f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.MONOCHROM -> {
                // Leica M Monochrom with selectable optical filter weighting & toning
                ColorMatrix(
                    floatArrayOf(
                        bwR, bwG, bwB, 0f, 0f,
                        bwR, bwG, bwB, 0f, 0f,
                        bwR, bwG, bwB, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                ).also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.28f * tonR, 0f, 0f, 0f, -34f,
                                0f, 1.28f * tonG, 0f, 0f, -34f,
                                0f, 0f, 1.28f * tonB, 0f, -34f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.MONOCHROM_HC -> {
                // Monochrom High Contrast with selectable optical filter weighting & toning
                ColorMatrix(
                    floatArrayOf(
                        bwR, bwG, bwB, 0f, 0f,
                        bwR, bwG, bwB, 0f, 0f,
                        bwR, bwG, bwB, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                ).also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.56f * tonR, 0f, 0f, 0f, -72f,
                                0f, 1.56f * tonG, 0f, 0f, -72f,
                                0f, 0f, 1.56f * tonB, 0f, -72f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.CINE_CLASSIC -> {
                // Leitz Cine Classic: teal-cool shadows with subtly warm highlights
                ColorMatrix().apply { setSaturation(0.84f) }.also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.12f, 0f, 0f, 0f, -12f,
                                0f, 1.10f, 0f, 0f, -10f,
                                0f, 0f, 1.07f, 0f, -4f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.BLEACH_BYPASS -> {
                // Cinematic Bleach Bypass: desaturated, crisp metallic mid-tones & deep shadows
                ColorMatrix().apply { setSaturation(0.48f) }.also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.32f, 0f, 0f, 0f, -38f,
                                0f, 1.32f, 0f, 0f, -38f,
                                0f, 0f, 1.30f, 0f, -34f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.TEAL_BRASS -> {
                // Teal & Brass: cool teal shadow separation with warm brass highlights
                ColorMatrix().apply { setSaturation(1.06f) }.also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.18f, 0f, 0f, 0f, -18f,
                                0f, 1.14f, 0f, 0f, -12f,
                                0f, 0f, 1.08f, 0f, -4f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
            LeitzLookProfile.CLASSIC_SEPIA -> {
                // Classic warm darkroom sepia tone
                ColorMatrix(
                    floatArrayOf(
                        0.45f, 0.50f, 0.15f, 0f, 8f,
                        0.38f, 0.44f, 0.14f, 0f, -2f,
                        0.28f, 0.34f, 0.11f, 0f, -14f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            LeitzLookProfile.L_LOG -> {
                // Flat L-Log profile with lifted blacks and gentle highlight roll-off
                ColorMatrix().apply { setSaturation(0.65f) }.also {
                    it.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                0.78f, 0f, 0f, 0f, 28f,
                                0f, 0.78f, 0f, 0f, 28f,
                                0f, 0f, 0.78f, 0f, 28f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }
        }
        return cm
    }

    /**
     * Applies soft highlight roll-off and subtle Leica 3D Pop micro-contrast clarity
     * on a fast pass so mid-tone textures stand out without harsh digital sharpening.
     */
    private fun applyHighlightRollOffAndMicroContrast(bitmap: Bitmap, strength: Float = 0.22f) {
        val w = bitmap.width
        val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)

        val lut = IntArray(256) { v ->
            val x = v / 255f
            // Soft S-curve shadow depth + gentle shoulder highlight roll-off
            val sCurve = if (x < 0.72f) {
                x - 0.04f * kotlin.math.sin(x * Math.PI).toFloat() * (1f - x)
            } else {
                val t = (x - 0.72f) / 0.28f
                0.72f + 0.26f * (t - 0.22f * t * t)
            }
            (sCurve * 255f).toInt().coerceIn(0, 255)
        }

        for (i in px.indices) {
            val p = px[i]
            val r = lut[(p shr 16) and 0xFF]
            val g = lut[(p shr 8) and 0xFF]
            val b = lut[p and 0xFF]
            px[i] = Color.rgb(r, g, b)
        }

        // Fast horizontal+vertical 3D pop (subtle mid-tone micro-contrast) on interior pixels
        val out = px.clone()
        val k = strength.coerceIn(0.05f, 0.4f)
        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val idx = row + x
                val c = px[idx]
                val n = px[idx - w * 2]
                val s = px[idx + w * 2]
                val l = px[idx - 2]
                val rt = px[idx + 2]

                val cR = (c shr 16) and 0xFF
                val cG = (c shr 8) and 0xFF
                val cB = c and 0xFF

                val avgR = (((n shr 16) and 0xFF) + ((s shr 16) and 0xFF) + ((l shr 16) and 0xFF) + ((rt shr 16) and 0xFF)) * 0.25f
                val avgG = (((n shr 8) and 0xFF) + ((s shr 8) and 0xFF) + ((l shr 8) and 0xFF) + ((rt shr 8) and 0xFF)) * 0.25f
                val avgB = ((n and 0xFF) + (s and 0xFF) + (l and 0xFF) + (rt and 0xFF)) * 0.25f

                // Mid-tone mask avoids halos in pure shadows/highlights
                val luma = (0.299f * cR + 0.587f * cG + 0.114f * cB) / 255f
                val midMask = 4f * luma * (1f - luma)
                val amt = k * midMask

                val oR = (cR + (cR - avgR) * amt).toInt().coerceIn(0, 255)
                val oG = (cG + (cG - avgG) * amt).toInt().coerceIn(0, 255)
                val oB = (cB + (cB - avgB) * amt).toInt().coerceIn(0, 255)
                out[idx] = Color.rgb(oR, oG, oB)
            }
        }
        bitmap.setPixels(out, 0, w, 0, 0, w, h)
    }

    /**
     * Rotates JPEG bitmap according to EXIF orientation so portrait photos are never saved sideways.
     */
    fun decodeWithCorrectOrientation(bytes: ByteArray): Bitmap {
        val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val orientation = try {
            val exif = ExifInterface(ByteArrayInputStream(bytes))
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return original
        }

        val rotated = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
        if (rotated != original) original.recycle()
        return rotated
    }

    /**
     * Multi-scale optical Tiffen / NiSi Black Mist diffusion filter.
     * Builds a smooth luminance-keyed highlight mask (leaving shadows & skin rich and crisp),
     * then composites 3 concentric blur radii (tight specular halo, medium glow, wide haze)
     * with a barely warm cream tint via SCREEN blend.
     */
    private fun applyBlackMistFilter(output: Bitmap, canvas: Canvas, filter: BlackMistFilter) {
        val isHalf = filter == BlackMistFilter.HALF
        val w = output.width
        val h = output.height

        // 1. Extract smooth-knee highlight buffer at 1/4 resolution so mid-tones stay clean
        val keyW = (w / 4).coerceAtLeast(32)
        val keyH = (h / 4).coerceAtLeast(32)
        val keyBmp = Bitmap.createScaledBitmap(output, keyW, keyH, true)
        val px = IntArray(keyW * keyH)
        keyBmp.getPixels(px, 0, keyW, 0, 0, keyW, keyH)

        val knee = if (isHalf) 0.56f else 0.66f
        val span = (1f - knee).coerceAtLeast(0.05f)
        for (i in px.indices) {
            val p = px[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            if (luma <= knee) {
                px[i] = Color.BLACK
            } else {
                val t = ((luma - knee) / span).coerceIn(0f, 1f)
                // Smooth quadratic response emphasizes bright lamps/speculars over flat sky
                val k = t * t * (if (isHalf) 1.0f else 0.85f)
                // Barely warm cream glass scatter tint
                val nr = (r * k * 1.03f).toInt().coerceIn(0, 255)
                val ng = (g * k * 0.99f).toInt().coerceIn(0, 255)
                val nb = (b * k * 0.92f).toInt().coerceIn(0, 255)
                px[i] = Color.rgb(nr, ng, nb)
            }
        }
        keyBmp.setPixels(px, 0, keyW, 0, 0, keyW, keyH)

        // 2. Three-tier optical diffusion pyramid (tight halo + mid bloom + wide atmospheric scatter)
        val layers = if (isHalf) {
            listOf(
                Triple(6, 0.50f, "tight"),
                Triple(14, 0.42f, "mid"),
                Triple(28, 0.28f, "wide")
            )
        } else {
            listOf(
                Triple(6, 0.30f, "tight"),
                Triple(14, 0.22f, "mid"),
                Triple(28, 0.14f, "wide")
            )
        }
        val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        for ((div, opacity, _) in layers) {
            val lw = (w / div).coerceAtLeast(16)
            val lh = (h / div).coerceAtLeast(16)
            val down = Bitmap.createScaledBitmap(keyBmp, lw, lh, true)
            // Secondary upscale through intermediate size produces a smoother Gaussian-like falloff
            val mid = Bitmap.createScaledBitmap(down, (lw * 2).coerceAtMost(w), (lh * 2).coerceAtMost(h), true)
            val up = Bitmap.createScaledBitmap(mid, w, h, true)
            down.recycle()
            if (mid !== up) mid.recycle()
            screenPaint.alpha = (opacity * 255f).toInt().coerceIn(0, 255)
            canvas.drawBitmap(up, 0f, 0f, screenPaint)
            up.recycle()
        }
        keyBmp.recycle()

        // 3. Minimal shadow-floor softness typical of optical Black Mist glass (keeps rich blacks)
        val lift = if (isHalf) 7 else 3
        canvas.drawRect(
            0f, 0f, w.toFloat(), h.toFloat(),
            Paint().apply {
                color = Color.argb(lift, 245, 240, 230)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
        )
    }

    /**
     * Soft-focus glow pass reminiscent of the Leica 90mm Thambar / Master Lens 90mm Soft Focus.
     */
    fun applySoftFocusGlow(source: Bitmap, intensity: Float = 0.28f): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val small = Bitmap.createScaledBitmap(source, (source.width / 10).coerceAtLeast(16), (source.height / 10).coerceAtLeast(16), true)
        val soft = Bitmap.createScaledBitmap(small, source.width, source.height, true)
        small.recycle()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (intensity.coerceIn(0.05f, 0.5f) * 255f).toInt()
            xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
        }
        canvas.drawBitmap(soft, 0f, 0f, paint)
        soft.recycle()
        return out
    }

    fun straightenBitmap(source: Bitmap, angleDegrees: Float): Bitmap {
        val clamped = angleDegrees.coerceIn(-10f, 10f)
        if (kotlin.math.abs(clamped) < 0.8f) return source
        val rad = Math.toRadians(kotlin.math.abs(clamped).toDouble())
        val cosA = kotlin.math.cos(rad)
        val sinA = kotlin.math.sin(rad)
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        // Zoom slightly so corners remain completely filled after rotation
        val scale = maxOf(
            ((w * cosA + h * sinA) / w).toFloat(),
            ((h * cosA + w * sinA) / h).toFloat()
        )
        val matrix = Matrix().apply {
            postRotate(-clamped, w / 2f, h / 2f)
            postScale(scale, scale, w / 2f, h / 2f)
        }
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(source, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /**
     * Leica Q3/SL3-style Perspective Control: corrects vertical keystone convergence
     * when the camera is tilted upward or downward beyond 1.5 degrees.
     */
    fun perspectiveCorrectBitmap(source: Bitmap, pitchDegrees: Float): Bitmap {
        val absPitch = kotlin.math.abs(pitchDegrees)
        if (absPitch < 1.5f || absPitch > 22f) return source
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val shift = (w * (pitchDegrees.coerceIn(-18f, 18f) / 18f) * 0.085f)
        val src = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
        val dst = if (shift > 0f) {
            // Tilted upward: widen top corners to straighten converging verticals
            floatArrayOf(-shift, 0f, w + shift, 0f, w, h, 0f, h)
        } else {
            val s = -shift
            floatArrayOf(0f, 0f, w, 0f, w + s, h, -s, h)
        }
        val matrix = Matrix()
        matrix.setPolyToPoly(src, 0, dst, 0, 4)
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(source, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        // Subtle center crop to eliminate black triangular borders after keystone transform
        val insetRatio = (kotlin.math.abs(shift) / w * 1.15f).coerceIn(0f, 0.10f)
        val cx = (source.width * insetRatio).toInt()
        val cy = (source.height * insetRatio * 0.5f).toInt()
        val cw = (source.width - cx * 2).coerceAtLeast(1)
        val ch = (source.height - cy * 2).coerceAtLeast(1)
        val cropped = Bitmap.createBitmap(out, cx, cy, cw, ch)
        if (cropped != out) out.recycle()
        return cropped
    }

    fun applyLeitzLookWithOptionalLut(
        context: Context,
        source: Bitmap,
        look: LeitzLookProfile,
        customLutUri: String?,
        applyVignette: Boolean = true,
        applyGrain: Boolean = false,
        applyToneCurve: Boolean = true,
        applyHalation: Boolean = false,
        monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
        lookIntensity: Float = 1.0f,
        aperture: Float = 2.0f,
        blackMistFilter: BlackMistFilter = BlackMistFilter.OFF,
        monochromToning: MonochromToning = MonochromToning.NEUTRAL,
        lens: LensSimulation? = null,
        styleTone: Float = 0f,
        styleTonality: Float = 0f,
        styleTexture: Float = 0f
    ): Bitmap {
        val base = if (!customLutUri.isNullOrBlank()) {
            val lut = CubeLutParser.parseFromUri(context, customLutUri)
            if (lut != null) CubeLutParser.applyLutToBitmap(source, lut) else source
        } else source
        return applyLeitzLook(
            base, look, applyVignette, applyGrain, applyToneCurve, applyHalation,
            monochromFilter, lookIntensity, aperture, blackMistFilter, monochromToning, lens,
            styleTone, styleTonality, styleTexture
        )
    }

    fun applyLeitzLook(
        source: Bitmap,
        look: LeitzLookProfile,
        applyVignette: Boolean = true,
        applyGrain: Boolean = false,
        applyToneCurve: Boolean = true,
        applyHalation: Boolean = false,
        monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
        lookIntensity: Float = 1.0f,
        aperture: Float = 2.0f,
        blackMistFilter: BlackMistFilter = BlackMistFilter.OFF,
        monochromToning: MonochromToning = MonochromToning.NEUTRAL,
        lens: LensSimulation? = null,
        styleTone: Float = 0f,
        styleTonality: Float = 0f,
        styleTexture: Float = 0f
    ): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val cm = buildColorMatrix(look, monochromFilter, monochromToning)
        // Leica Photographic Styles custom tuning (Tone / Tonality / Texture)
        if (styleTone != 0f || styleTonality != 0f || styleTexture != 0f) {
            val toneOff = styleTone.coerceIn(-1f, 1f) * 26f
            val warm = styleTonality.coerceIn(-1f, 1f)
            val texC = 1f + styleTexture.coerceIn(-1f, 1f) * 0.18f
            val texOff = (-0.5f * texC + 0.5f) * 255f
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        texC * (1f + warm * 0.08f), 0f, 0f, 0f, texOff + toneOff,
                        0f, texC, 0f, 0f, texOff + toneOff,
                        0f, 0f, texC * (1f - warm * 0.08f), 0f, texOff + toneOff,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        // Subtle lens-specific color warmth & micro-contrast signature
        if (lens != null && look != LeitzLookProfile.MONOCHROM && look != LeitzLookProfile.MONOCHROM_HC && look != LeitzLookProfile.BW_NAT && look != LeitzLookProfile.L_LOG) {
            val (lr, lg, lb, lContrast) = when (lens) {
                LensSimulation.NOCTILUX_50 -> listOf(1.03f, 1.00f, 0.96f, 0.97f)
                LensSimulation.SUMMILUX_28 -> listOf(1.01f, 1.00f, 0.99f, 1.04f)
                LensSimulation.SUMMICRON_35 -> listOf(1.00f, 1.00f, 1.00f, 1.02f)
                LensSimulation.SUMMICRON_75 -> listOf(1.02f, 1.01f, 0.98f, 1.00f)
                LensSimulation.SUMMARIT_90 -> listOf(1.01f, 1.00f, 0.99f, 0.99f)
            }
            val lt = (-0.5f * lContrast + 0.5f) * 255f
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        lr * lContrast, 0f, 0f, 0f, lt,
                        0f, lg * lContrast, 0f, 0f, lt,
                        0f, 0f, lb * lContrast, 0f, lt,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        if (applyToneCurve) {
            val c = 1.08f
            val t = (-0.5f * c + 0.5f) * 255f
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        if (applyToneCurve && look != LeitzLookProfile.L_LOG) {
            applyHighlightRollOffAndMicroContrast(
                output,
                strength = when (look) {
                    LeitzLookProfile.MONOCHROM, LeitzLookProfile.MONOCHROM_HC -> 0.28f
                    LeitzLookProfile.BW_NAT -> 0.18f
                    LeitzLookProfile.AUTHENTIC, LeitzLookProfile.VIBRANT, LeitzLookProfile.LEICA_BLUE, LeitzLookProfile.LEICA_CHROME -> 0.20f
                    else -> 0.14f
                }
            )
        }

        if (applyHalation) {
            val smallW = (source.width / 8).coerceAtLeast(16)
            val smallH = (source.height / 8).coerceAtLeast(16)
            val small = Bitmap.createScaledBitmap(output, smallW, smallH, true)
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(
                    ColorMatrix(
                        floatArrayOf(
                            1.45f, 0f, 0f, 0f, -155f,
                            0f, 0.55f, 0f, 0f, -110f,
                            0f, 0f, 0.18f, 0f, -90f,
                            0f, 0f, 0f, 0.42f, 0f
                        )
                    )
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            val upscaled = Bitmap.createScaledBitmap(small, source.width, source.height, true)
            canvas.drawBitmap(upscaled, 0f, 0f, glowPaint)
            if (small != output) small.recycle()
            if (upscaled != output) upscaled.recycle()
        }

        // Physical Tiffen / NiSi Black Mist diffusion filter (1/4 subtle, 1/2 dreamy cinema bloom)
        if (blackMistFilter != BlackMistFilter.OFF) {
            applyBlackMistFilter(output, canvas, blackMistFilter)
        }

        // Signature Noctilux 50mm f/0.95 open-aperture veiling glow
        if (lens == LensSimulation.NOCTILUX_50 && aperture <= 1.4f) {
            applySoftFocusGlow(output, intensity = 0.22f).let { glowed ->
                if (glowed != output) {
                    canvas.drawBitmap(glowed, 0f, 0f, null)
                    glowed.recycle()
                }
            }
        }

        // Subtle vintage micro chromatic aberration / edge lens glow for wide apertures (f/0.95 - f/1.4)
        if (aperture <= 1.45f) {
            val caAlpha = ((1.55f - aperture) / 0.6f).coerceIn(0f, 1f)
            val shift = (minOf(source.width, source.height) * 0.0022f * caAlpha).coerceAtLeast(1f)
            val redShift = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(
                    ColorMatrix(
                        floatArrayOf(
                            1f, 0f, 0f, 0f, 0f,
                            0f, 0f, 0f, 0f, 0f,
                            0f, 0f, 0f, 0f, 0f,
                            0f, 0f, 0f, 0.08f * caAlpha, 0f
                        )
                    )
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            val blueShift = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(
                    ColorMatrix(
                        floatArrayOf(
                            0f, 0f, 0f, 0f, 0f,
                            0f, 0f, 0f, 0f, 0f,
                            0f, 0f, 1f, 0f, 0f,
                            0f, 0f, 0f, 0.08f * caAlpha, 0f
                        )
                    )
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            canvas.drawBitmap(output, shift, 0f, redShift)
            canvas.drawBitmap(output, -shift, 0f, blueShift)
        }

        if (applyVignette) {
            // Optical vignetting scales naturally with aperture (stronger wide open, softer stopped down)
            val apFactor = ((8.0f - aperture.coerceIn(0.95f, 8.0f)) / 7.05f).coerceIn(0.25f, 1.0f)
            val vigAlpha = (45 + (apFactor * 95f).toInt()).coerceIn(40, 145)
            val cx = source.width / 2f
            val cy = source.height / 2f
            val radius = maxOf(source.width, source.height) * 0.72f
            val vignette = RadialGradient(
                cx, cy, radius,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(vigAlpha, 0, 0, 0)),
                floatArrayOf(0f, 0.50f + (1f - apFactor) * 0.14f, 1f),
                Shader.TileMode.CLAMP
            )
            val vPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = vignette }
            canvas.drawRect(0f, 0f, source.width.toFloat(), source.height.toFloat(), vPaint)
        }

        if (applyGrain) {
            val sampleCount = ((source.width * source.height) / 300).coerceIn(2000, 12000)
            val half = sampleCount / 2
            val lightPts = FloatArray(half * 2)
            val darkPts = FloatArray(half * 2)
            val w = source.width.toFloat()
            val h = source.height.toFloat()
            for (i in 0 until half) {
                lightPts[i * 2] = Random.nextFloat() * w
                lightPts[i * 2 + 1] = Random.nextFloat() * h
                darkPts[i * 2] = Random.nextFloat() * w
                darkPts[i * 2 + 1] = Random.nextFloat() * h
            }
            val gPaint = Paint().apply { strokeWidth = 1.5f; color = Color.argb(20, 255, 255, 255) }
            canvas.drawPoints(lightPts, gPaint)
            gPaint.color = Color.argb(20, 0, 0, 0)
            canvas.drawPoints(darkPts, gPaint)
        }

        val clampedIntensity = lookIntensity.coerceIn(0f, 1f)
        if (clampedIntensity < 0.99f) {
            val blended = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val bCanvas = Canvas(blended)
            bCanvas.drawBitmap(source, 0f, 0f, null)
            bCanvas.drawBitmap(output, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (clampedIntensity * 255f).toInt() })
            output.recycle()
            return blended
        }
        return output
    }

    /**
     * Draws a crisp Leica-style bottom white EXIF frame watermark:
     * Left: Leica Red Dot + Lens Name | Right: f/1.4 • 1/250s • ISO 100
     */
    fun cropToAspectRatio(source: Bitmap, targetRatio: Float): Bitmap {
        val effectiveRatio = when {
            source.height > source.width && targetRatio > 1f -> 1f / targetRatio
            source.width > source.height && targetRatio < 1f -> 1f / targetRatio
            else -> targetRatio
        }
        val srcRatio = source.width.toFloat() / source.height.toFloat()
        if (kotlin.math.abs(srcRatio - effectiveRatio) < 0.02f) return source
        val (cropW, cropH) = if (srcRatio > effectiveRatio) {
            (source.height * effectiveRatio).toInt() to source.height
        } else {
            source.width to (source.width / effectiveRatio).toInt()
        }
        val x = ((source.width - cropW) / 2).coerceAtLeast(0)
        val y = ((source.height - cropH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(source, x, y, cropW.coerceAtLeast(1), cropH.coerceAtLeast(1))
    }

    fun applyLightLeakAndFilmFrame(
        source: Bitmap,
        enableLightLeak: Boolean = true,
        enableFilmFrame35mm: Boolean = true
    ): Bitmap {
        var result = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)

        // Warm analog Light Leak on the left/right edge
        if (enableLightLeak) {
            val leakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, result.width * 0.28f, result.height * 0.15f,
                    intArrayOf(Color.argb(135, 255, 92, 20), Color.argb(70, 255, 175, 65), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, result.width * 0.35f, result.height.toFloat(), leakPaint)
        }

        // 35mm Film Frame Border with Sprocket Holes
        if (enableFilmFrame35mm) {
            val borderThickness = (minOf(result.width, result.height) * 0.06f).toInt().coerceAtLeast(24)
            val framed = Bitmap.createBitmap(result.width, result.height + borderThickness * 2, Bitmap.Config.ARGB_8888)
            val fCanvas = Canvas(framed)
            fCanvas.drawColor(Color.rgb(18, 18, 18))
            fCanvas.drawBitmap(result, 0f, borderThickness.toFloat(), null)

            val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(235, 232, 225) }
            val holeW = (borderThickness * 0.65f)
            val holeH = (borderThickness * 0.52f)
            val step = (holeW * 2.1f).toInt().coerceAtLeast(20)
            var x = (borderThickness * 0.5f)
            while (x + holeW < framed.width) {
                fCanvas.drawRoundRect(
                    RectF(x, (borderThickness - holeH) / 2f, x + holeW, (borderThickness + holeH) / 2f),
                    6f, 6f, holePaint
                )
                val bottomTop = framed.height - borderThickness + (borderThickness - holeH) / 2f
                fCanvas.drawRoundRect(
                    RectF(x, bottomTop, x + holeW, bottomTop + holeH),
                    6f, 6f, holePaint
                )
                x += step
            }
            result = framed
        }
        return result
    }

    private fun fitTextSize(paint: Paint, text: String, preferredSize: Float, maxWidth: Float, minSize: Float = 12f): Float {
        paint.textSize = preferredSize
        val measured = paint.measureText(text)
        if (measured <= maxWidth || measured <= 0f) return preferredSize
        return (preferredSize * (maxWidth / measured)).coerceAtLeast(minSize)
    }

    fun addCustomLeicaWatermark(
        source: Bitmap,
        lensLabel: String,
        lookLabel: String,
        signature: String,
        frameColor: WatermarkFrameColor = WatermarkFrameColor.WHITE,
        position: WatermarkPosition = WatermarkPosition.BOTTOM,
        fontStyle: WatermarkFontStyle = WatermarkFontStyle.CLASSIC_SERIF,
        extraDate: String? = null,
        extraGps: String? = null,
        badgeText: String? = null
    ): Bitmap {
        val shortSide = minOf(source.width, source.height).toFloat()
        val hasExtraRow = !extraDate.isNullOrBlank() || !extraGps.isNullOrBlank()
        val barH = (shortSide * (if (hasExtraRow) 0.115f else 0.085f)).toInt().coerceIn(76, 260)
        val out = Bitmap.createBitmap(source.width, source.height + barH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bg = when (frameColor) {
            WatermarkFrameColor.WHITE -> Color.WHITE
            WatermarkFrameColor.BLACK -> Color.rgb(16, 16, 16)
            WatermarkFrameColor.CREAM_ANALOG -> Color.rgb(245, 239, 224)
        }
        val fg = if (frameColor == WatermarkFrameColor.BLACK) Color.WHITE else Color.rgb(24, 24, 24)
        val subFg = if (frameColor == WatermarkFrameColor.BLACK) Color.rgb(165, 165, 165) else Color.rgb(110, 110, 110)
        canvas.drawColor(bg)
        val imgY = if (position == WatermarkPosition.TOP) barH.toFloat() else 0f
        canvas.drawBitmap(source, 0f, imgY, null)

        val tf = when (fontStyle) {
            WatermarkFontStyle.CLASSIC_SERIF -> Typeface.SERIF
            WatermarkFontStyle.MODERN_SANS -> Typeface.SANS_SERIF
            WatermarkFontStyle.MONO_TYPEWRITER -> Typeface.MONOSPACE
        }
        val padX = source.width * 0.04f
        val gap = source.width * 0.04f
        val cleanBadge = badgeText?.trim().orEmpty()
        val meta = "$lensLabel  •  $lookLabel"
        val baseSize = (barH * (if (hasExtraRow) 0.20f else 0.25f)).coerceIn(14f, source.width * 0.032f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = baseSize
            typeface = Typeface.create(tf, Typeface.BOLD)
        }
        val usableW = (source.width - padX * 2f - gap).coerceAtLeast(100f)
        val combinedW = textPaint.measureText(signature) + textPaint.measureText(meta)
        if (combinedW > usableW && combinedW > 0f) {
            textPaint.textSize = (baseSize * (usableW / combinedW)).coerceAtLeast(12f)
        }
        val fm = textPaint.fontMetrics
        val barTop = if (position == WatermarkPosition.TOP) 0f else source.height.toFloat()
        val barCenterY = if (hasExtraRow) barTop + barH * 0.38f else barTop + barH / 2f
        val baselineY = barCenterY - (fm.ascent + fm.descent) / 2f

        var leftX = padX
        if (cleanBadge.isNotEmpty()) {
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(227, 6, 19)
                style = Paint.Style.FILL
            }
            val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = (textPaint.textSize * 0.68f).coerceAtLeast(10f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bw = badgeTextPaint.measureText(cleanBadge) + badgeTextPaint.textSize * 1.1f
            val bh = badgeTextPaint.textSize * 1.55f
            val bTop = barCenterY - bh / 2f
            canvas.drawRoundRect(RectF(leftX, bTop, leftX + bw, bTop + bh), bh * 0.28f, bh * 0.28f, badgePaint)
            val bfm = badgeTextPaint.fontMetrics
            val bBaseline = barCenterY - (bfm.ascent + bfm.descent) / 2f
            canvas.drawText(cleanBadge, leftX + badgeTextPaint.textSize * 0.55f, bBaseline, badgeTextPaint)
            leftX += bw + textPaint.textSize * 0.45f
        }
        canvas.drawText(signature, leftX, baselineY, textPaint)
        val metaW = textPaint.measureText(meta)
        canvas.drawText(meta, source.width - metaW - padX, baselineY, textPaint)

        if (hasExtraRow) {
            val subText = listOfNotNull(extraDate?.takeIf { it.isNotBlank() }, extraGps?.takeIf { it.isNotBlank() }).joinToString("  •  ")
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = subFg
                textSize = (textPaint.textSize * 0.66f).coerceAtLeast(10f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            }
            val sfm = subPaint.fontMetrics
            val subBaseline = barTop + barH * 0.74f - (sfm.ascent + sfm.descent) / 2f
            canvas.drawText(subText, padX, subBaseline, subPaint)
        }
        return out
    }

    fun addLeicaWatermark(
        source: Bitmap,
        lensLabel: String,
        aperture: Float,
        shutterDenominator: Int,
        iso: Int,
        lookName: String,
        style: WatermarkStyle = WatermarkStyle.WHITE_BAR,
        signature: String = "Shot on LeiWa"
    ): Bitmap {
        val shortSide = minOf(source.width, source.height).toFloat()
        if (style == WatermarkStyle.MINIMAL_CORNER) {
            val result = source.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(result)
            val pad = shortSide * 0.04f
            val text = "$signature • $lensLabel • f/${"%.1f".format(aperture)} • 1/${shutterDenominator}s • ISO $iso"
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                setShadowLayer(4f, 0f, 2f, Color.BLACK)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val preferred = (shortSide * 0.022f).coerceIn(14f, 44f)
            paint.textSize = fitTextSize(paint, text, preferred, (source.width - pad * 2f).coerceAtLeast(100f))
            canvas.drawText(text, pad, source.height - pad, paint)
            return result
        }
        if (style == WatermarkStyle.GALLERY_FRAME) {
            val sideBorder = (shortSide * 0.028f).toInt().coerceIn(20, 72)
            val bottomBar = (shortSide * 0.095f).toInt().coerceIn(84, 240)
            val outW = source.width + sideBorder * 2
            val outH = source.height + sideBorder + bottomBar
            val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(source, sideBorder.toFloat(), sideBorder.toFloat(), null)

            // Subtle hairline divider between photo and gallery caption bar
            val dividerPaint = Paint().apply {
                color = Color.parseColor("#E5E5EA")
                strokeWidth = (shortSide * 0.0012f).coerceAtLeast(1f)
            }
            val barTop = (sideBorder + source.height).toFloat()
            canvas.drawLine(sideBorder.toFloat(), barTop, (outW - sideBorder).toFloat(), barTop, dividerPaint)

            val padX = sideBorder * 1.15f
            val centerY = barTop + bottomBar / 2f
            val dotRadius = (bottomBar * 0.14f).coerceAtMost(outW * 0.018f)
            canvas.drawCircle(padX + dotRadius, centerY, dotRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E30613") })

            val leftX = padX + dotRadius * 2.8f
            val exifText = "f/${"%.1f".format(aperture)}  1/${shutterDenominator}s  ISO $iso"
            val exifPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#222222")
                textAlign = Paint.Align.RIGHT
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            }
            exifPaint.textSize = fitTextSize(exifPaint, exifText, (bottomBar * 0.16f).coerceIn(12f, outW * 0.024f), outW * 0.42f)
            val availLeft = (outW - padX - leftX - exifPaint.measureText(exifText) - outW * 0.03f).coerceAtLeast(80f)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#111111")
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            titlePaint.textSize = fitTextSize(titlePaint, lensLabel, (bottomBar * 0.21f).coerceIn(14f, outW * 0.030f), availLeft)
            canvas.drawText(lensLabel, leftX, centerY - bottomBar * 0.06f, titlePaint)

            val subText = "$signature • $lookName"
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#777777")
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            subPaint.textSize = fitTextSize(subPaint, subText, (bottomBar * 0.14f).coerceIn(11f, outW * 0.020f), availLeft)
            canvas.drawText(subText, leftX, centerY + bottomBar * 0.19f, subPaint)

            val eFm = exifPaint.fontMetrics
            canvas.drawText(exifText, outW - padX, centerY - (eFm.ascent + eFm.descent) / 2f, exifPaint)
            return result
        }
        if (style == WatermarkStyle.GLASS_OVERLAY) {
            val result = source.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(result)
            val pad = shortSide * 0.036f
            val stampH = (shortSide * 0.056f).coerceIn(48f, 140f)
            val stampText = "$signature  •  f/${"%.1f".format(aperture)}  1/${shutterDenominator}s  ISO $iso"
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            paint.textSize = fitTextSize(paint, stampText, (stampH * 0.30f).coerceIn(13f, 34f), (source.width - pad * 4f).coerceAtLeast(100f))
            val textW = paint.measureText(stampText)
            val dotR = stampH * 0.14f
            val boxW = textW + dotR * 2.8f + stampH * 0.8f
            val left = pad
            val top = source.height - pad - stampH
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(145, 14, 14, 16) }
            canvas.drawRoundRect(RectF(left, top, left + boxW, top + stampH), stampH * 0.22f, stampH * 0.22f, bgPaint)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(90, 255, 255, 255)
                this.style = Paint.Style.STROKE
                strokeWidth = 1.5f
            }
            canvas.drawRoundRect(RectF(left, top, left + boxW, top + stampH), stampH * 0.22f, stampH * 0.22f, borderPaint)
            val cy = top + stampH / 2f
            canvas.drawCircle(left + stampH * 0.38f + dotR, cy, dotR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E30613") })
            val fm = paint.fontMetrics
            canvas.drawText(stampText, left + stampH * 0.38f + dotR * 2.8f, cy - (fm.ascent + fm.descent) / 2f, paint)
            return result
        }
        val isDark = style == WatermarkStyle.BLACK_BAR || style == WatermarkStyle.RED_LINE
        val isCream = style == WatermarkStyle.CREAM_FILM
        val bgColor = when {
            isDark -> Color.parseColor("#0D0D0D")
            isCream -> Color.parseColor("#F4EFE2")
            else -> Color.WHITE
        }
        val primaryTextColor = when {
            isDark -> Color.WHITE
            isCream -> Color.parseColor("#2A2622")
            else -> Color.parseColor("#111111")
        }
        val secondaryTextColor = when {
            isDark -> Color.parseColor("#A0A0A5")
            isCream -> Color.parseColor("#736B60")
            else -> Color.parseColor("#666666")
        }
        val barHeight = (shortSide * 0.082f).toInt().coerceIn(72, 220)
        val result = Bitmap.createBitmap(source.width, source.height + barHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(bgColor)
        canvas.drawBitmap(source, 0f, 0f, null)
        if (style == WatermarkStyle.RED_LINE) {
            val linePaint = Paint().apply { color = Color.parseColor("#E30613") }
            val lineH = (shortSide * 0.004f).coerceAtLeast(3f)
            canvas.drawRect(0f, source.height.toFloat(), source.width.toFloat(), source.height + lineH, linePaint)
        }

        val padX = source.width * 0.04f
        val centerY = source.height + barHeight / 2f

        // Red dot logo
        val dotRadius = (barHeight * 0.17f).coerceAtMost(source.width * 0.022f)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E30613") }
        canvas.drawCircle(padX + dotRadius, centerY, dotRadius, dotPaint)

        val leftStartX = padX + dotRadius * 2.7f
        val rightMaxW = (source.width - padX) * 0.44f
        val leftMaxW = (source.width - padX - leftStartX - rightMaxW - source.width * 0.025f).coerceAtLeast(80f)

        // Right EXIF specs
        val exifText = "f/${"%.1f".format(aperture)}  •  1/${shutterDenominator}s  •  ISO $iso"
        val exifPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryTextColor
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        exifPaint.textSize = fitTextSize(
            exifPaint, exifText,
            (barHeight * 0.18f).coerceIn(13f, source.width * 0.026f),
            rightMaxW
        )
        val actualRightW = exifPaint.measureText(exifText)
        val availableLeftW = (source.width - padX - leftStartX - actualRightW - source.width * 0.03f).coerceAtLeast(80f)

        // Title text (Lens Name)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryTextColor
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        titlePaint.textSize = fitTextSize(
            titlePaint, lensLabel,
            (barHeight * 0.22f).coerceIn(14f, source.width * 0.032f),
            maxOf(leftMaxW, availableLeftW)
        )
        canvas.drawText(lensLabel, leftStartX, centerY - barHeight * 0.05f, titlePaint)

        val subText = "$signature • $lookName"
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryTextColor
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        subPaint.textSize = fitTextSize(
            subPaint, subText,
            (barHeight * 0.15f).coerceIn(11f, source.width * 0.022f),
            maxOf(leftMaxW, availableLeftW)
        )
        canvas.drawText(subText, leftStartX, centerY + barHeight * 0.21f, subPaint)

        val exifFm = exifPaint.fontMetrics
        canvas.drawText(exifText, source.width - padX, centerY - (exifFm.ascent + exifFm.descent) / 2f, exifPaint)

        return result
    }
}
