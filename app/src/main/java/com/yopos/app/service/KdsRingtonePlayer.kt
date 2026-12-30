package com.yopos.app.service

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Plays a custom KDS order ringtone from a remote URL (cached locally for offline reliability),
 * with automatic fallback to the device's built-in alarm/notification ringtone so KDS never misses an order.
 */
object KdsRingtonePlayer {

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var isPlaying: Boolean = false

    fun stop() {
        isPlaying = false
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        mediaPlayer = null
    }

    fun playPreview(
        context: Context,
        url: String,
        volumePercent: Int,
        loop: Boolean,
        scope: CoroutineScope,
        onStatus: (String) -> Unit
    ) {
        scope.launch {
            val usedCustom = startAlert(context, url, volumePercent, loop, vibrate = false)
            withContext(Dispatchers.Main) {
                onStatus(
                    if (usedCustom) "Playing custom URL ringtone!"
                    else if (url.isBlank()) "Playing default built-in ringtone"
                    else "URL failed — playing default ringtone"
                )
            }
        }
    }

    /**
     * Downloads (or loads cached) ringtone URL and starts playback.
     * Returns true if custom URL audio played, false if fallback system ringtone was used.
     */
    suspend fun startAlert(
        context: Context,
        rawUrl: String,
        volumePercent: Int,
        loop: Boolean,
        vibrate: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        stop()
        val vol = (volumePercent.coerceIn(0, 100) / 100f)
        if (vol <= 0f) return@withContext false

        if (vibrate) triggerVibration(context)

        val cleanUrl = rawUrl.trim()
        val cachedFile = if (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            runCatching { fetchOrGetCachedAudio(context, cleanUrl) }.getOrNull()
        } else null

        val playedCustom = if (cachedFile != null && cachedFile.exists() && cachedFile.length() > 512L) {
            playUri(context, Uri.fromFile(cachedFile), vol, loop)
        } else if (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            playUri(context, Uri.parse(cleanUrl), vol, loop)
        } else {
            false
        }

        if (!playedCustom) {
            val fallbackUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (fallbackUri != null) {
                playUri(context, fallbackUri, vol, loop)
            }
        }
        playedCustom
    }

    private fun playUri(context: Context, uri: Uri, volume: Float, loop: Boolean): Boolean {
        return runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(context.applicationContext, uri)
                isLooping = loop
                setVolume(volume, volume)
                setOnCompletionListener {
                    if (!loop) stop()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            isPlaying = true
            true
        }.getOrDefault(false)
    }

    private fun fetchOrGetCachedAudio(context: Context, urlStr: String): File {
        val hash = sha256Short(urlStr)
        val dir = File(context.cacheDir, "kds_ringtones").apply { mkdirs() }
        val target = File(dir, "ring_$hash.audio")
        if (target.exists() && target.length() > 512L) {
            return target
        }
        // Clean old ringtones so cache stays tiny
        dir.listFiles()?.forEach { if (it.name != target.name) runCatching { it.delete() } }

        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 10000
            instanceFollowRedirects = true
        }
        try {
            if (conn.responseCode !in 200..299) {
                error("HTTP ${conn.responseCode}")
            }
            conn.inputStream.use { input ->
                FileOutputStream(target).use { out ->
                    val buf = ByteArray(8192)
                    var total = 0L
                    val maxBytes = 8L * 1024L * 1024L // 8 MB safety cap
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        total += read
                        if (total > maxBytes) error("Ringtone file too large (>8 MB)")
                        out.write(buf, 0, read)
                    }
                }
            }
        } catch (e: Exception) {
            runCatching { target.delete() }
            throw e
        } finally {
            conn.disconnect()
        }
        return target
    }

    private fun triggerVibration(context: Context) {
        runCatching {
            val pattern = longArrayOf(0, 350, 180, 350, 180, 500)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            }
        }
    }

    private fun sha256Short(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }
}
