package com.example.uno_v2_no_r

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Load configurations from config.json if first time
        ConfigHelper.loadDefaults(this)
        
        setContentView(R.layout.activity_main)

        loadBrandingAssets()

        findViewById<Button>(R.id.button_proceed).setOnClickListener {
            val intent = Intent(this, ControlActivity::class.java)
            startActivity(intent)
            finish()
        }
    }

    private fun loadBrandingAssets() {
        val prefs = getSharedPreferences("AppPreferences", Context.MODE_PRIVATE)
        val companyName = prefs.getString("COMPANY_NAME", "Arkstark Innovations")
        
        findViewById<TextView>(R.id.tvCompanyName).text = companyName
        findViewById<TextView>(R.id.tvUsernameLabel).text = "Authorized User: $companyName"

        if (prefs.getBoolean("HAS_CUSTOM_LOGO", false)) {
            try {
                val inputStream = assets.open("logo.png")
                val bitmap = BitmapFactory.decodeStream(inputStream)
                findViewById<ImageView>(R.id.ivLogo).apply {
                    setImageBitmap(bitmap)
                    visibility = View.VISIBLE
                }
            } catch (e: Exception) { e.printStackTrace() }
        }

        try {
            val inputStream = assets.open("bg.png")
            val bitmap = BitmapFactory.decodeStream(inputStream)
            findViewById<ImageView>(R.id.bgImageView).setImageBitmap(bitmap)
        } catch (e: Exception) { e.printStackTrace() }
    }
}