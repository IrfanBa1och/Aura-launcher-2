package com.aura.launcher

import android.app.Activity
import android.os.Bundle
import android.widget.RadioButton
import android.widget.Switch

class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(R.layout.activity_settings)

        val rbAurora = findViewById<RadioButton>(R.id.rbAurora)
        val rbMist = findViewById<RadioButton>(R.id.rbMist)
        val rbLake = findViewById<RadioButton>(R.id.rbLake)
        val sw24h = findViewById<Switch>(R.id.sw24h)
        val swWeather = findViewById<Switch>(R.id.swWeather)
        
        val rbGrid4 = findViewById<RadioButton>(R.id.rbGrid4)
        val rbGrid5 = findViewById<RadioButton>(R.id.rbGrid5)
        val rbGrid6 = findViewById<RadioButton>(R.id.rbGrid6)
        val rbDock4 = findViewById<RadioButton>(R.id.rbDock4)
        val rbDock5 = findViewById<RadioButton>(R.id.rbDock5)

        // Load current settings
        when (prefs.style) {
            0 -> rbAurora.isChecked = true
            1 -> rbMist.isChecked = true
            2 -> rbLake.isChecked = true
        }
        when (prefs.gridSize) {
            4 -> rbGrid4.isChecked = true
            5 -> rbGrid5.isChecked = true
            6 -> rbGrid6.isChecked = true
        }
        if (prefs.dockSize == 4) rbDock4.isChecked = true else rbDock5.isChecked = true
        
        sw24h.isChecked = prefs.hour24
        swWeather.isChecked = prefs.weatherEnabled

        // Save settings immediately when changed
        rbAurora.setOnCheckedChangeListener { _, isChecked -> if (isChecked) prefs.style = 0 }
        rbMist.setOnCheckedChangeListener { _, isChecked -> if (isChecked) prefs.style = 1 }
        rbLake.setOnCheckedChangeListener { _, isChecked -> if (isChecked) prefs.style = 2 }
        
        rbGrid4.setOnCheckedChangeListener { _, isChecked -> if (isChecked) prefs.gridSize = 4 }
        rbGrid5.setOnCheckedChangeListener { _, isChecked -> if (isChecked) prefs.gridSize = 5 }
        rbGrid6.setOnCheckedChangeListener { _, isChecked -> if (isChecked) prefs.gridSize = 6 }
        
        rbDock4.setOnCheckedChangeListener { _, isChecked -> if (isChecked) prefs.dockSize = 4 }
        rbDock5.setOnCheckedChangeListener { _, isChecked -> if (isChecked) prefs.dockSize = 5 }
        
        sw24h.setOnCheckedChangeListener { _, isChecked -> prefs.hour24 = isChecked }
        swWeather.setOnCheckedChangeListener { _, isChecked -> prefs.weatherEnabled = isChecked }
    }
}
