package sh.buffy.call

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var callText: TextView
    private lateinit var stopRing: Button
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val title = TextView(this).apply {
            text = "بفي"
            textSize = 30f
        }
        callText = TextView(this).apply {
            text = ""
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 32)
        }
        stopRing = Button(this).apply {
            text = "سكت"
            textSize = 26f
            visibility = Button.GONE
            setBackgroundColor(Color.RED)
            setTextColor(Color.WHITE)
            setOnClickListener { stopRinging() }
        }
        status = TextView(this).apply {
            text = "المراقبة واقفة"
            textSize = 18f
            setPadding(0, 32, 0, 32)
        }
        val start = Button(this).apply {
            text = "شعل المراقبة"
            setOnClickListener {
                askPermission()
                ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, BuffyService::class.java))
                status.text = "المراقبة خدامة"
            }
        }
        val stop = Button(this).apply {
            text = "وقف المراقبة"
            setOnClickListener {
                stopService(Intent(this@MainActivity, BuffyService::class.java))
                status.text = "المراقبة واقفة"
            }
        }
        root.addView(title)
        root.addView(callText)
        root.addView(stopRing)
        root.addView(status)
        root.addView(start)
        root.addView(stop)
        setContentView(root)
        handleIntent(intent)
        tick()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val msg = intent?.getStringExtra("callText") ?: return
        if (msg.isNotEmpty()) {
            callText.text = msg
            stopRing.visibility = Button.VISIBLE
        }
    }

    private fun stopRinging() {
        startService(Intent(this, BuffyService::class.java).setAction(BuffyService.ACTION_STOP))
        callText.text = ""
        stopRing.visibility = Button.GONE
    }

    private fun tick() {
        val t = BuffyService.lastText
        if (t.isNotEmpty() && callText.text.isEmpty()) status.text = "آخر رسالة:\n$t"
        handler.postDelayed({ tick() }, 1000)
    }

    private fun askPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
