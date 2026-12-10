package com.aura.launcher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout

class MainActivity : Activity() {
    private lateinit var view: AuraView
    private lateinit var prefs: Prefs
    private lateinit var weatherSystem: WeatherSystem
    private lateinit var searchInput: EditText

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        
        prefs = Prefs(this)
        val root = FrameLayout(this)
        
        view = AuraView(this, prefs)
        view.onLaunch = ::launch
        view.onSettingsRequest = { startActivity(Intent(this, SettingsActivity::class.java)) }
        
        view.onAddAppRequest = { showAddAppDialog() }
        
        searchInput = EditText(this).apply {
            background = null
            setTextColor(Color.WHITE)
            setHintTextColor(Color.argb(150, 255, 255, 255))
            hint = "Search apps..."
            setSingleLine(true)
            visibility = View.GONE
            setPadding(30, 0, 30, 0)
        }
        
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        root.addView(searchInput, FrameLayout.LayoutParams(-1, -2))
        setContentView(root)

        view.onSearchRequest = {
            val params = searchInput.layoutParams as FrameLayout.LayoutParams
            val S = resources.displayMetrics.widthPixels / 240f
            params.topMargin = (24 * S).toInt()
            params.leftMargin = (14 * S).toInt()
            params.rightMargin = (14 * S).toInt()
            params.height = (32 * S).toInt()
            searchInput.layoutParams = params
            
            searchInput.visibility = View.VISIBLE
            view.isSearching = true
            searchInput.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { view.setSearchQuery(s.toString()) }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        Thread {
            val apps = AppRepo(this).load()
            runOnUiThread { view.setApps(apps) }
        }.apply { priority = Thread.MIN_PRIORITY }.start()

        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 101)
        }

        weatherSystem = WeatherSystem(this) { code, wind, temp ->
            runOnUiThread { view.updateWeather(code, wind, temp) }
        }
        weatherSystem.start()
    }

    private fun showAddAppDialog() {
        val availableApps = view.getAllApps().filter { app -> !view.getHomeApps().any { it.pkg == app.pkg } }
        if (availableApps.isEmpty()) return

        val names = availableApps.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Add App to Home")
            .setItems(names) { _, which ->
                val app = availableApps[which]
                view.addAppToHome(app)
            }
            .show()
    }

    private fun launch(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try { startActivity(i) } catch (_: Exception) {}
    }

    private fun closeSearch() {
        searchInput.visibility = View.GONE
        searchInput.setText("")
        view.isSearching = false
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        closeSearch()
        view.collapseDrawer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (searchInput.visibility == View.VISIBLE) {
            closeSearch()
            return
        }
        view.handleBack()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            )
        }
    }
}
