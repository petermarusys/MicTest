package com.peyo.mictest;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaRecorder.AudioSource;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;

public class MainActivity extends Activity {
    private static final String TAG = "MicTest";
    private TextView textView;
    private ArrayList<String> dumpLines;
    private SpeechRecognizer mSpeechRecognizer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
	    super.onCreate(savedInstanceState);
	    setContentView(R.layout.main);
        requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 0);

        textView = findViewById(R.id.dump);
        dumpLines = new ArrayList<>(Arrays.asList("0"));
    }

    private void addDump(String newLine) {
        String dumpText = dumpLines.remove(0);
        dumpText += "\n";

        dumpLines.add(newLine);
        for (String line : dumpLines) {
            dumpText += line + "\n";
        }
        final String finalDumpText = dumpText;
        runOnUiThread(new Runnable() {
                          @Override
                          public void run() {
                              textView.setText(finalDumpText);
                          }
        });

    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN);
        mEchoing = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        mEchoing = false;
        if (mSpeechRecognizer != null) {
            mSpeechRecognizer.cancel();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mSpeechRecognizer != null) {
            mSpeechRecognizer.destroy();
            mSpeechRecognizer = null;
        }
    }

    boolean mEchoing;

    @SuppressLint("MissingPermission")
    public void onEchoClicked(View v) {
        Log.i(TAG, "onEchoClicked()");

        final AudioManager manager = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioDeviceInfo[] devices = manager.getDevices(AudioManager.GET_DEVICES_INPUTS);
        Log.i(TAG, "number of input devices : " + devices.length);
        Log.i(TAG, "isMicrophoneMute() ? " + manager.isMicrophoneMute());

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Log.e(TAG, "Speech recognition is not available");
            addDump("Recognition not available");
            return;
        }

        if (mSpeechRecognizer != null) {
            mSpeechRecognizer.destroy();
        }

        mSpeechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        mSpeechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                Log.i(TAG, "onReadyForSpeech");
            }

            @Override
            public void onBeginningOfSpeech() {
                Log.i(TAG, "onBeginningOfSpeech");
            }

            @Override
            public void onRmsChanged(float rmsdB) {
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {
                Log.i(TAG, "onEndOfSpeech");
            }

            @Override
            public void onError(int error) {
                Log.e(TAG, "onError: " + error);
            }

            @Override
            public void onResults(Bundle results) {
                Log.i(TAG, "onResults");
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null) {
                    for (String match : matches) {
                        Log.i(TAG, "recognized: " + match);
                    }
                    if (!matches.isEmpty()) {
                        addDump(matches.get(0));
                    }
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
                Log.i(TAG, "onPartialResults");
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
                Log.i(TAG, "onEvent: " + eventType);
            }
        });

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, AudioSource.MIC);
        mSpeechRecognizer.startListening(intent);
    }


    public void onStopClicked(View v) {
        Log.i(TAG, "onStopClicked()");
        mEchoing = false;
        if (mSpeechRecognizer != null) {
            mSpeechRecognizer.stopListening();
        }
    }

}
