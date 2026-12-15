package net.amarip.nativeaudio;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

public class MainActivity extends Activity implements SensorEventListener {
    private static final int REQ_MIC = 41;
    private static final String SITE = "https://amarip.net/";
    private WebView webView;
    private AudioManager audioManager;
    private SensorManager sensorManager;
    private Sensor proximity;
    private View proximityCover;
    private TextView status;
    private SeekBar volume;
    private AudioFocusRequest focusRequest;
    private boolean callAudioMode = false;
    private boolean speakerSelected = false;
    private int previousBrightness = -1;
    private PermissionRequest pendingMicRequest;
    private boolean micPermissionDialogOpen = false;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        // Default to private earpiece output; never enable loudspeaker automatically.
        audioManager.setMode(AudioManager.MODE_NORMAL);
        //noinspection deprecation
        audioManager.setSpeakerphoneOn(false);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        proximity = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        buildScreen();
        setupWebView();
        // Start communication audio automatically; no manual activation button needed.
        activateCallAudio();
    }

    private void buildScreen() {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));

        webView = new WebView(this);
        root.addView(webView, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(7), dp(10), dp(8));
        panel.setBackgroundColor(Color.rgb(245, 247, 250));

        status = new TextView(this);
        status.setText("কল অডিও স্বয়ংক্রিয়ভাবে চালু");
        status.setTextColor(Color.rgb(40, 50, 60));
        status.setGravity(Gravity.CENTER);
        panel.addView(status, new LinearLayout.LayoutParams(-1, dp(28)));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        Button earpiece = new Button(this);
        earpiece.setText("Earpiece");
        earpiece.setOnClickListener(v -> routeAudio(false));
        Button speaker = new Button(this);
        speaker.setText("Speaker");
        speaker.setOnClickListener(v -> routeAudio(true));
        buttons.addView(earpiece, new LinearLayout.LayoutParams(0, dp(48), 1));
        buttons.addView(speaker, new LinearLayout.LayoutParams(0, dp(48), 1));
        panel.addView(buttons);

        TextView volLabel = new TextView(this);
        volLabel.setText("কলের ভলিউম (Voice-call stream)");
        volLabel.setTextColor(Color.DKGRAY);
        panel.addView(volLabel);
        volume = new SeekBar(this);
        volume.setMax(audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL));
        volume.setProgress(audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, value, 0);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        panel.addView(volume);
        root.addView(panel, new LinearLayout.LayoutParams(-1, -2));

        proximityCover = new View(this);
        proximityCover.setBackgroundColor(Color.BLACK);
        proximityCover.setVisibility(View.GONE);
        frame.addView(proximityCover, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);
    }

    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> {
                    String host = request.getOrigin() == null ? "" :
                            request.getOrigin().getHost();
                    boolean trusted = "amarip.net".equalsIgnoreCase(host) ||
                            (host != null && host.toLowerCase().endsWith(".amarip.net"));
                    if (!trusted) {
                        request.deny();
                        return;
                    }

                    boolean asksForAudio = false;
                    for (String resource : request.getResources()) {
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) {
                            asksForAudio = true;
                            break;
                        }
                    }
                    if (!asksForAudio) {
                        request.deny();
                        return;
                    }

                    if (Build.VERSION.SDK_INT < 23 ||
                            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        grantMicToWebView(request);
                    } else {
                        if (pendingMicRequest != null && pendingMicRequest != request) {
                            pendingMicRequest.deny();
                        }
                        pendingMicRequest = request;
                        if (!micPermissionDialogOpen) {
                            micPermissionDialogOpen = true;
                            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                        }
                    }
                });
            }

            @Override public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pendingMicRequest == request) pendingMicRequest = null;
            }
        });
        webView.loadUrl(SITE);
    }

    private void grantMicToWebView(PermissionRequest request) {
        java.util.ArrayList<String> allowed = new java.util.ArrayList<>();
        for (String resource : request.getResources()) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) {
                allowed.add(resource);
            }
        }
        if (allowed.isEmpty()) request.deny();
        else request.grant(allowed.toArray(new String[0]));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC) {
            micPermissionDialogOpen = false;
            boolean granted = grantResults.length > 0 &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED;
            PermissionRequest request = pendingMicRequest;
            pendingMicRequest = null;

            if (request != null) {
                if (granted) grantMicToWebView(request);
                else request.deny();
            }
            if (status != null) {
                status.setText(granted ? "মাইক্রোফোন অনুমতি চালু হয়েছে" :
                        "মাইক্রোফোন অনুমতি বন্ধ। App Settings থেকে Allow করুন।");
            }
        }
    }

    private void activateCallAudio() {
        callAudioMode = true;
        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        requestAudioFocus();
        routeAudio(speakerSelected);
        if (proximity != null) {
            sensorManager.unregisterListener(this);
            sensorManager.registerListener(this, proximity, SensorManager.SENSOR_DELAY_NORMAL);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs).setOnAudioFocusChangeListener(change -> {}).build();
            audioManager.requestAudioFocus(focusRequest);
        } else {
            //noinspection deprecation
            audioManager.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        }
    }

    private void routeAudio(boolean speaker) {
        if (!callAudioMode) activateCallAudioModeOnly();
        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        speakerSelected = speaker;
        boolean routed = false;
        if (Build.VERSION.SDK_INT >= 31) {
            for (android.media.AudioDeviceInfo device : audioManager.getAvailableCommunicationDevices()) {
                int wanted = speaker ? android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER : android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE;
                if (device.getType() == wanted) {
                    routed = audioManager.setCommunicationDevice(device);
                    break;
                }
            }
        }
        if (!routed) {
            //noinspection deprecation
            audioManager.setSpeakerphoneOn(speaker);
            routed = true;
        }
        status.setText(speaker ? "Speaker নির্বাচন করা হয়েছে" : "Earpiece নির্বাচন করা হয়েছে");
    }

    private void activateCallAudioModeOnly() {
        callAudioMode = true;
        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        requestAudioFocus();
        if (proximity != null) sensorManager.registerListener(this, proximity, SensorManager.SENSOR_DELAY_NORMAL);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_PROXIMITY || !callAudioMode) return;
        boolean near = event.values[0] < event.sensor.getMaximumRange();
        proximityCover.setVisibility(near ? View.VISIBLE : View.GONE);
        if (near) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            if (previousBrightness < 0) previousBrightness = (int)(lp.screenBrightness * 255);
            lp.screenBrightness = 0.01f;
            getWindow().setAttributes(lp);
        } else {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            getWindow().setAttributes(lp);
            previousBrightness = -1;
        }
    }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override protected void onResume() {
        super.onResume();
        // Re-assert communication mode when returning to the app.
        if (audioManager != null) activateCallAudio();
    }

    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        if (audioManager != null) {
            if (Build.VERSION.SDK_INT >= 31) audioManager.clearCommunicationDevice();
            //noinspection deprecation
            audioManager.setSpeakerphoneOn(false);
            audioManager.setMode(AudioManager.MODE_NORMAL);
            if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) audioManager.abandonAudioFocusRequest(focusRequest);
        }
        if (pendingMicRequest != null) {
            pendingMicRequest.deny();
            pendingMicRequest = null;
        }
        if (webView != null) { webView.loadUrl("about:blank"); webView.destroy(); }
        super.onDestroy();
    }
}
