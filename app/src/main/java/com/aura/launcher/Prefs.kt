package com.aura.launcher

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("aura", Context.MODE_PRIVATE)
    
    var hour24: Boolean
        get() = sp.getBoolean("h24", false)
        set(v) { sp.edit().putBoolean("h24", v).apply() }
        
    var style: Int
        get() = sp.getInt("style", 0)
        set(v) { sp.edit().putInt("style", v).apply() }
        
    var weatherEnabled: Boolean
        get() = sp.getBoolean("weather", true)
        set(v) { sp.edit().putBoolean("weather", v).apply() }
        
    var homeApps: String
        get() = sp.getString("homeApps", "") ?: ""
        set(v) { sp.edit().putString("homeApps", v).apply() }
        
    var dockApps: String
        get() = sp.getString("dockApps", "") ?: ""
        set(v) { sp.edit().putString("dockApps", v).apply() }
        
    var customPages: String
        get() = sp.getString("customPages", "") ?: ""
        set(v) { sp.edit().putString("customPages", v).apply() }
        
    var widgetIds: String
        get() = sp.getString("widgetIds", "") ?: ""
        set(v) { sp.edit().putString("widgetIds", v).apply() }
        
    var gridSize: Int
        get() = sp.getInt("gridSize", 4)
        set(v) { sp.edit().putInt("gridSize", v).apply() }
        
    var dockSize: Int
        get() = sp.getInt("dockSize", 5)
        set(v) { sp.edit().putInt("dockSize", v).apply() }
}
