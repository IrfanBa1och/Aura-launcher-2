package com.aura.launcher

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.util.Calendar
import kotlin.math.*

class AuraView(ctx: Context, private val prefs: Prefs) : View(ctx) {

    var onLaunch: ((String) -> Unit)? = null

    private var S = 1f
    private var W = 240f
    private var H = 480f

    private val startMs = SystemClock.uptimeMillis()
    private var lastMs = 0f
    private var t = 0f

    private var page = 0f
    private var targetPage = 0f
    private var drawerP = 0f
    private var drawerTarget = 0f
    private var drawerScroll = 0f
    private var appsScroll = 0f
    private var scrollMoved = 0f

    private var allApps: List<AppRepo.App> = emptyList()

    private val digitPrev = arrayOf('0','0','0','0')
    private val digitCur  = arrayOf('0','0','0','0')
    private val digitAt   = floatArrayOf(-9f,-9f,-9f,-9f)

    private val stars = Array(50) { floatArrayOf((Math.random()*240).toFloat(), (Math.random()*260).toFloat(), 0.4f+(Math.random()).toFloat()*1.1f, (Math.random()*6.28f).toFloat()) }
    private val clouds = Array(4) { i -> floatArrayOf(30f+i*55f, 150f+(i%3)*30f, 0.7f+(i%3)*0.2f, 6f+i*2f) }

    private var auraX = -999f
    private var auraY = -999f
    private var auraI = 0f
    private var auraDown = false
    private class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, var age: Float, var max: Float)
    private val sparks = ArrayList<Spark>()

    private var downX = 0f; private var downY = 0f; private var downMs = 0L
    private var swipeHandled = false
    private var lastY = 0f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val path = Path()
    private val rect = RectF()
    private val iconCache = HashMap<String, Bitmap>()

    // ---- Layout (design units, W = 240) ----
    private val ICON = 26f
    private val HOME_ROW_H = 48f
    // bottom-anchored (set in onSizeChanged)
    private var homeRow0 = 340f
    private var homeRow1 = 388f
    private var dockY = 442f
    private var dockBoxTop = 418f
    private var dockBoxBot = 466f
    // drawer / apps page
    private val DR_GRID_TOP = 68f
    private val DR_ROW_H = 46f
    private val DR_BOT_PAD = 20f
    private val DR_COLS = 4
    private val AP_GRID_TOP = 148f
    private val AP_ROW_H = 46f
    private val AP_BOT_PAD = 20f
    private val AP_COLS = 4

    init {
        p.isFilterBitmap = true
        p.isDither = true
    }

    fun setApps(list: List<AppRepo.App>) { allApps = list; iconCache.clear() }
    fun collapseDrawer() { drawerTarget = 0f; targetPage = 0f }

    fun handleBack() {
        if (drawerTarget > 0.5f || drawerP > 0.5f) { drawerTarget = 0f; return }
        if (targetPage != 0f || abs(page) > 0.01f) { targetPage = 0f; return }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w <= 0 || h <= 0) return
        S = w / 240f
        W = 240f
        H = h / S
        // Bottom-anchor the home grid + dock (approx 42 units from bottom edge)
        dockY = H - 42f
        dockBoxTop = H - 66f
        dockBoxBot = H - 14f
        homeRow1 = H - 98f
        homeRow0 = homeRow1 - HOME_ROW_H
        iconCache.clear()
    }

    // ---------------------------------------------------------------- frame
    override fun onDraw(canvas: Canvas) {
        try { renderFrame(canvas) }
        catch (e: Throwable) {
            android.util.Log.e("AURA", "onDraw crashed", e)
            canvas.drawColor(0xFF000000.toInt())
            val ep = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 8f * S }
            canvas.drawText("Aura draw error:", 8f * S, 24f * S, ep)
            ep.color = Color.rgb(255, 150, 150)
            canvas.drawText("${e::class.java.simpleName}: ${e.message ?: ""}", 8f * S, 38f * S, ep)
            ep.color = Color.WHITE
            e.stackTrace.take(14).forEachIndexed { i, el ->
                canvas.drawText("${el.className.substringAfterLast('.')}:${el.lineNumber}",
                    8f * S, (54 + i * 10) * S, ep)
            }
            postInvalidateDelayed(1500)
        }
    }

    private fun renderFrame(canvas: Canvas) {
        val now = (SystemClock.uptimeMillis() - startMs) / 1000f
        val dt = if (lastMs == 0f) 0f else (now - lastMs).coerceAtMost(0.1f)
        lastMs = now; t = now
        step(dt)
        canvas.save()
        canvas.scale(S, S)
        drawScene(canvas)
        drawClock(canvas)
        drawQuick(canvas)
        drawAppsPage(canvas)
        drawHome(canvas)
        drawDock(canvas)
        drawDrawer(canvas)
        drawAura(canvas)
        canvas.restore()
        postInvalidateOnAnimation()
    }

    private fun step(dt: Float) {
        page += (targetPage - page) * min(1f, dt * 12f)
        drawerP += (drawerTarget - drawerP) * min(1f, dt * 14f)
        val f = timeDigits()
        val want = charArrayOf(f[0], f[1], f[2], f[3])
        for (i in 0..3) {
            if (digitCur[i] != want[i]) {
                digitPrev[i] = digitCur[i]
                digitCur[i] = want[i]
                digitAt[i] = t
            }
        }
        if (!auraDown) auraI = max(0f, auraI - dt * 3f)
        else auraI = min(1f, auraI + dt * 5f)
        val it = sparks.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.age += dt; s.x += s.vx * dt; s.y += s.vy * dt; s.vy -= dt * 8f
            if (s.age >= s.max) it.remove()
        }
    }

    // ---------------------------------------------------------------- scene
    private fun drawScene(c: Canvas) {
        val hour = nowHour()
        val sky = Palettes.forHour(hour)
        val night = if (hour < 4.5 || hour > 20.5) 1f else if (hour in 6.5..18.5) 0f
            else if (hour <= 6.5) (6.5f - hour.toFloat()) / 2f else (hour.toFloat() - 18.5f) / 2f

        p.shader = LinearGradient(0f, 0f, 0f, H,
            intArrayOf(sky.top, sky.mid, sky.hor, sky.hor),
            floatArrayOf(0f, .42f, .68f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, p)
        p.shader = null

        if (night > 0.02f) {
            for (s in stars) {
                val a = night * (0.4f + 0.6f * (0.5f + 0.5f * sin(t * 1.7f + s[3])))
                p.color = Color.argb((a * 255).toInt(), 255, 255, 255)
                c.drawCircle(s[0], s[1], s[2], p)
            }
        }

        val sunU = ((hour - 6) / 12.0).coerceIn(0.0, 1.0).toFloat()
        val (sx, sy) = bez(sunU)
        val sunA = if (hour < 5.4 || hour > 18.6) 0f
            else min(1f, min((hour - 5.4).toFloat() / .6f, (18.6f - hour.toFloat()) / .6f))
        if (sunA > 0.02f) {
            drawGlow(c, sx, sy, 78f, Color.argb((130 * sunA).toInt(), 255, 214, 130))
            p.color = Color.argb((255 * sunA).toInt(), 255, 220, 130)
            c.drawCircle(sx, sy, 18f, p)
            p.color = Color.argb((200 * sunA).toInt(), 255, 255, 240)
            c.drawCircle(sx - 4f, sy - 4f, 8f, p)
        }
        val moonU = (((hour + 12) % 24 - 18 + 24) % 24) / 12.0
        val mA = if (hour in 18.0..23.9 || hour < 6.0) 1f else 0f
        if (mA > 0.02f) {
            val (mx, my) = bez(moonU.toFloat())
            drawGlow(c, mx, my, 62f, Color.argb((80 * mA).toInt(), 200, 215, 255))
            p.color = Color.rgb(235, 240, 255)
            c.drawCircle(mx, my, 16f, p)
        }

        p.color = Color.argb((sky.cloudA * 255).toInt(),
            (sky.cloud shr 16 and 0xFF), (sky.cloud shr 8 and 0xFF), (sky.cloud and 0xFF))
        for (cl in clouds) {
            val cx = (cl[0] + t * cl[3]) % (W + 160f) - 80f
            c.drawOval(cx - 34 * cl[2], cl[1] - 10 * cl[2], cx + 34 * cl[2], cl[1] + 10 * cl[2], p)
            c.drawOval(cx - 56 * cl[2], cl[1] - 4 * cl[2], cx - 6 * cl[2], cl[1] + 8 * cl[2], p)
            c.drawOval(cx + 6 * cl[2], cl[1] - 6 * cl[2], cx + 58 * cl[2], cl[1] + 8 * cl[2], p)
        }

        ridge(c, sky.r0, 0.45f * H, 10f, 0.5f, 0.30f, 30f)
        ridge(c, sky.r1, 0.55f * H, 12f, 2.0f, 0.40f, 60f)
        ridge(c, sky.r2, 0.68f * H, 14f, 4.0f, 0.50f, 100f)

        when (prefs.style) {
            0 -> drawAurora(c, night)
            1 -> drawMist(c)
            2 -> drawLake(c, sky)
        }
    }

    private fun drawGlow(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        p.shader = RadialGradient(x, y, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p)
        p.shader = null
    }

    private fun ridge(c: Canvas, col: Int, baseY: Float, amp: Float, ph: Float, spd: Float, parX: Float) {
        path.reset()
        path.moveTo(0f, H)
        val shift = page * parX
        var x = 0f
        while (x <= W) {
            val xx = x + shift
            val y = baseY + amp * sin(xx * .021f + ph) + amp * .45f * sin(xx * .047f + ph * 2 + t * spd)
            path.lineTo(x, y)
            x += 6f
        }
        path.lineTo(W, H)
        path.close()
        p.color = col
        c.drawPath(path, p)
    }

    private fun drawAurora(c: Canvas, night: Float) {
        if (night < 0.05f) return
        val m = 0.12f + 0.75f * night
        p.shader = null
        for (k in 0 until 3) {
            val y0 = H * 0.58f + k * 26f
            val hue = (1 - night) * (330 + k * 30 + 30 * sin(t * .4f + k)) + night * (140 + k * 50)
            val hh = ((hue % 360 + 360) % 360)
            val col = Color.HSVToColor(floatArrayOf(hh, 0.7f, 0.65f))
            p.shader = LinearGradient(0f, y0 - 20f, 0f, y0 + 90f,
                intArrayOf(Color.TRANSPARENT,
                    Color.argb((.5f * m * 255).toInt(), Color.red(col), Color.green(col), Color.blue(col)),
                    Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP)
            path.reset()
            path.moveTo(0f, y0)
            var x = 0f
            while (x <= W) { path.lineTo(x, y0 + 20f * sin(x * .02f + t * .7f + k * 2)); x += 8f }
            x = W
            while (x >= 0f) { path.lineTo(x, y0 + 90f + 14f * sin(x * .025f - t * .5f + k)); x -= 8f }
            path.close()
            c.drawPath(path, p)
        }
        p.shader = null
    }

    private fun drawMist(c: Canvas) {
        for (k in 0 until 3) {
            val cx = ((t * (6 + k * 4) + k * 110) % (W + 240f)) - 120f
            val cy = H * (0.66f + k * 0.07f)
            p.color = Color.argb(30, 255, 255, 255)
            c.drawOval(cx - 110f, cy - 16f, cx + 110f, cy + 16f, p)
            c.drawOval(cx - 80f, cy - 10f, cx + 80f, cy + 10f, p)
        }
    }

    private fun drawLake(c: Canvas, sky: Sky) {
        val y0 = H * 0.77f
        p.shader = LinearGradient(0f, y0, 0f, H, sky.hor, sky.mid, Shader.TileMode.CLAMP)
        c.drawRect(0f, y0, W, H, p)
        p.shader = null
        p.color = Color.argb(50, 255, 255, 255)
        c.drawRect(0f, y0, W, y0 + 1f, p)
        for (j in 0 until 10) {
            val yy = y0 + 10f + j * ((H - y0 - 14f) / 10f)
            val xx = ((j * 57 + t * (8 + j)) % (W + 60f)) - 30f
            p.color = Color.argb(35, 255, 255, 255)
            c.drawRect(xx, yy, xx + 22f + (j % 3) * 10f, yy + 1f, p)
        }
    }

    // ---------------------------------------------------------------- clock
    private val SH = arrayOf(
        floatArrayOf(18f, 11f, 18f, 11f),
        floatArrayOf(11f, 18f, 11f, 18f),
        floatArrayOf(16f, 16f, 9f, 16f),
        floatArrayOf(9f, 16f, 16f, 16f))
    private val WSD = floatArrayOf(50f, 44f, 40f, 36f)
    private val HSD = floatArrayOf(66f, 58f, 52f, 46f)
    private val YO  = floatArrayOf(-7f, 5f, -5f, 7f)
    private val GP  = floatArrayOf(0f, 7f, 13f, 7f)
    private val CX = 120f
    private val CY = 205f

    private fun drawClock(c: Canvas) {
        var x = CX - 98.5f
        val cxs = FloatArray(4)
        for (i in 0 until 4) { x += GP[i]; cxs[i] = x + WSD[i] / 2f; x += WSD[i] }

        for (i in 0 until 4) {
            val w = WSD[i]; val h = HSD[i]
            val cx = cxs[i] + sin(t * 1.3f + i * 1.2f) * 1.3f
            val cy = CY - 2f + YO[i] + sin(t * 1.3f + i * 1.2f) * 1.3f
            drawStone(c, i, cx, cy, w, h)
        }

        val ap = amPm()
        if (ap.isNotEmpty()) {
            rect.set(CX - 16f, CY + 43f, CX + 16f, CY + 61f)
            p.color = Color.argb(60, 255, 255, 255); c.drawRoundRect(rect, 9f, 9f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f
            p.color = Color.argb(110, 255, 255, 255); c.drawRoundRect(rect, 9f, 9f, p)
            p.style = Paint.Style.FILL
            tp.color = Color.WHITE; tp.textSize = 9.5f; tp.textAlign = Paint.Align.CENTER
            tp.isFakeBoldText = true
            c.drawText(ap, CX, CY + 55.5f, tp)
            tp.isFakeBoldText = false
        }
    }

    private fun drawStone(c: Canvas, i: Int, cx: Float, cy: Float, w: Float, h: Float) {
        val k = min(w, h) / 40f
        val radii = floatArrayOf(
            SH[i][0] * k, SH[i][0] * k,
            SH[i][1] * k, SH[i][1] * k,
            SH[i][2] * k, SH[i][2] * k,
            SH[i][3] * k, SH[i][3] * k)
        rect.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        path.reset()
        path.addRoundRect(rect, radii, Path.Direction.CW)

        p.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
            Color.argb(75, 255, 255, 255),
            Color.argb(160, 150, 175, 200), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f
        p.color = Color.argb(150, 255, 255, 255); c.drawPath(path, p)
        p.style = Paint.Style.FILL

        val digit = digitCur[i]
        val oldDigit = digitPrev[i]
        val roll = ((t - digitAt[i]) / 0.5f).coerceIn(0f, 1f)
        val sz = h * 0.64f
        tp.textSize = sz
        tp.textAlign = Paint.Align.CENTER
        tp.color = Color.argb(240, 30, 40, 60)
        val fm = tp.fontMetrics
        val yOff = -(fm.ascent + fm.descent) / 2f
        if (roll >= 1f) {
            c.drawText(digit.toString(), cx, cy + yOff, tp)
        } else {
            val e = 1f - (1f - roll).pow(3)
            val d = sz * 0.9f
            tp.alpha = ((1f - e) * 255).toInt()
            c.drawText(oldDigit.toString(), cx, cy + yOff - e * d, tp)
            tp.alpha = (e * 255).toInt()
            c.drawText(digit.toString(), cx, cy + yOff + (1f - e) * d, tp)
            tp.alpha = 255
        }
    }

    // ---------------------------------------------------------------- icon
    private fun getIconBitmap(app: AppRepo.App, targetPx: Int): Bitmap? {
        if (targetPx <= 0) return null
        val key = "${app.pkg}@$targetPx"
        iconCache[key]?.let { return it }
        val d = app.icon ?: return null
        return try {
            val bmp = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val c2 = Canvas(bmp)
            d.setBounds(0, 0, targetPx, targetPx)
            d.draw(c2)
            iconCache[key] = bmp
            bmp
        } catch (_: Throwable) { null }
    }

    /** Draw icon directly on the background — no plate, no mask. Icons show their original shape. */
    private fun drawIcon(c: Canvas, cx: Float, cy: Float, app: AppRepo.App,
                         iconSz: Float = ICON, showLabel: Boolean = true, labelSize: Float = 9f) {
        rect.set(cx - iconSz / 2, cy - iconSz / 2, cx + iconSz / 2, cy + iconSz / 2)
        val bmp = getIconBitmap(app, (iconSz * S).toInt())
        if (bmp != null) {
            c.drawBitmap(bmp, null, rect, p)
        } else {
            tp.color = Color.argb(235, 30, 40, 60); tp.textSize = iconSz * .5f
            tp.textAlign = Paint.Align.CENTER
            val fm = tp.fontMetrics; val yOff = -(fm.ascent + fm.descent) / 2f
            c.drawText(app.name.take(1), cx, cy + yOff, tp)
        }
        if (showLabel) {
            tp.color = Color.WHITE; tp.textSize = labelSize; tp.textAlign = Paint.Align.CENTER
            tp.setShadowLayer(3f, 0f, 1f, Color.argb(200, 0, 0, 0))
            val label = if (app.name.length > 11) app.name.take(10) + "…" else app.name
            c.drawText(label, cx, cy + iconSz / 2 + labelSize + 1f, tp)
            tp.clearShadowLayer()
        }
    }

    // ---------------------------------------------------------------- home
    private fun drawHome(c: Canvas) {
        val a = 1f - min(1f, abs(page))
        if (a <= 0.01f) return
        c.save()
        c.saveAlpha(a * (1f - drawerP))
        c.translate(-page * W, 0f)

        rect.set(14f, 38f, W - 14f, 72f)
        p.color = Color.argb(50, 255, 255, 255); c.drawRoundRect(rect, 17f, 17f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f
        p.color = Color.argb(80, 255, 255, 255); c.drawRoundRect(rect, 17f, 17f, p)
        p.style = Paint.Style.FILL
        tp.color = Color.argb(220, 255, 255, 255); tp.textSize = 11f; tp.textAlign = Paint.Align.LEFT
        c.drawText("Search apps or the web", 50f, 60f, tp)

        val cal = Calendar.getInstance()
        val days = arrayOf("Sunday","Monday","Tuesday","Wednesday","Thursday","Friday","Saturday")
        val months = arrayOf("January","February","March","April","May","June","July","August","September","October","November","December")
        val dateStr = "${days[cal.get(Calendar.DAY_OF_WEEK) - 1]}, ${cal.get(Calendar.DAY_OF_MONTH)} ${months[cal.get(Calendar.MONTH)]}"
        tp.color = Color.WHITE; tp.textSize = 11f
        c.drawText(dateStr, 16f, 96f, tp)

        val n = min(8, allApps.size)
        for (i in 0 until n) {
            val col = i % 4; val row = i / 4
            val cx = (W / 4) * col + W / 8
            val cy = if (row == 0) homeRow0 else homeRow1
            drawIcon(c, cx, cy, allApps[i])
        }

        c.restore()
        c.restore()
    }

    private fun drawQuick(c: Canvas) {
        if (page >= 0f) return
        val a = 1f - min(1f, abs(page + 1f))
        if (a <= 0.01f) return
        c.save()
        c.saveAlpha(a * (1f - drawerP))
        c.translate(-(page + 1f) * W, 0f)

        tp.color = Color.WHITE; tp.textSize = 17f; tp.textAlign = Paint.Align.LEFT; tp.isFakeBoldText = true
        c.drawText("Quick access", 24f, 100f, tp)
        tp.isFakeBoldText = false
        tp.color = Color.argb(180, 255, 255, 255); tp.textSize = 11f
        c.drawText("Your most-used apps", 24f, 120f, tp)
        for (i in 0 until min(5, allApps.size)) {
            val y = 142f + i * 52f
            rect.set(14f, y, W - 14f, y + 44f)
            p.color = Color.argb(35, 255, 255, 255); c.drawRoundRect(rect, 22f, 22f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = Color.argb(55, 255, 255, 255)
            c.drawRoundRect(rect, 22f, 22f, p); p.style = Paint.Style.FILL
            drawIcon(c, 40f, y + 22f, allApps[i], iconSz = 26f, showLabel = false)
            tp.color = Color.WHITE; tp.textSize = 13f; tp.textAlign = Paint.Align.LEFT
            c.drawText(allApps[i].name, 64f, y + 27f, tp)
        }

        c.restore()
        c.restore()
    }

    private fun drawAppsPage(c: Canvas) {
        if (page <= 0f) return
        val a = min(1f, page)
        if (a <= 0.01f) return
        c.save()
        c.saveAlpha(a * (1f - drawerP))
        c.translate(-(page - 1f) * W, 0f)

        tp.color = Color.WHITE; tp.textSize = 17f; tp.textAlign = Paint.Align.LEFT; tp.isFakeBoldText = true
        c.drawText("All apps", 24f, 100f, tp)
        tp.isFakeBoldText = false
        tp.color = Color.argb(180, 255, 255, 255); tp.textSize = 11f
        c.drawText("${allApps.size} apps installed", 24f, 120f, tp)

        val maxScroll = apMaxScroll()
        val scroll = appsScroll.coerceIn(0f, maxScroll)

        val rows = (allApps.size + AP_COLS - 1) / AP_COLS
        for (i in 0 until rows) {
            for (col in 0 until AP_COLS) {
                val idx = i * AP_COLS + col
                if (idx >= allApps.size) break
                val cx = (W / AP_COLS) * col + W / (AP_COLS * 2)
                val cy = AP_GRID_TOP + i * AP_ROW_H - scroll
                if (cy < -AP_ROW_H || cy > H + AP_ROW_H) continue
                drawIcon(c, cx, cy, allApps[idx])
            }
        }
        if (maxScroll > 1f) drawScrollbar(c, AP_GRID_TOP, H - AP_BOT_PAD, maxScroll, scroll)

        c.restore()
        c.restore()
    }

    private fun drawDock(c: Canvas) {
        if (page > 0.5f) return
        val a = 1f - min(1f, abs(page)) * 0.3f
        c.save()
        c.saveAlpha(a * (1f - drawerP))
        rect.set(16f, dockBoxTop, W - 16f, dockBoxBot)
        p.color = Color.argb(45, 255, 255, 255); c.drawRoundRect(rect, 24f, 24f, p)
        val dock = allApps.take(4)
        for (i in dock.indices) {
            val cx = 16f + (W - 32f) / 8f + i * (W - 32f) / 4f
            drawIcon(c, cx, dockY, dock[i], iconSz = 26f, showLabel = false)
        }
        c.restore()
        c.restore()
    }

    // ---------------------------------------------------------------- drawer
    private fun drMaxScroll(): Float {
        val rows = (allApps.size + DR_COLS - 1) / DR_COLS
        val contentH = rows * DR_ROW_H
        val visibleH = H - DR_GRID_TOP - DR_BOT_PAD
        return max(0f, contentH - visibleH)
    }
    private fun apMaxScroll(): Float {
        val rows = (allApps.size + AP_COLS - 1) / AP_COLS
        val contentH = rows * AP_ROW_H
        val visibleH = H - AP_GRID_TOP - AP_BOT_PAD
        return max(0f, contentH - visibleH)
    }

    private fun drawScrollbar(c: Canvas, top: Float, bottom: Float, maxScroll: Float, scroll: Float) {
        val trackX = W - 5f
        val trackH = bottom - top
        val visibleH = trackH
        val contentH = visibleH + maxScroll
        val thumbH = max(28f, trackH * visibleH / contentH)
        val t01 = if (maxScroll > 0f) (scroll / maxScroll).coerceIn(0f, 1f) else 0f
        val thumbTop = top + (trackH - thumbH) * t01
        rect.set(trackX - 1.5f, thumbTop, trackX + 1.5f, thumbTop + thumbH)
        p.color = Color.argb(130, 200, 220, 240)
        c.drawRoundRect(rect, 1.5f, 1.5f, p)
    }

    private fun drawDrawer(c: Canvas) {
        if (drawerP < 0.01f) return
        val y0 = (1f - drawerP) * H
        c.save(); c.translate(0f, y0)

        // Fully opaque background
        p.color = Color.rgb(8, 12, 24)
        path.reset()
        path.addRoundRect(0f, 0f, W, H + 4f,
            floatArrayOf(22f, 22f, 22f, 22f, 0f, 0f, 0f, 0f), Path.Direction.CW)
        c.drawPath(path, p)

        // Handle
        rect.set(W / 2 - 16f, 8f, W / 2 + 16f, 11f)
        p.color = Color.argb(80, 255, 255, 255); c.drawRoundRect(rect, 2f, 2f, p)

        // Header
        rect.set(14f, 22f, W - 14f, 54f)
        p.color = Color.argb(35, 255, 255, 255); c.drawRoundRect(rect, 16f, 16f, p)
        tp.color = Color.argb(220, 255, 255, 255); tp.textSize = 11f; tp.textAlign = Paint.Align.LEFT
        c.drawText("${allApps.size} apps · scroll to browse", 34f, 42f, tp)

        val maxScroll = drMaxScroll()
        val scroll = drawerScroll.coerceIn(0f, maxScroll)

        val rows = (allApps.size + DR_COLS - 1) / DR_COLS
        for (i in 0 until rows) {
            for (col in 0 until DR_COLS) {
                val idx = i * DR_COLS + col
                if (idx >= allApps.size) break
                val cx = (W / DR_COLS) * col + W / (DR_COLS * 2)
                val cy = DR_GRID_TOP + i * DR_ROW_H - scroll
                if (cy < -DR_ROW_H || cy > H + DR_ROW_H) continue
                drawIcon(c, cx, cy, allApps[idx])
            }
        }

        if (maxScroll > 1f) drawScrollbar(c, DR_GRID_TOP, H - DR_BOT_PAD, maxScroll, scroll)

        c.restore()
    }

    // ---------------------------------------------------------------- aura
    private fun drawAura(c: Canvas) {
        if (auraI > 0.01f) {
            p.shader = RadialGradient(auraX, auraY, 70f,
                Color.argb((100 * auraI).toInt(), 156, 200, 217),
                Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(auraX, auraY, 70f, p)
            p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f
            p.color = Color.argb((160 * auraI).toInt(), 220, 240, 255)
            c.drawCircle(auraX, auraY, 18f + (1f - auraI) * 30f, p)
            p.style = Paint.Style.FILL
        }
        for (s in sparks) {
            val a = 1f - s.age / s.max
            p.color = Color.argb((a * 200).toInt(), 220, 240, 255)
            c.drawCircle(s.x, s.y, 1.5f, p)
        }
    }

    // ---------------------------------------------------------------- touch
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val dx = e.x / S; val dy = e.y / S
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; downMs = SystemClock.uptimeMillis()
                swipeHandled = false
                scrollMoved = 0f
                auraX = dx; auraY = dy; auraDown = true
                spawnSparks(dx, dy)
                lastY = e.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val prevX = auraX; val prevY = auraY
                auraX = dx; auraY = dy
                val moved = hypot((dx - prevX).toDouble(), (dy - prevY).toDouble())
                if (moved > 1.5) spawnSparks(dx, dy)

                val delta = (e.y - lastY) / S
                // CORRECT: subtract delta so swipe-up scrolls content up
                if (drawerP > 0.5f) {
                    val old = drawerScroll
                    drawerScroll = (drawerScroll - delta).coerceIn(0f, drMaxScroll())
                    scrollMoved += abs(drawerScroll - old)
                } else if (page > 0.9f) {
                    val old = appsScroll
                    appsScroll = (appsScroll - delta).coerceIn(0f, apMaxScroll())
                    scrollMoved += abs(appsScroll - old)
                }

                if (!swipeHandled && hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > 40.0) {
                    swipeHandled = true
                }
                lastY = e.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                auraDown = false
                val dxp = e.x - downX; val dyp = e.y - downY
                val dist = hypot(dxp.toDouble(), dyp.toDouble())
                if (dist < 40.0 && SystemClock.uptimeMillis() - downMs < 500) {
                    handleTap(dx, dy)
                } else if (abs(dxp) > abs(dyp)) {
                    val cur = when {
                        page > 0.5f -> 1
                        page < -0.5f -> -1
                        else -> 0
                    }
                    if (dxp < -50) targetPage = (cur + 1).coerceAtMost(1).toFloat()
                    else if (dxp > 50) targetPage = (cur - 1).coerceAtLeast(-1).toFloat()
                } else {
                    if (page > 0.5f) {
                        // apps page — vertical gesture already handled by scroll
                    } else if (drawerTarget > 0.5f) {
                        // Close only if at top of list AND user didn't scroll this gesture
                        if (dyp > 50 && drawerScroll < 1f && scrollMoved < 30f) {
                            drawerTarget = 0f
                        }
                    } else {
                        if (dyp < -50) {
                            drawerTarget = 1f
                            drawerScroll = 0f
                        }
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    private fun spawnSparks(x: Float, y: Float) {
        for (k in 0 until 2) {
            val a = Math.random() * 6.28
            sparks.add(Spark(x, y, cos(a).toFloat() * 20f, sin(a).toFloat() * 20f,
                0f, 0.5f + Math.random().toFloat() * 0.5f))
        }
        if (sparks.size > 200) while (sparks.size > 200) sparks.removeAt(0)
    }

    private fun handleTap(x: Float, y: Float) {
        if (drawerP > 0.5f) {
            val scroll = drawerScroll.coerceIn(0f, drMaxScroll())
            val rows = (allApps.size + DR_COLS - 1) / DR_COLS
            for (i in 0 until rows) {
                for (col in 0 until DR_COLS) {
                    val idx = i * DR_COLS + col
                    if (idx >= allApps.size) break
                    val cx = (W / DR_COLS) * col + W / (DR_COLS * 2)
                    val cy = DR_GRID_TOP + i * DR_ROW_H - scroll
                    if (abs(x - cx) < 20f && abs(y - cy) < 22f) {
                        onLaunch?.invoke(allApps[idx].pkg); return
                    }
                }
            }
            return
        }
        if (page > 0.5f) {
            val scroll = appsScroll.coerceIn(0f, apMaxScroll())
            val rows = (allApps.size + AP_COLS - 1) / AP_COLS
            for (i in 0 until rows) {
                for (col in 0 until AP_COLS) {
                    val idx = i * AP_COLS + col
                    if (idx >= allApps.size) break
                    val cx = (W / AP_COLS) * col + W / (AP_COLS * 2)
                    val cy = AP_GRID_TOP + i * AP_ROW_H - scroll
                    if (abs(x - cx) < 20f && abs(y - cy) < 22f) {
                        onLaunch?.invoke(allApps[idx].pkg); return
                    }
                }
            }
            return
        }
        if (page > -0.5f && page < 0.5f) {
            for (i in 0 until min(8, allApps.size)) {
                val col = i % 4; val row = i / 4
                val cx = (W / 4) * col + W / 8
                val cy = if (row == 0) homeRow0 else homeRow1
                if (abs(x - cx) < 20f && abs(y - cy) < 22f) {
                    onLaunch?.invoke(allApps[i].pkg); return
                }
            }
            for (i in 0 until min(4, allApps.size)) {
                val cx = 16f + (W - 32f) / 8f + i * (W - 32f) / 4f
                if (abs(x - cx) < 20f && abs(y - dockY) < 20f) {
                    onLaunch?.invoke(allApps[i].pkg); return
                }
            }
        }
        if (page < -0.5f && page > -1.5f) {
            for (i in 0 until min(5, allApps.size)) {
                val yy = 142f + i * 52f
                if (y > yy && y < yy + 44f) { onLaunch?.invoke(allApps[i].pkg); return }
            }
        }
    }

    // ---------------------------------------------------------------- util
    private fun nowHour(): Double {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
    }
    private fun timeDigits(): CharArray {
        val h = nowHour()
        val hh = h.toInt(); val mm = ((h - hh) * 60).toInt()
        val hp = if (prefs.hour24) hh else ((hh % 12).let { if (it == 0) 12 else it })
        return "%02d%02d".format(hp, mm).toCharArray()
    }
    private fun amPm(): String {
        val h = nowHour().toInt()
        return if (prefs.hour24) "" else if (h >= 12) "PM" else "AM"
    }
    private fun bez(u: Float): Pair<Float, Float> {
        val v = 1 - u
        val x = v * v * 12f + 2 * v * u * 120f + u * u * 228f
        val y = v * v * 215f + 2 * v * u * 55f + u * u * 215f
        return x to y
    }
    private fun Canvas.saveAlpha(a: Float) {
        val am = (a.coerceIn(0f, 1f) * 255).toInt()
        saveLayerAlpha(0f, 0f, W, H, am)
    }
}
