package com.example.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import com.example.data.local.VigilSoundCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object AlarmAudioPlayer {
    private var mediaPlayer: MediaPlayer? = null
    private val reminderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeReminderPlayers = java.util.Collections.synchronizedSet(mutableSetOf<MediaPlayer>())
    private const val MAX_REMINDER_SOUND_MS = 8_000L
    private const val REMINDER_FADE_OUT_MS = 600L

    private val _playingKey = MutableStateFlow<String?>(null)
    val playingKey: StateFlow<String?> = _playingKey.asStateFlow()

    /**
     * Perceptual (squared) volume gain so 25% genuinely sounds soft and 50% sounds balanced,
     * matching human hearing response across preview, notification, and full-screen alarm playback.
     */
    fun volumeGain(percent: Int): Float {
        val linear = (percent.coerceIn(5, 100) / 100f)
        return (linear * linear).coerceIn(0.0025f, 1.0f)
    }

    fun togglePreview(
        context: Context,
        key: String,
        uri: Uri,
        volumePercent: Int = 60,
        usage: Int = AudioAttributes.USAGE_MEDIA,
        loop: Boolean = false,
    ) {
        if (_playingKey.value == key) {
            stop()
            return
        }
        stop()
        runCatching {
            val gain = volumeGain(volumePercent)
            val contentType = if (usage == AudioAttributes.USAGE_ALARM) {
                AudioAttributes.CONTENT_TYPE_SONIFICATION
            } else {
                AudioAttributes.CONTENT_TYPE_MUSIC
            }
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(contentType)
                        .build()
                )
                setDataSource(context.applicationContext, uri)
                isLooping = loop
                setVolume(gain, gain)
                setOnCompletionListener {
                    stop()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            _playingKey.value = key
        }.onFailure {
            stop()
        }
    }

    fun updateVolume(volumePercent: Int) {
        val gain = volumeGain(volumePercent)
        runCatching { mediaPlayer?.setVolume(gain, gain) }
    }

    fun stop() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _playingKey.value = null
    }

    /**
     * Plays a notification/nagging reminder tone once at the exact per-task volume percentage,
     * because Android NotificationChannel sounds always play at 100% system volume.
     * Respects Silent / Vibrate ringer modes and caps playback at 8s with a gentle fade-out.
     */
    fun playReminderSound(
        context: Context,
        soundKey: String,
        customUri: String?,
        volumePercent: Int,
    ) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            return
        }

        val gain = volumeGain(volumePercent)
        val primaryUri = VigilSoundCatalog.resolveTaskSoundUri(appContext, soundKey, customUri)
        stopReminderSounds()

        reminderScope.launch {
            val started = startOneShotReminderPlayer(appContext, primaryUri, gain)
            if (!started) {
                val fallbackUri = VigilSoundCatalog.byKey("radar_ping").resolveUri(appContext)
                startOneShotReminderPlayer(appContext, fallbackUri, gain)
            }
        }
    }

    private fun startOneShotReminderPlayer(
        appContext: Context,
        uri: Uri,
        targetGain: Float,
    ): Boolean {
        var player: MediaPlayer? = null
        return runCatching {
            val mp = MediaPlayer().apply {
                setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(appContext, uri)
                isLooping = false
                setVolume(targetGain, targetGain)
                setOnCompletionListener { p ->
                    activeReminderPlayers.remove(p)
                    runCatching { p.release() }
                }
                setOnErrorListener { p, _, _ ->
                    activeReminderPlayers.remove(p)
                    runCatching { p.release() }
                    true
                }
                prepare()
                start()
            }
            player = mp
            activeReminderPlayers.add(mp)

            reminderScope.launch {
                val sustainMs = (MAX_REMINDER_SOUND_MS - REMINDER_FADE_OUT_MS).coerceAtLeast(1_000L)
                delay(sustainMs)
                if (!activeReminderPlayers.contains(mp)) return@launch
                val steps = 6
                val stepDelay = REMINDER_FADE_OUT_MS / steps
                for (i in 1..steps) {
                    if (!activeReminderPlayers.contains(mp)) return@launch
                    val vol = targetGain * (1f - i.toFloat() / steps.toFloat())
                    runCatching { mp.setVolume(vol.coerceAtLeast(0f), vol.coerceAtLeast(0f)) }
                    delay(stepDelay)
                }
                if (activeReminderPlayers.remove(mp)) {
                    runCatching { mp.stop() }
                    runCatching { mp.release() }
                }
            }
            true
        }.getOrElse {
            player?.let { p ->
                activeReminderPlayers.remove(p)
                runCatching { p.release() }
            }
            false
        }
    }

    fun stopReminderSounds() {
        val snapshot = synchronized(activeReminderPlayers) {
            activeReminderPlayers.toList().also { activeReminderPlayers.clear() }
        }
        snapshot.forEach { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
    }

    private val activeChimes = java.util.Collections.synchronizedSet(mutableSetOf<MediaPlayer>())

    fun playCompletionChime(context: Context, soundKey: String) {
        val appContext = context.applicationContext
        runCatching {
            val uri = com.example.data.local.VigilCompletionSounds.byKey(soundKey).resolveUri(appContext)
            val mp = MediaPlayer()
            activeChimes.add(mp)
            mp.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(appContext, uri)
                setOnCompletionListener { player ->
                    activeChimes.remove(player)
                    runCatching { player.release() }
                }
                setOnErrorListener { player, _, _ ->
                    activeChimes.remove(player)
                    runCatching { player.release() }
                    true
                }
                prepare()
                start()
            }
        }
    }

    suspend fun playCompletionChimeIfEnabled(
        context: Context,
        settingsRepository: com.example.data.preferences.SettingsRepository,
    ) {
        val settings = runCatching { settingsRepository.getSettings() }.getOrNull() ?: return
        if (settings.taskCompletionSoundEnabled) {
            playCompletionChime(context, settings.taskCompletionSoundKey)
        }
    }
}
