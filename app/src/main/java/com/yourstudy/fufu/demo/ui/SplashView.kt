package com.yourstudy.fufu.demo.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import com.yourstudy.fufu.demo.R
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 原生 Canvas + ValueAnimator 开屏动画（总长 2240 ms）：
 *  1) 0..150ms    ：圆形徽章居中承接（#120E1D 同色深紫夜底零闪烁）
 *  2) 150..320ms  ：徽章轻柔收缩蓄力并绽开冰青扩散圆环
 *  3) 320..760ms  ：圆形揭幕平滑展开至完整立绘边界
 *  4) 760..1760ms ：完整立绘清晰停驻 1.0 秒（双细框呼吸 + 边缘像素爱心/星芒粒子绽放）
 *  5) 1760..2240ms：三层景深退场（背景先淡出 + 底层主界面推进承接 + 立绘轻盈放大消融）
 * 点击任意位置可平滑跳过（240 ms）。
 */
class SplashView(
    context: Context,
    private val onFinished: () -> Unit
) : View(context) {

    private var targetView: View? = null
    private var badge: Bitmap? = null
    private var fullArt: Bitmap? = null
    private var anim: ValueAnimator? = null
    private var prog = 0f
    private var finishing = false

    private val titleText: String = context.getString(R.string.app_name)
    private val subtitleText: String = context.getString(R.string.splash_subtitle)
    private val titleTypeface: Typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val subtitleTypeface: Typeface = Typeface.MONOSPACE

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clipRect = RectF()
    private val drawRect = RectF()
    private val fullRect = RectF()
    private val badgeRect = RectF()
    private val innerBorderRect = RectF()
    private val burstRingRect = RectF()
    private val clipPath = Path()
    private val shapePath = Path()
    private var aura: RadialGradient? = null
    private var auraW = 0
    private var auraH = 0

    init {
        badge = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.sparkle_badge)
        }.getOrNull()
        fullArt = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.sparkle_full)
        }.getOrNull()
        isClickable = true
    }

    /** 绑定底层主界面视图，在退场阶段与开屏画面协同完成景深推进 */
    fun setTargetView(view: View?) {
        targetView = view
        view?.apply {
            alpha = 0f
            scaleX = 0.962f
            scaleY = 0.962f
        }
    }

    fun start() {
        if (anim != null) return
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = TOTAL_DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { va ->
                prog = va.animatedValue as Float
                applyTargetTransition()
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finishNow()
                }
            })
        }
        anim = animator
        post {
            if (anim === animator && !finishing) {
                animator.start()
            }
        }
    }

    private fun applyTargetTransition() {
        val target = targetView ?: return
        val u = clamp01((prog - 0.785f) / 0.215f)
        val ease = 1f - (1f - u).toDouble().pow(3.0).toFloat()
        target.alpha = ease
        val sc = lerp(0.962f, 1.0f, ease)
        target.scaleX = sc
        target.scaleY = sc
    }

    private fun finishNow() {
        if (finishing) return
        finishing = true
        anim?.apply {
            removeAllListeners()
            cancel()
        }
        anim = null
        targetView?.apply {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
        }
        recycleBitmaps()
        onFinished()
    }

    private fun recycleBitmaps() {
        badge?.takeIf { !it.isRecycled }?.recycle()
        badge = null
        fullArt?.takeIf { !it.isRecycled }?.recycle()
        fullArt = null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !finishing) {
            anim?.apply {
                removeAllListeners()
                cancel()
            }
            anim = null
            targetView?.animate()?.alpha(1f)?.scaleX(1f)?.scaleY(1f)?.setDuration(SKIP_DURATION_MS)?.start()
            animate().alpha(0f).scaleX(1.04f).scaleY(1.04f).setDuration(SKIP_DURATION_MS)
                .withEndAction { finishNow() }.start()
        }
        return true
    }

    override fun onDetachedFromWindow() {
        anim?.apply {
            removeAllListeners()
            cancel()
        }
        anim = null
        recycleBitmaps()
        super.onDetachedFromWindow()
    }

    override fun onDraw(cv: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val t = prog
        val exitU = clamp01((t - 0.785f) / 0.215f)
        val exitEase = 1f - (1f - exitU).toDouble().pow(2.6).toFloat()
        val bgAlpha = 1f - clamp01((t - 0.785f) / 0.145f)
        val artAlpha = 1f - exitEase
        val exitScale = 1f + 0.048f * exitEase
        val dens = resources.displayMetrics.density
        val sp = resources.displayMetrics.scaledDensity
        val exitDrop = 14f * dens * exitEase

        if (artAlpha <= 0.002f && bgAlpha <= 0.002f) return

        val cx = w / 2f
        val cy = h / 2f
        val baseR = min(w, h) * 0.135f

        // 1. 深紫夜背景 + 中心微紫径向光晕
        if (bgAlpha > 0.002f) {
            cv.drawARGB((255 * bgAlpha).toInt(), 0x12, 0x0E, 0x1D)
            if (aura == null || auraW != w || auraH != h) {
                auraW = w
                auraH = h
                aura = RadialGradient(
                    cx, cy, max(w, h) * 0.62f,
                    intArrayOf(0x4838175A, 0x1825103D, 0x00120E1D),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            paint.shader = aura
            paint.alpha = (255 * bgAlpha).toInt()
            cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            paint.shader = null
        }

        // 计算完整立绘目标框
        val fw = fullArt?.width?.toFloat() ?: 725f
        val fh = fullArt?.height?.toFloat() ?: 982f
        val padX = 12f * dens
        val padTop = 36f * dens
        val padBot = 74f * dens
        val scFull = min((w - 2f * padX) / fw, (h - padTop - padBot) / fh)
        val fullW = fw * scFull * exitScale
        val fullH = fh * scFull * exitScale
        val fullCenterY = padTop + (h - padTop - padBot) / 2f
        val fullL = cx - fullW / 2f
        val fullT = fullCenterY - fullH / 2f
        fullRect.set(fullL, fullT, fullL + fullW, fullT + fullH)

        // 阶段一 & 二（0..0.143）：圆形徽章承接、蓄力收缩并绽出冰青圆环
        if (t < 0.143f) {
            val shrink = if (t < 0.067f) 1.0f else 1.0f - 0.16f * smoothstep(0.067f, 0.143f, t)
            val r = baseR * shrink
            badge?.takeIf { !it.isRecycled }?.let { bmp ->
                paint.style = Paint.Style.FILL
                paint.alpha = (255 * artAlpha).toInt()
                badgeRect.set(cx - r, cy - r, cx + r, cy + r)
                cv.drawBitmap(bmp, null, badgeRect, paint)
            }
            if (t >= 0.075f) {
                val u = clamp01((t - 0.075f) / 0.068f)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.4f * dens
                paint.color = COLOR_CYAN
                paint.alpha = (200 * u * artAlpha).toInt()
                cv.drawCircle(cx, cy, r * (1.02f + 0.30f * u), paint)
            }
        } else {
            // 阶段三（0.143..0.339）：圆形揭幕平滑展开至完整立绘边界
            val u = clamp01((t - 0.143f) / 0.196f)
            val ease = 1f - (1f - u).toDouble().pow(2.8).toFloat()

            val startR = baseR * 0.84f
            val cl = lerp(cx - startR, fullRect.left, ease)
            val ct = lerp(cy - startR, fullRect.top, ease)
            val cr = lerp(cx + startR, fullRect.right, ease)
            val cb = lerp(cy + startR, fullRect.bottom, ease)
            val corner = lerp(startR, 18f * dens + 14f * dens * exitEase, ease)
            clipRect.set(cl, ct, cr, cb)

            val startDrawW = (2f * startR) / 0.60f
            val startDrawH = startDrawW * (fh / fw)
            val startDrawL = cx - startDrawW * 0.483f
            val startDrawT = cy - startDrawH * 0.321f
            drawRect.set(
                lerp(startDrawL, fullRect.left, ease),
                lerp(startDrawT, fullRect.top, ease),
                lerp(startDrawL + startDrawW, fullRect.right, ease),
                lerp(startDrawT + startDrawH, fullRect.bottom, ease)
            )

            clipPath.reset()
            clipPath.addRoundRect(clipRect, corner, corner, Path.Direction.CW)
            cv.save()
            cv.clipPath(clipPath)
            fullArt?.takeIf { !it.isRecycled }?.let { bmp ->
                paint.style = Paint.Style.FILL
                paint.alpha = (255 * artAlpha).toInt()
                cv.drawBitmap(bmp, null, drawRect, paint)
            }
            val badgeMix = 1f - smoothstep(0.143f, 0.225f, t)
            if (badgeMix > 0.01f) {
                badge?.takeIf { !it.isRecycled }?.let { bmp ->
                    paint.alpha = (255 * badgeMix * artAlpha).toInt()
                    cv.drawBitmap(bmp, null, clipRect, paint)
                }
            }
            cv.restore()

            // 冰青/樱粉霜雾双细框呼吸
            val pulse = 0.50f + 0.16f * sin(((t - 0.339f) * 10f).toDouble()).toFloat()
            val ringFade = if (t < 0.339f) 1f else pulse
            if (ringFade > 0.01f && artAlpha > 0.01f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.2f * dens
                paint.color = COLOR_CYAN
                paint.alpha = (210 * ringFade * artAlpha).toInt()
                cv.drawRoundRect(clipRect, corner, corner, paint)

                paint.strokeWidth = 1.2f * dens
                paint.color = COLOR_PINK
                paint.alpha = (185 * ringFade * artAlpha).toInt()
                val inset = 2.4f * dens
                innerBorderRect.set(
                    clipRect.left + inset, clipRect.top + inset,
                    clipRect.right - inset, clipRect.bottom - inset
                )
                val innerCorner = max(2f, corner - 2f * dens)
                cv.drawRoundRect(innerBorderRect, innerCorner, innerCorner, paint)
            }

            // 阶段四（0.335..0.525）：沿四边绽放 14 颗像素爱心与菱形星芒
            if (t in 0.335f..0.525f) {
                val bu = clamp01((t - 0.335f) / 0.185f)
                val be = 1f - (1f - bu).toDouble().pow(2.2).toFloat()
                val ba = (1f - bu) * artAlpha
                val rx = fullRect.width() * 0.50f
                val ry = fullRect.height() * 0.50f
                val fcx = fullRect.centerX()
                val fcy = fullRect.centerY()

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f * dens * (1f - bu)
                paint.color = COLOR_PINK
                paint.alpha = (175 * ba).toInt()
                val ringPad = 8f * dens * be
                burstRingRect.set(
                    fullRect.left - ringPad, fullRect.top - ringPad,
                    fullRect.right + ringPad, fullRect.bottom + ringPad
                )
                cv.drawRoundRect(burstRingRect, 20f * dens, 20f * dens, paint)

                paint.style = Paint.Style.FILL
                for (i in PARTICLE_ANG.indices) {
                    var px = fcx + cos(PARTICLE_ANG[i].toDouble()).toFloat() * rx * (PARTICLE_RAD[i] + 0.14f * be)
                    var py = fcy + sin(PARTICLE_ANG[i].toDouble()).toFloat() * ry * (PARTICLE_RAD[i] + 0.10f * be)
                    px = px.coerceIn(10f * dens, w - 10f * dens)
                    py = py.coerceIn(14f * dens, h - 14f * dens)
                    val sz = (5f + (i % 3) * 2.2f) * dens * (1f - 0.35f * bu)
                    paint.color = PARTICLE_COL[i]
                    paint.alpha = (240 * ba).toInt()
                    if (i % 2 == 0) {
                        drawPixelHeart(cv, px, py, sz * 0.24f)
                    } else {
                        drawDiamond(cv, px, py, sz)
                    }
                }
            }
        }

        // 底部轻盈铭牌
        val labelAlpha = smoothstep(0.05f, 0.18f, t) * (1f - clamp01(exitU * 1.4f))
        if (labelAlpha > 0.01f) {
            val ty = min(h - 26f * dens, fullRect.bottom + 28f * dens) + exitDrop
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = titleTypeface
            textPaint.textSize = 15f * sp
            textPaint.color = 0xFFF2F5FF.toInt()
            textPaint.alpha = (245 * labelAlpha).toInt()
            cv.drawText(titleText, cx, ty, textPaint)

            if (subtitleText.isNotBlank()) {
                textPaint.typeface = subtitleTypeface
                textPaint.textSize = 10f * sp
                textPaint.color = 0xFFF49AB9.toInt()
                textPaint.alpha = (225 * labelAlpha).toInt()
                cv.drawText(subtitleText, cx, ty + 18f * dens, textPaint)
            }
            textPaint.textAlign = Paint.Align.LEFT
        }

        paint.alpha = 255
        paint.style = Paint.Style.FILL
    }

    private fun drawDiamond(cv: Canvas, x: Float, y: Float, sz: Float) {
        shapePath.reset()
        shapePath.moveTo(x, y - sz)
        shapePath.lineTo(x + sz * 0.72f, y)
        shapePath.lineTo(x, y + sz)
        shapePath.lineTo(x - sz * 0.72f, y)
        shapePath.close()
        cv.drawPath(shapePath, paint)
    }

    private fun drawPixelHeart(cv: Canvas, cx: Float, cy: Float, unit: Float) {
        val ox = cx - 4f * unit
        val oy = cy - 3f * unit
        for (r in HEART_ROWS.indices) {
            val m = HEART_ROWS[r]
            for (c in 0 until 8) {
                if ((m and (1 shl (7 - c))) != 0) {
                    cv.drawRect(
                        ox + c * unit, oy + r * unit,
                        ox + (c + 1) * unit, oy + (r + 1) * unit,
                        paint
                    )
                }
            }
        }
    }

    companion object {
        private const val TOTAL_DURATION_MS = 2240L
        private const val SKIP_DURATION_MS = 240L
        private const val COLOR_CYAN = 0xFF00E5FF.toInt()
        private const val COLOR_PINK = 0xFFFF2A6D.toInt()

        private val HEART_ROWS = intArrayOf(
            0b01100110, 0b11111111, 0b11111111, 0b01111110, 0b00111100, 0b00011000
        )
        private val PARTICLE_ANG = floatArrayOf(
            -2.85f, -2.40f, -1.90f, -1.25f, -0.75f, -0.30f, 0.15f,
            0.55f, 1.05f, 1.65f, 2.15f, 2.60f, 2.95f, -0.05f
        )
        private val PARTICLE_RAD = floatArrayOf(
            0.92f, 1.02f, 0.88f, 0.96f, 1.04f, 0.90f, 0.98f,
            0.94f, 1.02f, 0.90f, 0.98f, 1.04f, 0.92f, 0.86f
        )
        private val PARTICLE_COL = intArrayOf(
            0xFFFF2A6D.toInt(), 0xFF00E5FF.toInt(), 0xFFFFD84D.toInt(), 0xFFFF4785.toInt(),
            0xFF00E5FF.toInt(), 0xFFFF2A6D.toInt(), 0xFFFFD84D.toInt(), 0xFF00E5FF.toInt(),
            0xFFFF2A6D.toInt(), 0xFFFFD84D.toInt(), 0xFF00E5FF.toInt(), 0xFFFF4785.toInt(),
            0xFFFFD84D.toInt(), 0xFF2EFF7B.toInt()
        )

        private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

        private fun smoothstep(a: Float, b: Float, x: Float): Float {
            val t = clamp01((x - a) / (b - a))
            return t * t * (3f - 2f * t)
        }

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    }
}
