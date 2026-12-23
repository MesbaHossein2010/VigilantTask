package com.example.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AlarmAudioPlayer {
    private var mediaPlayer: MediaPlayer? = null

    private val _playingKey = MutableStateFlow<String?>(null)
    val playingKey: StateFlow<String?> = _playingKey.asStateFlow()

    /**
     * Perceptual (squared) volume gain so 25% genuinely sounds soft and 50% sounds balanced,
     * matching human hearing response across both preview and real alarm playback.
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
