package com.example.uno_v2_no_r

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.textfield.TextInputEditText

class SetupActivity : AppCompatActivity() {

    private lateinit var sharedPreferences: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Ensure defaults are loaded from config.json
        ConfigHelper.loadDefaults(this)
        
        setContentView(R.layout.activity_setup)

        sharedPreferences = getSharedPreferences("AppPreferences", Context.MODE_PRIVATE)

        setupLoginFlow()
        loadBrandingAssets()
    }

    private fun setupLoginFlow() {
        val etUsername = findViewById<TextInputEditText>(R.id.etLoginUsername)
        val etPassword = findViewById<TextInputEditText>(R.id.etLoginPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val tvStatus = findViewById<TextView>(R.id.tvLoginStatus)
        val tvNetwork = findViewById<TextView>(R.id.tvNetworkStatus)
        val btnWifi = findViewById<Button>(R.id.btnConnectWifi)

        val espIp = sharedPreferences.getString("ESP_IP", "192.168.4.1") ?: "192.168.4.1"
        val ssid = sharedPreferences.getString("WIFI_SSID", "UrbanArchTech_Net") ?: "UrbanArchTech_Net"

        // Periodic network check
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val checkRunnable = object : Runnable {
            override fun run() {
                checkEspConnection(espIp, tvNetwork)
                handler.postDelayed(this, 5000)
            }
        }
        handler.post(checkRunnable)

        btnWifi.setOnClickListener {
            val inputUser = etUsername.text.toString().trim()
            val inputPass = etPassword.text.toString().trim()

            val correctUser = sharedPreferences.getString("USERNAME", "admin") ?: "admin"
            val correctPass = sharedPreferences.getString("PASSWORD", "admin123") ?: "admin123"

            // First check if the typed credentials match the app's configured credentials
            if (inputUser != correctUser || inputPass != correctPass) {
                tvStatus.text = "Mismatching credentials error."
                tvStatus.visibility = View.VISIBLE
                return@setOnClickListener
            }

            btnWifi.text = "Verifying..."
            btnWifi.isEnabled = false

            // Check if we can reach the ESP32 IP
            kotlin.concurrent.thread {
                try {
                    val url = java.net.URL("http://$espIp/relay?slave=999&ch=0&state=0")
                    val conn = url.openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 3000
                    val connected = conn.responseCode == 200 || conn.responseCode == 400
                    
                    runOnUiThread {
                        btnWifi.text = "Connect to System Wi-Fi"
                        btnWifi.isEnabled = true
                        
                        if (connected) {
                            tvStatus.visibility = View.GONE
                            Toast.makeText(this@SetupActivity, "Connected successfully", Toast.LENGTH_SHORT).show()
                            handler.removeCallbacks(checkRunnable)
                            
                            // Proceed to ControlActivity
                            val intent = Intent(this@SetupActivity, ControlActivity::class.java)
                            startActivity(intent)
                            finish()
                        } else {
                            tvStatus.text = "Mismatching credentials error."
                            tvStatus.visibility = View.VISIBLE
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        btnWifi.text = "Connect to System Wi-Fi"
                        btnWifi.isEnabled = true
                        tvStatus.text = "Mismatching credentials error."
                        tvStatus.visibility = View.VISIBLE
                    }
                }
            }
        }

        btnLogin.setOnClickListener {
            val inputUser = etUsername.text.toString().trim()
            val inputPass = etPassword.text.toString().trim()

            val correctUser = sharedPreferences.getString("USERNAME", "admin") ?: "admin"
            val correctPass = sharedPreferences.getString("PASSWORD", "admin123") ?: "admin123"

            if (inputUser == correctUser && inputPass == correctPass) {
                tvStatus.visibility = View.GONE
                Toast.makeText(this, "Login Successful", Toast.LENGTH_SHORT).show()
                handler.removeCallbacks(checkRunnable)
                
                // Navigate to ControlActivity
                val intent = Intent(this, ControlActivity::class.java)
                startActivity(intent)
                finish()
            } else {
                tvStatus.text = "Invalid Credentials. Please try again."
                tvStatus.visibility = View.VISIBLE
            }
        }
    }

    private fun checkEspConnection(ip: String, tv: TextView) {
        kotlin.concurrent.thread {
            try {
                val url = java.net.URL("http://$ip/relay?slave=999&ch=0&state=0") // Ping-like request
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 2000
                val connected = conn.responseCode == 200 || conn.responseCode == 400 // 400 means reached but bad args
                runOnUiThread {
                    if (connected) {
                        tv.text = "System Connected (IP: $ip)"
                        tv.setTextColor(android.graphics.Color.parseColor("#10B981"))
                        tv.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.presence_online, 0, 0, 0)
                    } else {
                        tv.text = "System Offline (Check Wi-Fi)"
                        tv.setTextColor(android.graphics.Color.parseColor("#94A3B8"))
                        tv.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.presence_offline, 0, 0, 0)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tv.text = "System Offline (Check Wi-Fi)"
                    tv.setTextColor(android.graphics.Color.parseColor("#94A3B8"))
                    tv.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.presence_offline, 0, 0, 0)
                }
            }
        }
    }

    private fun loadBrandingAssets() {
        val companyName = sharedPreferences.getString("COMPANY_NAME", "Arkstark Innovations")
        findViewById<TextView>(R.id.tvMainLogoText).text = companyName

        try {
            val inputStream = assets.open("logo.png")
            val bitmap = BitmapFactory.decodeStream(inputStream)
            findViewById<ImageView>(R.id.ivSetupLogo)?.apply { setImageBitmap(bitmap); visibility = View.VISIBLE }
        } catch (e: Exception) { e.printStackTrace() }

        try {
            val inputStream = assets.open("bg.png")
            val bitmap = BitmapFactory.decodeStream(inputStream)
            findViewById<ImageView>(R.id.bgImageView).setImageBitmap(bitmap)
        } catch (e: Exception) { e.printStackTrace() }
    }
}