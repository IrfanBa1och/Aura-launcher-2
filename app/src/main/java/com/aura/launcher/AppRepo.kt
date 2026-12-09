package com.aura.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build

class AppRepo(private val ctx: Context) {
    data class App(val pkg: String, val name: String, val icon: Drawable?)

    fun load(): List<App> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = if (Build.VERSION.SDK_INT >= 33)
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        else @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
        return list.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == ctx.packageName) return@mapNotNull null
            App(pkg, ri.loadLabel(pm).toString(), ri.loadIcon(pm))
        }.distinctBy { it.pkg }.sortedBy { it.name.lowercase() }
    }
}
