package com.shieldlauncher.tv.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Turns speech into text with the recognizer Android is set to use. It listens only while [listen] runs. */
open class Voice(private val context: Context) {
    open val available by lazy { SpeechRecognizer.isRecognitionAvailable(context) }
    open val mayListen get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** The final words, empty if nothing was said, or null if the recognizer won't work. Main thread only. */
    open suspend fun listen(words: (String) -> Unit, level: (Float) -> Unit): String? = suspendCancellableCoroutine { waiting ->
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        fun finish(result: String?) {
            if (waiting.isActive) {
                waiting.resume(result)
                recognizer.destroy()
            }
        }
        waiting.invokeOnCancellation { recognizer.destroy() }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onEndOfSpeech() = level(0f)
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEvent(type: Int, params: Bundle?) = Unit
            override fun onRmsChanged(decibels: Float) = level(((decibels + 2f) / 12f).coerceIn(0f, 1f))
            override fun onPartialResults(partial: Bundle?) = best(partial).let { if (it.isNotEmpty()) words(it) }
            override fun onResults(results: Bundle?) = finish(best(results))
            override fun onError(error: Int) {
                Log.i("Voice", "Recognizer stopped with $error")
                val silent = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                finish(if (silent) "" else null)
            }
        })
        recognizer.startListening(request().putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
    }

    /** Also starts Android's own speech dialog, for when [listen] can't be used. */
    fun request(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)

    private fun best(results: Bundle?) =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
}
