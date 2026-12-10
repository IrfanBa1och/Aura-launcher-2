package com.aura.launcher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.widget.EditText

class MainActivity : Activity() {
    private lateinit var view: AuraView
    private lateinit var prefs: Prefs
    private lateinit var weatherSystem: WeatherSystem

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        
        prefs = Prefs(this)
        view = AuraView(this, prefs)
        view.onLaunch = ::launch
        
        // Handle long-press for Settings
        view.onSettingsRequest = {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        
        // Handle tapping the search bar in the drawer
        view.onSearchRequest = {
            showSearchDialog()
        }
        
        setContentView(view)

        // Load apps
        Thread {
            val apps = AppRepo(this).load()
            runOnUiThread { view.setApps(apps) }
        }.apply { priority = Thread.MIN_PRIORITY }.start()

        // Permissions
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 101)
        }

        weatherSystem = WeatherSystem(this) { code, wind, temp ->
            runOnUiThread { view.updateWeather(code, wind, temp) }
        }
        weatherSystem.start()
    }

    private fun showSearchDialog() {
        val input = EditText(this)
        input.setText(view.getSearchQuery())
        
        val dialog = AlertDialog.Builder(this)
            .setTitle("Search Apps")
            .setView(input)
            .setPositiveButton("Done", null)
            .setNegativeButton("Clear", { _, _ -> view.setSearchQuery("") })
            .create()
            
        // Live update the canvas as you type
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { view.setSearchQuery(s.toString()) }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        
        dialog.setOnDismissListener { view.setSearchQuery("") } // Optional: clear on close
        dialog.show()
    }

    private fun launch(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try { startActivity(i) } catch (_: Exception) {}
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        view.collapseDrawer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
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
