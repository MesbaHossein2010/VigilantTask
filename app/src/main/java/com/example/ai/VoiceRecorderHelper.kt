package com.example.ai

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

private const val TAG = "VoiceRecorderHelper"

/**
 * Lightweight AAC/M4A voice recorder writing to app cacheDir for Gemini audio transcription.
 * No broad storage permissions are used.
 */
class VoiceRecorderHelper(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null

    val isRecording: Boolean
        get() = recorder != null

    fun startRecording(): File? {
        stopAndDelete()
        return try {
            val dir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
            // Remove stale clips before starting a fresh one
            dir.listFiles()?.forEach { old -> runCatching { old.delete() } }
            val outFile = File(dir, "voice_${System.currentTimeMillis()}.m4a")

            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16_000)
                setAudioEncodingBitRate(48_000)
                setAudioChannels(1)
                setMaxDuration(90_000) // Keep payload compact & responsive
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            currentFile = outFile
            outFile
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start voice recording", e)
            stopAndDelete()
            null
        }
    }

    /** Normalized microphone amplitude in 0f..1f for live waveform animation. */
    fun readNormalizedAmplitude(): Float {
        val amp = try {
            recorder?.maxAmplitude ?: 0
        } catch (_: Exception) {
            0
        }
        return (amp.toFloat() / 16_000f).coerceIn(0f, 1f)
    }

    fun stopAndGetFile(): File? {
        val file = currentFile
        val mr = recorder
        recorder = null
        currentFile = null
        if (mr == null) return null
        return try {
            mr.stop()
            mr.release()
            file?.takeIf { it.exists() && it.length() > 256L }
        } catch (e: Exception) {
            Log.w(TAG, "MediaRecorder stop failed (clip may be too short)", e)
            runCatching { mr.release() }
            runCatching { file?.delete() }
            null
        }
    }

    fun stopAndDelete() {
        val file = currentFile
        val mr = recorder
        recorder = null
        currentFile = null
        if (mr != null) {
            runCatching { mr.stop() }
            runCatching { mr.release() }
        }
        runCatching { file?.delete() }
    }
}
