package com.kanatix.kayit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Videonun üstünde, kenarları çekilerek görüntüyü kırpma çerçevesi.
 * Değerler 0..1 arasında (sol, üst, sağ, alt).
 */
class KirpmaCercevesi @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    var sol = 0f; var ust = 0f; var sag = 1f; var alt = 1f
    var degisti: (() -> Unit)? = null

    private val yogunluk = resources.displayMetrics.density
    private val karanlik = Paint().apply { color = Color.argb(150, 0, 0, 0) }
    private val cizgi = Paint().apply {
        color = Color.parseColor("#F2B233"); style = Paint.Style.STROKE; strokeWidth = 2.5f * yogunluk; isAntiAlias = true
    }
    private val tutamak = Paint().apply { color = Color.parseColor("#F2B233"); isAntiAlias = true }
    private val enAz = 0.15f

    fun sifirla() { sol = 0f; ust = 0f; sag = 1f; alt = 1f; invalidate(); degisti?.invoke() }
    fun kirpildiMi() = sol > 0.005f || ust > 0.005f || sag < 0.995f || alt < 0.995f

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val r = RectF(sol * w, ust * h, sag * w, alt * h)
        c.drawRect(0f, 0f, w, r.top, karanlik)
        c.drawRect(0f, r.bottom, w, h, karanlik)
        c.drawRect(0f, r.top, r.left, r.bottom, karanlik)
        c.drawRect(r.right, r.top, w, r.bottom, karanlik)
        c.drawRect(r, cizgi)
        val t = 7f * yogunluk
        c.drawCircle(r.centerX(), r.top, t, tutamak)
        c.drawCircle(r.centerX(), r.bottom, t, tutamak)
        c.drawCircle(r.left, r.centerY(), t, tutamak)
        c.drawCircle(r.right, r.centerY(), t, tutamak)
        c.drawCircle(r.left, r.top, t, tutamak); c.drawCircle(r.right, r.top, t, tutamak)
        c.drawCircle(r.left, r.bottom, t, tutamak); c.drawCircle(r.right, r.bottom, t, tutamak)
    }

    private var tSol = false; private var tUst = false; private var tSag = false; private var tAlt = false
    private var tasima = false
    private var sonX = 0f; private var sonY = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return false
        val x = e.x / w; val y = e.y / h
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val esikX = 28f * yogunluk / w; val esikY = 28f * yogunluk / h
                val icerdeY = y > ust - esikY && y < alt + esikY
                val icerdeX = x > sol - esikX && x < sag + esikX
                tSol = abs(x - sol) < esikX && icerdeY
                tSag = abs(x - sag) < esikX && icerdeY
                tUst = abs(y - ust) < esikY && icerdeX
                tAlt = abs(y - alt) < esikY && icerdeX
                tasima = !(tSol || tSag || tUst || tAlt) && x in sol..sag && y in ust..alt
                sonX = x; sonY = y
                parent?.requestDisallowInterceptTouchEvent(true)
                return tSol || tSag || tUst || tAlt || tasima
            }
            MotionEvent.ACTION_MOVE -> {
                if (tasima) {
                    val dx = (x - sonX).coerceIn(-sol, 1f - sag)
                    val dy = (y - sonY).coerceIn(-ust, 1f - alt)
                    sol += dx; sag += dx; ust += dy; alt += dy
                } else {
                    if (tSol) sol = x.coerceIn(0f, sag - enAz)
                    if (tSag) sag = x.coerceIn(sol + enAz, 1f)
                    if (tUst) ust = y.coerceIn(0f, alt - enAz)
                    if (tAlt) alt = y.coerceIn(ust + enAz, 1f)
                }
                sonX = x; sonY = y
                invalidate(); degisti?.invoke()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tSol = false; tSag = false; tUst = false; tAlt = false; tasima = false
                return true
            }
        }
        return false
    }
}
