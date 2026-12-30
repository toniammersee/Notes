package de.toniammersee.notes.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** Aufnahme eines Hefts. Der Dateiname ist der Startzeitpunkt, damit Striche per Zeitstempel zur Tonstelle passen. */
class Take(val file: File) { val start = file.nameWithoutExtension.toLongOrNull() ?: 0L }

object Audio {
    var recording by mutableStateOf<File?>(null); private set
    var playing by mutableStateOf<Take?>(null); private set
    var paused by mutableStateOf(false); private set
    /** Stand der Wiedergabe in ms */
    var pos by mutableIntStateOf(0); private set
    var length by mutableIntStateOf(0); private set
    private var rec: MediaRecorder? = null
    private var mp: MediaPlayer? = null
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { mp?.let { pos = it.currentPosition; h.postDelayed(this, 100) } } }

    fun takes(dir: File): List<Take> = dir.listFiles { f -> f.extension == "m4a" && f != recording }?.map { Take(it) }?.sortedBy { it.start }.orEmpty()

    fun record(ctx: Context, dir: File) {
        stopPlay(); dir.mkdirs(); val f = File(dir, "${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION") val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000); r.setAudioSamplingRate(44100); r.setAudioChannels(1); r.setOutputFile(f.path); r.prepare(); r.start()
        } catch (e: Exception) { r.release(); f.delete(); throw Exception("Das Mikrofon ist gerade nicht verfügbar.") }
        rec = r; recording = f
        // Hält die Aufnahme am Laufen, wenn der Bildschirm ausgeht
        runCatching { ctx.startForegroundService(Intent(ctx, RecordService::class.java)) }
    }
    fun stopRecord(ctx: Context) { val r = rec ?: return; rec = null; val f = recording; if (runCatching { r.stop() }.isFailure) f?.delete(); r.release(); recording = null; ctx.stopService(Intent(ctx, RecordService::class.java)) }

    fun play(t: Take, at: Int = 0) {
        if (playing?.file == t.file) { seek(at); if (paused) toggle(); return }
        stopPlay()
        mp = runCatching { MediaPlayer().apply { setDataSource(t.file.path); prepare(); seekTo(at); setOnCompletionListener { stopPlay() }; start() } }.getOrNull() ?: return
        playing = t; paused = false; length = mp!!.duration; pos = at; h.post(tick)
    }
    fun toggle() { val m = mp ?: return; if (paused) m.start() else m.pause(); paused = !paused }
    fun seek(ms: Int) { val v = ms.coerceIn(0, maxOf(0, length)); mp?.seekTo(v); pos = v }
    fun stopPlay() { h.removeCallbacks(tick); mp?.release(); mp = null; playing = null; paused = false; pos = 0 }
}

class RecordService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val nm = getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("rec", "Aufnahme", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "rec").setSmallIcon(de.toniammersee.notes.R.drawable.ic_fg).setContentTitle("Notes nimmt auf").setOngoing(true).build()
        runCatching { if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1, n) }
        return START_NOT_STICKY
    }
}
