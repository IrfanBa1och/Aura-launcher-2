package com.aura.launcher

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import java.util.Calendar
import kotlin.math.*

class AuraView(ctx: Context, private val prefs: Prefs) : View(ctx) {

    var onLaunch: ((String) -> Unit)? = null
    var onSettingsRequest: (() -> Unit)? = null
    var onSearchRequest: (() -> Unit)? = null
    var onAddAppRequest: (() -> Unit)? = null
    var onAddWidgetRequest: (() -> Unit)? = null
    var onAppLongPress: ((AppRepo.App) -> Unit)? = null

    var isSearching = false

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
    private var drawerVelocity = 0f

    private var allApps: List<AppRepo.App> = emptyList()
    private var homeApps: MutableList<AppRepo.App> = mutableListOf()
    private var dockApps: MutableList<AppRepo.App> = mutableListOf()
    private var customPages: MutableList<MutableList<AppRepo.App>> = mutableListOf()
    private var filteredApps: List<AppRepo.App> = emptyList()
    private var searchQuery = ""

    // Edit Mode & Drag
    private var isEditing = false
    private var longPressFired = false
    
    // 0 = home, 1 = dock, 2 = custom page
    private var draggedType = -1 
    private var draggedIdx = -1
    private var draggedPage = -1
    private var dragX = 0f
    private var dragY = 0f

    private val handler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable { 
        if (isEditing) return@Runnable
        
        val appAtTouch = findAppAt(downX / S, downY / S)
        if (appAtTouch != null) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onAppLongPress?.invoke(appAtTouch)
        } else {
            isEditing = true
            longPressFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    // Weather
    private var weatherCode = 0
    private var windSpeed = 0f
    private var temperature = 20f
    private var clockDirt = 0f
    private var clockFrost = 0f
    
    private val raindrops = Array(60) { floatArrayOf((Math.random()*240).toFloat(), (Math.random()*480).toFloat(), 10f + (Math.random()*20).toFloat()) }
    private val snowflakes = Array(40) { floatArrayOf((Math.random()*240).toFloat(), (Math.random()*480).toFloat(), 1f + (Math.random()*2).toFloat()) }
    private val windParticles = Array(20) { floatArrayOf((Math.random()*240).toFloat(), (Math.random()*480).toFloat(), (Math.random()*10).toFloat()) }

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
    private var startedAtTop = false
    private var velocityTracker: VelocityTracker? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val path = Path()
    private val rect = RectF()
    private val iconCache = HashMap<String, Bitmap>()

    // Increased Icon Size
    private val ICON = 32f
    private var homeRow0 = 340f
    private var homeRow1 = 388f
    private var dockY = 442f
    private var dockBoxTop = 418f
    private var dockBoxBot = 466f

    private val DR_GRID_TOP = 68f
    private val DR_ROW_H = 56f // Spaced out more for larger icons
    private val DR_BOT_PAD = 20f
    private val DR_COLS = 4
    private val AP_GRID_TOP = 148f
    private val AP_ROW_H = 56f
    private val AP_BOT_PAD = 20f
    private val AP_COLS = 4

    init {
        p.isFilterBitmap = true
        p.isDither = true
    }

    fun setApps(list: List<AppRepo.App>) { 
        allApps = list
        rebuildLists()
        setSearchQuery(searchQuery)
        iconCache.clear() 
    }
    
    fun getAllApps() = allApps
    fun getHomeApps() = homeApps
    
    fun addAppToHome(app: AppRepo.App) {
        if (!homeApps.contains(app) && homeApps.size < prefs.gridSize * 2) {
            homeApps.add(app)
            saveHomeApps()
        }
    }
    
    fun removeAppFromHome(app: AppRepo.App) {
        homeApps.remove(app)
        saveHomeApps()
    }
    
    private fun rebuildLists() {
        val savedHome = prefs.homeApps.split(",").filter { it.isNotBlank() }
        if (savedHome.isEmpty()) {
            homeApps = allApps.take(prefs.gridSize * 2).toMutableList()
        } else {
            homeApps = savedHome.mapNotNull { pkg -> allApps.find { it.pkg == pkg } }.toMutableList()
        }
        
        val savedDock = prefs.dockApps.split(",").filter { it.isNotBlank() }
        if (savedDock.isEmpty()) {
            dockApps = allApps.takeLast(prefs.dockSize).toMutableList()
        } else {
            dockApps = savedDock.mapNotNull { pkg -> allApps.find { it.pkg == pkg } }.toMutableList()
        }
        
        // Custom Pages
        customPages.clear()
        val savedPages = prefs.customPages.split("|").filter { it.isNotBlank() }
        if (savedPages.isEmpty()) {
            customPages.add(mutableListOf())
        } else {
            for (pageStr in savedPages) {
                val pks = pageStr.split(",").filter { it.isNotBlank() }
                customPages.add(pks.mapNotNull { pkg -> allApps.find { it.pkg == pkg } }.toMutableList())
            }
        }
    }
    
    private fun saveHomeApps() {
        prefs.homeApps = homeApps.joinToString(",") { it.pkg }
    }
    
    private fun saveDockApps() {
        prefs.dockApps = dockApps.joinToString(",") { it.pkg }
    }
    
    private fun saveCustomPages() {
        prefs.customPages = customPages.joinToString("|") { page -> page.joinToString(",") { it.pkg } }
    }

    fun setSearchQuery(q: String) {
        searchQuery = q
        filteredApps = if (q.isBlank()) allApps else allApps.filter { it.name.contains(q, ignoreCase = true) }
    }

    fun collapseDrawer() { drawerTarget = 0f; targetPage = 0f; isEditing = false }
    
    fun updateWeather(code: Int, wind: Float, temp: Float) {
        if (!prefs.weatherEnabled) return
        this.weatherCode = code
        this.windSpeed = wind
        this.temperature = temp
    }

    fun handleBack() {
        if (isEditing) { isEditing = false; return }
        if (drawerTarget > 0.5f || drawerP > 0.5f) { drawerTarget = 0f; return }
        if (targetPage != 0f || abs(page) > 0.01f) { targetPage = 0f; return }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w <= 0 || h <= 0) return
        S = w / 240f
        W = 240f
        H = h / S
        
        // Dynamically raise dock to avoid navigation buttons
        dockY = H - 64f
        dockBoxTop = H - 88f
        dockBoxBot = H - 36f
        homeRow1 = H - 120f
        homeRow0 = homeRow1 - 56f
        iconCache.clear()
    }

    override fun onDraw(canvas: Canvas) {
        try { renderFrame(canvas) }
        catch (e: Throwable) { android.util.Log.e("AURA", "onDraw crashed", e) }
    }

    private fun renderFrame(canvas: Canvas) {
        val now = (SystemClock.uptimeMillis() - startMs) / 1000f
        val dt = if (lastMs == 0f) 0f else (now - lastMs).coerceAtMost(0.1f)
        lastMs = now; t = now

        p.reset(); p.isAntiAlias = true; p.isFilterBitmap = true; p.alpha = 255; p.style = Paint.Style.FILL; p.color = Color.WHITE
        tp.reset(); tp.isAntiAlias = true; tp.typeface = Typeface.create("sans-serif", Typeface.NORMAL); tp.alpha = 255; tp.style = Paint.Style.FILL; tp.color = Color.WHITE

        step(dt)
        canvas.save()
        canvas.scale(S, S)
        drawScene(canvas)
        drawQuick(canvas)
        drawCustomPages(canvas)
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
        
        // Fling logic for drawer
        if (abs(drawerVelocity) > 1f) {
            drawerScroll += drawerVelocity * dt
            drawerVelocity *= 0.95f // Friction
            if (drawerScroll < 0) { drawerScroll = 0f; drawerVelocity = 0f }
            if (drawerScroll > drMaxScroll()) { drawerScroll = drMaxScroll(); drawerVelocity = 0f }
        }

        val isRaining = weatherCode in 51..67 || weatherCode in 80..82
        if (isRaining) clockDirt = max(0f, clockDirt - dt * 0.02f) 
        else clockDirt = min(1f, clockDirt + (dt / 5400f) * (1f + (windSpeed / 10f)))
        
        if (temperature < 2f) clockFrost = min(1f, clockFrost + dt / 1800f) 
        else clockFrost = max(0f, clockFrost - dt / 600f) 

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

    private fun drawScene(c: Canvas) {
        val hour = nowHour()
        var sky = Palettes.forHour(hour)
        if (weatherCode in 3..99) {
            val gray = Color.rgb(100, 110, 120)
            sky = sky.copy(top = blend(sky.top, gray, 0.5f), mid = blend(sky.mid, gray, 0.5f), hor = blend(sky.hor, gray, 0.5f))
        }
        
        val night = if (hour < 4.5 || hour > 20.5) 1f else if (hour in 6.5..18.5) 0f
            else if (hour <= 6.5) (6.5f - hour.toFloat()) / 2f else (hour.toFloat() - 18.5f) / 2f

        p.shader = LinearGradient(0f, 0f, 0f, H, intArrayOf(sky.top, sky.mid, sky.hor, sky.hor), floatArrayOf(0f, .42f, .68f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, p)
        p.shader = null

        if (night > 0.02f && weatherCode == 0) {
            for (s in stars) {
                val a = night * (0.4f + 0.6f * (0.5f + 0.5f * sin(t * 1.7f + s[3])))
                p.color = Color.argb((a * 255).toInt(), 255, 255, 255)
                c.drawCircle(s[0], s[1], s[2], p)
            }
        }

        val sunU = ((hour - 6) / 12.0).coerceIn(0.0, 1.0).toFloat()
        val (sx, sy) = bez(sunU)
        val sunA = if (hour < 5.4 || hour > 18.6 || weatherCode > 3) 0f else min(1f, min((hour - 5.4).toFloat() / .6f, (18.6f - hour.toFloat()) / .6f))
        if (sunA > 0.02f) {
            drawGlow(c, sx, sy, 78f, Color.argb((130 * sunA).toInt(), 255, 214, 130))
            p.color = Color.argb((255 * sunA).toInt(), 255, 220, 130)
            c.drawCircle(sx, sy, 18f, p)
        }

        p.color = Color.argb((sky.cloudA * 255).toInt(), (sky.cloud shr 16 and 0xFF), (sky.cloud shr 8 and 0xFF), (sky.cloud and 0xFF))
        val cloudSpeed = 6f + (windSpeed * 0.5f)
        for (cl in clouds) {
            val cx = (cl[0] + t * cloudSpeed) % (W + 160f) - 80f
            c.drawOval(cx - 34 * cl[2], cl[1] - 10 * cl[2], cx + 34 * cl[2], cl[1] + 10 * cl[2], p)
            c.drawOval(cx - 56 * cl[2], cl[1] - 4 * cl[2], cx - 6 * cl[2], cl[1] + 8 * cl[2], p)
            c.drawOval(cx + 6 * cl[2], cl[1] - 6 * cl[2], cx + 58 * cl[2], cl[1] + 8 * cl[2], p)
        }

        ridge(c, sky.r0, 0.45f * H, 10f, 0.5f, 0.30f, 30f)
        ridge(c, sky.r1, 0.55f * H, 12f, 2.0f, 0.40f, 60f)
        ridge(c, sky.r2, 0.68f * H, 14f, 4.0f, 0.50f, 100f)

        if (windSpeed > 5f) {
            p.color = Color.argb(50, 255, 255, 255)
            for (w in windParticles) {
                w[0] = (w[0] + t * windSpeed * 2f) % (W + 20f)
                c.drawCircle(w[0], w[1], 1f, p)
            }
        }

        if (weatherCode in 51..67 || weatherCode in 80..82) {
            p.color = Color.argb(120, 200, 220, 255)
            p.strokeWidth = 1.5f
            for (r in raindrops) {
                r[1] = (r[1] + t * 200f) % H
                r[0] = (r[0] + t * windSpeed * 3f) % W
                c.drawLine(r[0], r[1], r[0] - windSpeed, r[1] + r[2], p)
            }
        } else if (weatherCode in 71..77 || weatherCode in 85..86) {
            p.color = Color.argb(200, 255, 255, 255)
            for (s in snowflakes) {
                s[1] = (s[1] + t * 20f) % H
                s[0] = (s[0] + sin(t + s[1]) * 5f) % W
                c.drawCircle(s[0], s[1], s[2], p)
            }
        }

        when (prefs.style) {
            0 -> drawAurora(c, night)
            1 -> drawMist(c)
            2 -> drawLake(c, sky)
        }
    }

    private fun blend(c1: Int, c2: Int, ratio: Float): Int {
        val r = ((c1 shr 16 and 0xFF) * (1 - ratio) + (c2 shr 16 and 0xFF) * ratio).toInt()
        val g = ((c1 shr 8 and 0xFF) * (1 - ratio) + (c2 shr 8 and 0xFF) * ratio).toInt()
        val b = ((c1 and 0xFF) * (1 - ratio) + (c2 and 0xFF) * ratio).toInt()
        return Color.rgb(r, g, b)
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
        if (night < 0.05f || weatherCode > 3) return
        val m = 0.12f + 0.75f * night
        for (k in 0 until 3) {
            val y0 = H * 0.58f + k * 26f
            val hue = (1 - night) * (330 + k * 30 + 30 * sin(t * .4f + k)) + night * (140 + k * 50)
            val hh = ((hue % 360 + 360) % 360)
            val col = Color.HSVToColor(floatArrayOf(hh, 0.7f, 0.65f))
            p.shader = LinearGradient(0f, y0 - 20f, 0f, y0 + 90f, intArrayOf(Color.TRANSPARENT, Color.argb((.5f * m * 255).toInt(), Color.red(col), Color.green(col), Color.blue(col)), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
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
        val mistAlpha = if (weatherCode in 45..48) 90 else 30
        for (k in 0 until 3) {
            val cx = ((t * (6 + k * 4) + k * 110) % (W + 240f)) - 120f
            val cy = H * (0.66f + k * 0.07f)
            p.color = Color.argb(mistAlpha, 255, 255, 255)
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
            tp.color = Color.WHITE; tp.textSize = 9.5f; tp.textAlign = Paint.Align.CENTER; tp.isFakeBoldText = true
            c.drawText(ap, CX, CY + 55.5f, tp)
            tp.isFakeBoldText = false
        }
    }

    private fun drawStone(c: Canvas, i: Int, cx: Float, cy: Float, w: Float, h: Float) {
        val k = min(w, h) / 40f
        val radii = floatArrayOf(SH[i][0] * k, SH[i][0] * k, SH[i][1] * k, SH[i][1] * k, SH[i][2] * k, SH[i][2] * k, SH[i][3] * k, SH[i][3] * k)
        rect.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        path.reset()
        path.addRoundRect(rect, radii, Path.Direction.CW)

        p.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, Color.argb(75, 255, 255, 255), Color.argb(160, 150, 175, 200), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f
        p.color = Color.argb(150, 255, 255, 255); c.drawPath(path, p)
        p.style = Paint.Style.FILL

        if (clockDirt > 0.01f) {
            val numSpots = (clockDirt * 40).toInt()
            p.color = Color.argb((clockDirt * 150).toInt(), 70, 50, 30)
            for (s in 0 until numSpots) {
                val dx = ((s * 37 + i * 11) % w.toInt()) - w / 2
                val dy = ((s * 23 + i * 17) % h.toInt()) - h / 2
                c.drawCircle(cx + dx, cy + dy, 1.5f + (s % 3) * 0.5f, p)
            }
        }

        if (clockFrost > 0.01f) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f
            p.color = Color.argb((clockFrost * 200).toInt(), 220, 240, 255)
            c.drawPath(path, p)
            p.style = Paint.Style.FILL
            p.color = Color.argb((clockFrost * 60).toInt(), 200, 230, 255)
            c.drawPath(path, p)
        }

        val digit = digitCur[i]; val oldDigit = digitPrev[i]
        val roll = ((t - digitAt[i]) / 0.5f).coerceIn(0f, 1f)
        val sz = h * 0.64f
        tp.textSize = sz; tp.textAlign = Paint.Align.CENTER; tp.color = Color.argb(240, 30, 40, 60)
        val fm = tp.fontMetrics; val yOff = -(fm.ascent + fm.descent) / 2f
        if (roll >= 1f) {
            c.drawText(digit.toString(), cx, cy + yOff, tp)
        } else {
            val e = 1f - (1f - roll).pow(3); val d = sz * 0.9f
            tp.alpha = ((1f - e) * 255).toInt()
            c.drawText(oldDigit.toString(), cx, cy + yOff - e * d, tp)
            tp.alpha = (e * 255).toInt()
            c.drawText(digit.toString(), cx, cy + yOff + (1f - e) * d, tp)
            tp.alpha = 255
        }
    }

    private fun getIconBitmap(app: AppRepo.App, targetPx: Int): Bitmap? {
        if (targetPx <= 0) return null
        val key = app.pkg
        iconCache[key]?.let { return it }
        val d = app.icon ?: return null
        return try {
            val bmp = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val c2 = Canvas(bmp)
            val iw = d.intrinsicWidth; val ih = d.intrinsicHeight
            if (iw > 0 && ih > 0) {
                val scale = min(targetPx.toFloat() / iw, targetPx.toFloat() / ih)
                val w = (iw * scale).toInt(); val h = (ih * scale).toInt()
                val left = (targetPx - w) / 2; val top = (targetPx - h) / 2
                d.setBounds(left, top, left + w, top + h)
            } else {
                d.setBounds(0, 0, targetPx, targetPx)
            }
            d.draw(c2)
            iconCache[key] = bmp
            bmp
        } catch (_: Throwable) { null }
    }

    private fun drawIcon(c: Canvas, cx: Float, cy: Float, app: AppRepo.App, iconSz: Float = ICON, showLabel: Boolean = true, labelSize: Float = 10f, wobblePhase: Float = 0f, showDelete: Boolean = false) {
        p.alpha = 255; p.color = Color.WHITE; p.isFilterBitmap = true
        c.save()
        if (wobblePhase > 0f) {
            val angle = sin(t * 12f + wobblePhase) * 3f
            c.translate(cx, cy)
            c.rotate(angle)
            c.translate(-cx, -cy)
        }
        
        rect.set(cx - iconSz / 2, cy - iconSz / 2, cx + iconSz / 2, cy + iconSz / 2)
        val bmp = getIconBitmap(app, (iconSz * S).toInt())
        if (bmp != null) {
            c.drawBitmap(bmp, null, rect, p)
        } else {
            tp.color = Color.argb(235, 30, 40, 60); tp.textSize = iconSz * .5f; tp.textAlign = Paint.Align.CENTER
            val fm = tp.fontMetrics; val yOff = -(fm.ascent + fm.descent) / 2f
            c.drawText(app.name.take(1), cx, cy + yOff, tp)
        }
        
        if (showDelete) {
            p.color = Color.rgb(230, 60, 60)
            c.drawCircle(cx - iconSz/2 + 4f, cy - iconSz/2 + 4f, 8f, p)
            tp.color = Color.WHITE; tp.textSize = 10f; tp.textAlign = Paint.Align.CENTER; tp.isFakeBoldText = true
            c.drawText("×", cx - iconSz/2 + 4f, cy - iconSz/2 + 5f, tp)
            tp.isFakeBoldText = false
        }
        
        if (showLabel) {
            tp.color = Color.WHITE; tp.textSize = labelSize; tp.textAlign = Paint.Align.CENTER
            tp.setShadowLayer(3f, 0f, 1f, Color.argb(200, 0, 0, 0))
            val label = if (app.name.length > 11) app.name.take(10) + "…" else app.name
            c.drawText(label, cx, cy + iconSz / 2 + labelSize + 2f, tp)
            tp.clearShadowLayer()
        }
        c.restore()
    }

    private fun drawHome(c: Canvas) {
        val a = 1f - min(1f, abs(page))
        if (a <= 0.01f) return
        c.save()
        c.translate(-page * W, 0f)
        
        if (!isEditing) drawClock(c)

        // Search pill
        rect.set(14f, 38f, W - 14f, 72f)
        p.color = Color.argb(50, 255, 255, 255); c.drawRoundRect(rect, 17f, 17f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f
        p.color = Color.argb(80, 255, 255, 255); c.drawRoundRect(rect, 17f, 17f, p)
        p.style = Paint.Style.FILL
        
        tp.color = Color.argb(220, 255, 255, 255); tp.textSize = 11f; tp.textAlign = Paint.Align.LEFT
        c.drawText("Search apps or the web", 50f, 60f, tp)

        // Gear icon
        tp.textAlign = Paint.Align.RIGHT; tp.textSize = 15f
        c.drawText("⚙", W - 24f, 61f, tp)

        if (isEditing) {
            rect.set(W - 60f, 85f, W - 14f, 105f)
            p.color = Color.argb(200, 50, 150, 220); c.drawRoundRect(rect, 10f, 10f, p)
            tp.color = Color.WHITE; tp.textSize = 11f; tp.textAlign = Paint.Align.CENTER
            c.drawText("Done", W - 37f, 97f, tp)
            
            rect.set(W - 130f, 85f, W - 68f, 105f)
            p.color = Color.argb(200, 50, 200, 100); c.drawRoundRect(rect, 10f, 10f, p)
            c.drawText("+ App", W - 99f, 97f, tp)
            
            rect.set(W - 200f, 85f, W - 138f, 105f)
            p.color = Color.argb(200, 220, 130, 50); c.drawRoundRect(rect, 10f, 10f, p)
            c.drawText("+ Widget", W - 169f, 97f, tp)
        } else {
            val cal = Calendar.getInstance()
            val days = arrayOf("Sunday","Monday","Tuesday","Wednesday","Thursday","Friday","Saturday")
            val months = arrayOf("January","February","March","April","May","June","July","August","September","October","November","December")
            val dateStr = "${days[cal.get(Calendar.DAY_OF_WEEK) - 1]}, ${cal.get(Calendar.DAY_OF_MONTH)} ${months[cal.get(Calendar.MONTH)]}"
            tp.color = Color.WHITE; tp.textSize = 11f; tp.textAlign = Paint.Align.LEFT
            c.drawText(dateStr, 16f, 96f, tp)
        }

        val cols = prefs.gridSize
        
        if (isEditing) {
            p.color = Color.argb(30, 255, 255, 255)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.setPathEffect(DashPathEffect(floatArrayOf(5f, 5f), 0f))
            for (i in 0 until maxOf(homeApps.size, cols * 2)) {
                val col = i % cols; val row = i / cols
                if (row > 1) break
                val cx = (W / cols) * col + W / (cols * 2)
                val cy = if (row == 0) homeRow0 else homeRow1
                rect.set(cx - ICON/2, cy - ICON/2, cx + ICON/2, cy + ICON/2)
                c.drawRoundRect(rect, 8f, 8f, p)
            }
            p.setPathEffect(null); p.style = Paint.Style.FILL
        }

        for (i in homeApps.indices) {
            val app = homeApps[i]
            val col = i % cols; val row = i / cols
            if (row > 1) break
            
            var cx = (W / cols) * col + W / (cols * 2)
            var cy = if (row == 0) homeRow0 else homeRow1
            
            if (isEditing && draggedType == 0 && i == draggedIdx) {
                cx = dragX; cy = dragY
            }
            
            val wobble = if (isEditing && !(draggedType == 0 && i == draggedIdx)) (i * 1.5f) else 0f
            drawIcon(c, cx, cy, app, wobblePhase = wobble, showDelete = isEditing)
        }
        
        c.restore()
    }

    private fun drawQuick(c: Canvas) {
        if (page >= 0f) return
        val a = 1f - min(1f, abs(page + 1f))
        if (a <= 0.01f) return
        c.save()
        c.translate(-(page + 1f) * W, 0f)

        tp.color = Color.WHITE; tp.textSize = 20f; tp.textAlign = Paint.Align.LEFT; tp.isFakeBoldText = true
        c.drawText("Quick access", 24f, 60f, tp)
        tp.isFakeBoldText = false

        // 2x3 Grid of Top Apps
        val topApps = allApps.take(6)
        val gridCols = 2
        val cellW = (W - 48f) / gridCols
        val cellH = 88f
        
        for (i in topApps.indices) {
            val col = i % gridCols; val row = i / gridCols
            val cx = 24f + col * cellW + cellW / 2f
            val cy = 90f + row * cellH + cellH / 2f
            
            // Glass Card
            rect.set(cx - cellW/2 + 8f, cy - cellH/2 + 8f, cx + cellW/2 - 8f, cy + cellH/2 - 8f)
            p.color = Color.argb(40, 255, 255, 255); c.drawRoundRect(rect, 20f, 20f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = Color.argb(70, 255, 255, 255)
            c.drawRoundRect(rect, 20f, 20f, p); p.style = Paint.Style.FILL
            
            drawIcon(c, cx, cy - 6f, topApps[i], iconSz = 42f, showLabel = false)
            tp.color = Color.WHITE; tp.textSize = 13f; tp.textAlign = Paint.Align.CENTER
            c.drawText(topApps[i].name, cx, cy + 28f, tp)
        }

        // Recent Row
        tp.color = Color.WHITE; tp.textSize = 14f; tp.textAlign = Paint.Align.LEFT; tp.isFakeBoldText = true
        c.drawText("Recent", 24f, 380f, tp)
        tp.isFakeBoldText = false

        val recents = allApps.drop(6).take(4)
        for (i in recents.indices) {
            val cx = 24f + i * ((W - 48f) / 4f) + ((W - 48f) / 8f)
            val cy = 420f
            drawIcon(c, cx, cy, recents[i], iconSz = 48f, showLabel = false)
        }

        c.restore()
    }

    private fun drawCustomPages(c: Canvas) {
        if (page <= 0f) return
        
        for (i in customPages.indices) {
            val pos = -(i + 1) + page
            if (abs(pos) >= 1f) continue
            
            c.save()
            c.translate(-pos * W, 0f)
            
            tp.color = Color.WHITE; tp.textSize = 17f; tp.textAlign = Paint.Align.LEFT; tp.isFakeBoldText = true
            c.drawText("Page ${i + 1}", 24f, 100f, tp)
            tp.isFakeBoldText = false
            
            val apps = customPages[i]
            if (apps.isEmpty()) {
                tp.color = Color.argb(150, 255, 255, 255); tp.textSize = 14f; tp.textAlign = Paint.Align.CENTER
                c.drawText("Empty. Long press home to add apps.", W/2, H/2, tp)
            } else {
                val cols = prefs.gridSize
                for (j in apps.indices) {
                    val col = j % cols; val row = j / cols
                    val cx = (W / cols) * col + W / (cols * 2)
                    val cy = 140f + row * 56f
                    drawIcon(c, cx, cy, apps[j])
                }
            }
            c.restore()
        }
    }

    private fun drawDock(c: Canvas) {
        if (page > 0.5f) return
        c.save()
        rect.set(16f, dockBoxTop, W - 16f, dockBoxBot)
        p.color = Color.argb(45, 255, 255, 255); c.drawRoundRect(rect, 30f, 30f, p)
        
        val dockCount = prefs.dockSize
        for (i in 0 until min(dockCount, dockApps.size)) {
            val app = dockApps[i]
            val cx = 16f + (W - 32f) / (dockCount * 2) + i * (W - 32f) / dockCount
            var cy = dockY
            
            if (isEditing && draggedType == 1 && i == draggedIdx) {
                cy = dragY
            }
            
            val wobble = if (isEditing && !(draggedType == 1 && i == draggedIdx)) (i * 1.5f + 2f) else 0f
            drawIcon(c, cx, cy, app, iconSz = 32f, showLabel = false, wobblePhase = wobble)
        }
        c.restore()
    }

    private fun drMaxScroll(): Float {
        val rows = (filteredApps.size + DR_COLS - 1) / DR_COLS
        return max(0f, (rows * DR_ROW_H) - (H - DR_GRID_TOP - DR_BOT_PAD))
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

        p.color = Color.rgb(8, 12, 24)
        path.reset()
        path.addRoundRect(0f, 0f, W, H + 4f, floatArrayOf(22f, 22f, 22f, 22f, 0f, 0f, 0f, 0f), Path.Direction.CW)
        c.drawPath(path, p)

        val maxScroll = drMaxScroll()
        val scroll = drawerScroll.coerceIn(0f, maxScroll)

        // Draw apps (Clipped so they don't overlap search bar)
        c.save()
        c.clipRect(0f, DR_GRID_TOP, W, H)
        val rows = (filteredApps.size + DR_COLS - 1) / DR_COLS
        for (i in 0 until rows) {
            for (col in 0 until DR_COLS) {
                val idx = i * DR_COLS + col
                if (idx >= filteredApps.size) break
                val cx = (W / DR_COLS) * col + W / (DR_COLS * 2)
                val cy = DR_GRID_TOP + i * DR_ROW_H - scroll
                if (cy < -DR_ROW_H || cy > H + DR_ROW_H) continue
                drawIcon(c, cx, cy, filteredApps[idx])
            }
        }
        c.restore()

        // Draw Search Bar Background on top
        rect.set(14f, 22f, W - 14f, 54f)
        p.color = Color.argb(35, 255, 255, 255); c.drawRoundRect(rect, 16f, 16f, p)
        p.color = Color.rgb(8, 12, 24) // Solid back to hide scrolling apps
        c.drawRoundRect(0f, 0f, W, DR_GRID_TOP, p)
        
        rect.set(W / 2 - 16f, 8f, W / 2 + 16f, 11f)
        p.color = Color.argb(80, 255, 255, 255); c.drawRoundRect(rect, 2f, 2f, p)

        rect.set(14f, 22f, W - 14f, 54f)
        p.color = Color.argb(35, 255, 255, 255); c.drawRoundRect(rect, 16f, 16f, p)
        
        if (searchQuery.isBlank() && !isSearching) {
            tp.color = Color.argb(150, 255, 255, 255); tp.textSize = 11f; tp.textAlign = Paint.Align.LEFT
            c.drawText("${filteredApps.size} apps · tap to search", 34f, 42f, tp)
        }

        if (maxScroll > 1f) drawScrollbar(c, DR_GRID_TOP, H - DR_BOT_PAD, maxScroll, scroll)
        c.restore()
    }

    private fun drawAura(c: Canvas) {
        if (auraI > 0.01f) {
            p.shader = RadialGradient(auraX, auraY, 70f, Color.argb((100 * auraI).toInt(), 156, 200, 217), Color.TRANSPARENT, Shader.TileMode.CLAMP)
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

    private fun findAppAt(x: Float, y: Float): AppRepo.App? {
        if (page > -0.5f && page < 0.5f) {
            val cols = prefs.gridSize
            for (i in homeApps.indices) {
                val col = i % cols; val row = i / cols
                if (row > 1) continue
                val cx = (W / cols) * col + W / (cols * 2)
                val cy = if (row == 0) homeRow0 else homeRow1
                if (abs(x - cx) < 20f && abs(y - cy) < 22f) return homeApps[i]
            }
            val dockCount = prefs.dockSize
            for (i in 0 until min(dockCount, dockApps.size)) {
                val cx = 16f + (W - 32f) / (dockCount * 2) + i * (W - 32f) / dockCount
                if (abs(x - cx) < 20f && abs(y - dockY) < 20f) return dockApps[i]
            }
        }
        return null
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain()
        velocityTracker?.addMovement(e)

        val dx = e.x / S; val dy = e.y / S
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; downMs = SystemClock.uptimeMillis()
                swipeHandled = false
                longPressFired = false
                draggedIdx = -1
                draggedType = -1
                auraX = dx; auraY = dy; auraDown = true
                spawnSparks(dx, dy)
                lastY = e.y
                startedAtTop = drawerScroll < 1f
                drawerVelocity = 0f
                
                if (isEditing) {
                    val cols = prefs.gridSize
                    for (i in homeApps.indices) {
                        val col = i % cols; val row = i / cols
                        if (row > 1) continue
                        val cx = (W / cols) * col + W / (cols * 2)
                        val cy = if (row == 0) homeRow0 else homeRow1
                        val delX = cx - ICON/2 + 4f
                        val delY = cy - ICON/2 + 4f
                        if (hypot((dx - delX).toDouble(), (dy - delY).toDouble()) < 14.0) {
                            homeApps.removeAt(i)
                            saveHomeApps()
                            return true
                        }
                    }
                    
                    for (i in homeApps.indices) {
                        val col = i % cols; val row = i / cols
                        if (row > 1) continue
                        val cx = (W / cols) * col + W / (cols * 2)
                        val cy = if (row == 0) homeRow0 else homeRow1
                        if (abs(dx - cx) < 20f && abs(dy - cy) < 22f) {
                            draggedType = 0; draggedIdx = i
                            dragX = dx; dragY = dy
                            break
                        }
                    }
                    
                    if (draggedIdx == -1) {
                        val dockCount = prefs.dockSize
                        for (i in 0 until min(dockCount, dockApps.size)) {
                            val cx = 16f + (W - 32f) / (dockCount * 2) + i * (W - 32f) / dockCount
                            if (abs(dx - cx) < 20f && abs(dy - dockY) < 20f) {
                                draggedType = 1; draggedIdx = i
                                dragX = dx; dragY = dy
                                break
                            }
                        }
                    }
                } else {
                    handler.postDelayed(longPressRunnable, 450) // Increased to prevent accidental triggers
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val prevX = auraX; val prevY = auraY
                auraX = dx; auraY = dy
                val moved = hypot((dx - prevX).toDouble(), (dy - prevY).toDouble())
                if (moved > 1.5) spawnSparks(dx, dy)

                if (draggedIdx != -1) {
                    dragX = dx; dragY = dy
                }

                val delta = (e.y - lastY) / S
                if (drawerP > 0.5f) {
                    drawerScroll = (drawerScroll - delta).coerceIn(0f, drMaxScroll())
                } else if (page > 0.9f) {
                    appsScroll = (appsScroll - delta).coerceIn(0f, apMaxScroll())
                }

                if (!swipeHandled && hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > 40.0) {
                    swipeHandled = true
                    if (!longPressFired) {
                        handler.removeCallbacks(longPressRunnable)
                    }
                }
                lastY = e.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                auraDown = false
                handler.removeCallbacks(longPressRunnable)
                
                // Calculate fling velocity
                velocityTracker?.computeCurrentVelocity(1000)
                val vy = velocityTracker?.yVelocity ?: 0f
                if (drawerP > 0.5f && abs(vy) > 100) {
                    drawerVelocity = -vy / S
                }
                velocityTracker?.recycle()
                velocityTracker = null

                val dxp = e.x - downX; val dyp = e.y - downY
                val dist = hypot(dxp.toDouble(), dyp.toDouble())
                
                if (longPressFired && dist < 20.0) {
                    longPressFired = false
                    draggedIdx = -1
                    draggedType = -1
                    return true
                }
                
                if (draggedIdx != -1) {
                    if (isEditing) {
                        var closestHomeSlot = -1
                        var minHomeDist = 999f
                        val cols = prefs.gridSize
                        for (i in 0 until maxOf(homeApps.size, cols * 2)) {
                            val col = i % cols; val row = i / cols
                            if (row > 1) continue
                            val cx = (W / cols) * col + W / (cols * 2)
                            val cy = if (row == 0) homeRow0 else homeRow1
                            val d = hypot((dx - cx).toDouble(), (dy - cy).toDouble()).toFloat()
                            if (d < minHomeDist) { minHomeDist = d; closestHomeSlot = i }
                        }
                        
                        var closestDockSlot = -1
                        var minDockDist = 999f
                        val dockCount = prefs.dockSize
                        for (i in 0 until dockCount) {
                            val cx = 16f + (W - 32f) / (dockCount * 2) + i * (W - 32f) / dockCount
                            val d = hypot((dx - cx).toDouble(), (dy - dockY).toDouble()).toFloat()
                            if (d < minDockDist) { minDockDist = d; closestDockSlot = i }
                        }
                        
                        if (closestDockSlot != -1 && minDockDist < 40f) {
                            val app = if (draggedType == 0) homeApps.removeAt(draggedIdx) else dockApps.removeAt(draggedIdx)
                            if (closestDockSlot < dockApps.size) dockApps.add(closestDockSlot, app) else dockApps.add(app)
                            saveHomeApps(); saveDockApps()
                        } else if (closestHomeSlot != -1 && minHomeDist < 40f) {
                            val app = if (draggedType == 0) homeApps.removeAt(draggedIdx) else dockApps.removeAt(draggedIdx)
                            if (closestHomeSlot < homeApps.size) homeApps.add(closestHomeSlot, app) else homeApps.add(app)
                            saveHomeApps(); saveDockApps()
                        }
                    }
                    draggedIdx = -1
                    draggedType = -1
                    return true
                }
                
                if (isEditing) {
                    if (dist < 40.0) handleTap(dx, dy)
                } else {
                    if (dist < 40.0 && SystemClock.uptimeMillis() - downMs < 500) {
                        handleTap(dx, dy)
                    } else if (abs(dxp) > abs(dyp)) {
                        val cur = when { page > 0.5f -> 1; page < -0.5f -> -1; else -> 0 }
                        if (dxp < -50) {
                            if (cur < customPages.size) targetPage = (cur + 1).toFloat()
                        } else if (dxp > 50) {
                            if (cur > -1) targetPage = (cur - 1).toFloat()
                        }
                    } else {
                        if (page > 0.5f) {
                        } else if (drawerTarget > 0.5f) {
                            if (dyp > 50 && startedAtTop) drawerTarget = 0f
                        } else {
                            if (dyp < -50) { drawerTarget = 1f; drawerScroll = 0f }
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
            sparks.add(Spark(x, y, cos(a).toFloat() * 20f, sin(a).toFloat() * 20f, 0f, 0.5f + Math.random().toFloat() * 0.5f))
        }
        if (sparks.size > 200) while (sparks.size > 200) sparks.removeAt(0)
    }

    private fun handleTap(x: Float, y: Float) {
        if (drawerP > 0.5f) {
            if (y > 22f && y < 54f) { onSearchRequest?.invoke(); return }
            val scroll = drawerScroll.coerceIn(0f, drMaxScroll())
            val rows = (filteredApps.size + DR_COLS - 1) / DR_COLS
            for (i in 0 until rows) {
                for (col in 0 until DR_COLS) {
                    val idx = i * DR_COLS + col
                    if (idx >= filteredApps.size) break
                    val cx = (W / DR_COLS) * col + W / (DR_COLS * 2)
                    val cy = DR_GRID_TOP + i * DR_ROW_H - scroll
                    if (abs(x - cx) < 22f && abs(y - cy) < 26f) { onLaunch?.invoke(filteredApps[idx].pkg); return }
                }
            }
            return
        }
        
        if (page > 0.5f) {
            val pageIdx = page.toInt() - 1
            if (pageIdx in customPages.indices) {
                val apps = customPages[pageIdx]
                val cols = prefs.gridSize
                for (i in apps.indices) {
                    val col = i % cols; val row = i / cols
                    val cx = (W / cols) * col + W / (cols * 2)
                    val cy = 140f + row * 56f
                    if (abs(x - cx) < 22f && abs(y - cy) < 26f) { onLaunch?.invoke(apps[i].pkg); return }
                }
            }
            return
        }
        
        if (page > -0.5f && page < 0.5f) {
            if (isEditing) {
                if (x > W - 60f && y > 85f && y < 105f) { isEditing = false; return }
                if (x > W - 130f && x < W - 68f && y > 85f && y < 105f) { onAddAppRequest?.invoke(); return }
                if (x > W - 200f && x < W - 138f && y > 85f && y < 105f) { onAddWidgetRequest?.invoke(); return }
                isEditing = false
                return
            }
            
            if (y > 38f && y < 72f) {
                if (x > W - 60f) {
                    onSettingsRequest?.invoke()
                } else {
                    onSearchRequest?.invoke()
                }
                return
            }
            
            val cols = prefs.gridSize
            for (i in homeApps.indices) {
                val col = i % cols; val row = i / cols
                if (row > 1) continue
                val cx = (W / cols) * col + W / (cols * 2)
                val cy = if (row == 0) homeRow0 else homeRow1
                if (abs(x - cx) < 22f && abs(y - cy) < 26f) { onLaunch?.invoke(homeApps[i].pkg); return }
            }
            
            val dockCount = prefs.dockSize
            for (i in 0 until min(dockCount, dockApps.size)) {
                val cx = 16f + (W - 32f) / (dockCount * 2) + i * (W - 32f) / dockCount
                if (abs(x - cx) < 22f && abs(y - dockY) < 24f) { onLaunch?.invoke(dockApps[i].pkg); return }
            }
        }
        
        if (page < -0.5f && page > -1.5f) {
            val topApps = allApps.take(6)
            val gridCols = 2
            val cellW = (W - 48f) / gridCols
            val cellH = 88f
            
            for (i in topApps.indices) {
                val col = i % gridCols; val row = i / gridCols
                val cx = 24f + col * cellW + cellW / 2f
                val cy = 90f + row * cellH + cellH / 2f
                if (abs(x - cx) < cellW/2 - 8f && abs(y - cy) < cellH/2 - 8f) {
                    onLaunch?.invoke(topApps[i].pkg); return
                }
            }
            
            val recents = allApps.drop(6).take(4)
            for (i in recents.indices) {
                val cx = 24f + i * ((W - 48f) / 4f) + ((W - 48f) / 8f)
                val cy = 420f
                if (abs(x - cx) < 28f && abs(y - cy) < 28f) { onLaunch?.invoke(recents[i].pkg); return }
            }
        }
    }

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
}
