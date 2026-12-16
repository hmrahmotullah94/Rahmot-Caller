
package net.amarip.nativeaudio;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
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
import android.os.PowerManager;
import android.view.Gravity;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_MIC = 41;
    private static final String SITE = "https://amarip.net/#dialer";
    private static final String FACEBOOK =
            "https://www.facebook.com/rahmotullah.ru.bd";

    private static final int STATUS_WAIT = 0;
    private static final int STATUS_ONLINE = 1;
    private static final int STATUS_OFFLINE = 2;

    private WebView webView;
    private AudioManager audioManager;

    private SensorManager sensorManager;
    private Sensor proximity;

    private PowerManager powerManager;
    private PowerManager.WakeLock proximityWakeLock;

    private SeekBar volume;

    private Button earpieceButton;
    private Button speakerButton;
    private Button proximityButton;
    private Button connectionButton;

    private AudioFocusRequest focusRequest;
    private AudioDeviceCallback audioDeviceCallback;

    private final Handler audioHandler =
            new Handler(Looper.getMainLooper());

    private boolean audioModeActive = false;
    private boolean speakerSelected = false;
    private boolean proximityEnabled = false;
    private boolean webCallActive = false;
    private boolean activityResumed = false;

    private PermissionRequest pendingMicRequest;
    private boolean micPermissionDialogOpen = false;

    // ---------------- ACTIVITY CREATE ----------------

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

        powerManager = (PowerManager)
                getSystemService(POWER_SERVICE);

        if (sensorManager != null) {
            proximity = sensorManager.getDefaultSensor(
                    Sensor.TYPE_PROXIMITY
            );
        }

        if (audioManager == null) {
            finish();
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

        createProximityWakeLock();

        buildScreen();
        setupWebView();

        activateAudioMode();
        scheduleRouteRetries();
    }

    // ---------------- PROXIMITY ----------------

    private void createProximityWakeLock() {

        if (powerManager == null) return;

        try {

            proximityWakeLock = powerManager.newWakeLock(
                    PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                    getPackageName() + ":ProximityLock"
            );

            proximityWakeLock.setReferenceCounted(false);

        } catch (Exception e) {
            proximityWakeLock = null;
        }
    }

    private void updateProximityOperation() {

        boolean shouldWork =
                proximityEnabled &&
                webCallActive &&
                activityResumed;

        if (!shouldWork) {
            releaseProximityWakeLock();
            return;
        }

        if (proximity == null ||
                proximityWakeLock == null) {
            return;
        }

        try {

            if (!proximityWakeLock.isHeld()) {
                proximityWakeLock.acquire();
            }

        } catch (Exception e) {
            releaseProximityWakeLock();
        }
    }

    private void releaseProximityWakeLock() {

        if (proximityWakeLock != null) {

            try {

                if (proximityWakeLock.isHeld()) {
                    proximityWakeLock.release();
                }

            } catch (Exception ignored) {
            }
        }
    }

    private void setProximityEnabled(boolean enabled) {

        if (enabled && proximity == null) {

            Toast.makeText(
                    this,
                    "Proximity sensor পাওয়া যায়নি",
                    Toast.LENGTH_LONG
            ).show();

            proximityEnabled = false;
            updateProximityButton();
            return;
        }

        proximityEnabled = enabled;

        updateProximityButton();
        updateProximityOperation();

        Toast.makeText(
                this,
                enabled ? "Proximity ON" : "Proximity OFF",
                Toast.LENGTH_SHORT
        ).show();
    }

    // ---------------- WEBRTC CALL DETECTION ----------------

    private class CallBridge {

        @JavascriptInterface
        public void onCallStateChanged(boolean active) {

            runOnUiThread(() -> {

                if (isFinishing() || isDestroyed()) {
                    return;
                }

                webCallActive = active;

                updateProximityOperation();

                if (!active) {
                    releaseProximityWakeLock();
                }
            });
        }
    }

    private void injectCallDetectionScript() {

        if (webView == null) return;

        String script =
                "(function(){"
                + "if(window.__androidCallMonitorInstalled)return;"
                + "window.__androidCallMonitorInstalled=true;"
                + "var pcs=[];"
                + "var lastState=null;"
                + "var NativePC=window.RTCPeerConnection;"
                + "if(!NativePC)return;"

                + "function addPC(pc){"
                + "if(!pc||pcs.indexOf(pc)>=0)return;"
                + "pcs.push(pc);"
                + "pc.addEventListener('connectionstatechange',check);"
                + "pc.addEventListener('iceconnectionstatechange',check);"
                + "pc.addEventListener('track',check);"
                + "}"

                + "function hasAudio(pc){"
                + "try{"
                + "var tracks=[];"
                + "pc.getReceivers().forEach(function(r){"
                + "if(r.track)tracks.push(r.track);"
                + "});"
                + "pc.getSenders().forEach(function(s){"
                + "if(s.track)tracks.push(s.track);"
                + "});"
                + "return tracks.some(function(t){"
                + "return t.kind==='audio'&&t.readyState==='live'&&t.enabled;"
                + "});"
                + "}catch(e){return false;}"
                + "}"

                + "function check(){"
                + "var active=pcs.some(function(pc){"
                + "var connected=pc.connectionState==='connected'"
                + "||pc.iceConnectionState==='connected'"
                + "||pc.iceConnectionState==='completed';"
                + "return connected&&hasAudio(pc);"
                + "});"
                + "if(active!==lastState){"
                + "lastState=active;"
                + "if(window.AndroidCallBridge){"
                + "window.AndroidCallBridge.onCallStateChanged(active);"
                + "}"
                + "}"
                + "}"

                + "function WrappedPC(){"
                + "var pc=Reflect.construct(NativePC,arguments);"
                + "addPC(pc);"
                + "return pc;"
                + "}"

                + "WrappedPC.prototype=NativePC.prototype;"
                + "Object.setPrototypeOf(WrappedPC,NativePC);"
                + "window.RTCPeerConnection=WrappedPC;"
                + "setInterval(check,700);"
                + "})();";

        webView.evaluateJavascript(script, null);
    }

    // ---------------- SCREEN DESIGN ----------------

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

        webView = new WebView(this);
        webView.setBackgroundColor(Color.WHITE);

        root.addView(
                webView,
                new LinearLayout.LayoutParams(-1, 0, 1f)
        );

        // -------- BOTTOM PANEL --------

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);

        panel.setPadding(
                dp(9), dp(3), dp(9), dp(3)
        );

        panel.setBackground(
                rounded(
                        Color.rgb(250, 252, 255),
                        dp(10),
                        Color.rgb(225, 232, 240),
                        dp(1)
                )
        );

        panel.setElevation(dp(3));

        // -------- DEVELOPER TEXT + FACEBOOK --------

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView developerText = new TextView(this);

        developerText.setText(
                "Developed 🛠️ by HM Rahmotullah, CST-6, RU. 👉"
        );

        developerText.setTextSize(12);
        developerText.setTextColor(
                Color.rgb(85, 100, 115)
        );

        developerText.setTypeface(
                android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.BOLD
        );

        developerText.setGravity(Gravity.CENTER_VERTICAL);
        developerText.setSingleLine(true);

        topBar.addView(
                developerText,
                new LinearLayout.LayoutParams(0, dp(19), 1f)
        );

        // -------- FACEBOOK LOGO BUTTON --------

        TextView facebookButton = new TextView(this);

        facebookButton.setText("f");
        facebookButton.setTextSize(13);
        facebookButton.setTextColor(Color.WHITE);

        facebookButton.setTypeface(
                android.graphics.Typeface.DEFAULT_BOLD
        );

        facebookButton.setGravity(Gravity.CENTER);

        facebookButton.setBackground(
                rounded(
                        Color.rgb(24, 119, 242),
                        dp(5),
                        Color.rgb(24, 119, 242),
                        dp(1)
                )
        );

        facebookButton.setElevation(dp(1));

        facebookButton.setOnClickListener(v -> {

            try {

                android.content.Intent intent =
                        new android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(FACEBOOK)
                        );

                startActivity(intent);

            } catch (Exception e) {

                Toast.makeText(
                        this,
                        "Facebook link খুলতে সমস্যা হয়েছে",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

        LinearLayout.LayoutParams fbParams =
                new LinearLayout.LayoutParams(
                        dp(22),
                        dp(15)
                );

        fbParams.leftMargin = dp(5);

        topBar.addView(facebookButton, fbParams);

        LinearLayout.LayoutParams topParams =
                new LinearLayout.LayoutParams(-1, dp(19));

        topParams.bottomMargin = dp(3);

        panel.addView(topBar, topParams);

        // -------- MAIN BUTTONS --------

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);

        earpieceButton = makeActionButton("☎ Earpiece");
        speakerButton = makeActionButton("🔊 Speaker");

        proximityButton = makeProximityButton();
        connectionButton = makeConnectionButton();

        earpieceButton.setOnClickListener(
                v -> routeAudio(false)
        );

        speakerButton.setOnClickListener(
                v -> routeAudio(true)
        );

        proximityButton.setOnClickListener(
                v -> setProximityEnabled(!proximityEnabled)
        );

        // Thin Earpiece button

        LinearLayout.LayoutParams left =
                new LinearLayout.LayoutParams(0, dp(28), 1f);

        left.rightMargin = dp(4);

        // Thin Speaker button

        LinearLayout.LayoutParams right =
                new LinearLayout.LayoutParams(0, dp(28), 1f);

        right.rightMargin = dp(5);

        buttons.addView(earpieceButton, left);
        buttons.addView(speakerButton, right);

        // -------- SMALL RIGHT BUTTONS --------

        LinearLayout smallButtons = new LinearLayout(this);
        smallButtons.setOrientation(LinearLayout.VERTICAL);
        smallButtons.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams statusParams =
                new LinearLayout.LayoutParams(
                        dp(55), dp(12)
                );

        LinearLayout.LayoutParams proxParams =
                new LinearLayout.LayoutParams(
                        dp(55), dp(14)
                );

        proxParams.topMargin = dp(2);

        smallButtons.addView(connectionButton, statusParams);
        smallButtons.addView(proximityButton, proxParams);

        buttons.addView(
                smallButtons,
                new LinearLayout.LayoutParams(dp(55), dp(28))
        );

        panel.addView(buttons);

        updateRouteButtonStyles();
        updateProximityButton();
        updateConnectionStatus(STATUS_WAIT);

        // ---------------- VOLUME ----------------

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
                    public void onStartTrackingTouch(SeekBar bar) {
                    }

                    @Override
                    public void onStopTrackingTouch(SeekBar bar) {
                    }
                }
        );

        LinearLayout.LayoutParams volumeParams =
                new LinearLayout.LayoutParams(-1, dp(24));

        volumeParams.topMargin = dp(1);

        panel.addView(volume, volumeParams);

        LinearLayout.LayoutParams panelParams =
                new LinearLayout.LayoutParams(-1, -2);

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
        button.setTextSize(11);
        button.setTextColor(Color.WHITE);

        button.setTypeface(
                android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.BOLD
        );

        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(2), 0, dp(2), 0);

        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);

        button.setIncludeFontPadding(false);
        button.setElevation(dp(1));

        if (Build.VERSION.SDK_INT >= 21) {
            button.setStateListAnimator(null);
        }

        return button;
    }

    private Button makeProximityButton() {

        Button button = new Button(this);

        button.setText("PROX OFF");
        button.setAllCaps(false);
        button.setTextSize(7);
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

        button.setIncludeFontPadding(false);
        button.setElevation(dp(1));

        if (Build.VERSION.SDK_INT >= 21) {
            button.setStateListAnimator(null);
        }

        return button;
    }

    private Button makeConnectionButton() {

        Button button = new Button(this);

        button.setText("Loading");
        button.setAllCaps(false);
        button.setTextSize(7);
        button.setTextColor(Color.WHITE);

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

        button.setIncludeFontPadding(false);
        button.setElevation(dp(1));

        if (Build.VERSION.SDK_INT >= 21) {
            button.setStateListAnimator(null);
        }

        return button;
    }

    // ---------------- BUTTON STYLES ----------------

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
                            dp(7)
                    )
            );

            earpieceButton.setBackground(
                    rounded(
                            Color.rgb(220, 226, 234),
                            dp(7),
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
                            dp(7)
                    )
            );

            speakerButton.setBackground(
                    rounded(
                            Color.rgb(220, 226, 234),
                            dp(7),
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

    private void updateProximityButton() {

        if (proximityButton == null) return;

        if (proximityEnabled) {

            proximityButton.setText("PROX ON");
            proximityButton.setTextColor(Color.WHITE);

            proximityButton.setBackground(
                    gradient(
                            Color.rgb(30, 170, 115),
                            Color.rgb(10, 115, 75),
                            dp(5)
                    )
            );

        } else {

            proximityButton.setText("PROX OFF");

            proximityButton.setTextColor(
                    Color.rgb(75, 85, 100)
            );

            proximityButton.setBackground(
                    rounded(
                            Color.rgb(220, 226, 234),
                            dp(5),
                            Color.rgb(205, 213, 224),
                            dp(1)
                    )
            );
        }
    }

    // ---------------- CONNECTION STATUS ----------------

    private void updateConnectionStatus(int status) {

        if (connectionButton == null) return;

        if (status == STATUS_ONLINE) {

            connectionButton.setText("LOADED");
            connectionButton.setTextColor(Color.WHITE);

            connectionButton.setBackground(
                    gradient(
                            Color.rgb(35, 190, 105),
                            Color.rgb(10, 125, 65),
                            dp(5)
                    )
            );

        } else if (status == STATUS_OFFLINE) {

            connectionButton.setText("OFFLINE");
            connectionButton.setTextColor(Color.WHITE);

            connectionButton.setBackground(
                    gradient(
                            Color.rgb(235, 65, 65),
                            Color.rgb(175, 25, 25),
                            dp(5)
                    )
            );

        } else {

            connectionButton.setText("Loading");
            connectionButton.setTextColor(Color.WHITE);

            connectionButton.setBackground(
                    gradient(
                            Color.rgb(240, 155, 35),
                            Color.rgb(195, 95, 15),
                            dp(5)
                    )
            );
        }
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

    private boolean isTrustedSiteUrl(String url) {

        if (url == null) return false;

        try {

            android.net.Uri uri =
                    android.net.Uri.parse(url);

            String host = uri.getHost();

            return "amarip.net".equalsIgnoreCase(host) ||
                    "www.amarip.net".equalsIgnoreCase(host);

        } catch (Exception e) {
            return false;
        }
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

        webView.addJavascriptInterface(
                new CallBridge(),
                "AndroidCallBridge"
        );

        webView.setWebViewClient(new WebViewClient() {

            @Override
            public void onPageStarted(
                    WebView view,
                    String url,
                    android.graphics.Bitmap favicon) {

                super.onPageStarted(view, url, favicon);

                if (isTrustedSiteUrl(url)) {
                    updateConnectionStatus(STATUS_WAIT);
                }
            }

            @Override
            public void onPageFinished(
                    WebView view,
                    String url) {

                super.onPageFinished(view, url);

                if (isTrustedSiteUrl(url)) {

                    updateConnectionStatus(STATUS_ONLINE);

                    injectCallDetectionScript();

                    activateAudioMode();
                    scheduleRouteRetries();
                }
            }

            @Override
            public void onReceivedError(
                    WebView view,
                    android.webkit.WebResourceRequest request,
                    android.webkit.WebResourceError error) {

                super.onReceivedError(view, request, error);

                if (request.isForMainFrame()) {
                    updateConnectionStatus(STATUS_OFFLINE);
                }
            }

            @Override
            public void onReceivedHttpError(
                    WebView view,
                    android.webkit.WebResourceRequest request,
                    android.webkit.WebResourceResponse response) {

                super.onReceivedHttpError(view, request, response);

                if (request.isForMainFrame() &&
                        response.getStatusCode() >= 400) {

                    updateConnectionStatus(STATUS_OFFLINE);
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

                    for (String resource : request.getResources()) {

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

            activateAudioMode();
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
                activateAudioMode();
                scheduleRouteRetries();
            }
        }
    }

    // ---------------- AUDIO MODE ----------------

    private void activateAudioMode() {

        if (audioManager == null) return;

        audioModeActive = true;

        audioManager.setMode(
                AudioManager.MODE_IN_COMMUNICATION
        );

        requestAudioFocus();
        applyAudioRoute();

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

                if (audioModeActive && audioManager != null) {

                    audioManager.setMode(
                            AudioManager.MODE_IN_COMMUNICATION
                    );

                    applyAudioRoute();
                }

            }, delay);
        }
    }

    // ---------------- AUDIO ROUTING ----------------

    private void applyAudioRoute() {

        if (audioManager == null) return;

        audioManager.setMode(
                AudioManager.MODE_IN_COMMUNICATION
        );

        if (Build.VERSION.SDK_INT >= 31) {

            java.util.List<AudioDeviceInfo> devices =
                    audioManager.getAvailableCommunicationDevices();

            AudioDeviceInfo selectedDevice = null;

            if (speakerSelected) {

                for (AudioDeviceInfo device : devices) {

                    if (device.getType() ==
                            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {

                        selectedDevice = device;
                        break;
                    }
                }

            } else {

                // 1. Bluetooth headset

                for (AudioDeviceInfo device : devices) {

                    int type = device.getType();

                    if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            type == AudioDeviceInfo.TYPE_BLE_HEADSET) {

                        selectedDevice = device;
                        break;
                    }
                }

                // 2. Wired or USB headset

                if (selectedDevice == null) {

                    for (AudioDeviceInfo device : devices) {

                        int type = device.getType();

                        if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                                type == AudioDeviceInfo.TYPE_USB_HEADSET) {

                            selectedDevice = device;
                            break;
                        }
                    }
                }

                // 3. Phone earpiece

                if (selectedDevice == null) {

                    for (AudioDeviceInfo device : devices) {

                        if (device.getType() ==
                                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {

                            selectedDevice = device;
                            break;
                        }
                    }
                }
            }

            if (selectedDevice != null) {

                audioManager.setCommunicationDevice(
                        selectedDevice
                );
            }

        } else {

            // Android 11 and below

            if (speakerSelected) {

                //noinspection deprecation
                audioManager.stopBluetoothSco();

                //noinspection deprecation
                audioManager.setBluetoothScoOn(false);

                //noinspection deprecation
                audioManager.setSpeakerphoneOn(true);

            } else {

                //noinspection deprecation
                audioManager.setSpeakerphoneOn(false);

                boolean bluetoothConnected = false;

                if (Build.VERSION.SDK_INT >= 23) {

                    for (AudioDeviceInfo device :
                            audioManager.getDevices(
                                    AudioManager.GET_DEVICES_OUTPUTS
                            )) {

                        if (device.getType() ==
                                AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {

                            bluetoothConnected = true;
                            break;
                        }
                    }
                }

                if (bluetoothConnected) {

                    //noinspection deprecation
                    audioManager.startBluetoothSco();

                    //noinspection deprecation
                    audioManager.setBluetoothScoOn(true);

                } else {

                    //noinspection deprecation
                    audioManager.stopBluetoothSco();

                    //noinspection deprecation
                    audioManager.setBluetoothScoOn(false);
                }
            }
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

        activateAudioMode();
        requestAudioFocus();
        applyAudioRoute();

        scheduleRouteRetries();
    }

    // ---------------- LIFECYCLE ----------------

    @Override
    protected void onResume() {

        super.onResume();

        activityResumed = true;

        if (audioManager != null) {
            activateAudioMode();
            scheduleRouteRetries();
        }

        updateProximityOperation();
    }

    @Override
    protected void onPause() {

        activityResumed = false;

        releaseProximityWakeLock();

        super.onPause();
    }

    // ---------------- DP ----------------

    private int dp(int value) {

        return (int) (
                value * getResources()
                        .getDisplayMetrics().density + 0.5f
        );
    }

    // ---------------- BACK BUTTON ----------------

    @Override
    public void onBackPressed() {

        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    // ---------------- DESTROY ----------------

    @Override
    protected void onDestroy() {

        releaseProximityWakeLock();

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
                audioManager.stopBluetoothSco();

                //noinspection deprecation
                audioManager.setBluetoothScoOn(false);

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

            webView.removeJavascriptInterface(
                    "AndroidCallBridge"
            );

            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
