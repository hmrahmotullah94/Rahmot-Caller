
package net.amarip.nativeaudio;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;

public class MainActivity extends Activity
        implements SensorEventListener {

    private static final int REQ_MIC = 41;
    private static final String SITE = "https://amarip.net/";

    private WebView webView;
    private AudioManager audioManager;

    private SensorManager sensorManager;
    private Sensor proximity;

    private SeekBar volume;

    private Button earpieceButton;
    private Button speakerButton;
    private Button proximityButton;

    private AudioFocusRequest focusRequest;
    private AudioDeviceCallback audioDeviceCallback;

    private final Handler audioHandler =
            new Handler(Looper.getMainLooper());

    private boolean callAudioMode = false;
    private boolean speakerSelected = false;

    // Proximity sensor settings
    private boolean proximityEnabled = false;
    private boolean proximityRegistered = false;
    private boolean proximityNear = false;

    private float previousBrightness = Float.NaN;

    private PermissionRequest pendingMicRequest;
    private boolean micPermissionDialogOpen = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setBackgroundDrawableResource(
                android.R.color.white
        );

        audioManager = (AudioManager)
                getSystemService(AUDIO_SERVICE);

        sensorManager = (SensorManager)
                getSystemService(SENSOR_SERVICE);

        if (sensorManager != null) {
            proximity = sensorManager.getDefaultSensor(
                    Sensor.TYPE_PROXIMITY
            );
        }

        if (audioManager == null) {
            return;
        }

        if (Build.VERSION.SDK_INT < 31) {
            //noinspection deprecation
            audioManager.setSpeakerphoneOn(false);
        }

        if (Build.VERSION.SDK_INT >= 23) {

            audioDeviceCallback = new AudioDeviceCallback() {

                @Override
                public void onAudioDevicesAdded(
                        AudioDeviceInfo[] devices) {
                    scheduleRouteRetries();
                }

                @Override
                public void onAudioDevicesRemoved(
                        AudioDeviceInfo[] devices) {
                    scheduleRouteRetries();
                }
            };

            audioManager.registerAudioDeviceCallback(
                    audioDeviceCallback,
                    audioHandler
            );
        }

        buildScreen();
        setupWebView();

        activateCallAudio();
        scheduleRouteRetries();
    }

    // ---------------- SCREEN UI ----------------

    private void buildScreen() {

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.WHITE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        frame.addView(
                root,
                new FrameLayout.LayoutParams(-1, -1)
        );

        // WebView
        webView = new WebView(this);
        webView.setBackgroundColor(Color.WHITE);

        root.addView(
                webView,
                new LinearLayout.LayoutParams(
                        -1, 0, 1f
                )
        );

        // Bottom panel
        LinearLayout panel = new LinearLayout(this);

        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);

        panel.setPadding(
                dp(10),
                dp(5),
                dp(10),
                dp(4)
        );

        panel.setBackground(
                rounded(
                        Color.rgb(250, 252, 255),
                        dp(12),
                        Color.rgb(225, 232, 240),
                        dp(1)
                )
        );

        panel.setElevation(dp(3));

        // Buttons row
        LinearLayout buttons = new LinearLayout(this);

        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);

        earpieceButton = makeActionButton("☎  Earpiece");
        speakerButton = makeActionButton("🔊  Speaker");

        // Small proximity button
        proximityButton = makeProximityButton();

        earpieceButton.setOnClickListener(
                v -> routeAudio(false)
        );

        speakerButton.setOnClickListener(
                v -> routeAudio(true)
        );

        proximityButton.setOnClickListener(
                v -> setProximityEnabled(!proximityEnabled)
        );

        LinearLayout.LayoutParams left =
                new LinearLayout.LayoutParams(
                        0, dp(34), 1f
                );

        left.rightMargin = dp(4);

        LinearLayout.LayoutParams right =
                new LinearLayout.LayoutParams(
                        0, dp(34), 1f
                );

        right.rightMargin = dp(5);

        LinearLayout.LayoutParams proxParams =
                new LinearLayout.LayoutParams(
                        dp(58), dp(34)
                );

        buttons.addView(earpieceButton, left);
        buttons.addView(speakerButton, right);
        buttons.addView(proximityButton, proxParams);

        panel.addView(buttons);

        updateRouteButtonStyles();
        updateProximityButton();

        // Volume
        volume = new SeekBar(this);

        volume.setMax(
                audioManager.getStreamMaxVolume(
                        AudioManager.STREAM_VOICE_CALL
                )
        );

        volume.setProgress(
                audioManager.getStreamVolume(
                        AudioManager.STREAM_VOICE_CALL
                )
        );

        if (Build.VERSION.SDK_INT >= 21) {

            volume.setProgressTintList(
                    ColorStateList.valueOf(
                            Color.rgb(25, 145, 112)
                    )
            );

            volume.setThumbTintList(
                    ColorStateList.valueOf(
                            Color.rgb(25, 145, 112)
                    )
            );

            volume.setProgressBackgroundTintList(
                    ColorStateList.valueOf(
                            Color.rgb(211, 222, 234)
                    )
            );
        }

        volume.setPadding(dp(3), 0, dp(3), 0);

        volume.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {

                    @Override
                    public void onProgressChanged(
                            SeekBar bar,
                            int value,
                            boolean fromUser) {

                        if (fromUser) {
                            audioManager.setStreamVolume(
                                    AudioManager.STREAM_VOICE_CALL,
                                    value,
                                    0
                            );
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(
                            SeekBar bar) {
                    }

                    @Override
                    public void onStopTrackingTouch(
                            SeekBar bar) {
                    }
                }
        );

        LinearLayout.LayoutParams volumeParams =
                new LinearLayout.LayoutParams(
                        -1, dp(28)
                );

        volumeParams.topMargin = dp(1);

        panel.addView(volume, volumeParams);

        LinearLayout.LayoutParams panelParams =
                new LinearLayout.LayoutParams(
                        -1, -2
                );

        panelParams.setMargins(
                dp(7), dp(3), dp(7), dp(5)
        );

        root.addView(panel, panelParams);

        setContentView(frame);
    }

    // ---------------- BUTTON CREATION ----------------

    private Button makeActionButton(String label) {

        Button button = new Button(this);

        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setTextColor(Color.WHITE);

        button.setTypeface(
                android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.BOLD
        );

        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(3), 0, dp(3), 0);

        button.setMinHeight(0);
        button.setMinimumHeight(0);

        button.setElevation(dp(2));

        if (Build.VERSION.SDK_INT >= 21) {
            button.setStateListAnimator(null);
        }

        return button;
    }

    private Button makeProximityButton() {

        Button button = new Button(this);

        button.setText("PROX\nOFF");
        button.setAllCaps(false);
        button.setTextSize(9);
        button.setTextColor(Color.rgb(75, 85, 100));

        button.setTypeface(
                android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.BOLD
        );

        button.setGravity(Gravity.CENTER);
        button.setPadding(0, 0, 0, 0);

        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);

        button.setLineSpacing(0, 0.9f);

        button.setElevation(dp(1));

        if (Build.VERSION.SDK_INT >= 21) {
            button.setStateListAnimator(null);
        }

        return button;
    }

    // ---------------- ROUTE BUTTON STYLE ----------------

    private void updateRouteButtonStyles() {

        if (earpieceButton == null ||
                speakerButton == null) {
            return;
        }

        if (speakerSelected) {

            speakerButton.setBackground(
                    gradient(
                            Color.rgb(255, 145, 45),
                            Color.rgb(210, 90, 15),
                            dp(8)
                    )
            );

            earpieceButton.setBackground(
                    rounded(
                            Color.rgb(220, 226, 234),
                            dp(8),
                            Color.rgb(205, 213, 224),
                            dp(1)
                    )
            );

            earpieceButton.setTextColor(
                    Color.rgb(75, 85, 100)
            );

            speakerButton.setTextColor(Color.WHITE);

        } else {

            earpieceButton.setBackground(
                    gradient(
                            Color.rgb(40, 135, 225),
                            Color.rgb(15, 75, 155),
                            dp(8)
                    )
            );

            speakerButton.setBackground(
                    rounded(
                            Color.rgb(220, 226, 234),
                            dp(8),
                            Color.rgb(205, 213, 224),
                            dp(1)
                    )
            );

            earpieceButton.setTextColor(Color.WHITE);

            speakerButton.setTextColor(
                    Color.rgb(75, 85, 100)
            );
        }
    }

    // ---------------- PROXIMITY BUTTON ----------------

    private void updateProximityButton() {

        if (proximityButton == null) {
            return;
        }

        if (proximityEnabled) {

            proximityButton.setText("PROX\nON");

            proximityButton.setTextColor(Color.WHITE);

            proximityButton.setBackground(
                    gradient(
                            Color.rgb(30, 170, 115),
                            Color.rgb(10, 115, 75),
                            dp(7)
                    )
            );

        } else {

            proximityButton.setText("PROX\nOFF");

            proximityButton.setTextColor(
                    Color.rgb(75, 85, 100)
            );

            proximityButton.setBackground(
                    rounded(
                            Color.rgb(220, 226, 234),
                            dp(7),
                            Color.rgb(205, 213, 224),
                            dp(1)
                    )
            );
        }
    }

    private void setProximityEnabled(boolean enabled) {

        proximityEnabled = enabled;

        if (!enabled) {
            restoreScreenBrightness();
            unregisterProximitySensor();
        } else {
            registerProximitySensor();
        }

        updateProximityButton();
    }

    // ---------------- PROXIMITY SENSOR ----------------

    private void registerProximitySensor() {

        if (!proximityEnabled ||
                proximity == null ||
                sensorManager == null ||
                proximityRegistered) {
            return;
        }

        proximityNear = false;

        proximityRegistered = sensorManager.registerListener(
                this,
                proximity,
                SensorManager.SENSOR_DELAY_NORMAL
        );
    }

    private void unregisterProximitySensor() {

        if (sensorManager != null &&
                proximityRegistered) {

            sensorManager.unregisterListener(this);
            proximityRegistered = false;
        }

        proximityNear = false;
    }

    private void restoreScreenBrightness() {

        if (Float.isNaN(previousBrightness)) {
            return;
        }

        WindowManager.LayoutParams params =
                getWindow().getAttributes();

        params.screenBrightness = previousBrightness;

        getWindow().setAttributes(params);

        previousBrightness = Float.NaN;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {

        if (!proximityEnabled ||
                !callAudioMode ||
                event.sensor.getType() != Sensor.TYPE_PROXIMITY) {
            return;
        }

        boolean near =
                event.values[0] < event.sensor.getMaximumRange();

        if (near == proximityNear) {
            return;
        }

        proximityNear = near;

        WindowManager.LayoutParams params =
                getWindow().getAttributes();

        if (near) {

            if (Float.isNaN(previousBrightness)) {
                previousBrightness = params.screenBrightness;
            }

            params.screenBrightness = 0.01f;

        } else {

            if (!Float.isNaN(previousBrightness)) {

                params.screenBrightness = previousBrightness;
                previousBrightness = Float.NaN;
            }
        }

        getWindow().setAttributes(params);
    }

    @Override
    public void onAccuracyChanged(
            Sensor sensor,
            int accuracy) {
    }

    // ---------------- DRAWABLES ----------------

    private GradientDrawable rounded(
            int color,
            int radius,
            int strokeColor,
            int strokeWidth) {

        GradientDrawable d = new GradientDrawable();

        d.setColor(color);
        d.setCornerRadius(radius);
        d.setStroke(strokeWidth, strokeColor);

        return d;
    }

    private GradientDrawable gradient(
            int topColor,
            int bottomColor,
            int radius) {

        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topColor, bottomColor}
        );

        d.setCornerRadius(radius);
        d.setStroke(dp(1), bottomColor);

        return d;
    }

    // ---------------- WEBVIEW ----------------

    private void setupWebView() {

        WebSettings s = webView.getSettings();

        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        webView.setWebViewClient(new WebViewClient() {

            @Override
            public void onPageFinished(
                    WebView view,
                    String url) {

                super.onPageFinished(view, url);

                if (url != null &&
                        (url.startsWith("https://amarip.net/") ||
                         url.startsWith("https://www.amarip.net/"))) {

                    activateCallAudio();
                    scheduleRouteRetries();
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {

            @Override
            public void onPermissionRequest(
                    PermissionRequest request) {

                runOnUiThread(() -> {

                    String host = request.getOrigin() == null
                            ? ""
                            : request.getOrigin().getHost();

                    boolean trusted =
                            "amarip.net".equalsIgnoreCase(host) ||
                            (host != null &&
                             host.toLowerCase().endsWith(".amarip.net"));

                    if (!trusted) {
                        request.deny();
                        return;
                    }

                    boolean asksForAudio = false;

                    for (String resource :
                            request.getResources()) {

                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE
                                .equals(resource)) {

                            asksForAudio = true;
                            break;
                        }
                    }

                    if (!asksForAudio) {
                        request.deny();
                        return;
                    }

                    if (Build.VERSION.SDK_INT < 23 ||
                            checkSelfPermission(
                                    Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED) {

                        grantMicToWebView(request);

                    } else {

                        if (pendingMicRequest != null &&
                                pendingMicRequest != request) {

                            pendingMicRequest.deny();
                        }

                        pendingMicRequest = request;

                        if (!micPermissionDialogOpen) {

                            micPermissionDialogOpen = true;

                            requestPermissions(
                                    new String[]{
                                            Manifest.permission.RECORD_AUDIO
                                    },
                                    REQ_MIC
                            );
                        }
                    }
                });
            }

            @Override
            public void onPermissionRequestCanceled(
                    PermissionRequest request) {

                if (pendingMicRequest == request) {
                    pendingMicRequest = null;
                }
            }
        });

        webView.loadUrl(SITE);
    }

    // ---------------- MICROPHONE PERMISSION ----------------

    private void grantMicToWebView(
            PermissionRequest request) {

        java.util.ArrayList<String> allowed =
                new java.util.ArrayList<>();

        for (String resource : request.getResources()) {

            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE
                    .equals(resource)) {

                allowed.add(resource);
            }
        }

        if (allowed.isEmpty()) {

            request.deny();

        } else {

            request.grant(
                    allowed.toArray(new String[0])
            );

            activateCallAudio();
            scheduleRouteRetries();
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode == REQ_MIC) {

            micPermissionDialogOpen = false;

            boolean granted =
                    grantResults.length > 0 &&
                    grantResults[0] ==
                            PackageManager.PERMISSION_GRANTED;

            PermissionRequest request = pendingMicRequest;
            pendingMicRequest = null;

            if (request != null) {

                if (granted) {
                    grantMicToWebView(request);
                } else {
                    request.deny();
                }
            }

            if (granted) {
                activateCallAudio();
                scheduleRouteRetries();
            }
        }
    }

    // ---------------- AUDIO CONTROL ----------------

    private void activateCallAudio() {

        if (audioManager == null) return;

        callAudioMode = true;

        audioManager.setMode(
                AudioManager.MODE_IN_COMMUNICATION
        );

        requestAudioFocus();
        applyAudioRoute();

        if (proximityEnabled) {
            registerProximitySensor();
        }

        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );
    }

    private void scheduleRouteRetries() {

        audioHandler.removeCallbacksAndMessages(null);

        final int[] delays = {
                250, 700, 1500, 3000, 6000, 10000
        };

        for (int delay : delays) {

            audioHandler.postDelayed(() -> {

                if (callAudioMode &&
                        audioManager != null) {

                    audioManager.setMode(
                            AudioManager.MODE_IN_COMMUNICATION
                    );

                    applyAudioRoute();
                }

            }, delay);
        }
    }

    private void applyAudioRoute() {

        if (audioManager == null) return;

        audioManager.setMode(
                AudioManager.MODE_IN_COMMUNICATION
        );

        if (Build.VERSION.SDK_INT >= 31) {

            int wanted = speakerSelected
                    ? AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    : AudioDeviceInfo.TYPE_BUILTIN_EARPIECE;

            for (AudioDeviceInfo device :
                    audioManager.getAvailableCommunicationDevices()) {

                if (device.getType() == wanted) {

                    audioManager.setCommunicationDevice(device);
                    break;
                }
            }

        } else {

            //noinspection deprecation
            audioManager.setSpeakerphoneOn(speakerSelected);
        }
    }

    private void requestAudioFocus() {

        if (Build.VERSION.SDK_INT >= 26) {

            AudioAttributes attrs =
                    new AudioAttributes.Builder()
                            .setUsage(
                                    AudioAttributes.USAGE_VOICE_COMMUNICATION
                            )
                            .setContentType(
                                    AudioAttributes.CONTENT_TYPE_SPEECH
                            )
                            .build();

            if (focusRequest == null) {

                focusRequest =
                        new AudioFocusRequest.Builder(
                                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                        )
                                .setAudioAttributes(attrs)
                                .setOnAudioFocusChangeListener(
                                        change -> {}
                                )
                                .build();
            }

            audioManager.requestAudioFocus(focusRequest);

        } else {

            //noinspection deprecation
            audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            );
        }
    }

    private void routeAudio(boolean speaker) {

        speakerSelected = speaker;

        updateRouteButtonStyles();

        if (!callAudioMode) {

            activateCallAudio();

        } else {

            audioManager.setMode(
                    AudioManager.MODE_IN_COMMUNICATION
            );

            requestAudioFocus();
            applyAudioRoute();
        }

        scheduleRouteRetries();
    }

    // ---------------- LIFECYCLE ----------------

    @Override
    protected void onResume() {

        super.onResume();

        if (audioManager != null) {

            activateCallAudio();
            scheduleRouteRetries();
        }
    }

    @Override
    protected void onPause() {

        unregisterProximitySensor();
        restoreScreenBrightness();

        super.onPause();
    }

    private int dp(int value) {

        return (int) (
                value * getResources()
                        .getDisplayMetrics().density + 0.5f
        );
    }

    @Override
    public void onBackPressed() {

        if (webView != null &&
                webView.canGoBack()) {

            webView.goBack();

        } else {

            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {

        unregisterProximitySensor();
        restoreScreenBrightness();

        audioHandler.removeCallbacksAndMessages(null);

        if (audioManager != null) {

            if (Build.VERSION.SDK_INT >= 23 &&
                    audioDeviceCallback != null) {

                audioManager.unregisterAudioDeviceCallback(
                        audioDeviceCallback
                );
            }

            if (Build.VERSION.SDK_INT >= 31) {

                audioManager.clearCommunicationDevice();

            } else {

                //noinspection deprecation
                audioManager.setSpeakerphoneOn(false);
            }

            audioManager.setMode(AudioManager.MODE_NORMAL);

            if (Build.VERSION.SDK_INT >= 26 &&
                    focusRequest != null) {

                audioManager.abandonAudioFocusRequest(
                        focusRequest
                );
            }
        }

        if (pendingMicRequest != null) {

            pendingMicRequest.deny();
            pendingMicRequest = null;
        }

        if (webView != null) {

            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
