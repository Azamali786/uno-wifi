package com.example.uno_v2_no_r

import android.content.Context
import org.json.JSONObject

object ConfigHelper {
    fun loadDefaults(context: Context) {
        val prefs = context.getSharedPreferences("AppPreferences", Context.MODE_PRIVATE)
        try {
            val inputStream = context.assets.open("config.json")
            val size = inputStream.available()
            val buffer = ByteArray(size)
            inputStream.read(buffer)
            inputStream.close()
            val json = String(buffer, Charsets.UTF_8)
            val config = JSONObject(json)

            prefs.edit().apply {
                putString("COMPANY_NAME", config.optString("company_name", "Arkstark innovations"))
                putString("ORIENTATION", config.optString("orientation", "left"))
                putInt("NUM_TOWERS", config.optInt("num_towers", 0))
                putInt("NUM_DIRECT", config.optInt("direct_relays", 8))
                putBoolean("MASTER_KEY_ENABLED", config.optBoolean("enable_master_key", true))
                putString("USERNAME", config.optString("username", "admin"))
                putString("PASSWORD", config.optString("password", "admin123"))
                putString("WIFI_SSID", config.optString("wifi_ssid", "UrbanArchTech_Net"))
                putString("WIFI_PASS", config.optString("wifi_pass", "12345678"))
                putString("ESP_IP", config.optString("esp_ip", "192.168.4.1"))
                
                // Asset flags
                putBoolean("HAS_CUSTOM_LOGO", config.optBoolean("has_custom_logo", false))
                putBoolean("HAS_CUSTOM_BG", config.optBoolean("has_custom_bg", false))
                
                // Store the towers array as a JSON string to be parsed when needed by UI
                putString("TOWERS_JSON", config.optJSONArray("towers")?.toString() ?: "[]")
                
                apply()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
