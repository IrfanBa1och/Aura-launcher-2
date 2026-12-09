package com.aura.launcher

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("aura", Context.MODE_PRIVATE)
    var hour24: Boolean
        get() = sp.getBoolean("h24", false)
        set(v) { sp.edit().putBoolean("h24", v).apply() }
    var style: Int  // 0=Aurora, 1=Mist, 2=Lake
        get() = sp.getInt("style", 0)
        set(v) { sp.edit().putInt("style", v).apply() }
}
