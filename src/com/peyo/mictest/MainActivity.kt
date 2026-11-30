package com.peyo.mictest

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.View
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var textView: TextView
    private lateinit var dumpLines: ArrayList<String>
    private var mSpeechRecognizer: SpeechRecognizer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 0)

        textView = findViewById(R.id.dump)
        dumpLines = arrayListOf("")
    }

    private fun getOrCreateRecognizer(): SpeechRecognizer {
        return mSpeechRecognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
            mSpeechRecognizer = it
        }
    }

    private fun addDump(newLine: String) {
        var dumpText = dumpLines.removeAt(0) + "\n"

        dumpLines.add(newLine)
        for (line in dumpLines) {
            dumpText += "$line\n"
        }
        val finalDumpText = dumpText
        runOnUiThread {
            textView.text = finalDumpText
        }
    }

    @Suppress("DEPRECATION")
    override fun onResume() {
        super.onResume()
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN
    }

    override fun onPause() {
        super.onPause()
        mSpeechRecognizer?.cancel()
    }

    override fun onDestroy() {
        super.onDestroy()
        mSpeechRecognizer?.destroy()
        mSpeechRecognizer = null
    }

    @SuppressLint("MissingPermission")
    fun onEchoClicked(v: View) {
        Log.i(TAG, "onEchoClicked()")

        val manager = getSystemService(AUDIO_SERVICE) as AudioManager
        val devices = manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        Log.i(TAG, "number of input devices : ${devices.size}")
        Log.i(TAG, "isMicrophoneMute() ? ${manager.isMicrophoneMute}")

        val recognizer = getOrCreateRecognizer()
        recognizer.cancel()
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Log.i(TAG, "onReadyForSpeech")
            }

            override fun onBeginningOfSpeech() {
                Log.i(TAG, "onBeginningOfSpeech")
            }

            override fun onRmsChanged(rmsdB: Float) {
            }

            override fun onBufferReceived(buffer: ByteArray?) {
            }

            override fun onEndOfSpeech() {
                Log.i(TAG, "onEndOfSpeech")
            }

            override fun onError(error: Int) {
                Log.e(TAG, "onError: $error")
            }

            override fun onResults(results: Bundle?) {
                Log.i(TAG, "onResults")
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (matches != null) {
                    for (match in matches) {
                        Log.i(TAG, "recognized: $match")
                    }
                    if (matches.isNotEmpty()) {
                        addDump(matches[0])
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                Log.i(TAG, "onPartialResults")
            }

            override fun onEvent(eventType: Int, params: Bundle?) {
                Log.i(TAG, "onEvent: $eventType")
            }
        })

        val language = Locale.getDefault().toLanguageTag()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        Log.i(TAG, "startListening with language: $language")
        recognizer.startListening(intent)
    }

    fun onStopClicked(v: View) {
        Log.i(TAG, "onStopClicked()")
        mSpeechRecognizer?.stopListening()
    }

    companion object {
        private const val TAG = "MicTest"
    }
}
