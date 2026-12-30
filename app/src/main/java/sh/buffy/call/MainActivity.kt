package sh.buffy.call

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        val title = TextView(this).apply {
            text = "بفي"
            textSize = 30f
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
        root.addView(status)
        root.addView(start)
        root.addView(stop)
        setContentView(root)
        tick()
    }

    private fun tick() {
        val t = BuffyService.lastText
        if (t.isNotEmpty()) status.text = "آخر رسالة:\n$t"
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
