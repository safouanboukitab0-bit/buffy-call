package sh.buffy.call

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var callText: TextView
    private lateinit var heard: TextView
    private lateinit var stopRing: Button
    private lateinit var talk: Button
    private lateinit var callBtn: Button
    private val handler = Handler(Looper.getMainLooper())
    private var recorder: MediaRecorder? = null
    private var recFile: File? = null
    private var tts: TextToSpeech? = null
    @Volatile private var inCall = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("ar"))
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
                tts?.setSpeechRate(0.95f)
            }
        }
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
        heard = TextView(this).apply {
            text = ""
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 24)
        }
        callBtn = Button(this).apply {
            text = "بدا المكالمة"
            textSize = 22f
            setBackgroundColor(Color.rgb(40, 120, 70))
            setTextColor(Color.WHITE)
            setOnClickListener { toggleCall() }
        }
        stopRing = Button(this).apply {
            text = "سكت"
            textSize = 26f
            visibility = Button.GONE
            setBackgroundColor(Color.RED)
            setTextColor(Color.WHITE)
            setOnClickListener { stopRinging() }
        }
        talk = Button(this).apply {
            text = "ور وبالهدرة (دوي)"
            textSize = 20f
            setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        startRec()
                        heard.text = "كنسمعك..."
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        stopRec()
                        true
                    }
                    else -> false
                }
            }
        }
        status = TextView(this).apply {
            text = "المراقبة واقفة"
            textSize = 18f
            setPadding(0, 24, 0, 16)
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
        root.addView(heard)
        root.addView(callBtn)
        root.addView(talk)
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

    private fun askPerm(p: String, code: Int) {
        if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(p), code)
        }
    }

    private fun toggleCall() {
        if (inCall) {
            inCall = false
            BuffyService.callMode = false
            callBtn.text = "بدا المكالمة"
            callBtn.setBackgroundColor(Color.rgb(40, 120, 70))
            heard.text = ""
            return
        }
        askPerm(Manifest.permission.RECORD_AUDIO, 2)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        askPermission()
        ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, BuffyService::class.java))
        inCall = true
        BuffyService.callMode = true
        callBtn.text = "وقف المكالمة"
        callBtn.setBackgroundColor(Color.RED)
        heard.text = "هضر، أنا نسمع..."
        Thread { callLoop() }.start()
    }

    private fun callLoop() {
        while (inCall) {
            val f = recordUtterance()
            if (f == null) continue
            val before = BuffyService.seq
            runOnUiThread { heard.text = "نبعت..." }
            val ok = sendVoice(f)
            if (!ok) continue
            runOnUiThread { heard.text = "كنتسنى جواب بفي..." }
            var waited = 0
            while (inCall && BuffyService.seq == before && waited < 30000) {
                Thread.sleep(200)
                waited += 200
            }
            if (BuffyService.seq != before) {
                val r = BuffyService.lastReply
                runOnUiThread { heard.text = "بفي: " + r }
            } else {
                runOnUiThread { heard.text = "ما وصلش جواب" }
            }
            // let the spoken answer finish before listening again
            Thread.sleep(1500)
        }
    }

    private fun recordUtterance(): File? {
        val f = File(cacheDir, "rec.m4a")
        var r: MediaRecorder? = null
        try {
            r = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64000)
                setAudioSamplingRate(16000)
                setOutputFile(f.absolutePath)
                prepare()
                start()
            }
        } catch (e: Exception) {
            runOnUiThread { heard.text = "الميكرو ما خدمش: ${e.message}" }
            inCall = false
            return null
        }
        var started = false
        var silence = 0
        val t0 = SystemClock.elapsedRealtime()
        while (inCall && SystemClock.elapsedRealtime() - t0 < 15000) {
            Thread.sleep(80)
            val amp = try { r.maxAmplitude } catch (_: Exception) { 0 }
            if (amp > 2000) {
                started = true
                silence = 0
            } else if (started) {
                silence += 80
                if (silence > 1200) break
            }
        }
        try { r.stop() } catch (_: Exception) {}
        try { r.release() } catch (_: Exception) {}
        return if (started && f.exists() && f.length() > 1500) f else null
    }

    private fun startRec() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 2)
            return
        }
        try {
            stopRinging()
            val f = File(cacheDir, "rec.m4a")
            recFile = f
            recorder = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64000)
                setAudioSamplingRate(16000)
                setOutputFile(f.absolutePath)
                prepare()
                start()
            }
        } catch (e: Exception) {
            heard.text = "ما قدرتش نسجل: ${e.message}"
            recorder = null
        }
    }

    private fun stopRec() {
        val r = recorder ?: return
        recorder = null
        try {
            r.stop()
        } catch (_: Exception) {
        }
        try {
            r.release()
        } catch (_: Exception) {
        }
        val f = recFile ?: return
        if (!f.exists() || f.length() < 1200) {
            heard.text = "ما سمعتش شي حاجة"
            return
        }
        Thread {
            if (sendVoice(f)) runOnUiThread { status.text = "تسنى جواب بفي..." }
        }.start()
    }

    private fun sendVoice(f: File): Boolean {
        try {
            val b64 = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
            val body = JSONObject()
                .put("audio_base64", b64)
                .put("audio_mime", "audio/m4a")
                .put("language", "ar")
                .toString()
            val tr = postJson("/transcribe", body)
            val text = tr.optString("text").ifEmpty { tr.optString("transcript") }
            if (text.isEmpty()) {
                runOnUiThread { heard.text = "ما فهمتش الصوت" }
                return false
            }
            runOnUiThread { heard.text = "نتا: " + text }
            postNtfy(text)
            return true
        } catch (e: Exception) {
            runOnUiThread { heard.text = "مشكل فالكونطاكسيون: ${e.message}" }
            return false
        }
    }

    private fun postJson(path: String, body: String): JSONObject {
        val c = (URL(CLOUD + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 60000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("X-Token", TOKEN)
        }
        c.outputStream.use { it.write(body.toByteArray()) }
        val txt = c.inputStream.bufferedReader().use { it.readText() }
        return JSONObject(txt)
    }

    private fun postNtfy(text: String) {
        val c = (URL("https://ntfy.sh/" + REPLY_TOPIC).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Title", "فناش")
            setRequestProperty("Tags", "speech_balloon")
        }
        c.outputStream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        c.inputStream.use { it.readBytes() }
    }

    private fun tick() {
        val t = BuffyService.lastText
        if (t.isNotEmpty() && callText.text.isEmpty()) status.text = "آخر رسالة:\n$t"
        handler.postDelayed({ tick() }, 1000)
    }

    private fun askPermission() {
        if (Build.VERSION.SDK_INT >= 33) askPerm(Manifest.permission.POST_NOTIFICATIONS, 1)
    }

    override fun onDestroy() {
        inCall = false
        BuffyService.callMode = false
        handler.removeCallbacksAndMessages(null)
        tts?.shutdown()
        super.onDestroy()
    }

    companion object {
        const val CLOUD = "https://viking-cloud-w365zi.freebuff.site"
        const val TOKEN = "vk_536fa66cbc131ca663d587640d39a3e9"
        const val REPLY_TOPIC = "fanash-buffy-reply"
    }
}
