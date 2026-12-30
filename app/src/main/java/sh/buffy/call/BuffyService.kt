package sh.buffy.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class BuffyService : Service() {

    private var running = false
    private var thread: Thread? = null
    private var ringtone: Ringtone? = null
    private var tts: TextToSpeech? = null
    private var ringing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val ar = Locale("ar")
                val res = tts?.setLanguage(ar)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
                tts?.setSpeechRate(0.95f)
            }
        }
        ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
        if (ringtone == null) {
            ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        }
        ringtone?.audioAttributes = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_ALARM)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val stop = intent?.action == ACTION_STOP
        if (stop) {
            stopRinging()
            lastText = ""
            return START_STICKY
        }
        startForeground(FG_ID, fgNotification("المراقبة خدامة", "كنتسنى رسائل بفي"))
        if (!running) {
            running = true
            thread = Thread { loop() }.also { it.start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        stopRinging()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val fg = NotificationChannel(CH_SERVICE, "الخدمة", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(fg)
            val call = NotificationChannel(CH_CALL, "عياط بفي", NotificationManager.IMPORTANCE_HIGH)
            call.enableVibration(true)
            call.vibrationPattern = longArrayOf(0, 600, 400, 600, 400, 600)
            nm.createNotificationChannel(call)
        }
    }

    private fun fgNotification(title: String, text: String): Notification {
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CH_SERVICE) else Notification.Builder(this)
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return b.setContentTitle(title).setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pi).setOngoing(true).build()
    }

    private fun callNotification(title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CH_CALL) else Notification.Builder(this)
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).putExtra("callText", text),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, BuffyService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        b.setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "سكت", stop).build())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b.setCategory(Notification.CATEGORY_CALL)
            b.setFullScreenIntent(open, true)
        }
        nm.notify(CALL_ID, b.build())
    }

    private fun openCallScreen(msg: String) {
        try {
            val i = Intent(this, MainActivity::class.java)
                .putExtra("callText", msg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            startActivity(i)
        } catch (e: Exception) {
            Log.w(TAG, "open screen: ${e.message}")
        }
    }

    private fun loop() {
        while (running) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(STREAM_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 90000
                    setRequestProperty("Accept", "application/x-ndjson")
                }
                BufferedReader(conn.inputStream.bufferedReader()).use { reader ->
                    while (running) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        try {
                            handle(JSONObject(line))
                        } catch (e: Exception) {
                            Log.w(TAG, "bad line: ${e.message}")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "stream: ${e.message}")
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
            if (running) Thread.sleep(4000)
        }
    }

    private fun handle(j: JSONObject) {
        if (j.optString("event") != "message") return
        val id = j.optString("id")
        if (id.isNotEmpty() && id == lastId) return
        lastId = id
        val msg = j.optString("message")
        if (msg.isEmpty()) return
        val title = j.optString("title").ifEmpty { "بفي" }
        val priority = j.optInt("priority", 3)
        val tags = j.optJSONArray("tags")
        var loud = priority >= 4
        if (tags != null) {
            for (i in 0 until tags.length()) {
                if (tags.optString(i) == "bell") loud = true
            }
        }
        lastText = "$title: $msg"
        if (!loud) return
        if (callMode) {
            // in a call: answer by voice only, no ring, no full screen
            seq += 1
            lastReply = msg
            speak(msg)
        } else {
            openCallScreen(msg)
            callNotification(title, msg)
            ring()
            speak(msg)
        }
    }

    private fun speak(text: String) {
        val t = tts ?: return
        try {
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "buffy")
        } catch (_: Exception) {}
    }

    private fun ring() {
        ringing = true
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400, 600, 400, 600), 0))
            } else {
                v.vibrate(longArrayOf(0, 600, 400, 600, 400, 600), 0)
            }
        } catch (_: Exception) {}
        val r = ringtone
        try { r?.play() } catch (_: Exception) {}
        Thread {
            var waited = 0
            while (ringing && waited < RING_MS) {
                Thread.sleep(500)
                waited += 500
            }
            stopRinging()
        }.start()
    }

    private fun stopRinging() {
        ringing = false
        try { ringtone?.stop() } catch (_: Exception) {}
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.cancel()
        } catch (_: Exception) {}
    }

    companion object {
        const val TAG = "BuffyCall"
        const val CH_SERVICE = "buffy_service"
        const val CH_CALL = "buffy_call"
        const val FG_ID = 11
        const val CALL_ID = 12
        const val RING_MS = 60000
        const val ACTION_STOP = "sh.buffy.call.STOP"
        const val STREAM_URL = "https://ntfy.sh/fanash-buffy-93k7/json"

        @Volatile var lastText: String = ""
        @Volatile var callMode: Boolean = false
        @Volatile var seq: Int = 0
        @Volatile var lastReply: String = ""
        private var lastId: String = ""
    }
}
