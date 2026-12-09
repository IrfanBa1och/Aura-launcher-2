package com.aura.launcher

import android.graphics.Color

data class Sky(
    val top: Int, val mid: Int, val hor: Int,
    val r0: Int, val r1: Int, val r2: Int,
    val cloud: Int, val cloudA: Float
)

object Palettes {
    private data class K(val h: Double, val t: Int, val m: Int, val o: Int,
                         val a: Int, val b: Int, val c: Int, val cl: Int, val ca: Float)
    private val KEYS = arrayOf(
        K(0.0,  0xFF050816.toInt(), 0xFF0B1026.toInt(), 0xFF1B2350.toInt(), 0xFF1B2552.toInt(), 0xFF131A3F.toInt(), 0xFF0B1029.toInt(), 0xFF7B82BE.toInt(), 0.18f),
        K(6.0,  0xFF2B2A63.toInt(), 0xFF7A5FA8.toInt(), 0xFFF0A07C.toInt(), 0xFF7D5F9E.toInt(), 0xFF563F7E.toInt(), 0xFF33274F.toInt(), 0xFFFFBEA8.toInt(), 0.60f),
        K(9.0,  0xFF3F86D8.toInt(), 0xFF6FB4EA.toInt(), 0xFFBFE3F5.toInt(), 0xFF5FA8A0.toInt(), 0xFF3F8A86.toInt(), 0xFF2B6A6A.toInt(), 0xFFFFFFFF.toInt(), 0.88f),
        K(13.0, 0xFF2B6FE0.toInt(), 0xFF4F9CF0.toInt(), 0xFFA9D4FA.toInt(), 0xFF4A9F94.toInt(), 0xFF2F8077.toInt(), 0xFF1F6159.toInt(), 0xFFFFFFFF.toInt(), 0.92f),
        K(17.5, 0xFF3A3F8F.toInt(), 0xFFD9705F.toInt(), 0xFFFFC27A.toInt(), 0xFF8A4A6A.toInt(), 0xFF62345B.toInt(), 0xFF3D2347.toInt(), 0xFFFFAA8C.toInt(), 0.70f),
        K(19.0, 0xFF141A45.toInt(), 0xFF2F3A7C.toInt(), 0xFF7A5A9C.toInt(), 0xFF2C3E7A.toInt(), 0xFF1C2A58.toInt(), 0xFF121C3F.toInt(), 0xFF968CC8.toInt(), 0.30f),
        K(24.0, 0xFF050816.toInt(), 0xFF0B1026.toInt(), 0xFF1B2350.toInt(), 0xFF1B2552.toInt(), 0xFF131A3F.toInt(), 0xFF0B1029.toInt(), 0xFF7B82BE.toInt(), 0.18f)
    )

    fun forHour(h: Double): Sky {
        var i = 0
        while (i < KEYS.size - 2 && h > KEYS[i + 1].h) i++
        val a = KEYS[i]; val b = KEYS[i + 1]
        val t = ((h - a.h) / (b.h - a.h)).coerceIn(0.0, 1.0).toFloat()
        return Sky(lerp(a.t, b.t, t), lerp(a.m, b.m, t), lerp(a.o, b.o, t),
                   lerp(a.a, b.a, t), lerp(a.b, b.b, t), lerp(a.c, b.c, t),
                   lerp(a.cl, b.cl, t), a.ca * (1f - t) + b.ca * t)
    }
    private fun lerp(c1: Int, c2: Int, t: Float): Int {
        val r = ((c1 shr 16 and 0xFF) * (1 - t) + (c2 shr 16 and 0xFF) * t).toInt()
        val g = ((c1 shr 8  and 0xFF) * (1 - t) + (c2 shr 8  and 0xFF) * t).toInt()
        val b = ((c1       and 0xFF) * (1 - t) + (c2       and 0xFF) * t).toInt()
        return Color.rgb(r, g, b)
    }
}
