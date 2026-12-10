package com.aura.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class WeatherSystem(private val context: Context, private val onUpdate: (Int, Float, Float) -> Unit) {
    private var thread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        thread?.interrupt()
        thread = thread {
            while (!Thread.currentThread().isInterrupted) {
                try {
                    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                    var lat = 51.5074
                    var lon = -0.1278

                    try {
                        val loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                            ?: lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        if (loc != null) {
                            lat = loc.latitude
                            lon = loc.longitude
                        }
                    } catch (_: Exception) { }

                    // Open-Meteo API
                    val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,precipitation,weather_code,cloud_cover,wind_speed_10m")
                    val conn = url.openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.connectTimeout = 10000
                    conn.readTimeout = 10000

                    if (conn.responseCode == 200) {
                        val json = conn.inputStream.bufferedReader().readText()
                        val current = JSONObject(json).getJSONObject("current")
                        val code = current.getInt("weather_code")
                        val wind = current.getDouble("wind_speed_10m").toFloat()
                        val temp = current.getDouble("temperature_2m").toFloat()
                        
                        onUpdate(code, wind, temp)
                    }
                    conn.disconnect()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                
                try {
                    Thread.sleep(30 * 60 * 1000L) // Update every 30 minutes
                } catch (e: InterruptedException) {
                    break
                }
            }
        }
    }
}
