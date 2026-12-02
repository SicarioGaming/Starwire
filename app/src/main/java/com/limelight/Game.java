package com.limelight;


import com.limelight.binding.PlatformBinding;
import com.limelight.binding.audio.AndroidAudioRenderer;
import com.limelight.binding.audio.MicrophoneCaptureManager;
import com.limelight.binding.audio.MicrophoneSink;
import com.limelight.binding.audio.VbanSender;
import com.limelight.binding.audio.securemic.MicPairing;
import com.limelight.binding.audio.securemic.MicPairingStore;
import com.limelight.binding.audio.securemic.SecureVbanSender;
import com.limelight.binding.audio.AudioHaptics;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.binding.input.capture.InputCaptureManager;
import com.limelight.binding.input.capture.InputCaptureProvider;
import com.limelight.binding.input.touch.AbsoluteTouchContext;
import com.limelight.binding.input.touch.RelativeTouchContext;
import com.limelight.binding.input.touch.TrackpadContext;
import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardLayoutController;
import com.limelight.binding.input.driver.UsbDriverService;
import com.limelight.binding.usb.share.StreamUsbShare;
import com.limelight.binding.usb.share.UsbShareTunnel;
import com.limelight.binding.input.evdev.EvdevListener;
import com.limelight.binding.input.touch.TouchContext;
import com.limelight.binding.input.virtual_controller.VirtualController;
import com.limelight.binding.video.CrashListener;
import com.limelight.binding.video.DisplayRefreshMeter;
import com.limelight.binding.video.MediaCodecDecoderRenderer;
import com.limelight.binding.video.MediaCodecHelper;
import com.limelight.binding.video.PerfOverlayListener;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.NvConnectionListener;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.binding.input.HostCursorReporter;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.input.ControllerPacket;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.AppPreferences;
import com.limelight.preferences.GlPreferences;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.BrightnessSliderView;
import com.limelight.ui.FloatingButton;
import com.limelight.ui.GameGestures;
import com.limelight.ui.PanZoomHandler;
import com.limelight.ui.StreamView;
import com.limelight.ui.overlay.CustomCommand;
import com.limelight.ui.CoverGlow;
import com.limelight.ui.overlay.OverlayMenuView;
import com.limelight.utils.Dialog;
import com.limelight.utils.HostCursorLedger;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.SessionResumeManager;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.SpinnerDialog;
import com.limelight.utils.UiHelper;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.app.Service;
import android.app.UiModeManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Matrix;
import android.graphics.Point;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Rect;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.text.Html;
import android.util.Rational;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.View.OnGenericMotionListener;
import android.view.View.OnSystemUiVisibilityChangeListener;
import android.view.View.OnTouchListener;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.view.inputmethod.InputMethodManager;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Locale;


public class Game extends Activity implements SurfaceHolder.Callback,
        OnGenericMotionListener, OnTouchListener, NvConnectionListener, EvdevListener,
        OnSystemUiVisibilityChangeListener, GameGestures, StreamView.InputCallbacks,
        PerfOverlayListener, UsbDriverService.UsbDriverStateListener, View.OnKeyListener {
    private int lastButtonState = 0;

    // Only 2 touches are supported
    private final TouchContext[] touchContextMap = new TouchContext[2];
    private long threeFingerDownTime = 0;
    // A single finger that went down at the left edge, which does the left edge swipe action if
    // it swipes in far and fast enough
    private boolean edgeSwipeTracking = false;
    private float edgeSwipeStartX, edgeSwipeStartY;
    private long edgeSwipeStartTime;
    // The touch on the stream that closed the brightness slider, until its last finger lifts
    private boolean closingTouch = false;
    // In multi-touch mode, a touch the PC was told to forget, for an edge swipe or a third
    // finger, until its last finger lifts
    private boolean multiTouchCancelled = false;
    // In multi-touch mode, true while the PC has a touch down: from the first finger it took
    // until the last one lifts, or the touch is cancelled or taken back from it
    private boolean multiTouchDown = false;

    private static final int REFERENCE_HORIZ_RES = 1280;
    private static final int REFERENCE_VERT_RES = 720;

    private static final int STYLUS_DOWN_DEAD_ZONE_DELAY = 100;
    private static final int STYLUS_DOWN_DEAD_ZONE_RADIUS = 20;

    private static final int STYLUS_UP_DEAD_ZONE_DELAY = 150;
    private static final int STYLUS_UP_DEAD_ZONE_RADIUS = 50;

    private static final int THREE_FINGER_TAP_THRESHOLD = 300;
    // How far in from the left edge the swipe goes, and how long it has to get there
    private static final float EDGE_SWIPE_DISTANCE_DP = 60;
    private static final int EDGE_SWIPE_TIME_LIMIT = 500;

    private ControllerHandler controllerHandler;
    private KeyboardTranslator keyboardTranslator;
    private VirtualController virtualController;

    private PreferenceConfiguration prefConfig;
    private SharedPreferences tombstonePrefs;

    private NvConnection conn;
    private SpinnerDialog spinner;
    private boolean displayedFailureDialog = false;
    // Set by launchFailed() on any thread, so stageFailed() doesn't show its own dialog too
    private volatile boolean launchFailureShown = false;
    private boolean connecting = false;
    private boolean connected = false;
    private boolean userInitiatedDisconnect = false;
    private boolean autoEnterPip = false;
    private boolean surfaceCreated = false;
    private boolean attemptedConnection = false;
    private int suppressPipRefCount = 0;
    private String pcName;
    private String appName;
    private NvApp app;
    private float desiredRefreshRate;
    private StreamConfiguration streamConfig;
    private boolean manualRefreshRateX100;
    private DisplayRefreshMeter refreshMeter;

    private InputCaptureProvider inputCaptureProvider;
    private int modifierFlags = 0;
    // The keyboard keys the PC has been told are down, with the flags they went with, so opening
    // the menu can let go of them
    private final SparseIntArray keysDownOnPc = new SparseIntArray();
    private boolean grabbedInput = true;
    private boolean cursorVisible = false;
    private boolean waitingForAllModifiersUp = false;
    private int specialKeyCode = KeyEvent.KEYCODE_UNKNOWN;
    private StreamView streamView;
    private long lastAbsTouchUpTime = 0;
    private long lastAbsTouchDownTime = 0;
    private float lastAbsTouchUpX, lastAbsTouchUpY;
    private float lastAbsTouchDownX, lastAbsTouchDownY;

    private boolean isHidingOverlays;
    private TextView notificationOverlayView;
    private int requestedNotificationOverlayVisibility = View.GONE;
    private TextView performanceOverlayView;
    private BrightnessSliderView brightnessSliderView;
    private OverlayMenuView overlayMenuView;

    // The arrow sprite is up and a little left-pointing; its tip is the click point, as a
    // fraction of the image. The menu and stream cursors share it so both land the same.
    private static final float CURSOR_TIP_X = 0.23f;
    private static final float CURSOR_TIP_Y = 0.11f;

    // While the overlay menu is up under pointer capture, a drawn cursor tracks the
    // captured mouse's deltas and its button presses become touches on the sheet
    private boolean menuSoftwareCursor;
    private boolean menuCursorPressOutside;
    private float menuCursorX;
    private float menuCursorY;
    private int menuCursorButtonState;
    private ImageView menuCursorView;

    // A drawn cursor that stays put while the system pointer is captured and hidden,
    // for hosts whose own cursor never reaches the video
    private boolean clientCursorOn;
    private float clientCursorX;
    private float clientCursorY;
    private ImageView clientCursorView;

    // The normalised cursor position the host is given in remote desktop mouse mode.
    // Deltas are accumulated here rather than inside sendMouseMoveAsMousePosition so the
    // drawn cursor can read the same value: what you see is exactly what the host was sent.
    private float absMousePosX = 0.5f;
    private float absMousePosY = 0.5f;
    private HostCursorReporter hostCursorReporter;

    // Floating menu button (from Artemide): tap opens the overlay menu, drag moves it, and
    // FloatingButton remembers where it was dragged
    private ImageButton floatingMenuButton;
    private FloatingButton floatingButton;
    private boolean floatingButtonShown;

    // Tracks the on-screen controller's visibility for the overlay menu toggle
    private boolean onscreenControllerShown;

    // Pan/zoom mode (from Artemide): touches zoom and pan the stream instead of reaching the PC
    private PanZoomHandler panZoomHandler;
    private boolean isPanZoomMode;

    // Touch modes from Artemide's mouse mode picker, in its order (not private, for the JVM tests)
    static final int MOUSE_MODE_MULTI_TOUCH = 0;
    static final int MOUSE_MODE_DIRECT_TOUCH = 1;
    static final int MOUSE_MODE_TRACKPAD_NATURAL = 2;
    static final int MOUSE_MODE_TRACKPAD_GAMING = 3;
    static final int MOUSE_MODE_DISABLED = 4;
    static final int MOUSE_MODE_DIRECT_TOUCH_SWAPPED = 5;
    private int mouseMode;

    // Whether the trackpad modes use the custom sensitivity from settings
    private boolean touchSensitivityEnabled;

    // On-screen full keyboard (from Artemide) and the modifiers held down on it
    private KeyBoardLayoutController fullKeyboard;
    private int fullKeyboardModifiers;

    // Text last sent to or copied from the host, so automatic clipboard sync doesn't send it back
    private volatile String lastSyncedClipboard;

    // Prevent Packet Loss (from Artemide): a tiny packet every 20 ms keeps Wi-Fi out of power
    // saving between frames. It stops by itself once the stream is no longer connected.
    private static final int KEEP_ALIVE_INTERVAL_MS = 20;
    private final Handler keepAliveHandler = new Handler(android.os.Looper.getMainLooper());
    private final Runnable keepAlivePing = new Runnable() {
        @Override
        public void run() {
            if (connected) {
                MoonBridge.sendKeepAlivePayload();
                keepAliveHandler.postDelayed(this, KEEP_ALIVE_INTERVAL_MS);
            }
        }
    };

    private boolean isImeVisible = false;
    private boolean isAndroidTV = false;

    private MediaCodecDecoderRenderer decoderRenderer;
    private MicrophoneCaptureManager microphoneCaptureManager;
    // The encrypted microphone's problems already told this stream
    private final java.util.Set<Integer> micStatusesShown = new java.util.HashSet<>();
    // Sharing a wired USB device with the PC (Experimental), while the stream runs
    private StreamUsbShare usbShare;
    private boolean reportedCrash;

    private WifiManager.WifiLock highPerfWifiLock;
    private WifiManager.WifiLock lowLatencyWifiLock;

    private boolean connectedToUsbDriverService = false;
    private ServiceConnection usbDriverServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            UsbDriverService.UsbDriverBinder binder = (UsbDriverService.UsbDriverBinder) iBinder;
            binder.setListener(controllerHandler);
            binder.setStateListener(Game.this);
            binder.start();
            connectedToUsbDriverService = true;
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            connectedToUsbDriverService = false;
        }
    };

    private final android.content.BroadcastReceiver quitAppReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (ACTION_QUIT_APP.equals(intent.getAction())) {
                // Set flag to quit the app on the server (same as gamepad quit gesture)
                if (controllerHandler != null) {
                    controllerHandler.pendingApplicationQuit = true;
                }

                // Stop the connection (which will call doQuit if pendingApplicationQuit is set)
                stopConnection();

                // Finish the activity
                finish();
            }
        }
    };

    public static final String EXTRA_HOST = "Host";
    public static final String EXTRA_PORT = "Port";
    public static final String EXTRA_HTTPS_PORT = "HttpsPort";
    public static final String EXTRA_APP_NAME = "AppName";
    public static final String EXTRA_APP_ID = "AppId";
    public static final String EXTRA_UNIQUEID = "UniqueId";
    public static final String EXTRA_PC_UUID = "UUID";
    public static final String EXTRA_PC_NAME = "PcName";
    public static final String EXTRA_APP_HDR = "HDR";
    public static final String EXTRA_SERVER_CERT = "ServerCert";
    public static final String EXTRA_QUICK_LAUNCH_APP_KEY = "QuickLaunchAppKey";
    public static final String EXTRA_APPLY_PREFERENCE_OVERRIDES = "ApplyPreferenceOverrides";
    // StreamConfiguration.VIRTUAL_DISPLAY_*; when absent the "Virtual display" setting decides
    public static final String EXTRA_VIRTUAL_DISPLAY = "VirtualDisplay";
    public static final String ACTION_QUIT_APP = "com.limelight.QUIT_STREAMING_APP";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        UiHelper.setLocale(this);

        // We don't want a title bar
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        // Full-screen
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);

        // If we're going to use immersive mode, we want to have
        // the entire screen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);

        // Listen for UI visibility events
        getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(this);

        // Detect keyboard visibility
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            getWindow().getDecorView().setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        isImeVisible = insets.isVisible(WindowInsets.Type.ime());
                        
                        // Hide system UI if it becomes visible while streaming
                        if (connected && (insets.isVisible(WindowInsets.Type.statusBars()) || 
                                          insets.isVisible(WindowInsets.Type.navigationBars()))) {
                            hideSystemUi(2000);
                        }
                    } else {
                        int bottomInset = insets.getSystemWindowInsetBottom();
                        float density = getResources().getDisplayMetrics().density;
                        isImeVisible = bottomInset > (100 * density);
                    }
                    return view.onApplyWindowInsets(insets);
                }
            });
        }

        // Detect Android TV
        UiModeManager uiModeManager = (UiModeManager) this.getBaseContext().getSystemService(Context.UI_MODE_SERVICE);
        isAndroidTV = uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;

        // Change volume button behavior
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        // Inflate the content
        setContentView(R.layout.activity_game);

        // Start the spinner
        spinner = SpinnerDialog.displayDialog(this, getResources().getString(R.string.conn_establishing_title),
                getResources().getString(R.string.conn_establishing_msg), true);

        // Get the app ID
        int appId = Game.this.getIntent().getIntExtra(EXTRA_APP_ID, StreamConfiguration.INVALID_APP_ID);

        // Get the computer ID
        String computerId = Game.this.getIntent().getStringExtra(EXTRA_PC_UUID);

        // Read the stream preferences (per-app if configured, otherwise global)
        String appKey = computerId + ":" + appId;
        String quickLaunchAppKey = Game.this.getIntent().getStringExtra(EXTRA_QUICK_LAUNCH_APP_KEY);
        boolean applyPreferenceOverrides = Game.this.getIntent().getBooleanExtra(EXTRA_APPLY_PREFERENCE_OVERRIDES, true);
        prefConfig = AppPreferences.getEffectivePreferences(this, appKey, quickLaunchAppKey, applyPreferenceOverrides);
        tombstonePrefs = Game.this.getSharedPreferences("DecoderTombstone", 0);

        // Enter landscape unless we're on a square screen
        setPreferredOrientationForCurrentDisplay();

        if (prefConfig.stretchVideo || shouldIgnoreInsetsForResolution(prefConfig.width, prefConfig.height)) {
            // Allow the activity to layout under notches if the fill-screen option
            // was turned on by the user or it's a full-screen native resolution
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                getWindow().getAttributes().layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            }
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                getWindow().getAttributes().layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
        }

        // Listen for non-touch events on the game surface
        streamView = findViewById(R.id.surfaceView);
        streamView.setOnGenericMotionListener(this);
        streamView.setOnKeyListener(this);
        streamView.setInputCallbacks(this);

        panZoomHandler = new PanZoomHandler(this, streamView);
        // Zooming or panning moves the video the host cursor is in, so the drawn cursor
        // has to follow in the same frame rather than wait for the next mouse event
        panZoomHandler.setTransformListener(() -> {
            if (prefConfig != null && prefConfig.absoluteMouseMode) {
                syncClientCursorToMousePosition();
            }
        });

        // Listen for touch events on the background touch view to enable trackpad mode
        // to work on areas outside of the StreamView itself. We use a separate View
        // for this rather than just handling it at the Activity level, because that
        // allows proper touch splitting, which the OSC relies upon.
        View backgroundTouchView = findViewById(R.id.backgroundTouchView);
        backgroundTouchView.setOnTouchListener(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Request unbuffered input event dispatching for all input classes we handle here.
            // Without this, input events are buffered to be delivered in lock-step with VBlank,
            // artificially increasing input latency while streaming.
            streamView.requestUnbufferedDispatch(
                    InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                    InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                    InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                    InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                    InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
            );
            backgroundTouchView.requestUnbufferedDispatch(
                    InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                    InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                    InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                    InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                    InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
            );
        }

        notificationOverlayView = findViewById(R.id.notificationOverlay);

        performanceOverlayView = findViewById(R.id.performanceOverlay);
        if (prefConfig.enablePerfOverlayLite) {
            styleLitePerformanceOverlay();
        }

        // Initialize brightness slider
        brightnessSliderView = new BrightnessSliderView(this);

        // Initialize overlay menu view (setup will be done after controllerHandler is initialized)
        overlayMenuView = findViewById(R.id.overlayMenuView);
        overlayMenuView.setFlipFaceButtons(prefConfig.flipFaceButtons);
        overlayMenuView.setShowBrightness(!isAndroidTV);
        usbShare = new StreamUsbShare(this, overlayMenuView);

        floatingMenuButton = findViewById(R.id.floatingMenuButton);
        // Kept within the window, as the drag always was
        floatingButton = new FloatingButton(floatingMenuButton, getWindow().getDecorView(),
                PreferenceManager.getDefaultSharedPreferences(this), this::toggleOverlayMenu);
        setFloatingButtonShown(prefConfig.enableFloatingButton);

        inputCaptureProvider = InputCaptureManager.getInputCaptureProvider(this, this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            streamView.setOnCapturedPointerListener(new View.OnCapturedPointerListener() {
                @Override
                public boolean onCapturedPointer(View view, MotionEvent motionEvent) {
                    return handleMotionEvent(view, motionEvent);
                }
            });

            // Samsung's stack only feeds captured-pointer events to the view holding both
            // capture and focus; anything else taking focus stops the events entirely. The
            // menu's selection moves focus for its highlight, so put it back on the stream
            // view whenever it strays while the menu is up (or is lost completely).
            streamView.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
                if (streamView.hasPointerCapture() && newFocus != streamView &&
                        (menuSoftwareCursor || newFocus == null)) {
                    streamView.post(streamView::requestFocus);
                }
            });
        }

        // Warn the user if they're on a metered connection
        ConnectivityManager connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connMgr.isActiveNetworkMetered()) {
            displayTransientMessage(getResources().getString(R.string.conn_metered));
        }

        // Make sure Wi-Fi is fully powered up
        WifiManager wifiMgr = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        try {
            highPerfWifiLock = wifiMgr.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Moonlight High Perf Lock");
            highPerfWifiLock.setReferenceCounted(false);
            highPerfWifiLock.acquire();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                lowLatencyWifiLock = wifiMgr.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Moonlight Low Latency Lock");
                lowLatencyWifiLock.setReferenceCounted(false);
                lowLatencyWifiLock.acquire();
            }
        } catch (SecurityException e) {
            // Some Samsung Galaxy S10+/S10e devices throw a SecurityException from
            // WifiLock.acquire() even though we have android.permission.WAKE_LOCK in our manifest.
            e.printStackTrace();
        }

        appName = Game.this.getIntent().getStringExtra(EXTRA_APP_NAME);
        pcName = Game.this.getIntent().getStringExtra(EXTRA_PC_NAME);

        String host = Game.this.getIntent().getStringExtra(EXTRA_HOST);
        int port = Game.this.getIntent().getIntExtra(EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT);

        // Ask the host's cursord for the real cursor position. When it answers, the
        // drawn cursor tracks the truth instead of an estimate; when it doesn't,
        // everything falls back to input-driven tracking on its own.
        hostCursorReporter = new HostCursorReporter(host, (x, y) ->
                runOnUiThread(() -> setAbsMousePosition(x, y, 1.0f, 1.0f)));
        hostCursorReporter.start();
        int httpsPort = Game.this.getIntent().getIntExtra(EXTRA_HTTPS_PORT, 0); // 0 is treated as unknown
        String uniqueId = Game.this.getIntent().getStringExtra(EXTRA_UNIQUEID);
        boolean appSupportsHdr = Game.this.getIntent().getBooleanExtra(EXTRA_APP_HDR, false);
        byte[] derCertData = Game.this.getIntent().getByteArrayExtra(EXTRA_SERVER_CERT);

        app = new NvApp(appName != null ? appName : "app", appId, appSupportsHdr);

        hostCursor = new HostCursorController(prefConfig.hideCursorMode,
                new HostCursorLedger(getNoBackupFilesDir(),
                        HostCursorLedger.hostKey(getIntent().getStringExtra(EXTRA_PC_UUID), host)),
                hostCursorToggle, hostCursorScheduler, appId);

        // The menu sheet shows the game and takes its cover colour from the game screen
        overlayMenuView.setGameInfo(appName,
                getString(R.string.cg_chip_resolution, prefConfig.height, prefConfig.fps),
                CoverGlow.rememberedTint(this, getIntent().getStringExtra(EXTRA_PC_UUID), appId));
        overlayMenuView.setCover(menuCover(getIntent().getStringExtra(EXTRA_PC_UUID), appId, appName));

        X509Certificate serverCert = null;
        try {
            if (derCertData != null) {
                serverCert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(derCertData));
            }
        } catch (CertificateException e) {
            e.printStackTrace();
        }

        if (appId == StreamConfiguration.INVALID_APP_ID) {
            finish();
            return;
        }

        // Initialize the MediaCodec helper before creating the decoder
        GlPreferences glPrefs = GlPreferences.readPreferences(this);
        MediaCodecHelper.initialize(this, glPrefs.glRenderer);

        // Check if the user has enabled HDR
        boolean willStreamHdr = false;
        if (prefConfig.enableHdr) {
            // Start our HDR checklist
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Display display = getWindowManager().getDefaultDisplay();
                Display.HdrCapabilities hdrCaps = display.getHdrCapabilities();

                // We must now ensure our display is compatible with HDR10
                if (hdrCaps != null) {
                    // getHdrCapabilities() returns null on Lenovo Lenovo Mirage Solo (vega), Android 8.0
                    for (int hdrType : hdrCaps.getSupportedHdrTypes()) {
                        if (hdrType == Display.HdrCapabilities.HDR_TYPE_HDR10) {
                            willStreamHdr = true;
                            break;
                        }
                    }
                }

                if (!willStreamHdr) {
                    // Nope, no HDR for us :(
                    Toast.makeText(this, "Display does not support HDR10", Toast.LENGTH_LONG).show();
                }
            }
            else {
                Toast.makeText(this, "HDR requires Android 7.0 or later", Toast.LENGTH_LONG).show();
            }
        }

        // Check if the user has enabled performance stats overlay
        if (prefConfig.enablePerfOverlay) {
            performanceOverlayView.setVisibility(View.VISIBLE);
        }

        decoderRenderer = new MediaCodecDecoderRenderer(
                this,
                prefConfig,
                new CrashListener() {
                    @Override
                    public void notifyCrash(Exception e) {
                        // The MediaCodec instance is going down due to a crash
                        // let's tell the user something when they open the app again

                        // We must use commit because the app will crash when we return from this function
                        tombstonePrefs.edit().putInt("CrashCount", tombstonePrefs.getInt("CrashCount", 0) + 1).commit();
                        reportedCrash = true;
                    }
                },
                tombstonePrefs.getInt("CrashCount", 0),
                connMgr.isActiveNetworkMetered(),
                willStreamHdr,
                glPrefs.glRenderer,
                this);

        // PyroWave decodes in the Vulkan renderer, and only when it's chosen explicitly.
        // If it can't, the launch fails below.
        boolean usePyrowave = prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_PYROWAVE &&
                decoderRenderer.isPyrowaveSupported();

        // Don't stream HDR if the decoder can't support it
        if (willStreamHdr && !decoderRenderer.isHevcMain10Hdr10Supported() && !decoderRenderer.isAv1Main10Supported() &&
                !usePyrowave) {
            willStreamHdr = false;
            Toast.makeText(this, "Decoder does not support HDR10 profile", Toast.LENGTH_LONG).show();
        }

        // Display a message to the user if HEVC was forced on but we still didn't find a decoder
        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_HEVC && !decoderRenderer.isHevcSupported()) {
            Toast.makeText(this, "No HEVC decoder found", Toast.LENGTH_LONG).show();
        }

        // Display a message to the user if AV1 was forced on but we still didn't find a decoder
        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_AV1 && !decoderRenderer.isAv1Supported()) {
            Toast.makeText(this, "No AV1 decoder found", Toast.LENGTH_LONG).show();
        }

        // H.264 is always supported
        int supportedVideoFormats = MoonBridge.VIDEO_FORMAT_H264;
        if (decoderRenderer.isHevcSupported()) {
            supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_H265;
            if (willStreamHdr && decoderRenderer.isHevcMain10Hdr10Supported()) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_H265_MAIN10;
            }
        }
        if (decoderRenderer.isAv1Supported()) {
            supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_AV1_MAIN8;
            if (willStreamHdr && decoderRenderer.isAv1Main10Supported()) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_AV1_MAIN10;
            }
        }
        // The only codec offered when chosen, with no fallback to another. NvConnection and
        // MoonBridge fail the launch if the host can't stream it.
        if (usePyrowave) {
            supportedVideoFormats = MoonBridge.VIDEO_FORMAT_PYROWAVE;
            if (willStreamHdr) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_PYROWAVE_10BIT;
            }
        }

        int gamepadMask = ControllerHandler.getAttachedControllerMask(this);
        if (!prefConfig.multiController) {
            // Always set gamepad 1 present for when multi-controller is
            // disabled for games that don't properly support detection
            // of gamepads removed and replugged at runtime.
            gamepadMask = 1;
        }
        if (prefConfig.onscreenController) {
            // If we're using OSC, always set at least gamepad 1.
            gamepadMask |= 1;
        }

        // Set to the optimal mode for streaming
        float displayRefreshRate = prepareDisplayForRendering();
        LimeLog.info("Display refresh rate: "+displayRefreshRate);

        // If the user requested frame pacing using a capped FPS, we will need to change our
        // desired FPS setting here in accordance with the active display refresh rate.
        int roundedRefreshRate = Math.round(displayRefreshRate);
        int chosenFrameRate = prefConfig.fps;
        if (prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_CAP_FPS) {
            if (prefConfig.fps >= roundedRefreshRate) {
                if (prefConfig.fps > roundedRefreshRate + 3) {
                    // Use frame drops when rendering above the screen frame rate
                    prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                    LimeLog.info("Using drop mode for FPS > Hz");
                } else if (roundedRefreshRate <= 49) {
                    // Let's avoid clearly bogus refresh rates and fall back to legacy rendering
                    prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                    LimeLog.info("Bogus refresh rate: " + roundedRefreshRate);
                }
                else {
                    chosenFrameRate = roundedRefreshRate - 1;
                    LimeLog.info("Adjusting FPS target for screen to " + chosenFrameRate);
                }
            }
        }

        // Warp Drive / Warp 2 (from Artemide): ask the PC for 2x / 4x the frame rate and always
        // show the newest frame, so each shown frame is fresher
        if (prefConfig.warpFactor > 1) {
            chosenFrameRate *= prefConfig.warpFactor;
            LimeLog.info("Warp: asking the host for " + chosenFrameRate + " FPS");
        }

        // Use the "actual display refresh rate" preference for the X100 refresh rate. Without
        // one, it's measured once the display mode is set (see startConnection()).
        int refreshRateX100 = 0;
        if (prefConfig.actualDisplayRefreshRate != null && !prefConfig.actualDisplayRefreshRate.isBlank()) {
            float actualDisplayRefreshRateFloat = Float.parseFloat(prefConfig.actualDisplayRefreshRate);
            if (actualDisplayRefreshRateFloat > 0) {
                refreshRateX100 = (int)(actualDisplayRefreshRateFloat * 100);
            }
        }
        manualRefreshRateX100 = refreshRateX100 > 0;

        var configBuilder = new StreamConfiguration.Builder()
                .setResolution(prefConfig.width, prefConfig.height)
                .setLaunchRefreshRate(prefConfig.fps * prefConfig.warpFactor)
                .setRefreshRate(chosenFrameRate)
                .setApp(app)
                .setEnableUltraLowLatency(prefConfig.enableUltraLowLatency)
                .setVirtualDisplay(getIntent().getIntExtra(EXTRA_VIRTUAL_DISPLAY, virtualDisplayFromSetting(prefConfig.virtualDisplayMode)))
                .setBitrate(prefConfig.bitrate)
                .setEnableSops(prefConfig.enableSops)
                .enableLocalAudioPlayback(prefConfig.playHostAudio)
                .setMaxPacketSize(1392)
                .setRemoteConfiguration(StreamConfiguration.STREAM_CFG_AUTO) // NvConnection will perform LAN and VPN detection
                .setSupportedVideoFormats(supportedVideoFormats)
                .setAttachedGamepadMask(gamepadMask)
                .setAudioConfiguration(prefConfig.audioConfiguration)
                // Only ask the host for a mic channel when the microphone goes over the stream; to
                // a receiver on the PC it goes straight there
                .setEnableMicrophone(prefConfig.enableMicrophone
                        && PreferenceConfiguration.MICROPHONE_TARGET_HOST.equals(prefConfig.microphoneTarget))
                .setColorSpace(decoderRenderer.getPreferredColorSpace())
                .setColorRange(decoderRenderer.getPreferredColorRange())
                .setPersistGamepadsAfterDisconnect(!prefConfig.multiController);

        // Warp runs the host faster than the display on purpose, so it doesn't ask for the
        // display's exact rate
        if (refreshRateX100 > 0 && prefConfig.warpFactor == 1) {
            configBuilder.setClientRefreshRateX100(refreshRateX100);
        }

        StreamConfiguration config = configBuilder.build();
        streamConfig = config;

        // Initialize the connection
        conn = new NvConnection(getApplicationContext(),
                new ComputerDetails.AddressTuple(host, port),
                httpsPort, uniqueId, config,
                PlatformBinding.getCryptoProvider(this), serverCert);
        controllerHandler = new ControllerHandler(this, conn, this, prefConfig);
        keyboardTranslator = new KeyboardTranslator();

        // Setup overlay menu now that controllerHandler is initialized
        setupOverlayMenu();

        InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        inputManager.registerInputDeviceListener(keyboardTranslator, null);

        // Initialize touch contexts from the touchscreen trackpad setting; the overlay menu's
        // Touch Mode picker can switch to Artemide's other modes during the stream
        touchSensitivityEnabled = prefConfig.touchSensitivity != 100;
        applyMouseMode(prefConfig.touchscreenTrackpad ? MOUSE_MODE_TRACKPAD_GAMING : MOUSE_MODE_DIRECT_TOUCH);

        if (prefConfig.onscreenController) {
            // create virtual onscreen controller
            virtualController = new VirtualController(controllerHandler,
                    (FrameLayout)streamView.getParent(),
                    this);
            virtualController.refreshLayout();
            virtualController.show();
            onscreenControllerShown = true;

            // Register virtual controller to receive physical gamepad input events
            controllerHandler.setControllerInputListener(virtualController);
        }

        if (prefConfig.usbDriver) {
            // Start the USB driver
            bindService(new Intent(this, UsbDriverService.class),
                    usbDriverServiceConnection, Service.BIND_AUTO_CREATE);
        }

        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_PYROWAVE && !usePyrowave) {
            if (spinner != null) {
                spinner.dismiss();
                spinner = null;
            }

            // PyroWave never falls back to another codec
            Dialog.displayDialog(this, getResources().getString(R.string.conn_error_title),
                    "This device can't decode PyroWave. It needs Vulkan 1.3 on a 64-bit ARM device.", true);
            return;
        }

        if (!decoderRenderer.isAvcSupported()) {
            if (spinner != null) {
                spinner.dismiss();
                spinner = null;
            }

            // If we can't find an AVC decoder, we can't proceed
            Dialog.displayDialog(this, getResources().getString(R.string.conn_error_title),
                    "This device or ROM doesn't support hardware accelerated H.264 playback.", true);
            return;
        }

        // Register broadcast receiver to allow external control
        android.content.IntentFilter filter = new android.content.IntentFilter(ACTION_QUIT_APP);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(quitAppReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            // There is no flag to pass before Android 13 (lint doesn't see the version check)
            //noinspection UnspecifiedRegisterReceiverFlag
            registerReceiver(quitAppReceiver, filter);
        }

        // The connection will be started when the surface gets created
        streamView.getHolder().addCallback(this);
    }

    private void setPreferredOrientationForCurrentDisplay() {
        Display display = getWindowManager().getDefaultDisplay();
        boolean squarish = PreferenceConfiguration.isSquarishScreen(display);
        boolean hinge = squarish && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                getPackageManager().hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE);
        setRequestedOrientation(streamOrientation(squarish, hinge, prefConfig.onscreenController,
                prefConfig.width, prefConfig.height));
    }

    // Starwire: the orientation the stream asks for, kept apart from the activity so the JVM
    // tests can check it (GameRulesTest)
    static int streamOrientation(boolean squarishScreen, boolean hingeSensor, boolean onscreenController,
                                 int width, int height) {
        // For regular displays, we always request landscape. That includes a foldable's cover
        // screen, which is a tall phone screen even though the device has a hinge.
        if (!squarishScreen) {
            return ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE;
        }

        // A foldable's inner screen: forcing landscape there can hand the stream a rotated
        // surface, shrunk with black borders (seen on Galaxy Z Folds). Let it follow the
        // device instead. Idea from Moonlight Fold (sblocktechnologies) and
        // moonlight-stream/moonlight-android#1613.
        if (hingeSensor) {
            return ActivityInfo.SCREEN_ORIENTATION_FULL_USER;
        }

        // For semi-square displays, we use more complex logic to determine which orientation to use (if any)
        int desiredOrientation = Configuration.ORIENTATION_UNDEFINED;

        // OSC doesn't properly support portrait displays, so don't use it in portrait mode by default
        if (onscreenController) {
            desiredOrientation = Configuration.ORIENTATION_LANDSCAPE;
        }

        // For native resolution, we will lock the orientation to the one that matches the specified resolution
        if (PreferenceConfiguration.isNativeResolution(width, height)) {
            if (width > height) {
                desiredOrientation = Configuration.ORIENTATION_LANDSCAPE;
            }
            else {
                desiredOrientation = Configuration.ORIENTATION_PORTRAIT;
            }
        }

        if (desiredOrientation == Configuration.ORIENTATION_LANDSCAPE) {
            return ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE;
        }
        else if (desiredOrientation == Configuration.ORIENTATION_PORTRAIT) {
            return ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT;
        }
        else {
            // If we don't have a reason to lock to portrait or landscape, allow any orientation
            return ActivityInfo.SCREEN_ORIENTATION_FULL_USER;
        }
    }

    // Starwire: pan/zoom and the touch-disabled mode skip the normal touch handling, so they
    // open the overlay menu on a three-finger touch before it; otherwise there could be no way
    // back to the menu when the floating button is hidden and no controller is connected.
    // (The other modes open it from their own three-finger tap.) Checked by GameRulesTest.
    static boolean opensMenuBeforeTouchHandling(boolean panZoomMode, int mouseMode, int actionMasked,
                                                int pointerCount) {
        return (panZoomMode || mouseMode == MOUSE_MODE_DISABLED) &&
                actionMasked == MotionEvent.ACTION_POINTER_DOWN && pointerCount == 3;
    }


    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Set requested orientation for possible new screen size
        setPreferredOrientationForCurrentDisplay();

        if (virtualController != null) {
            // Refresh layout of OSC for possible new screen size
            virtualController.refreshLayout();
        }

        // Keep the zoomed-in part of the stream in view after a resize or rotation
        streamView.post(() -> panZoomHandler.handleSurfaceChange());

        // Refit the on-screen full keyboard to the new screen size (it stays shown or hidden)
        if (fullKeyboard != null) {
            fullKeyboard.refreshLayout();
        }

        // Hide on-screen overlays in PiP mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (isInPictureInPictureMode()) {
                isHidingOverlays = true;

                if (virtualController != null) {
                    virtualController.hide();
                }

                performanceOverlayView.setVisibility(View.GONE);
                notificationOverlayView.setVisibility(View.GONE);
                brightnessSliderView.hide();
                floatingMenuButton.setVisibility(View.GONE);
                if (fullKeyboard != null && fullKeyboard.isKeyboardVisible()) {
                    fullKeyboard.hide();
                }

                // Disable sensors while in PiP mode
                controllerHandler.disableSensors();

                // Update GameManager state to indicate we're in PiP (still gaming, but interruptible)
                UiHelper.notifyStreamEnteringPiP(this);
            }
            else {
                isHidingOverlays = false;

                // Restore overlays to previous state when leaving PiP

                if (virtualController != null && onscreenControllerShown) {
                    virtualController.show();
                }

                if (prefConfig.enablePerfOverlay) {
                    performanceOverlayView.setVisibility(View.VISIBLE);
                }

                notificationOverlayView.setVisibility(requestedNotificationOverlayVisibility);
                setFloatingButtonShown(floatingButtonShown);

                // Enable sensors again after exiting PiP
                controllerHandler.enableSensors();

                // Update GameManager state to indicate we're out of PiP (gaming, non-interruptible)
                UiHelper.notifyStreamExitingPiP(this);
            }
        }
    }

    @TargetApi(Build.VERSION_CODES.O)
    private PictureInPictureParams getPictureInPictureParams(boolean autoEnter) {
        PictureInPictureParams.Builder builder =
                new PictureInPictureParams.Builder()
                        .setAspectRatio(new Rational(prefConfig.width, prefConfig.height))
                        .setSourceRectHint(new Rect(
                                streamView.getLeft(), streamView.getTop(),
                                streamView.getRight(), streamView.getBottom()));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter);
            builder.setSeamlessResizeEnabled(true);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (appName != null) {
                builder.setTitle(appName);
                if (pcName != null) {
                    builder.setSubtitle(pcName);
                }
            }
            else if (pcName != null) {
                builder.setTitle(pcName);
            }
        }

        return builder.build();
    }

    private void updatePipAutoEnter() {
        if (!prefConfig.enablePip) {
            return;
        }

        boolean autoEnter = connected && suppressPipRefCount == 0;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setPictureInPictureParams(getPictureInPictureParams(autoEnter));
        }
        else {
            autoEnterPip = autoEnter;
        }
    }

    public void setMetaKeyCaptureState(boolean enabled) {
        // Android has native keyboard capture support starting in API 36.1
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
            WindowManager.LayoutParams windowLayoutParams = getWindow().getAttributes();
            windowLayoutParams.setKeyboardCaptureEnabled(enabled);
            getWindow().setAttributes(windowLayoutParams);
        }
        else {
            // This uses custom APIs present on some Samsung devices to allow capture of
            // meta key events while streaming.
            try {
                Class<?> semWindowManager = Class.forName("com.samsung.android.view.SemWindowManager");
                Method getInstanceMethod = semWindowManager.getMethod("getInstance");
                Object manager = getInstanceMethod.invoke(null);

                if (manager != null) {
                    Class<?>[] parameterTypes = new Class<?>[2];
                    parameterTypes[0] = ComponentName.class;
                    parameterTypes[1] = boolean.class;
                    Method requestMetaKeyEventMethod = semWindowManager.getDeclaredMethod("requestMetaKeyEvent", parameterTypes);
                    requestMetaKeyEventMethod.invoke(manager, this.getComponentName(), enabled);
                }
                else {
                    LimeLog.warning("SemWindowManager.getInstance() returned null");
                }
            } catch (ClassNotFoundException ignored) {
            } catch (NoSuchMethodException e) {
                e.printStackTrace();
            } catch (InvocationTargetException e) {
                e.printStackTrace();
            } catch (IllegalAccessException e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();

        // PiP is only supported on Oreo and later, and we don't need to manually enter PiP on
        // Android S and later. On Android R, we will use onPictureInPictureRequested() instead.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (autoEnterPip) {
                try {
                    // This has thrown all sorts of weird exceptions on Samsung devices
                    // running Oreo. Just eat them and close gracefully on leave, rather
                    // than crashing.
                    enterPictureInPictureMode(getPictureInPictureParams(false));
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }
    }

    @Override
    @TargetApi(Build.VERSION_CODES.R)
    public boolean onPictureInPictureRequested() {
        // Enter PiP when requested unless we're on Android 12 which supports auto-enter.
        if (autoEnterPip && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            enterPictureInPictureMode(getPictureInPictureParams(false));
        }
        return true;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        // We can't guarantee the state of modifiers keys which may have
        // lifted while focus was not on us. Clear the modifier state.
        this.modifierFlags = 0;

        // With Android native pointer capture, capture is lost when focus is lost,
        // so it must be requested again when focus is regained.
        inputCaptureProvider.onWindowFocusChanged(hasFocus);

        // Automatic clipboard sync (from Artemide): coming back sends this device's clipboard to
        // the PC; leaving copies the PC's clipboard here so it can be pasted in other apps
        if (connected && prefConfig.smartClipboardSync) {
            if (hasFocus) {
                // Android only lets the focused app read the clipboard, so let focus settle first
                streamView.postDelayed(() -> {
                    if (connected && hasWindowFocus()) {
                        syncClipboardToHost(true);
                    }
                }, 300);
            }
            else if (overlayMenuView.getVisibility() != View.VISIBLE) {
                syncClipboardFromHost(true);
            }
        }
    }

    private boolean isRefreshRateEqualMatch(float refreshRate) {
        return refreshRate >= prefConfig.fps &&
                refreshRate <= prefConfig.fps + 3;
    }

    private boolean isRefreshRateGoodMatch(float refreshRate) {
        return refreshRate >= prefConfig.fps &&
                Math.round(refreshRate) % prefConfig.fps <= 3;
    }

    private boolean shouldIgnoreInsetsForResolution(int width, int height) {
        // Never ignore insets for non-native resolutions
        if (!PreferenceConfiguration.isNativeResolution(width, height)) {
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display display = getWindowManager().getDefaultDisplay();
            for (Display.Mode candidate : display.getSupportedModes()) {
                // Ignore insets if this is an exact match for the display resolution
                if ((width == candidate.getPhysicalWidth() && height == candidate.getPhysicalHeight()) ||
                        (height == candidate.getPhysicalWidth() && width == candidate.getPhysicalHeight())) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean mayReduceRefreshRate() {
        return prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_CAP_FPS ||
                prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_MAX_SMOOTHNESS ||
                (prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_BALANCED && prefConfig.reduceRefreshRate);
    }

    private float prepareDisplayForRendering() {
        Display display = getWindowManager().getDefaultDisplay();
        WindowManager.LayoutParams windowLayoutParams = getWindow().getAttributes();
        float displayRefreshRate;

        // On M, we can explicitly set the optimal display mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display.Mode bestMode = display.getMode();
            boolean isNativeResolutionStream = PreferenceConfiguration.isNativeResolution(prefConfig.width, prefConfig.height);
            boolean refreshRateIsGood = isRefreshRateGoodMatch(bestMode.getRefreshRate());
            boolean refreshRateIsEqual = isRefreshRateEqualMatch(bestMode.getRefreshRate());

            LimeLog.info("Current display mode: "+bestMode.getPhysicalWidth()+"x"+
                    bestMode.getPhysicalHeight()+"x"+bestMode.getRefreshRate());

            for (Display.Mode candidate : display.getSupportedModes()) {
                boolean refreshRateReduced = candidate.getRefreshRate() < bestMode.getRefreshRate();
                boolean resolutionReduced = candidate.getPhysicalWidth() < bestMode.getPhysicalWidth() ||
                        candidate.getPhysicalHeight() < bestMode.getPhysicalHeight();
                boolean resolutionFitsStream = candidate.getPhysicalWidth() >= prefConfig.width &&
                        candidate.getPhysicalHeight() >= prefConfig.height;

                LimeLog.info("Examining display mode: "+candidate.getPhysicalWidth()+"x"+
                        candidate.getPhysicalHeight()+"x"+candidate.getRefreshRate());

                if (candidate.getPhysicalWidth() > 4096 && prefConfig.width <= 4096) {
                    // Avoid resolutions options above 4K to be safe
                    continue;
                }

                // On non-4K streams, we force the resolution to never change unless it's above
                // 60 FPS, which may require a resolution reduction due to HDMI bandwidth limitations,
                // or it's a native resolution stream.
                if (prefConfig.width < 3840 && prefConfig.fps <= 60 && !isNativeResolutionStream) {
                    if (display.getMode().getPhysicalWidth() != candidate.getPhysicalWidth() ||
                            display.getMode().getPhysicalHeight() != candidate.getPhysicalHeight()) {
                        continue;
                    }
                }

                // Make sure the resolution doesn't regress unless if it's over 60 FPS
                // where we may need to reduce resolution to achieve the desired refresh rate.
                if (resolutionReduced && !(prefConfig.fps > 60 && resolutionFitsStream)) {
                    continue;
                }

                if (mayReduceRefreshRate() && refreshRateIsEqual && !isRefreshRateEqualMatch(candidate.getRefreshRate())) {
                    // If we had an equal refresh rate and this one is not, skip it. In min latency
                    // mode, we want to always prefer the highest frame rate even though it may cause
                    // microstuttering.
                    continue;
                }
                else if (refreshRateIsGood) {
                    // We've already got a good match, so if this one isn't also good, it's not
                    // worth considering at all.
                    if (!isRefreshRateGoodMatch(candidate.getRefreshRate())) {
                        continue;
                    }

                    if (mayReduceRefreshRate()) {
                        // User asked for the lowest possible refresh rate, so don't raise it if we
                        // have a good match already
                        if (candidate.getRefreshRate() > bestMode.getRefreshRate()) {
                            continue;
                        }
                    }
                    else {
                        // User asked for the highest possible refresh rate, so don't reduce it if we
                        // have a good match already
                        if (refreshRateReduced) {
                            continue;
                        }
                    }
                }
                else if (!isRefreshRateGoodMatch(candidate.getRefreshRate())) {
                    // We didn't have a good match and this match isn't good either, so just don't
                    // reduce the refresh rate.
                    if (refreshRateReduced) {
                        continue;
                    }
                } else {
                    // We didn't have a good match and this match is good. Prefer this refresh rate
                    // even if it reduces the refresh rate. Lowering the refresh rate can be beneficial
                    // when streaming a 60 FPS stream on a 90 Hz device. We want to select 60 Hz to
                    // match the frame rate even if the active display mode is 90 Hz.
                }

                bestMode = candidate;
                refreshRateIsGood = isRefreshRateGoodMatch(candidate.getRefreshRate());
                refreshRateIsEqual = isRefreshRateEqualMatch(candidate.getRefreshRate());
            }

            LimeLog.info("Best display mode: "+bestMode.getPhysicalWidth()+"x"+
                    bestMode.getPhysicalHeight()+"x"+bestMode.getRefreshRate());

            // Only apply new window layout parameters if we've actually changed the display mode
            if (display.getMode().getModeId() != bestMode.getModeId()) {
                // If we only changed refresh rate and we're on an OS that supports Surface.setFrameRate()
                // use that instead of using preferredDisplayModeId to avoid the possibility of triggering
                // bugs that can cause the system to switch from 4K60 to 4K24 on Chromecast 4K.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                        display.getMode().getPhysicalWidth() != bestMode.getPhysicalWidth() ||
                        display.getMode().getPhysicalHeight() != bestMode.getPhysicalHeight()) {
                    // Apply the display mode change
                    windowLayoutParams.preferredDisplayModeId = bestMode.getModeId();
                    getWindow().setAttributes(windowLayoutParams);
                }
                else {
                    LimeLog.info("Using setFrameRate() instead of preferredDisplayModeId due to matching resolution");
                }
            }
            else {
                LimeLog.info("Current display mode is already the best display mode");
            }

            displayRefreshRate = bestMode.getRefreshRate();
        }
        // On L, we can at least tell the OS that we want a refresh rate
        else {
            float bestRefreshRate = display.getRefreshRate();
            for (float candidate : display.getSupportedRefreshRates()) {
                LimeLog.info("Examining refresh rate: "+candidate);

                if (candidate > bestRefreshRate) {
                    // Ensure the frame rate stays around 60 Hz for <= 60 FPS streams
                    if (prefConfig.fps <= 60) {
                        if (candidate >= 63) {
                            continue;
                        }
                    }

                    bestRefreshRate = candidate;
                }
            }

            LimeLog.info("Selected refresh rate: "+bestRefreshRate);
            windowLayoutParams.preferredRefreshRate = bestRefreshRate;
            displayRefreshRate = bestRefreshRate;

            // Apply the refresh rate change
            getWindow().setAttributes(windowLayoutParams);
        }

        // Until Marshmallow, we can't ask for a 4K display mode, so we'll
        // need to hint the OS to provide one.
        boolean aspectRatioMatch = false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            // We'll calculate whether we need to scale by aspect ratio. If not, we'll use
            // setFixedSize so we can handle 4K properly. The only known devices that have
            // >= 4K screens have exactly 4K screens, so we'll be able to hit this good path
            // on these devices. On Marshmallow, we can start changing to 4K manually but no
            // 4K devices run 6.0 at the moment.
            Point screenSize = new Point(0, 0);
            display.getSize(screenSize);

            double screenAspectRatio = ((double)screenSize.y) / screenSize.x;
            double streamAspectRatio = ((double)prefConfig.height) / prefConfig.width;
            if (Math.abs(screenAspectRatio - streamAspectRatio) < 0.001) {
                LimeLog.info("Stream has compatible aspect ratio with output display");
                aspectRatioMatch = true;
            }
        }

        if (prefConfig.stretchVideo || aspectRatioMatch) {
            // Set the surface to the size of the video
            streamView.getHolder().setFixedSize(prefConfig.width, prefConfig.height);
        }
        else {
            // Set the surface to scale based on the aspect ratio of the stream
            streamView.setDesiredAspectRatio((double)prefConfig.width / (double)prefConfig.height);
        }

        // Set the desired refresh rate that will get passed into setFrameRate() later
        desiredRefreshRate = displayRefreshRate;

        if (getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
                getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
            // TVs may take a few moments to switch refresh rates, and we can probably assume
            // it will be eventually activated.
            // TODO: Improve this
            return displayRefreshRate;
        }
        else {
            // Use the lower of the current refresh rate and the selected refresh rate.
            // The preferred refresh rate may not actually be applied (ex: Battery Saver mode).
            return Math.min(getWindowManager().getDefaultDisplay().getRefreshRate(), displayRefreshRate);
        }
    }

    @SuppressLint("InlinedApi")
    private final Runnable hideSystemUi = new Runnable() {
            @Override
            public void run() {
                // In multi-window mode on N+, we need to drop our layout flags or we'll
                // be drawing underneath the system UI.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.view.WindowInsetsController controller = Game.this.getWindow().getInsetsController();
                    if (controller != null) {
                        if (isInMultiWindowMode()) {
                            controller.show(android.view.WindowInsets.Type.systemBars());
                        } else {
                            controller.hide(android.view.WindowInsets.Type.systemBars());
                            controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                        }
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInMultiWindowMode()) {
                    Game.this.getWindow().getDecorView().setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
                }
                else {
                    // Use immersive mode
                    Game.this.getWindow().getDecorView().setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_FULLSCREEN |
                            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                }
            }
    };

    private void hideSystemUi(int delay) {
        Handler h = getWindow().getDecorView().getHandler();
        if (h != null) {
            h.removeCallbacks(hideSystemUi);
            h.postDelayed(hideSystemUi, delay);
        }
    }

    @Override
    @TargetApi(Build.VERSION_CODES.N)
    public void onMultiWindowModeChanged(boolean isInMultiWindowMode) {
        super.onMultiWindowModeChanged(isInMultiWindowMode);

        // In multi-window, we don't want to use the full-screen layout
        // flag. It will cause us to collide with the system UI.
        // This function will also be called for PiP so we can cover
        // that case here too.
        if (isInMultiWindowMode) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decoderRenderer.notifyVideoBackground();
        }
        else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decoderRenderer.notifyVideoForeground();
        }

        // Correct the system UI visibility flags
        hideSystemUi(50);
    }

    @Override
    protected void onDestroy() {
        if (hostCursorReporter != null) {
            hostCursorReporter.stop();
        }
        stopMicrophoneCapture();
        stopUsbSharing(UsbShareTunnel.END_CLOSING);
        super.onDestroy();

        // Unregister broadcast receiver
        try {
            unregisterReceiver(quitAppReceiver);
        } catch (IllegalArgumentException e) {
            // Receiver not registered, ignore
        }

        if (controllerHandler != null) {
            // Unregister virtual controller listener before destroying
            controllerHandler.setControllerInputListener(null);
            controllerHandler.destroy();
        }
        if (keyboardTranslator != null) {
            InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
            inputManager.unregisterInputDeviceListener(keyboardTranslator);
        }

        if (lowLatencyWifiLock != null) {
            lowLatencyWifiLock.release();
        }
        if (highPerfWifiLock != null) {
            highPerfWifiLock.release();
        }

        if (connectedToUsbDriverService) {
            // Unbind from the discovery service
            unbindService(usbDriverServiceConnection);
        }

        // Clean up brightness slider
        if (brightnessSliderView != null) {
            brightnessSliderView.cleanup();
        }

        // Destroy the capture provider
        inputCaptureProvider.destroy();
    }

    @Override
    protected void onPause() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (!pm.isInteractive() && connected && !userInitiatedDisconnect) {
            if (PreferenceConfiguration.readPreferences(this).autoResumeStream) {
                android.util.Log.d("SessionResume", "onPause: screen going off, saving session");
                SessionResumeManager.save(this, getIntent());
            } else {
                android.util.Log.d("SessionResume", "onPause: auto-resume disabled by preference");
            }
        } else {
            android.util.Log.d("SessionResume", "onPause: not saving — isInteractive=" + pm.isInteractive()
                    + " connected=" + connected + " userInitiatedDisconnect=" + userInitiatedDisconnect);
        }

        if (isFinishing()) {
            // Stop any further input device notifications before we lose focus (and pointer capture)
            if (controllerHandler != null) {
                controllerHandler.stop();
            }

            // Ungrab input to prevent further input device notifications
            setInputGrabState(false);
        }

        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();

        SpinnerDialog.closeDialogs(this);
        Dialog.closeDialogs(this);

        if (virtualController != null) {
            virtualController.hide();
        }

        if (conn != null) {
            int videoFormat = decoderRenderer.getActiveVideoFormat();

            displayedFailureDialog = true;
            stopConnection();

            if (prefConfig.enableLatencyToast) {
                int averageEndToEndLat = decoderRenderer.getAverageEndToEndLatency();
                int averageDecoderLat = decoderRenderer.getAverageDecoderLatency();
                String message = null;
                if (averageEndToEndLat > 0) {
                    message = getResources().getString(R.string.conn_client_latency)+" "+averageEndToEndLat+" ms";
                    if (averageDecoderLat > 0) {
                        message += " ("+getResources().getString(R.string.conn_client_latency_hw)+" "+averageDecoderLat+" ms)";
                    }
                }
                else if (averageDecoderLat > 0) {
                    message = getResources().getString(R.string.conn_hardware_latency)+" "+averageDecoderLat+" ms";
                }

                // Add the video codec to the post-stream toast
                if (message != null) {
                    message += " [";

                    if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H264) != 0) {
                        message += "H.264";
                    }
                    else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H265) != 0) {
                        message += "HEVC";
                    }
                    else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_AV1) != 0) {
                        message += "AV1";
                    }
                    else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_PYROWAVE) != 0) {
                        message += "PyroWave";
                    }
                    else {
                        message += "UNKNOWN";
                    }

                    if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_10BIT) != 0) {
                        message += " HDR";
                    }

                    message += "]";
                }

                if (message != null) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                }
            }

            // Clear the tombstone count if we terminated normally
            if (!reportedCrash && tombstonePrefs.getInt("CrashCount", 0) != 0) {
                tombstonePrefs.edit()
                        .putInt("CrashCount", 0)
                        .putInt("LastNotifiedCrashCount", 0)
                        .apply();
            }
        }

        finish();
    }

    private void setInputGrabState(boolean grab) {
        // Grab/ungrab the mouse cursor
        if (grab) {
            inputCaptureProvider.enableCapture();

            // Enabling capture may hide the cursor again, so
            // we will need to show it again.
            if (cursorVisible) {
                inputCaptureProvider.showCursor();
            }
        }
        else {
            inputCaptureProvider.disableCapture();
        }

        // Grab/ungrab system keyboard shortcuts
        setMetaKeyCaptureState(grab);

        grabbedInput = grab;
        refreshClientCursor();
    }

    private final Runnable toggleGrab = new Runnable() {
        @Override
        public void run() {
            setInputGrabState(!grabbedInput);
        }
    };

    // Returns true if the key stroke was consumed
    private boolean handleSpecialKeys(int androidKeyCode, boolean down) {
        int modifierMask = 0;
        int nonModifierKeyCode = KeyEvent.KEYCODE_UNKNOWN;

        if (androidKeyCode == KeyEvent.KEYCODE_CTRL_LEFT ||
            androidKeyCode == KeyEvent.KEYCODE_CTRL_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_CTRL;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_SHIFT_LEFT ||
                 androidKeyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_SHIFT;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_ALT_LEFT ||
                 androidKeyCode == KeyEvent.KEYCODE_ALT_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_ALT;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_META_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_META_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_META;
        }
        else {
            nonModifierKeyCode = androidKeyCode;
        }

        if (down) {
            this.modifierFlags |= modifierMask;
        }
        else {
            this.modifierFlags &= ~modifierMask;
        }

        // Handle the special combos on the key up
        if (waitingForAllModifiersUp || specialKeyCode != KeyEvent.KEYCODE_UNKNOWN) {
            if (specialKeyCode == androidKeyCode) {
                // If this is a key up for the special key itself, eat that because the host never saw the original key down
                return true;
            }
            else if (modifierFlags != 0) {
                // While we're waiting for modifiers to come up, eat all key downs and allow all key ups to pass
                return down;
            }
            else {
                // When all modifiers are up, perform the special action
                switch (specialKeyCode) {
                    // Toggle input grab
                    case KeyEvent.KEYCODE_Z:
                        Handler h = getWindow().getDecorView().getHandler();
                        if (h != null) {
                            h.postDelayed(toggleGrab, 250);
                        }
                        break;

                    // Quit
                    case KeyEvent.KEYCODE_Q:
                        finish();
                        break;

                    // Toggle cursor visibility
                    case KeyEvent.KEYCODE_C:
                        if (!grabbedInput) {
                            inputCaptureProvider.enableCapture();
                            grabbedInput = true;
                        }
                        cursorVisible = !cursorVisible;
                        if (cursorVisible) {
                            inputCaptureProvider.showCursor();
                        } else {
                            inputCaptureProvider.hideCursor();
                        }
                        refreshClientCursor();
                        break;

                    default:
                        break;
                }

                // Reset special key state
                specialKeyCode = KeyEvent.KEYCODE_UNKNOWN;
                waitingForAllModifiersUp = false;
            }
        }
        // Check if Ctrl+Alt+Shift is down when a non-modifier key is pressed
        else if ((modifierFlags & (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_SHIFT)) ==
                (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_SHIFT) &&
                (down && nonModifierKeyCode != KeyEvent.KEYCODE_UNKNOWN)) {
            switch (androidKeyCode) {
                case KeyEvent.KEYCODE_Z:
                case KeyEvent.KEYCODE_Q:
                case KeyEvent.KEYCODE_C:
                    // Remember that a special key combo was activated, so we can consume all key
                    // events until the modifiers come up
                    specialKeyCode = androidKeyCode;
                    waitingForAllModifiersUp = true;
                    return true;

                default:
                    // This isn't a special combo that we consume on the client side
                    return false;
            }
        }

        // Not a special combo
        return false;
    }

    // We cannot simply use modifierFlags for all key event processing, because
    // some IMEs will not generate real key events for pressing Shift. Instead
    // they will simply send key events with isShiftPressed() returning true,
    // and we will need to send the modifier flag ourselves.
    private byte getModifierState(KeyEvent event) {
        // Start with the global modifier state to ensure we cover the case
        // detailed in https://github.com/moonlight-stream/moonlight-android/issues/840
        byte modifier = getModifierState();
        if (event.isShiftPressed()) {
            modifier |= KeyboardPacket.MODIFIER_SHIFT;
        }
        if (event.isCtrlPressed()) {
            modifier |= KeyboardPacket.MODIFIER_CTRL;
        }
        if (event.isAltPressed()) {
            modifier |= KeyboardPacket.MODIFIER_ALT;
        }
        if (event.isMetaPressed()) {
            modifier |= KeyboardPacket.MODIFIER_META;
        }
        return applyKeySpecificModifiers(event.getKeyCode(), modifier);
    }

    private byte getModifierState(int keyCode) {
        return applyKeySpecificModifiers(keyCode, getModifierState());
    }

    private byte applyKeySpecificModifiers(int keyCode, byte modifier) {
        if (keyCode == KeyEvent.KEYCODE_PLUS) {
            // The host protocol has a single US =/+ virtual key, so Android's semantic plus key needs Shift.
            modifier |= KeyboardPacket.MODIFIER_SHIFT;
        }
        return modifier;
    }

    private byte getModifierState() {
        return (byte) modifierFlags;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return handleKeyDown(event) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean handleKeyDown(KeyEvent event) {
        if (isImeVisible && isAndroidTV && event.getDeviceId() >= 0) {
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BUTTON_B:
                    return false;
            }
        }

        // Pass-through virtual navigation keys
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }

        // If overlay menu is visible, route all key events to it
        if (overlayMenuView != null && overlayMenuView.getVisibility() == View.VISIBLE) {
            return overlayMenuView.dispatchKeyEvent(event);
        }

        // Likewise the brightness slider shown from it, and the repeats of the key that closed it
        if (brightnessSliderView != null && brightnessSliderView.handleKeyEvent(event)) {
            return true;
        }

        // Handle a synthetic back button event that some Android OS versions
        // create as a result of a right-click. This event WILL repeat if
        // the right mouse button is held down, so we ignore those.
        int eventSource = event.getSource();
        if ((eventSource == InputDevice.SOURCE_MOUSE ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE) &&
                event.getKeyCode() == KeyEvent.KEYCODE_BACK) {

            // Send the right mouse button event if mouse back and forward
            // are disabled. If they are enabled, handleMotionEvent() will take
            // care of this.
            if (!prefConfig.mouseNavButtons) {
                conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
            }

            // Always return true, otherwise the back press will be propagated
            // up to the parent and finish the activity.
            return true;
        }

        boolean handled = false;

        if (ControllerHandler.isGameControllerDevice(event.getDevice())) {
            // Always try the controller handler first, unless it's an alphanumeric keyboard device.
            // Otherwise, controller handler will eat keyboard d-pad events.
            handled = controllerHandler.handleButtonDown(event);
        }

        // Try the keyboard handler if it wasn't handled as a game controller
        if (!handled) {
            // Let this method take duplicate key down events
            if (handleSpecialKeys(event.getKeyCode(), true)) {
                return true;
            }

            // Pass through keyboard input if we're not grabbing
            if (!grabbedInput) {
                return false;
            }

            // We'll send it as a raw key event if we have a key mapping, otherwise we'll send it
            // as UTF-8 text (if it's a printable character).
            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getDeviceId());
            if (translated == 0) {
                // Make sure it has a valid Unicode representation and it's not a dead character
                // (which we don't support). If those are true, we can send it as UTF-8 text.
                //
                // NB: We need to be sure this happens before the getRepeatCount() check because
                // UTF-8 events don't auto-repeat on the host side.
                int unicodeChar = event.getUnicodeChar();
                if ((unicodeChar & KeyCharacterMap.COMBINING_ACCENT) == 0 && (unicodeChar & KeyCharacterMap.COMBINING_ACCENT_MASK) != 0) {
                    conn.sendUtf8Text(""+(char)unicodeChar);
                    return true;
                }

                return false;
            }

            // Eat repeat down events
            if (event.getRepeatCount() > 0) {
                return true;
            }

            byte flags = keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), event.getDeviceId()) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED;
            conn.sendKeyboardInput(translated, KeyboardPacket.KEY_DOWN, getModifierState(event), flags);
            keysDownOnPc.put(translated, flags);
        }

        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return handleKeyUp(event) || super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean handleKeyUp(KeyEvent event) {
        if (isImeVisible && isAndroidTV && event.getDeviceId() >= 0) {
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BUTTON_B:
                    return false;
            }
        }

        // Pass-through virtual navigation keys
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }

        // If overlay menu is visible, route all key events to it
        if (overlayMenuView != null && overlayMenuView.getVisibility() == View.VISIBLE) {
            return overlayMenuView.dispatchKeyEvent(event);
        }

        // Likewise the brightness slider shown from it, and the release of the key that closed it
        if (brightnessSliderView != null && brightnessSliderView.handleKeyEvent(event)) {
            return true;
        }

        // Handle a synthetic back button event that some Android OS versions
        // create as a result of a right-click.
        int eventSource = event.getSource();
        if ((eventSource == InputDevice.SOURCE_MOUSE ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE) &&
                event.getKeyCode() == KeyEvent.KEYCODE_BACK) {

            // Send the right mouse button event if mouse back and forward
            // are disabled. If they are enabled, handleMotionEvent() will take
            // care of this.
            if (!prefConfig.mouseNavButtons) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
            }

            // Always return true, otherwise the back press will be propagated
            // up to the parent and finish the activity.
            return true;
        }

        boolean handled = false;
        if (ControllerHandler.isGameControllerDevice(event.getDevice())) {
            // Always try the controller handler first, unless it's an alphanumeric keyboard device.
            // Otherwise, controller handler will eat keyboard d-pad events.
            handled = controllerHandler.handleButtonUp(event);
        }

        // Try the keyboard handler if it wasn't handled as a game controller
        if (!handled) {
            if (handleSpecialKeys(event.getKeyCode(), false)) {
                return true;
            }

            // Pass through keyboard input if we're not grabbing
            if (!grabbedInput) {
                return false;
            }

            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getDeviceId());
            if (translated == 0) {
                // If we sent this event as UTF-8 on key down, also report that it was handled
                // when we get the key up event for it.
                int unicodeChar = event.getUnicodeChar();
                return (unicodeChar & KeyCharacterMap.COMBINING_ACCENT) == 0 && (unicodeChar & KeyCharacterMap.COMBINING_ACCENT_MASK) != 0;
            }

            conn.sendKeyboardInput(translated, KeyboardPacket.KEY_UP, getModifierState(event),
                    keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), event.getDeviceId()) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED);
            keysDownOnPc.delete(translated);
        }

        return true;
    }

    @Override
    public boolean onKeyMultiple(int keyCode, int repeatCount, KeyEvent event) {
        return handleKeyMultiple(event) || super.onKeyMultiple(keyCode, repeatCount, event);
    }

    private boolean handleKeyMultiple(KeyEvent event) {
        // We can receive keys from a software keyboard that don't correspond to any existing
        // KEYCODE value. Android will give those to us as an ACTION_MULTIPLE KeyEvent.
        //
        // Despite the fact that the Android docs say this is unused since API level 29, these
        // events are still sent as of Android 13 for the above case.
        //
        // For other cases of ACTION_MULTIPLE, we will not report those as handled so hopefully
        // they will be passed to us again as regular singular key events.
        if (event.getKeyCode() != KeyEvent.KEYCODE_UNKNOWN || event.getCharacters() == null) {
            return false;
        }

        conn.sendUtf8Text(event.getCharacters());
        return true;
    }

    private TouchContext getTouchContext(int actionIndex)
    {
        if (actionIndex < touchContextMap.length) {
            return touchContextMap[actionIndex];
        }
        else {
            return null;
        }
    }

    @Override
    public void toggleKeyboard() {
        LimeLog.info("Toggling keyboard overlay");
        InputMethodManager inputManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (inputManager != null) {
            inputManager.toggleSoftInput(0, 0);
        }
    }

    @Override
    public void onTextCommitted(String text) {
        if (conn != null && text != null) {
            conn.sendUtf8Text(text);
        }
    }

    @Override
    public void onKeyboardDismissRequest() {
        InputMethodManager inputManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (inputManager != null) {
            inputManager.hideSoftInputFromWindow(streamView.getWindowToken(), 0);
        }
    }

    @Override
    public void onImeKeyReceived(KeyEvent event) {
        if (conn != null) {
            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getDeviceId());
            if (translated != 0) {
                byte action = (event.getAction() == KeyEvent.ACTION_DOWN) ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP;
                conn.sendKeyboardInput(translated, action, getModifierState(event),
                        keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), event.getDeviceId()) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED);
            }
        }
    }

    private byte getLiTouchTypeFromEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                return MoonBridge.LI_TOUCH_EVENT_DOWN;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if ((event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                    return MoonBridge.LI_TOUCH_EVENT_CANCEL;
                }
                else {
                    return MoonBridge.LI_TOUCH_EVENT_UP;
                }

            case MotionEvent.ACTION_MOVE:
                return MoonBridge.LI_TOUCH_EVENT_MOVE;

            case MotionEvent.ACTION_CANCEL:
                // ACTION_CANCEL applies to *all* pointers in the gesture, so it maps to CANCEL_ALL
                // rather than CANCEL. For a single pointer cancellation, that's indicated via
                // FLAG_CANCELED on a ACTION_POINTER_UP.
                // https://developer.android.com/develop/ui/views/touch-and-input/gestures/multi
                return MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL;

            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
                return MoonBridge.LI_TOUCH_EVENT_HOVER;

            case MotionEvent.ACTION_HOVER_EXIT:
                return MoonBridge.LI_TOUCH_EVENT_HOVER_LEAVE;

            case MotionEvent.ACTION_BUTTON_PRESS:
            case MotionEvent.ACTION_BUTTON_RELEASE:
                return MoonBridge.LI_TOUCH_EVENT_BUTTON_ONLY;

            default:
               return -1;
        }
    }

    private float[] getStreamViewRelativeNormalizedXY(View view, MotionEvent event, int pointerIndex) {
        float normalizedX = event.getX(pointerIndex);
        float normalizedY = event.getY(pointerIndex);

        // For the containing background view, we must subtract the origin
        // of the StreamView to get video-relative coordinates.
        if (view != streamView) {
            normalizedX -= streamView.getX();
            normalizedY -= streamView.getY();
        }

        normalizedX = Math.max(normalizedX, 0.0f);
        normalizedY = Math.max(normalizedY, 0.0f);

        normalizedX = Math.min(normalizedX, streamView.getWidth());
        normalizedY = Math.min(normalizedY, streamView.getHeight());

        normalizedX /= streamView.getWidth();
        normalizedY /= streamView.getHeight();

        return new float[] { normalizedX, normalizedY };
    }

    private static float normalizeValueInRange(float value, InputDevice.MotionRange range) {
        return (value - range.getMin()) / range.getRange();
    }

    private static float getPressureOrDistance(MotionEvent event, int pointerIndex) {
        InputDevice dev = event.getDevice();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_HOVER_EXIT:
                // Hover events report distance
                if (dev != null) {
                    InputDevice.MotionRange distanceRange = dev.getMotionRange(MotionEvent.AXIS_DISTANCE, event.getSource());
                    if (distanceRange != null) {
                        return normalizeValueInRange(event.getAxisValue(MotionEvent.AXIS_DISTANCE, pointerIndex), distanceRange);
                    }
                }
                return 0.0f;

            default:
                // Other events report pressure
                return event.getPressure(pointerIndex);
        }
    }

    private static short getRotationDegrees(MotionEvent event, int pointerIndex) {
        InputDevice dev = event.getDevice();
        if (dev != null) {
            if (dev.getMotionRange(MotionEvent.AXIS_ORIENTATION, event.getSource()) != null) {
                short rotationDegrees = (short) Math.toDegrees(event.getOrientation(pointerIndex));
                if (rotationDegrees < 0) {
                    rotationDegrees += 360;
                }
                return rotationDegrees;
            }
        }
        return MoonBridge.LI_ROT_UNKNOWN;
    }

    private static float[] polarToCartesian(float r, float theta) {
        return new float[] { (float)(r * Math.cos(theta)), (float)(r * Math.sin(theta)) };
    }

    private static float cartesianToR(float[] point) {
        return (float)Math.sqrt(Math.pow(point[0], 2) + Math.pow(point[1], 2));
    }

    private float[] getStreamViewNormalizedContactArea(MotionEvent event, int pointerIndex) {
        float orientation;

        // If the orientation is unknown, we'll just assume it's at a 45 degree angle and scale it by
        // X and Y scaling factors evenly.
        if (event.getDevice() == null || event.getDevice().getMotionRange(MotionEvent.AXIS_ORIENTATION, event.getSource()) == null) {
            orientation = (float)(Math.PI / 4);
        }
        else {
            orientation = event.getOrientation(pointerIndex);
        }

        float contactAreaMajor, contactAreaMinor;
        switch (event.getActionMasked()) {
            // Hover events report the tool size
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_HOVER_EXIT:
                contactAreaMajor = event.getToolMajor(pointerIndex);
                contactAreaMinor = event.getToolMinor(pointerIndex);
                break;

            // Other events report contact area
            default:
                contactAreaMajor = event.getTouchMajor(pointerIndex);
                contactAreaMinor = event.getTouchMinor(pointerIndex);
                break;
        }

        // The contact area major axis is parallel to the orientation, so we simply convert
        // polar to cartesian coordinates using the orientation as theta.
        float[] contactAreaMajorCartesian = polarToCartesian(contactAreaMajor, orientation);

        // The contact area minor axis is perpendicular to the contact area major axis (and thus
        // the orientation), so rotate the orientation angle by 90 degrees.
        float[] contactAreaMinorCartesian = polarToCartesian(contactAreaMinor, (float)(orientation + (Math.PI / 2)));

        // Normalize the contact area to the stream view size
        contactAreaMajorCartesian[0] = Math.min(Math.abs(contactAreaMajorCartesian[0]), streamView.getWidth()) / streamView.getWidth();
        contactAreaMinorCartesian[0] = Math.min(Math.abs(contactAreaMinorCartesian[0]), streamView.getWidth()) / streamView.getWidth();
        contactAreaMajorCartesian[1] = Math.min(Math.abs(contactAreaMajorCartesian[1]), streamView.getHeight()) / streamView.getHeight();
        contactAreaMinorCartesian[1] = Math.min(Math.abs(contactAreaMinorCartesian[1]), streamView.getHeight()) / streamView.getHeight();

        // Convert the normalized values back into polar coordinates
        return new float[] { cartesianToR(contactAreaMajorCartesian), cartesianToR(contactAreaMinorCartesian) };
    }

    private boolean sendPenEventForPointer(View view, MotionEvent event, byte eventType, byte toolType, int pointerIndex) {
        byte penButtons = 0;
        if ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0) {
            penButtons |= MoonBridge.LI_PEN_BUTTON_PRIMARY;
        }
        if ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_SECONDARY) != 0) {
            penButtons |= MoonBridge.LI_PEN_BUTTON_SECONDARY;
        }

        byte tiltDegrees = MoonBridge.LI_TILT_UNKNOWN;
        InputDevice dev = event.getDevice();
        if (dev != null) {
            if (dev.getMotionRange(MotionEvent.AXIS_TILT, event.getSource()) != null) {
                tiltDegrees = (byte)Math.toDegrees(event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex));
            }
        }

        float[] normalizedCoords = getStreamViewRelativeNormalizedXY(view, event, pointerIndex);
        float[] normalizedContactArea = getStreamViewNormalizedContactArea(event, pointerIndex);
        return conn.sendPenEvent(eventType, toolType, penButtons,
                normalizedCoords[0], normalizedCoords[1],
                getPressureOrDistance(event, pointerIndex),
                normalizedContactArea[0], normalizedContactArea[1],
                getRotationDegrees(event, pointerIndex), tiltDegrees) != MoonBridge.LI_ERR_UNSUPPORTED;
    }

    private static byte convertToolTypeToStylusToolType(MotionEvent event, int pointerIndex) {
        switch (event.getToolType(pointerIndex)) {
            case MotionEvent.TOOL_TYPE_ERASER:
                return MoonBridge.LI_TOOL_TYPE_ERASER;
            case MotionEvent.TOOL_TYPE_STYLUS:
                return MoonBridge.LI_TOOL_TYPE_PEN;
            default:
                return MoonBridge.LI_TOOL_TYPE_UNKNOWN;
        }
    }

    private boolean trySendPenEvent(View view, MotionEvent event) {
        byte eventType = getLiTouchTypeFromEvent(event);
        if (eventType < 0) {
            return false;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            // Move events may impact all active pointers
            boolean handledStylusEvent = false;
            for (int i = 0; i < event.getPointerCount(); i++) {
                byte toolType = convertToolTypeToStylusToolType(event, i);
                if (toolType == MoonBridge.LI_TOOL_TYPE_UNKNOWN) {
                    // Not a stylus pointer, so skip it
                    continue;
                }
                else {
                    // This pointer is a stylus, so we'll report that we handled this event
                    handledStylusEvent = true;
                }

                if (!sendPenEventForPointer(view, event, eventType, toolType, i)) {
                    // Pen events aren't supported by the host
                    return false;
                }
            }
            return handledStylusEvent;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // Cancel impacts all active pointers
            return conn.sendPenEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, MoonBridge.LI_TOOL_TYPE_UNKNOWN, (byte)0,
                    0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN, MoonBridge.LI_TILT_UNKNOWN) != MoonBridge.LI_ERR_UNSUPPORTED;
        }
        else {
            // Up, Down, and Hover events are specific to the action index
            byte toolType = convertToolTypeToStylusToolType(event, event.getActionIndex());
            if (toolType == MoonBridge.LI_TOOL_TYPE_UNKNOWN) {
                // Not a stylus event
                return false;
            }
            return sendPenEventForPointer(view, event, eventType, toolType, event.getActionIndex());
        }
    }

    private boolean sendTouchEventForPointer(View view, MotionEvent event, byte eventType, int pointerIndex) {
        float[] normalizedCoords = getStreamViewRelativeNormalizedXY(view, event, pointerIndex);
        float[] normalizedContactArea = getStreamViewNormalizedContactArea(event, pointerIndex);
        return conn.sendTouchEvent(eventType, event.getPointerId(pointerIndex),
                normalizedCoords[0], normalizedCoords[1],
                getPressureOrDistance(event, pointerIndex),
                normalizedContactArea[0], normalizedContactArea[1],
                getRotationDegrees(event, pointerIndex)) != MoonBridge.LI_ERR_UNSUPPORTED;
    }

    private boolean trySendTouchEvent(View view, MotionEvent event) {
        byte eventType = getLiTouchTypeFromEvent(event);
        if (eventType < 0) {
            return false;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            // Move events may impact all active pointers
            for (int i = 0; i < event.getPointerCount(); i++) {
                if (!sendTouchEventForPointer(view, event, eventType, i)) {
                    return false;
                }
            }
            return true;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // Cancel impacts all active pointers
            return conn.sendTouchEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, 0,
                    0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN) != MoonBridge.LI_ERR_UNSUPPORTED;
        }
        else {
            // Up, Down, and Hover events are specific to the action index
            return sendTouchEventForPointer(view, event, eventType, event.getActionIndex());
        }
    }

    // Returns true if the event was consumed
    // NB: View is only present if called from a view callback
    private boolean handleMotionEvent(View view, MotionEvent event) {
        // Pass through mouse/touch/joystick input if we're not grabbing
        if (!grabbedInput) {
            return false;
        }

        // While the overlay menu is up it gets the pointer and the touch, not the game.
        // A touch off the sheet closes it, like a dialog's outside area.
        if (overlayMenuView != null && overlayMenuView.getVisibility() == View.VISIBLE) {
            int action = event.getActionMasked();
            if (menuSoftwareCursor) {
                if (inputCaptureProvider.eventHasRelativeMouseAxes(event)) {
                    return handleMenuCursorEvent(event);
                }
                if (!inputCaptureProvider.isCapturingActive() &&
                        event.getSource() != InputDevice.SOURCE_TOUCHSCREEN) {
                    // Capture was released underneath us (the cursor freed, or the mouse
                    // removed), so the real pointer serves the menu from here on
                    exitMenuCursor();
                }
            }
            if (action == MotionEvent.ACTION_DOWN) {
                // The gesture's other events were consumed here, so the touch contexts never
                // saw its down; cancel them before they report a click that never happened
                for (TouchContext aTouchContext : touchContextMap) {
                    aTouchContext.cancelTouch();
                }
                overlayMenuView.closeMenu();
            }
            else if (action == MotionEvent.ACTION_HOVER_ENTER ||
                    action == MotionEvent.ACTION_HOVER_MOVE ||
                    action == MotionEvent.ACTION_HOVER_EXIT) {
                // Hover carries no input for the host; let it reach the view's default
                // handling so the system can keep tracking the pointer.
                return false;
            }
            return true;
        }

        // Pointer capture engages asynchronously after the grab, so the drawn
        // cursor's visibility is re-evaluated on every motion event
        refreshClientCursor();

        int eventSource = event.getSource();
        int deviceSources = event.getDevice() != null ? event.getDevice().getSources() : 0;
        if ((eventSource & InputDevice.SOURCE_CLASS_JOYSTICK) != 0) {
            if (controllerHandler.handleMotionEvent(event)) {
                return true;
            }
        }
        else if ((deviceSources & InputDevice.SOURCE_CLASS_JOYSTICK) != 0 && controllerHandler.tryHandleTouchpadEvent(event)) {
            return true;
        }
        else if ((eventSource & InputDevice.SOURCE_CLASS_POINTER) != 0 ||
                 (eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 ||
                 eventSource == InputDevice.SOURCE_MOUSE_RELATIVE ||
                 inputCaptureProvider.eventHasRelativeMouseAxes(event))
        {
            // This case is for mice and non-finger touch devices
            if (eventSource == InputDevice.SOURCE_MOUSE ||
                    (eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 || // SOURCE_TOUCHPAD
                    eventSource == InputDevice.SOURCE_MOUSE_RELATIVE ||
                    (event.getPointerCount() >= 1 &&
                            (event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE ||
                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER)) ||
                    eventSource == 12290) // 12290 = Samsung DeX mode desktop mouse
            {
                int buttonState = event.getButtonState();
                int changedButtons = buttonState ^ lastButtonState;

                // The DeX touchpad on the Fold 4 sends proper right click events using BUTTON_SECONDARY,
                // but doesn't send BUTTON_PRIMARY for a regular click. Instead it sends ACTION_DOWN/UP,
                // so we need to fix that up to look like a sane input event to process it correctly.
                if (eventSource == 12290) {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        buttonState |= MotionEvent.BUTTON_PRIMARY;
                    }
                    else if (event.getAction() == MotionEvent.ACTION_UP) {
                        buttonState &= ~MotionEvent.BUTTON_PRIMARY;
                    }
                    else {
                        // We may be faking the primary button down from a previous event,
                        // so be sure to add that bit back into the button state.
                        buttonState |= (lastButtonState & MotionEvent.BUTTON_PRIMARY);
                    }

                    changedButtons = buttonState ^ lastButtonState;
                }

                // Ignore mouse input if we're not capturing from our input source
                if (!inputCaptureProvider.isCapturingActive()) {
                    // We return true here because otherwise the events may end up causing
                    // Android to synthesize d-pad events.
                    return true;
                }

                // Always update the position before sending any button events. If we're
                // dealing with a stylus without hover support, our position might be
                // significantly different than before.
                if (inputCaptureProvider.eventHasRelativeMouseAxes(event)) {
                    // Send the deltas straight from the motion event
                    short deltaX = (short)inputCaptureProvider.getRelativeAxisX(event);
                    short deltaY = (short)inputCaptureProvider.getRelativeAxisY(event);

                    if (deltaX != 0 || deltaY != 0) {
                        if (prefConfig.absoluteMouseMode) {
                            // NB: view may be null, but we can unconditionally use streamView because we don't need to adjust
                            // relative axis deltas for the position of the streamView within the parent's coordinate system.
                            sendMouseDeltaAsPosition(deltaX, deltaY, streamView.getWidth(), streamView.getHeight());
                        }
                        else {
                            advanceClientCursor(deltaX, deltaY);
                            conn.sendMouseMove(deltaX, deltaY);
                        }
                    }
                }
                else if ((eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0) {
                    // If this input device is not associated with the view itself (like a trackpad),
                    // we'll convert the device-specific coordinates to use to send the cursor position.
                    // This really isn't ideal but it's probably better than nothing.
                    //
                    // Trackpad on newer versions of Android (Oreo and later) should be caught by the
                    // relative axes case above. If we get here, we're on an older version that doesn't
                    // support pointer capture.
                    InputDevice device = event.getDevice();
                    if (device != null) {
                        InputDevice.MotionRange xRange = device.getMotionRange(MotionEvent.AXIS_X, eventSource);
                        InputDevice.MotionRange yRange = device.getMotionRange(MotionEvent.AXIS_Y, eventSource);

                        // All touchpads coordinate planes should start at (0, 0)
                        if (xRange != null && yRange != null && xRange.getMin() == 0 && yRange.getMin() == 0) {
                            int xMax = (int)xRange.getMax();
                            int yMax = (int)yRange.getMax();

                            // Touchpads must be smaller than (65535, 65535)
                            if (xMax <= Short.MAX_VALUE && yMax <= Short.MAX_VALUE) {
                                setAbsMousePosition(event.getX(), event.getY(), xMax, yMax);
                                conn.sendMousePosition((short)event.getX(), (short)event.getY(),
                                                       (short)xMax, (short)yMax);
                            }
                        }
                    }
                }
                else if (view != null && trySendPenEvent(view, event)) {
                    // If our host supports pen events, send it directly
                    return true;
                }
                else if (view != null) {
                    // Otherwise send absolute position based on the view for SOURCE_CLASS_POINTER
                    updateMousePosition(view, event);
                }

                if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
                    // Send the vertical scroll packet
                    conn.sendMouseHighResScroll((short)(event.getAxisValue(MotionEvent.AXIS_VSCROLL) * 120));
                    conn.sendMouseHighResHScroll((short)(event.getAxisValue(MotionEvent.AXIS_HSCROLL) * 120));
                }

                if ((changedButtons & MotionEvent.BUTTON_PRIMARY) != 0) {
                    if ((buttonState & MotionEvent.BUTTON_PRIMARY) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                    }
                }

                // Mouse secondary or stylus primary is right click (stylus down is left click)
                if ((changedButtons & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0) {
                    if ((buttonState & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                    }
                }

                // Mouse tertiary or stylus secondary is middle click
                if ((changedButtons & (MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) {
                    if ((buttonState & (MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_MIDDLE);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_MIDDLE);
                    }
                }

                if (prefConfig.mouseNavButtons) {
                    if ((changedButtons & MotionEvent.BUTTON_BACK) != 0) {
                        if ((buttonState & MotionEvent.BUTTON_BACK) != 0) {
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_X1);
                        }
                        else {
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X1);
                        }
                    }

                    if ((changedButtons & MotionEvent.BUTTON_FORWARD) != 0) {
                        if ((buttonState & MotionEvent.BUTTON_FORWARD) != 0) {
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_X2);
                        }
                        else {
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X2);
                        }
                    }
                }

                // Handle stylus presses
                if (event.getPointerCount() == 1 && event.getActionIndex() == 0) {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                            lastAbsTouchDownTime = event.getEventTime();
                            lastAbsTouchDownX = event.getX(0);
                            lastAbsTouchDownY = event.getY(0);

                            // Stylus is left click
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                        } else if (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
                            lastAbsTouchDownTime = event.getEventTime();
                            lastAbsTouchDownX = event.getX(0);
                            lastAbsTouchDownY = event.getY(0);

                            // Eraser is right click
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                        }
                    }
                    else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                            lastAbsTouchUpTime = event.getEventTime();
                            lastAbsTouchUpX = event.getX(0);
                            lastAbsTouchUpY = event.getY(0);

                            // Stylus is left click
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                        } else if (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
                            lastAbsTouchUpTime = event.getEventTime();
                            lastAbsTouchUpX = event.getX(0);
                            lastAbsTouchUpY = event.getY(0);

                            // Eraser is right click
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                        }
                    }
                }

                lastButtonState = buttonState;
            }
            // This case is for fingers
            else
            {
                if (virtualController != null &&
                        (virtualController.getControllerMode() == VirtualController.ControllerMode.MoveButtons ||
                         virtualController.getControllerMode() == VirtualController.ControllerMode.ResizeButtons)) {
                    // Ignore presses when the virtual controller is being configured
                    return true;
                }

                // First, so it sees every finger down and up, whatever handles the touch below
                updateHostCursorForTouch(event);

                if (opensMenuBeforeTouchHandling(isPanZoomMode, mouseMode,
                        event.getActionMasked(), event.getPointerCount())) {
                    openOverlayMenu();
                    return true;
                }

                if (isPanZoomMode) {
                    // Pan/zoom the stream instead of sending touches
                    MotionEvent parentEvent = toParentCoordinates(view, event);
                    panZoomHandler.handleTouchEvent(parentEvent);
                    parentEvent.recycle();
                    return true;
                }

                if (handlePinchAnytime(view, event)) {
                    return true;
                }

                if (mouseMode == MOUSE_MODE_DISABLED) {
                    return true;
                }

                // If this is the parent view, we'll offset our coordinates to appear as if they
                // are relative to the StreamView like our StreamView touch events are.
                float xOffset, yOffset;
                if (view != streamView && !prefConfig.touchscreenTrackpad) {
                    xOffset = -streamView.getX();
                    yOffset = -streamView.getY();
                }
                else {
                    xOffset = 0.f;
                    yOffset = 0.f;
                }

                int actionIndex = event.getActionIndex();

                int eventX = (int)(event.getX(actionIndex) + xOffset);
                int eventY = (int)(event.getY(actionIndex) + yOffset);

                if (!prefConfig.leftEdgeSwipeAction.equals("off") && trackEdgeSwipe(event)) {
                    return true;
                }

                // Special handling for 3 finger gesture
                if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN &&
                        event.getPointerCount() == 3) {
                    // Three fingers down
                    threeFingerDownTime = event.getEventTime();

                    // Cancel the first and second touches to avoid
                    // erroneous events
                    cancelTouches();

                    return true;
                }

                // Fingers land on the view behind the stream, since the stream view lets touches
                // through to it. So this takes touches from any view (it used to want the stream
                // view's, and so never sent one). It comes after the 3 finger gesture, where
                // upstream had native touch, and after the edge swipe, so both work here too.
                if (mouseMode == MOUSE_MODE_MULTI_TOUCH && view != null && sendMultiTouch(view, event)) {
                    // Multi-touch mode sends touches straight to the host when it supports them
                    // (Sunshine and Vibepollo do); otherwise fall through to direct touch
                    return true;
                }

                // TODO: Re-enable native touch when have a better solution for handling
                // cancelled touches from Android gestures and 3 finger taps to activate
                // the overlay menu.
                /*if (!prefConfig.touchscreenTrackpad && trySendTouchEvent(view, event)) {
                    // If this host supports touch events and absolute touch is enabled,
                    // send it directly as a touch event.
                    return true;
                }*/

                TouchContext context = getTouchContext(actionIndex);
                if (context == null) {
                    return false;
                }

                switch (event.getActionMasked())
                {
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_DOWN:
                    for (TouchContext touchContext : touchContextMap) {
                        touchContext.setPointerCount(event.getPointerCount());
                    }
                    context.touchDownEvent(eventX, eventY, event.getEventTime(), true);
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_UP:
                    if (event.getPointerCount() == 1 &&
                            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || (event.getFlags() & MotionEvent.FLAG_CANCELED) == 0)) {
                        // All fingers up
                        if (event.getEventTime() - threeFingerDownTime < THREE_FINGER_TAP_THRESHOLD) {
                            // This is a 3 finger tap to bring up the overlay menu
                            runOnUiThread(() -> openOverlayMenu());
                            return true;
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                        context.cancelTouch();
                    }
                    else {
                        context.touchUpEvent(eventX, eventY, event.getEventTime());
                    }

                    for (TouchContext touchContext : touchContextMap) {
                        touchContext.setPointerCount(event.getPointerCount() - 1);
                    }
                    if (actionIndex == 0 && event.getPointerCount() > 1 && !context.isCancelled()) {
                        // The original secondary touch now becomes primary
                        context.touchDownEvent(
                                (int)(event.getX(1) + xOffset),
                                (int)(event.getY(1) + yOffset),
                                event.getEventTime(), false);
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    // ACTION_MOVE is special because it always has actionIndex == 0
                    // We'll call the move handlers for all indexes manually

                    // First process the historical events
                    for (int i = 0; i < event.getHistorySize(); i++) {
                        for (TouchContext aTouchContextMap : touchContextMap) {
                            if (aTouchContextMap.getActionIndex() < event.getPointerCount())
                            {
                                aTouchContextMap.touchMoveEvent(
                                        (int)(event.getHistoricalX(aTouchContextMap.getActionIndex(), i) + xOffset),
                                        (int)(event.getHistoricalY(aTouchContextMap.getActionIndex(), i) + yOffset),
                                        event.getHistoricalEventTime(i));
                            }
                        }
                    }

                    // Now process the current values
                    for (TouchContext aTouchContextMap : touchContextMap) {
                        if (aTouchContextMap.getActionIndex() < event.getPointerCount())
                        {
                            aTouchContextMap.touchMoveEvent(
                                    (int)(event.getX(aTouchContextMap.getActionIndex()) + xOffset),
                                    (int)(event.getY(aTouchContextMap.getActionIndex()) + yOffset),
                                    event.getEventTime());
                        }
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    for (TouchContext aTouchContext : touchContextMap) {
                        aTouchContext.cancelTouch();
                        aTouchContext.setPointerCount(0);
                    }
                    break;
                default:
                    return false;
                }
            }

            // Handled a known source
            return true;
        }

        // Unknown class
        return false;
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        // If overlay menu is visible, route all motion events to it
        if (overlayMenuView != null && overlayMenuView.getVisibility() == View.VISIBLE) {
            return overlayMenuView.onGenericMotionEvent(event);
        }
        if (brightnessSliderView != null && brightnessSliderView.isControllerMode()) {
            return brightnessSliderView.handleMotionEvent(event);
        }

        if (isImeVisible && isAndroidTV) {
            return super.onGenericMotionEvent(event);
        }

        return handleMotionEvent(null, event) || super.onGenericMotionEvent(event);
    }

    private void updateMousePosition(View touchedView, MotionEvent event) {
        // X and Y are already relative to the provided view object
        float eventX, eventY;

        // For our StreamView itself, we can use the coordinates unmodified.
        if (touchedView == streamView) {
            eventX = event.getX(0);
            eventY = event.getY(0);
        }
        else {
            // For the containing background view, we must subtract the origin
            // of the StreamView to get video-relative coordinates.
            eventX = event.getX(0) - streamView.getX();
            eventY = event.getY(0) - streamView.getY();
        }

        if (event.getPointerCount() == 1 && event.getActionIndex() == 0 &&
                (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
                event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS))
        {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_HOVER_ENTER:
                case MotionEvent.ACTION_HOVER_EXIT:
                case MotionEvent.ACTION_HOVER_MOVE:
                    if (event.getEventTime() - lastAbsTouchUpTime <= STYLUS_UP_DEAD_ZONE_DELAY &&
                            Math.sqrt(Math.pow(eventX - lastAbsTouchUpX, 2) + Math.pow(eventY - lastAbsTouchUpY, 2)) <= STYLUS_UP_DEAD_ZONE_RADIUS) {
                        // Enforce a small deadzone between touch up and hover or touch down to allow more precise double-clicking
                        return;
                    }
                    break;

                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    if (event.getEventTime() - lastAbsTouchDownTime <= STYLUS_DOWN_DEAD_ZONE_DELAY &&
                            Math.sqrt(Math.pow(eventX - lastAbsTouchDownX, 2) + Math.pow(eventY - lastAbsTouchDownY, 2)) <= STYLUS_DOWN_DEAD_ZONE_RADIUS) {
                        // Enforce a small deadzone between touch down and move or touch up to allow more precise double-clicking
                        return;
                    }
                    break;
            }
        }

        // We may get values slightly outside our view region on ACTION_HOVER_ENTER and ACTION_HOVER_EXIT.
        // Normalize these to the view size. We can't just drop them because we won't always get an event
        // right at the boundary of the view, so dropping them would result in our cursor never really
        // reaching the sides of the screen.
        eventX = Math.min(Math.max(eventX, 0), streamView.getWidth());
        eventY = Math.min(Math.max(eventY, 0), streamView.getHeight());

        setAbsMousePosition(eventX, eventY, streamView.getWidth(), streamView.getHeight());
        conn.sendMousePosition((short)eventX, (short)eventY, (short)streamView.getWidth(), (short)streamView.getHeight());
    }

    @Override
    public boolean onGenericMotion(View view, MotionEvent event) {
        if (isImeVisible && isAndroidTV) {
            return false;
        }
        return handleMotionEvent(view, event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            // Tell the OS not to buffer input events for us
            //
            // NB: This is still needed even when we call the newer requestUnbufferedDispatch()!
            view.requestUnbufferedDispatch(event);

            // A new touch, however the last one ended
            closingTouch = false;

            // A touch on the stream closes the brightness slider, which otherwise stays up until
            // it's been changed. All of that touch is kept from the PC, not just its start.
            if (brightnessSliderView.isShowing()) {
                brightnessSliderView.hide();
                closingTouch = true;
                return true;
            }
        }
        else if (closingTouch) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP ||
                    event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                closingTouch = false;
            }
            return true;
        }

        return handleMotionEvent(view, event);
    }

    // Follows a single finger from the left edge of the screen, and does the left edge swipe
    // action once it has swiped in far enough in time. Returns true when it did, having cancelled
    // the touches the gesture made, which then ignore the rest of it.
    private boolean trackEdgeSwipe(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // On the screen's coordinates: the touch can land on the stream or around it
                edgeSwipeTracking = brightnessSliderView.isTouchInActivationZone(event.getRawX());
                edgeSwipeStartX = event.getRawX();
                edgeSwipeStartY = event.getRawY();
                edgeSwipeStartTime = event.getEventTime();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!edgeSwipeTracking) {
                    break;
                }
                if (event.getEventTime() - edgeSwipeStartTime > EDGE_SWIPE_TIME_LIMIT) {
                    edgeSwipeTracking = false;
                    break;
                }
                float in = event.getRawX() - edgeSwipeStartX;
                float vertical = Math.abs(event.getRawY() - edgeSwipeStartY);
                if (in >= EDGE_SWIPE_DISTANCE_DP * getResources().getDisplayMetrics().density && vertical < in) {
                    edgeSwipeTracking = false;
                    cancelTouches();
                    if (prefConfig.leftEdgeSwipeAction.equals("overlay_menu")) {
                        openOverlayMenu();
                    }
                    else {
                        brightnessSliderView.show();
                    }
                    return true;
                }
                break;
            default:
                // A second finger, or the finger lifted, before it swiped far enough
                edgeSwipeTracking = false;
                break;
        }
        return false;
    }

    // Lets go of what the fingers were doing on the PC, for an edge swipe, a third finger or a
    // switch to Pan/Zoom. The touch contexts then ignore the rest of the touch, and so does
    // multi-touch mode.
    private void cancelTouches() {
        for (TouchContext aTouchContext : touchContextMap) {
            aTouchContext.cancelTouch();
        }
        cancelMultiTouch();
    }

    // If the PC has a touch down from multi-touch mode, tells it to forget its touches, and
    // sendMultiTouch keeps the rest of the touch from it. Only multi-touch mode puts a touch
    // down, and applyMouseMode calls this before it changes the mode.
    private void cancelMultiTouch() {
        if (multiTouchDown) {
            multiTouchDown = false;
            multiTouchCancelled = true;
            conn.sendTouchEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, 0, 0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN);
        }
    }

    // Multi-touch mode: sends the touch to the PC as a touch, and returns false if the PC can't
    // take touches. Once cancelMultiTouch has taken a touch back from the PC, the rest of it goes
    // no further, and its last finger lifting may end a 3 finger tap, as in the other modes.
    private boolean sendMultiTouch(View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            // A new touch, however the last one ended
            multiTouchCancelled = false;
        }
        else if (multiTouchCancelled) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                multiTouchCancelled = false;
                if (action == MotionEvent.ACTION_UP &&
                        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || (event.getFlags() & MotionEvent.FLAG_CANCELED) == 0) &&
                        event.getEventTime() - threeFingerDownTime < THREE_FINGER_TAP_THRESHOLD) {
                    // This is a 3 finger tap to bring up the overlay menu
                    runOnUiThread(() -> openOverlayMenu());
                }
            }
            return true;
        }
        if (!trySendTouchEvent(view, event)) {
            return false;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            multiTouchDown = true;
        }
        else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            multiTouchDown = false;
        }
        return true;
    }

    @Override
    public void stageStarting(final String stage) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.setMessage(getResources().getString(R.string.conn_starting) + " " + stage);
                }
            }
        });
    }

    @Override
    public void stageComplete(String stage) {
    }

    private void stopMicrophoneCapture() {
        if (microphoneCaptureManager != null) {
            microphoneCaptureManager.stop();
        }
    }

    // The stream menu's USB devices, when the setting is on and this build and phone can share
    private void startUsbSharing() {
        usbShare.start(prefConfig.usbShare, new UsbShareTunnel.Target(getIntent().getStringExtra(EXTRA_HOST),
                getIntent().getStringExtra(EXTRA_PC_UUID)), this);
    }

    // Gives a shared USB device back to the phone; the stream is ending or the screen closing
    private void stopUsbSharing(int endReason) {
        if (usbShare != null) {
            usbShare.stop(endReason);
        }
    }

    // Microphone streaming over the stream only works with hosts that accept it (logabell's Apollo
    // build); other hosts never negotiate it, so the stream carries on without the mic. Otherwise
    // the microphone goes to a receiver on the PC, whatever the host: Starwire's own, encrypted
    // (the default), or another VBAN receiver, not encrypted.
    private void startMicrophoneCapture() {
        if (!prefConfig.enableMicrophone) {
            return;
        }

        if (!MicrophoneCaptureManager.hasRecordAudioPermission(this)) {
            LimeLog.info("Skipping microphone capture because RECORD_AUDIO permission is missing");
            Toast.makeText(this, R.string.microphone_stream_permission_revoked, Toast.LENGTH_LONG).show();
            return;
        }

        micStatusesShown.clear();
        if (!PreferenceConfiguration.MICROPHONE_TARGET_HOST.equals(prefConfig.microphoneTarget)) {
            final boolean encrypted = PreferenceConfiguration.MICROPHONE_TARGET_STARWIRE.equals(prefConfig.microphoneTarget);
            // The PC's address can be a name, and looking it up isn't allowed on this thread; the
            // pairing comes from Keystore, which can be slow too
            String host = getIntent().getStringExtra(EXTRA_HOST);
            String computerUuid = getIntent().getStringExtra(EXTRA_PC_UUID);
            new Thread(() -> {
                InetAddress address = null;
                try {
                    address = InetAddress.getByName(host);
                }
                catch (UnknownHostException | SecurityException e) {
                    LimeLog.warning("Couldn't look up the PC for the microphone: " + e.getMessage());
                }
                final InetAddress resolved = address;
                final MicPairing pairing = encrypted ? new MicPairingStore(Game.this).forComputer(computerUuid) : null;
                runOnUiThread(() -> startPcMicrophone(resolved, encrypted, pairing));
            }, "MicLookup").start();
            return;
        }

        if (!MoonBridge.isMicrophoneStreamActive()) {
            LimeLog.info("Host did not negotiate microphone streaming");
            Toast.makeText(this, R.string.microphone_host_not_negotiated, Toast.LENGTH_LONG).show();
            return;
        }

        if (microphoneCaptureManager == null) {
            microphoneCaptureManager = new MicrophoneCaptureManager(this);
        }

        LimeLog.info("Starting microphone streaming on device id " + prefConfig.microphoneDeviceId +
                " (encrypted=" + MoonBridge.isMicrophoneEncryptionEnabled() + ")");

        if (!microphoneCaptureManager.startStreaming(prefConfig.microphoneDeviceId, null)) {
            LimeLog.warning("Unable to start local microphone capture for the current stream");
            Toast.makeText(this, R.string.microphone_stream_start_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void startPcMicrophone(InetAddress address, boolean encrypted, MicPairing pairing) {
        // The stream may have ended while the PC's address was looked up
        if (!connected || isFinishing()) {
            return;
        }
        if (address == null) {
            Toast.makeText(this, R.string.microphone_stream_start_failed, Toast.LENGTH_LONG).show();
            return;
        }
        // Only to a PC on the home network or a private VPN, encrypted or not. That's a filter, not
        // the security: the encryption and pairing are.
        if (!VbanSender.isHomeNetworkAddress(address)) {
            LimeLog.info("Not sending the microphone to " + address.getHostAddress() + ": not a home-network address");
            Toast.makeText(this, encrypted ? R.string.microphone_secure_not_home : R.string.microphone_vban_not_home,
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (encrypted && pairing == null) {
            LimeLog.info("Not sending the microphone: Starwire isn't paired with this PC's receiver");
            Toast.makeText(this, R.string.microphone_secure_not_paired, Toast.LENGTH_LONG).show();
            return;
        }

        if (microphoneCaptureManager == null) {
            microphoneCaptureManager = new MicrophoneCaptureManager(this);
        }
        MicrophoneSink sink = encrypted
                ? new SecureVbanSender(address, prefConfig.vbanPort, pairing, status -> runOnUiThread(() -> onMicrophoneStatus(status)))
                : new VbanSender(address, prefConfig.vbanPort, prefConfig.vbanStreamName);
        if (!microphoneCaptureManager.startStreaming(prefConfig.microphoneDeviceId, null, sink)) {
            LimeLog.warning("Unable to start the microphone for the PC's receiver");
            Toast.makeText(this, R.string.microphone_stream_start_failed, Toast.LENGTH_LONG).show();
        }
    }

    // What the PC's receiver said, told once per stream for each problem
    private void onMicrophoneStatus(int status) {
        int message;
        switch (status) {
            case SecureVbanSender.STATUS_NO_ANSWER:
                message = R.string.microphone_secure_no_answer;
                break;
            case SecureVbanSender.STATUS_BUSY:
                message = R.string.microphone_secure_busy;
                break;
            case SecureVbanSender.STATUS_NO_OUTPUT:
                message = R.string.microphone_secure_no_output;
                break;
            default:
                return;
        }
        if (connected && !isFinishing() && micStatusesShown.add(status)) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }
    }

    private void stopConnection() {
        stopMicrophoneCapture();
        // A shared USB device goes back to the phone when the stream ends, however it ends
        stopUsbSharing(UsbShareTunnel.END_STREAM_ENDED);
        // Give the PC its cursor back before the connection goes away
        final boolean flushHostCursor = hostCursor.onStopping();

        if (connecting || connected) {
            connecting = connected = false;
            updatePipAutoEnter();

            controllerHandler.stop();

            // Update GameManager state to indicate we're no longer in game
            UiHelper.notifyStreamEnded(this);

            // Stop may take a few hundred ms to do some network I/O to tell
            // the server we're going away and clean up. Let it run in a separate
            // thread to keep things smooth for the UI. Inside moonlight-common,
            // we prevent another thread from starting a connection before and
            // during the process of stopping this one.
            new Thread() {
                public void run() {
                    if (flushHostCursor) {
                        // Vibepollo throws away input it hasn't handled yet when the session
                        // stops, so give the cursor toggle time to get there first
                        SystemClock.sleep(200);
                        hostCursor.onShowFlushed();
                    }
                    conn.stop();
                }
            }.start();

            // Quit the running app if requested
            if (controllerHandler.pendingApplicationQuit) {
                controllerHandler.pendingApplicationQuit = false;
                this.doQuit();
            }
        }
    }

    private void doQuit() {
        String host = Game.this.getIntent().getStringExtra(EXTRA_HOST);
        int port = Game.this.getIntent().getIntExtra(EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT);
        int httpsPort = Game.this.getIntent().getIntExtra(EXTRA_HTTPS_PORT, 0); // 0 is treated as unknown
        String uniqueId = Game.this.getIntent().getStringExtra(EXTRA_UNIQUEID);
        byte[] derCertData = Game.this.getIntent().getByteArrayExtra(EXTRA_SERVER_CERT);

        X509Certificate serverCert = null;
        try {
            if (derCertData != null) {
                serverCert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(derCertData));
            }
        } catch (CertificateException e) {
            e.printStackTrace();
        }

        ServerHelper.doQuit(this, new ComputerDetails.AddressTuple(host, port), httpsPort, serverCert, this.appName, uniqueId, null);
    }

    @Override
    public void stageFailed(final String stage, final int portFlags, final int errorCode) {
        // launchFailed() already explained why the stream can't start
        if (launchFailureShown) {
            return;
        }

        // Perform a connection test if the failure could be due to a blocked port
        // This does network I/O, so don't do it on the main thread.
        final int portTestResult = MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER, 443, portFlags);

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.dismiss();
                    spinner = null;
                }

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    LimeLog.severe(stage + " failed: " + errorCode);

                    // If video initialization failed and the surface is still valid, display extra information for the user
                    if (stage.contains("video") && streamView.getHolder().getSurface().isValid()) {
                        Toast.makeText(Game.this, getResources().getText(R.string.video_decoder_init_failed), Toast.LENGTH_LONG).show();
                    }

                    String dialogText = getResources().getString(R.string.conn_error_msg) + " " + stage +" (error "+errorCode+")";

                    if (portFlags != 0) {
                        dialogText += "\n\n" + getResources().getString(R.string.check_ports_msg) + "\n" +
                                MoonBridge.stringifyPortFlags(portFlags, "\n");
                    }

                    if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0)  {
                        dialogText += "\n\n" + getResources().getString(R.string.nettest_text_blocked);
                    }

                    Dialog.displayDialog(Game.this, getResources().getString(R.string.conn_error_title), dialogText, true);
                }
            }
        });
    }

    @Override
    public void connectionTerminated(final int errorCode) {
        // Perform a connection test if the failure could be due to a blocked port
        // This does network I/O, so don't do it on the main thread.
        final int portFlags = MoonBridge.getPortFlagsFromTerminationErrorCode(errorCode);
        final int portTestResult = MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER,443, portFlags);

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                // The link is gone, so a hidden PC cursor is shown at the next connection
                hostCursor.onConnectionLost(errorCode);

                // Let the display go to sleep now
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                // Stop processing controller input
                controllerHandler.stop();

                // Ungrab input
                setInputGrabState(false);

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    LimeLog.severe("Connection terminated: " + errorCode);
                    stopConnection();

                    // Display the error dialog if it was an unexpected termination.
                    // Otherwise, just finish the activity immediately.
                    if (errorCode != MoonBridge.ML_ERROR_GRACEFUL_TERMINATION) {
                        String message;

                        if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0) {
                            // If we got a blocked result, that supersedes any other error message
                            message = getResources().getString(R.string.nettest_text_blocked);
                        }
                        else {
                            switch (errorCode) {
                                case MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC:
                                    message = getResources().getString(R.string.no_video_received_error);
                                    break;

                                case MoonBridge.ML_ERROR_NO_VIDEO_FRAME:
                                    message = getResources().getString(R.string.no_frame_received_error);
                                    break;

                                case MoonBridge.ML_ERROR_UNEXPECTED_EARLY_TERMINATION:
                                case MoonBridge.ML_ERROR_PROTECTED_CONTENT:
                                    message = getResources().getString(R.string.early_termination_error);
                                    break;

                                case MoonBridge.ML_ERROR_FRAME_CONVERSION:
                                    message = getResources().getString(R.string.frame_conversion_error);
                                    break;

                                default:
                                    String errorCodeString;
                                    // We'll assume large errors are hex values
                                    if (Math.abs(errorCode) > 1000) {
                                        errorCodeString = Integer.toHexString(errorCode);
                                    }
                                    else {
                                        errorCodeString = Integer.toString(errorCode);
                                    }
                                    message = getResources().getString(R.string.conn_terminated_msg) + "\n\n" +
                                            getResources().getString(R.string.error_code_prefix) + " " + errorCodeString;
                                    break;
                            }
                        }

                        if (portFlags != 0) {
                            message += "\n\n" + getResources().getString(R.string.check_ports_msg) + "\n" +
                                    MoonBridge.stringifyPortFlags(portFlags, "\n");
                        }

                        Dialog.displayDialog(Game.this, getResources().getString(R.string.conn_terminated_title),
                                message, true);
                    }
                    else {
                        finish();
                    }
                }
            }
        });
    }

    @Override
    public void connectionStatusUpdate(final int connectionStatus) {
        // No on-screen warning: the library's loss rate counts PyroWave frames that arrived
        // with gaps as lost, and the stats overlay shows those separately
    }

    @Override
    public void connectionStarted() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.dismiss();
                    spinner = null;
                }

                connected = true;
                connecting = false;
                updatePipAutoEnter();

                // Hide the mouse cursor now after a short delay.
                // Doing it before dismissing the spinner seems to be undone
                // when the spinner gets displayed. On Android Q, even now
                // is too early to capture. We will delay a second to allow
                // the spinner to dismiss before capturing.
                Handler h = new Handler();
                h.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        setInputGrabState(true);
                    }
                }, 500);

                // Keep the display on
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                // Update GameManager state to indicate we're in game
                UiHelper.notifyStreamConnected(Game.this);

                hideSystemUi(1000);
                startMicrophoneCapture();
                startUsbSharing();

                // Show overlay menu hint toast
                showOverlayMenuHint();

                if (prefConfig.preventPacketLoss) {
                    keepAliveHandler.postDelayed(keepAlivePing, 1000);
                }

                if (prefConfig.smartClipboardSync) {
                    syncClipboardToHost(true);
                }

                // Hide the PC cursor for "Always", or put right one an earlier stream left hidden
                if (hostCursor.onStreamStarted(conn.resumedExistingSession())
                        == HostCursorController.RECONCILE_SHOWN) {
                    Toast.makeText(Game.this, R.string.host_cursor_reconciled, Toast.LENGTH_LONG).show();
                }
                overlayMenuView.setFixHostCursorShown(isFixHostCursorOffered());
            }
        });

        // Report this shortcut being used (off the main thread to prevent ANRs)
        ComputerDetails computer = new ComputerDetails();
        computer.name = pcName;
        computer.uuid = Game.this.getIntent().getStringExtra(EXTRA_PC_UUID);
        ShortcutHelper shortcutHelper = new ShortcutHelper(this);
        shortcutHelper.reportComputerShortcutUsed(computer);
        if (appName != null) {
            // This may be null if launched from the "Resume Session" PC context menu item
            shortcutHelper.reportGameLaunched(computer, app);
        }
    }

    @Override
    public void displayMessage(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(Game.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void launchFailed(final String message) {
        launchFailureShown = true;

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.dismiss();
                    spinner = null;
                }

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    LimeLog.severe("Launch failed: " + message);
                    Dialog.displayDialog(Game.this, getResources().getString(R.string.conn_error_title), message, true);
                }
            }
        });
    }

    @Override
    public void displayTransientMessage(final String message) {
        if (!prefConfig.disableWarnings) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(Game.this, message, Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    @Override
    public void rumble(short controllerNumber, short lowFreqMotor, short highFreqMotor) {
        LimeLog.info(String.format((Locale)null, "Rumble on gamepad %d: %04x %04x", controllerNumber, lowFreqMotor, highFreqMotor));

        if (controllerNumber == 0) {
            gameRumbleLow = lowFreqMotor;
            gameRumbleHigh = highFreqMotor;
            if (audioHapticsLow != 0) {
                // Audio haptics is also rumbling this controller; keep the stronger of the two
                lowFreqMotor = maxRumble(lowFreqMotor, audioHapticsLow);
            }
        }

        controllerHandler.handleRumble(controllerNumber, lowFreqMotor, highFreqMotor);
    }

    // Latest rumble for the first controller, from the game and from audio haptics
    private volatile short gameRumbleLow, gameRumbleHigh;
    private volatile short audioHapticsLow;

    // Audio haptics rumble for the first controller, combined with the game's own rumble
    private void audioHapticsRumble(short lowFreqMotor, short highFreqMotor) {
        audioHapticsLow = lowFreqMotor;
        controllerHandler.handleRumble((short) 0, maxRumble(lowFreqMotor, gameRumbleLow),
                maxRumble(highFreqMotor, gameRumbleHigh));
    }

    private static short maxRumble(short a, short b) {
        return (a & 0xFFFF) >= (b & 0xFFFF) ? a : b;
    }

    @Override
    public void rumbleTriggers(short controllerNumber, short leftTrigger, short rightTrigger) {
        LimeLog.info(String.format((Locale)null, "Rumble on gamepad triggers %d: %04x %04x", controllerNumber, leftTrigger, rightTrigger));

        controllerHandler.handleRumbleTriggers(controllerNumber, leftTrigger, rightTrigger);
    }

    @Override
    public void setHdrMode(boolean enabled, byte[] hdrMetadata) {
        LimeLog.info("Display HDR mode: " + (enabled ? "enabled" : "disabled"));
        decoderRenderer.setHdrMode(enabled, hdrMetadata);
    }

    @Override
    public void setMotionEventState(short controllerNumber, byte motionType, short reportRateHz) {
        controllerHandler.handleSetMotionEventState(controllerNumber, motionType, reportRateHz);
    }

    @Override
    public void setControllerLED(short controllerNumber, byte r, byte g, byte b) {
        controllerHandler.handleSetControllerLED(controllerNumber, r, g, b);
    }

    @Override
    public void setAdaptiveTriggers(short controllerNumber, byte eventFlags, byte typeLeft,
                                    byte typeRight, byte[] left, byte[] right) {
        controllerHandler.handleSetAdaptiveTriggers(controllerNumber, eventFlags, typeLeft, typeRight, left, right);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (!surfaceCreated) {
            throw new IllegalStateException("Surface changed before creation!");
        }

        if (!attemptedConnection) {
            attemptedConnection = true;

            // Update GameManager state to indicate we're "loading" while connecting
            UiHelper.notifyStreamConnecting(Game.this);

            // Measure the display's actual refresh rate first, now that its mode is set, so the
            // host can be asked for a frame rate that lines up with our vsyncs
            refreshMeter = DisplayRefreshMeter.measure(getWindowManager().getDefaultDisplay(),
                    refreshHz -> {
                        refreshMeter = null;
                        startConnection(refreshHz);
                    });
        }
    }

    private void startConnection(double measuredRefreshHz) {
        if (isFinishing() || conn == null) {
            return;
        }

        if (!manualRefreshRateX100 && prefConfig.warpFactor == 1) {
            double hostRate = DisplayRefreshMeter.streamMatchedRate(measuredRefreshHz, streamConfig.getRefreshRate());
            if (hostRate > 0) {
                streamConfig.setClientRefreshRateX100((int) Math.round(hostRate * 100));
                LimeLog.info(String.format(Locale.ROOT, "Asking the host for %.2f FPS", hostRate));
            }
        }

        // Show stream configuration to user, with the exact rate the host was asked for
        String hostRateText = "";
        if (streamConfig.getClientRefreshRateX100() > 0) {
            hostRateText = String.format(Locale.getDefault(), " (%.2fHz)", streamConfig.getClientRefreshRateX100() / 100.0);
        }
        String configMessage = String.format(Locale.getDefault(),
            "Streaming %dx%d @ %d FPS%s, %d Mbps, %s%s",
            prefConfig.width,
            prefConfig.height,
            streamConfig.getRefreshRate(),
            hostRateText + (prefConfig.warpFactor > 1 ? " (Warp x" + prefConfig.warpFactor + ")" : ""),
            prefConfig.bitrate / 1000,
            decoderRenderer.getRendererName(),
            prefConfig.enableHdr ? " HDR" : "");
        Toast.makeText(Game.this, configMessage, Toast.LENGTH_LONG).show();

        decoderRenderer.setRenderTarget(streamView.getHolder());
        AudioHaptics audioHaptics = prefConfig.audioHapticsOutputs != 0 ?
                new AudioHaptics(Game.this, prefConfig.audioHapticsOutputs,
                        prefConfig.audioHapticsIntensity, this::audioHapticsRumble) : null;
        conn.start(new AndroidAudioRenderer(Game.this, prefConfig.enableAudioFx, audioHaptics),
                decoderRenderer, Game.this);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        float desiredFrameRate;

        surfaceCreated = true;

        // Android will pick the lowest matching refresh rate for a given frame rate value, so we want
        // to report the true FPS value if refresh rate reduction is enabled. We also report the true
        // FPS value if there's no suitable matching refresh rate. In that case, Android could try to
        // select a lower refresh rate that avoids uneven pull-down (ex: 30 Hz for a 60 FPS stream on
        // a display that maxes out at 50 Hz).
        if (mayReduceRefreshRate() || desiredRefreshRate < prefConfig.fps) {
            desiredFrameRate = prefConfig.fps;
        }
        else {
            // Otherwise, we will pretend that our frame rate matches the refresh rate we picked in
            // prepareDisplayForRendering(). This will usually be the highest refresh rate that our
            // frame rate evenly divides into, which ensures the lowest possible display latency.
            desiredFrameRate = desiredRefreshRate;
        }

        // Tell the OS about our frame rate to allow it to adapt the display refresh rate appropriately
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // We want to change frame rate even if it's not seamless, since prepareDisplayForRendering()
            // will not set the display mode on S+ if it only differs by the refresh rate. It depends
            // on us to trigger the frame rate switch here.
            holder.getSurface().setFrameRate(desiredFrameRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS);
        }
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            holder.getSurface().setFrameRate(desiredFrameRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
        }

        // Disable producer throttling on the underlying surface for reduced latency
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            holder.getSurface().setProducerThrottlingEnabled(false);
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        if (!surfaceCreated) {
            throw new IllegalStateException("Surface destroyed before creation!");
        }

        if (refreshMeter != null) {
            // The connection hadn't started yet. It starts when the surface is back.
            refreshMeter.cancel();
            refreshMeter = null;
            attemptedConnection = false;
        }

        if (attemptedConnection) {
            // Let the decoder know immediately that the surface is gone
            decoderRenderer.prepareForStop();

            if (connected) {
                stopConnection();
            }
        }
    }

    @Override
    public void mouseMove(int deltaX, int deltaY) {
        advanceClientCursor(deltaX, deltaY);
        conn.sendMouseMove((short) deltaX, (short) deltaY);
    }

    @Override
    public void mouseButtonEvent(int buttonId, boolean down) {
        byte buttonIndex;

        switch (buttonId)
        {
        case EvdevListener.BUTTON_LEFT:
            buttonIndex = MouseButtonPacket.BUTTON_LEFT;
            break;
        case EvdevListener.BUTTON_MIDDLE:
            buttonIndex = MouseButtonPacket.BUTTON_MIDDLE;
            break;
        case EvdevListener.BUTTON_RIGHT:
            buttonIndex = MouseButtonPacket.BUTTON_RIGHT;
            break;
        case EvdevListener.BUTTON_X1:
            buttonIndex = MouseButtonPacket.BUTTON_X1;
            break;
        case EvdevListener.BUTTON_X2:
            buttonIndex = MouseButtonPacket.BUTTON_X2;
            break;
        default:
            LimeLog.warning("Unhandled button: "+buttonId);
            return;
        }

        if (down) {
            conn.sendMouseButtonDown(buttonIndex);
        }
        else {
            conn.sendMouseButtonUp(buttonIndex);
        }
    }

    @Override
    public void mouseVScroll(byte amount) {
        conn.sendMouseScroll(amount);
    }

    @Override
    public void mouseHScroll(byte amount) {
        conn.sendMouseHScroll(amount);
    }

    @Override
    public void keyboardEvent(boolean buttonDown, short keyCode) {
        short keyMap = keyboardTranslator.translate(keyCode, -1);
        if (keyMap != 0) {
            // handleSpecialKeys() takes the Android keycode
            if (handleSpecialKeys(keyCode, buttonDown)) {
                return;
            }

            if (buttonDown) {
                conn.sendKeyboardInput(keyMap, KeyboardPacket.KEY_DOWN, getModifierState(keyCode), (byte)0);
            }
            else {
                conn.sendKeyboardInput(keyMap, KeyboardPacket.KEY_UP, getModifierState(keyCode), (byte)0);
            }
        }
    }

    @Override
    public void onSystemUiVisibilityChange(int visibility) {
        // Don't do anything if we're not connected
        if (!connected) {
            return;
        }

        // This flag is set for all devices
        if ((visibility & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
            hideSystemUi(2000);
        }
        else if ((visibility & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0) {
            hideSystemUi(2000);
        }
    }

    @Override
    public void onPerfUpdate(final String text) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                performanceOverlayView.setText(text);
            }
        });
    }

    @Override
    public void onUsbPermissionPromptStarting() {
        // Disable PiP auto-enter while the USB permission prompt is on-screen. This prevents
        // us from entering PiP while the user is interacting with the OS permission dialog.
        suppressPipRefCount++;
        updatePipAutoEnter();
    }

    @Override
    public void onUsbPermissionPromptCompleted() {
        suppressPipRefCount--;
        updatePipAutoEnter();
    }

    @Override
    public boolean onKey(View view, int keyCode, KeyEvent keyEvent) {
        switch (keyEvent.getAction()) {
            case KeyEvent.ACTION_DOWN:
                return handleKeyDown(keyEvent);
            case KeyEvent.ACTION_UP:
                return handleKeyUp(keyEvent);
            case KeyEvent.ACTION_MULTIPLE:
                return handleKeyMultiple(keyEvent);
            default:
                return false;
        }
    }

    /**
     * Setup overlay menu and its listeners
     */
    private void setupOverlayMenu() {
        // Set up the overlay menu listener for select button hold detection
        controllerHandler.setOverlayMenuListener(new ControllerHandler.OverlayMenuListener() {
            @Override
            public void onOverlayMenuOpen() {
                // ControllerHandler let go of the controllers' buttons already
                runOnUiThread(() -> {
                    releaseKeysDownOnPc();
                    overlayMenuView.show();
                });
            }

            @Override
            public void onOverlayMenuCancel() {
                // Nothing to do - no progress indicator to hide
            }
        });

        // Set up menu action listener
        overlayMenuView.setMenuActionListener(new OverlayMenuView.MenuActionListener() {
            @Override
            public void onDisconnect() {
                leaveStream(() -> {
                    userInitiatedDisconnect = true;
                    stopConnection();
                    finish();
                });
            }

            @Override
            public void onQuitSession() {
                // Quitting closes the game on the host, losing anything unsaved, so ask first
                UiHelper.displayQuitConfirmationDialog(Game.this, () -> leaveStream(() -> {
                    userInitiatedDisconnect = true;
                    controllerHandler.pendingApplicationQuit = true;
                    stopConnection();
                    finish();
                }), null);
            }

            @Override
            public void onToggleStats() {
                prefConfig.enablePerfOverlay = !prefConfig.enablePerfOverlay;

                // Toggle performance overlay visibility
                if (performanceOverlayView.getVisibility() == View.VISIBLE) {
                    performanceOverlayView.setVisibility(View.GONE);
                } else {
                    performanceOverlayView.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onToggleMouseEmulation() {
                // Toggle mouse emulation mode for the primary controller
                controllerHandler.toggleMouseEmulationForController0();
            }

            @Override
            public void onShowKeyboard() {
                // Toggle Android soft keyboard
                toggleKeyboard();
            }

            @Override
            public void onSendGuideButton() {
                // Send Guide button press to the host
                sendGuideButton();
            }

            @Override
            public void onShowBrightness() {
                brightnessSliderView.showForController(() -> streamView.requestFocus());
            }

            @Override
            public void onCustomCommand(CustomCommand command) {
                if (command.getPostAction() == CustomCommand.POST_ACTION_CLOSE_MENU) {
                    overlayMenuView.closeMenu();
                    sendCustomKeyCommand(command, null);
                } else {
                    sendCustomKeyCommand(command, buildPostActionRunnable(command));
                }
            }

            @Override
            public void onMenuOpened() {
                enterMenuCursor();
            }

            @Override
            public void onMenuClosed() {
                exitMenuCursor();
            }

            @Override
            public void onSendKeys(short[] keys) {
                sendKeys(keys);
            }

            @Override
            public void onRotateScreen() {
                rotateScreen();
            }

            @Override
            public void onToggleOnscreenController() {
                toggleOnscreenController();
            }

            @Override
            public void onToggleFloatingButton() {
                setFloatingButtonShown(!floatingButtonShown);
            }

            @Override
            public void onTogglePanZoom() {
                togglePanZoomMode();
            }

            @Override
            public void onSelectMouseMode() {
                selectMouseMode();
            }

            @Override
            public void onToggleTouchSensitivity() {
                toggleTouchSensitivity();
            }

            @Override
            public void onUploadClipboard() {
                uploadClipboard();
            }

            @Override
            public void onFetchClipboard() {
                fetchClipboard();
            }

            @Override
            public void onShowServerCommands() {
                showServerCommands();
            }

            @Override
            public void onToggleFullKeyboard() {
                toggleFullKeyboard();
            }

            @Override
            public void onChangeBitrate() {
                showBitratePicker();
            }

            @Override
            public void onFixHostCursor() {
                if (hostCursor.onManualFix()) {
                    Toast.makeText(Game.this, R.string.host_cursor_fix_sent, Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public List<OverlayMenuView.UsbItem> usbDevices() {
                return usbShare.items();
            }

            @Override
            public void onUsbDevice(String key) {
                usbShare.choose(key);
            }

            @Override
            public boolean isToggleOn(int toggle) {
                switch (toggle) {
                    case OverlayMenuView.TOGGLE_STATS:
                        return performanceOverlayView.getVisibility() == View.VISIBLE;
                    case OverlayMenuView.TOGGLE_MOUSE_EMULATION:
                        return controllerHandler.isMouseEmulationActiveForController0();
                    case OverlayMenuView.TOGGLE_FULL_KEYBOARD:
                        return fullKeyboard != null && fullKeyboard.isKeyboardVisible();
                    case OverlayMenuView.TOGGLE_PAN_ZOOM:
                        return isPanZoomMode;
                    case OverlayMenuView.TOGGLE_TOUCH_SENSITIVITY:
                        return touchSensitivityEnabled;
                    case OverlayMenuView.TOGGLE_ONSCREEN_CONTROLLER:
                        return onscreenControllerShown;
                    case OverlayMenuView.TOGGLE_FLOATING_BUTTON:
                        return floatingButtonShown;
                    default:
                        return false;
                }
            }
        });
    }

    // Bitrate picker choices, in Mbps
    private static final int[] BITRATE_CHOICES_MBPS = {5, 10, 20, 30, 50, 80, 100, 150, 200, 300, 500};

    // Changes the bitrate mid-stream through the menu; made the first time the picker opens
    private BitrateChanger bitrateChanger;

    /**
     * Change the bitrate without reconnecting (Moonlight V+ feature, Vibepollo's /bitrate). The
     * host may clamp the choice to its own maximum, so the applied value is shown.
     */
    private void showBitratePicker() {
        if (bitrateChanger == null) {
            bitrateChanger = new BitrateChanger(prefConfig.bitrate,
                    kbps -> createHostHttp().setStreamBitrate(kbps),
                    task -> new Thread(task).start(),
                    new BitrateChanger.Listener() {
                        @Override
                        public void onChanged(int appliedKbps) {
                            showToastOnUiThread(getString(R.string.bitrate_changed, appliedKbps / 1000));
                        }

                        @Override
                        public void onFailed(Exception e) {
                            showToastOnUiThread(getString(R.string.bitrate_failed, e.getMessage()));
                        }
                    });
        }
        int currentBitrateKbps = bitrateChanger.getCurrentKbps();

        String[] labels = new String[BITRATE_CHOICES_MBPS.length];
        int checked = -1;
        for (int i = 0; i < BITRATE_CHOICES_MBPS.length; i++) {
            labels[i] = getString(R.string.bitrate_mbps, BITRATE_CHOICES_MBPS[i]);
            if (BITRATE_CHOICES_MBPS[i] * 1000 == currentBitrateKbps) {
                checked = i;
            }
        }

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.bitrate_dialog_title, currentBitrateKbps / 1000))
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    bitrateChanger.request(BITRATE_CHOICES_MBPS[which] * 1000);
                })
                .show();
    }

    /**
     * Artemide's Lite overlay look: one line, centered at the top, in a rounded pill.
     */
    private void styleLitePerformanceOverlay() {
        float density = getResources().getDisplayMetrics().density;

        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) performanceOverlayView.getLayoutParams();
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.setMargins(0, (int) (4 * density), 0, 0);
        performanceOverlayView.setLayoutParams(params);

        GradientDrawable background = new GradientDrawable();
        background.setColor(0x99000000);
        background.setCornerRadius(10 * density);
        performanceOverlayView.setBackground(background);

        int padH = (int) (8 * density);
        int padV = (int) (2 * density);
        performanceOverlayView.setPadding(padH, padV, padH, padV);
        performanceOverlayView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        performanceOverlayView.setGravity(Gravity.CENTER);
        performanceOverlayView.setSingleLine(true);
    }

    // Hides and shows the PC cursor for "Hide PC cursor", and remembers per PC what it hid
    private HostCursorController hostCursor;

    private final HostCursorController.Toggle hostCursorToggle = new HostCursorController.Toggle() {
        @Override
        public boolean isLinkUp() {
            // GeForce Experience has no such toggle, so the keys would only reach the game
            return connected && conn != null && !conn.isNvidiaServerSoftware();
        }

        @Override
        public void send() {
            // Ctrl+Alt+Shift+N, pressed and released in one go
            HostCursorController.pressToggleKeys((keyCode, keyDirection, modifiers) ->
                    conn.sendKeyboardInput(keyCode, keyDirection, modifiers, (byte) 0));
        }
    };

    private final HostCursorController.Scheduler hostCursorScheduler = new HostCursorController.Scheduler() {
        @Override
        public void postDelayed(Runnable task, long delayMs) {
            streamView.postDelayed(task, delayMs);
        }

        @Override
        public void cancel(Runnable task) {
            streamView.removeCallbacks(task);
        }
    };

    // Hide the PC cursor while a finger is down ("Hide PC cursor: While touching")
    private void updateHostCursorForTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                hostCursor.onFingerDown();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                hostCursor.onFingersUp();
                break;
        }
    }

    // "Fix PC cursor" is offered where hiding it is used, and where a cursor left hidden by an
    // earlier stream was just turned back on (that guess can be wrong if Vibepollo restarted)
    private boolean isFixHostCursorOffered() {
        return conn != null && !conn.isNvidiaServerSoftware() &&
                (prefConfig.hideCursorMode != PreferenceConfiguration.HIDE_CURSOR_NEVER ||
                        hostCursor.reconciledThisStream());
    }

    private static int virtualDisplayFromSetting(String mode) {
        switch (mode) {
            case "virtual":
                return StreamConfiguration.VIRTUAL_DISPLAY_ON;
            case "primary":
                return StreamConfiguration.VIRTUAL_DISPLAY_OFF;
            default:
                return StreamConfiguration.VIRTUAL_DISPLAY_HOST_DEFAULT;
        }
    }

    /**
     * A copy of the event in the stream view's parent's coordinates. Zoom gestures are tracked
     * there, since the stream view itself moves and scales. The caller recycles the copy.
     */
    private MotionEvent toParentCoordinates(View view, MotionEvent event) {
        MotionEvent parentEvent = MotionEvent.obtain(event);
        if (view == streamView) {
            Matrix toParent = new Matrix(streamView.getMatrix());
            toParent.postTranslate(streamView.getLeft(), streamView.getTop());
            parentEvent.transform(toParent);
        }
        return parentEvent;
    }

    private static float pinchSpan(MotionEvent event) {
        float dx = event.getX(0) - event.getX(1);
        float dy = event.getY(0) - event.getY(1);
        return (float) Math.hypot(dx, dy);
    }

    // Pinch-to-zoom anytime (from Moonlit Artemis)
    private static final float PINCH_START_FRACTION = 0.15f;
    private float pinchStartSpan;
    private boolean pinchActive;

    /**
     * Pinch-to-zoom without turning on Pan/Zoom mode (from Moonlit Artemis). Once two fingers
     * move apart or together by more than PINCH_START_FRACTION, the rest of that gesture zooms
     * and pans the stream instead of reaching the PC. Two-finger scrolls and taps keep the same
     * finger spacing, so they're unaffected. Returns true while a pinch has the gesture.
     */
    private boolean handlePinchAnytime(View view, MotionEvent event) {
        if (!prefConfig.pinchToZoom || mouseMode == MOUSE_MODE_MULTI_TOUCH) {
            return false;
        }

        int action = event.getActionMasked();
        MotionEvent parentEvent = toParentCoordinates(view, event);
        try {
            if (pinchActive) {
                panZoomHandler.handleTouchEvent(parentEvent);
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    pinchActive = false;
                    pinchStartSpan = 0;
                }
                return true;
            }

            if (action == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() == 2) {
                pinchStartSpan = pinchSpan(parentEvent);
            }
            else if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 2 && pinchStartSpan > 0) {
                float change = Math.abs(pinchSpan(parentEvent) - pinchStartSpan);
                if (change > pinchStartSpan * PINCH_START_FRACTION) {
                    // It's a pinch: let go of anything the fingers were doing on the PC
                    pinchActive = true;
                    for (TouchContext touchContext : touchContextMap) {
                        touchContext.cancelTouch();
                    }
                    panZoomHandler.handleTouchEvent(parentEvent);
                    return true;
                }
            }
            else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
                    (action == MotionEvent.ACTION_POINTER_UP && event.getPointerCount() <= 2)) {
                pinchStartSpan = 0;
            }
            return false;
        } finally {
            parentEvent.recycle();
        }
    }

    private void togglePanZoomMode() {
        isPanZoomMode = !isPanZoomMode;

        // Release anything a finger on the stream holds down, a touch on the PC included
        cancelTouches();

        Toast.makeText(this, isPanZoomMode ? R.string.pan_zoom_mode_enabled : R.string.pan_zoom_mode_disabled,
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Rebuild the touch contexts for one of Artemide's touch modes (MOUSE_MODE_*).
     */
    private void applyMouseMode(int mode) {
        // A finger held on the stream lets go of its touch on the PC. The touch contexts below
        // let go of what they hold down.
        cancelMultiTouch();
        mouseMode = mode;

        // The trackpad modes move the cursor relative to the finger; the others place it under it
        prefConfig.touchscreenTrackpad = mode == MOUSE_MODE_TRACKPAD_NATURAL || mode == MOUSE_MODE_TRACKPAD_GAMING;
        int sensitivity = touchSensitivityEnabled ? prefConfig.touchSensitivity : 100;

        for (int i = 0; i < touchContextMap.length; i++) {
            if (touchContextMap[i] != null) {
                touchContextMap[i].cancelTouch();
            }

            switch (mode) {
                case MOUSE_MODE_TRACKPAD_NATURAL:
                    touchContextMap[i] = new TrackpadContext(conn, i, false, sensitivity, sensitivity);
                    break;
                case MOUSE_MODE_TRACKPAD_GAMING:
                    touchContextMap[i] = new RelativeTouchContext(conn, i,
                            REFERENCE_HORIZ_RES, REFERENCE_VERT_RES,
                            streamView, prefConfig, sensitivity);
                    break;
                case MOUSE_MODE_DIRECT_TOUCH_SWAPPED:
                    touchContextMap[i] = new AbsoluteTouchContext(conn, i, streamView, true);
                    break;
                default:
                    // Multi-touch falls back to direct touch when the host can't take touch events,
                    // and "disabled" keeps contexts so cancelTouch() calls stay safe
                    touchContextMap[i] = new AbsoluteTouchContext(conn, i, streamView);
                    break;
            }
        }

        // Changing the touch mode always leaves pan/zoom mode (as in Artemide)
        isPanZoomMode = false;
    }

    private void selectMouseMode() {
        String[] modes = {
                getString(R.string.mouse_mode_multi_touch),
                getString(R.string.mouse_mode_absolute_touch),
                getString(R.string.mouse_mode_track_pad_natural),
                getString(R.string.mouse_mode_track_pad_gaming),
                getString(R.string.mouse_mode_disabled),
                getString(R.string.mouse_mode_absolute_touch_swapped),
        };

        new AlertDialog.Builder(this)
                .setTitle(R.string.mouse_mode_title)
                .setSingleChoiceItems(modes, mouseMode, (dialog, which) -> {
                    applyMouseMode(which);
                    dialog.dismiss();
                })
                .show();
    }

    private void toggleTouchSensitivity() {
        touchSensitivityEnabled = !touchSensitivityEnabled;
        applyMouseMode(mouseMode);

        Toast.makeText(this, touchSensitivityEnabled ?
                getString(R.string.touch_sensitivity_on, prefConfig.touchSensitivity) :
                getString(R.string.touch_sensitivity_off), Toast.LENGTH_SHORT).show();
    }

    /**
     * Connection to the host's HTTPS API for clipboard and server commands, built from the
     * same intent extras as doQuit().
     */
    private NvHTTP createHostHttp() throws java.io.IOException, CertificateException {
        String host = getIntent().getStringExtra(EXTRA_HOST);
        int port = getIntent().getIntExtra(EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT);
        int httpsPort = getIntent().getIntExtra(EXTRA_HTTPS_PORT, 0); // 0 is treated as unknown
        String uniqueId = getIntent().getStringExtra(EXTRA_UNIQUEID);
        byte[] derCertData = getIntent().getByteArrayExtra(EXTRA_SERVER_CERT);

        X509Certificate serverCert = null;
        if (derCertData != null) {
            serverCert = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(derCertData));
        }

        return new NvHTTP(new ComputerDetails.AddressTuple(host, port), httpsPort, uniqueId,
                serverCert, PlatformBinding.getCryptoProvider(this));
    }

    private void showToastOnUiThread(String message) {
        runOnUiThread(() -> Toast.makeText(Game.this, message, Toast.LENGTH_SHORT).show());
    }

    private void uploadClipboard() {
        syncClipboardToHost(false);
    }

    private void fetchClipboard() {
        syncClipboardFromHost(false);
    }

    // Automatic syncs only show messages when the "Show clipboard sync messages" setting asks
    private void clipboardToast(boolean automatic, String message) {
        if (!automatic || prefConfig.smartClipboardSyncToast) {
            showToastOnUiThread(message);
        }
    }

    /**
     * Send this device's clipboard text to the host (Apollo/Vibepollo; from Artemide). Automatic
     * sync skips text that was just synced, so the two clipboards don't bounce it back and forth.
     */
    private void syncClipboardToHost(boolean automatic) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = clipboard.getPrimaryClip();
        CharSequence text = clip != null && clip.getItemCount() > 0 ? clip.getItemAt(0).coerceToText(this) : null;
        if (text == null || text.length() == 0) {
            if (!automatic) {
                Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show();
            }
            return;
        }

        String content = text.toString();
        if (automatic && content.equals(lastSyncedClipboard)) {
            return;
        }

        new Thread(() -> {
            try {
                createHostHttp().sendClipboard(content);
                lastSyncedClipboard = content;
                clipboardToast(automatic, getString(R.string.clipboard_sent));
            } catch (Exception e) {
                clipboardToast(automatic, getString(R.string.clipboard_failed, e.getMessage()));
            }
        }).start();
    }

    private void syncClipboardFromHost(boolean automatic) {
        syncClipboardFromHost(automatic, null);
    }

    /**
     * Copy the host's clipboard text to this device (Apollo/Vibepollo; from Artemide), then run
     * {@code then} on the UI thread whether or not that worked.
     */
    private void syncClipboardFromHost(boolean automatic, Runnable then) {
        new Thread(() -> {
            try {
                String content = createHostHttp().getClipboard();
                if (automatic && (content == null || content.isEmpty() || content.equals(lastSyncedClipboard))) {
                    return;
                }
                lastSyncedClipboard = content;

                runOnUiThread(() -> {
                    ClipData clip = ClipData.newPlainText(getString(R.string.app_label), content);
                    if (prefConfig.hideClipboardContent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        // ClipDescription.EXTRA_IS_SENSITIVE: Android hides the preview of the copied text
                        android.os.PersistableBundle extras = new android.os.PersistableBundle();
                        extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                        clip.getDescription().setExtras(extras);
                    }
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(clip);
                    clipboardToast(automatic, getString(R.string.clipboard_received));
                });
            } catch (Exception e) {
                clipboardToast(automatic, getString(R.string.clipboard_failed, e.getMessage()));
            } finally {
                if (then != null) {
                    runOnUiThread(then);
                }
            }
        }).start();
    }

    // How leaveStream() copies the PC's clipboard, running the Runnable on the UI thread after
    interface HostClipboardCopy {
        void copyThen(Runnable then);
    }

    // For tests: a copy that doesn't use the network
    HostClipboardCopy hostClipboardCopy = then -> syncClipboardFromHost(true, then);

    /**
     * Leaving from the menu ends the stream at once, and the host only answers clipboard requests
     * during a stream, so with automatic sync on, copy the PC's clipboard first.
     */
    private void leaveStream(Runnable stop) {
        if (connected && prefConfig.smartClipboardSync) {
            // Leave after the copy, or after 2 seconds if the host is slow to answer, but only once
            java.util.concurrent.atomic.AtomicBoolean stopped = new java.util.concurrent.atomic.AtomicBoolean();
            Runnable stopOnce = () -> {
                if (stopped.compareAndSet(false, true)) {
                    stop.run();
                }
            };
            streamView.postDelayed(stopOnce, 2000);
            hostClipboardCopy.copyThen(stopOnce);
        }
        else {
            stop.run();
        }
    }

    // On-screen full keyboard (from Artemide), created the first time it's shown
    private void toggleFullKeyboard() {
        if (fullKeyboard == null) {
            fullKeyboard = new KeyBoardLayoutController((FrameLayout) streamView.getParent(), this, prefConfig,
                    this::sendFullKeyboardKey);
            fullKeyboard.refreshLayout();
            fullKeyboard.show();
        }
        else {
            fullKeyboard.toggleVisibility();
        }
    }

    /**
     * Send a key from the on-screen full keyboard straight to the host as keyboard input. Unlike
     * handleKeyDown(), it never treats the key as a gamepad button or a Moonlight shortcut.
     */
    private void sendFullKeyboardKey(KeyEvent event) {
        if (!connected || conn == null) {
            return;
        }

        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        int modifier;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
                modifier = KeyboardPacket.MODIFIER_SHIFT;
                break;
            case KeyEvent.KEYCODE_CTRL_LEFT:
            case KeyEvent.KEYCODE_CTRL_RIGHT:
                modifier = KeyboardPacket.MODIFIER_CTRL;
                break;
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
                modifier = KeyboardPacket.MODIFIER_ALT;
                break;
            case KeyEvent.KEYCODE_META_LEFT:
            case KeyEvent.KEYCODE_META_RIGHT:
                modifier = KeyboardPacket.MODIFIER_META;
                break;
            default:
                modifier = 0;
                break;
        }

        if (down) {
            fullKeyboardModifiers |= modifier;
        }
        else {
            fullKeyboardModifiers &= ~modifier;
        }

        short translated = keyboardTranslator.translate(event.getKeyCode(), -1);
        if (translated != 0) {
            conn.sendKeyboardInput(translated, down ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP,
                    (byte) fullKeyboardModifiers, (byte) 0);
        }
    }

    // List the host's server commands and run the one picked (Apollo/Vibepollo; from Artemide)
    private void showServerCommands() {
        new Thread(() -> {
            List<String> commands;
            try {
                commands = createHostHttp().getServerCommands();
            } catch (Exception e) {
                showToastOnUiThread(getString(R.string.server_commands_failed, e.getMessage()));
                return;
            }

            runOnUiThread(() -> {
                // The host can answer after Game is gone, destroyed or finishing
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                if (commands.isEmpty()) {
                    new AlertDialog.Builder(Game.this)
                            .setTitle(R.string.server_commands_title)
                            .setMessage(R.string.server_commands_none)
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                    return;
                }

                new AlertDialog.Builder(Game.this)
                        .setTitle(R.string.server_commands_title)
                        .setItems(commands.toArray(new String[0]), (dialog, which) -> {
                            if (conn.sendExecServerCmd(which)) {
                                Toast.makeText(Game.this, getString(R.string.server_command_sent, commands.get(which)),
                                        Toast.LENGTH_SHORT).show();
                            }
                            else {
                                Toast.makeText(Game.this, R.string.server_command_unsupported, Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        }).start();
    }

    // The menu header's picture: the game's box art from the app list's cache, or the Starwire
    // tile for Desktop and games without art (as on the game screen)
    private android.graphics.drawable.Drawable menuCover(String pcUuid, int appId, String appName) {
        if (pcUuid == null || com.limelight.ui.AppIcons.useIcon(this, appName)) {
            return com.limelight.ui.AppIcons.tile(this, appName);
        }
        java.io.File file = com.limelight.utils.CacheHelper.openPath(false, getCacheDir(), "boxart", pcUuid, appId + ".png");
        if (file.exists()) {
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(file.getPath(), options);
            // The host's plain default image (GFE sizes) counts as no art
            boolean placeholder = (options.outWidth == 628 && options.outHeight == 888)
                    || (options.outWidth == 130 && options.outHeight == 180);
            if (!placeholder && options.outWidth > 0) {
                // Small enough for the 42dp header
                options.inJustDecodeBounds = false;
                options.inSampleSize = Math.max(1, options.outWidth / 128);
                android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(file.getPath(), options);
                if (bitmap != null) {
                    return new android.graphics.drawable.BitmapDrawable(getResources(), bitmap);
                }
            }
        }
        return com.limelight.ui.AppIcons.tile(this, appName);
    }

    // The floating button's tap and "Back opens the menu"
    private void toggleOverlayMenu() {
        if (overlayMenuView.getVisibility() == View.VISIBLE) {
            overlayMenuView.closeMenu();
        }
        else {
            openOverlayMenu();
        }
    }

    // The open menu takes every key and controller event, so a button or key let go of while it's
    // open would stay held on the PC until it's pressed again. Let go of them all first, as
    // holding the controller's menu button does for controllers. Every touch and button that
    // opens the menu comes here, except that hold and a TV remote's Back, which ControllerHandler
    // runs: their onOverlayMenuOpen lets go of the keys.
    private void openOverlayMenu() {
        if (controllerHandler != null) {
            controllerHandler.releaseAllControllerInput();
        }
        releaseKeysDownOnPc();
        overlayMenuView.show();
    }

    private void releaseKeysDownOnPc() {
        for (int i = 0; i < keysDownOnPc.size(); i++) {
            conn.sendKeyboardInput((short) keysDownOnPc.keyAt(i), KeyboardPacket.KEY_UP, (byte) 0,
                    (byte) keysDownOnPc.valueAt(i));
        }
        keysDownOnPc.clear();

        // Their key ups go to the menu too, so forget the modifiers, as when the window loses focus
        modifierFlags = 0;
    }

    // The system's Back (the navigation bar's button or the back gesture) when nothing else took
    // it. "Back opens the menu" makes it open the stream menu, as the floating button does,
    // instead of leaving the stream (idea from Artemis by Yukino Song, via Artemide). The open
    // menu takes Back itself to close. A mouse's Back is a right-click and a controller's buttons
    // go to the game, so neither gets here; a TV remote's Back is ControllerHandler's. Android
    // only calls this while Game opts out of predictive Back in the manifest.
    @Override
    public void onBackPressed() {
        if (prefConfig != null && prefConfig.backOpensMenu && overlayMenuView != null) {
            // The brightness slider the left edge swipe opened closes first, as a touch on the
            // stream closes it. Opened from the menu, the slider takes Back itself.
            if (brightnessSliderView != null && brightnessSliderView.isShowing()) {
                brightnessSliderView.hide();
                return;
            }
            toggleOverlayMenu();
            return;
        }
        super.onBackPressed();
    }

    // The menu shows a software cursor while a captured mouse has nowhere else to point:
    // input grabbed, system cursor hidden, capture still held. Checked by GameRulesTest.
    static boolean menuShouldUseSoftwareCursor(boolean grabbedInput, boolean cursorVisible,
                                             boolean pointerCaptureHeld) {
        return grabbedInput && !cursorVisible && pointerCaptureHeld;
    }

    // The stream cursor is a drawn sprite shown only while the pointer is captured
    // with the system cursor hidden; the menu's own cursor takes over while the
    // sheet is up. Checked by GameRulesTest.
    static boolean clientCursorShouldShow(boolean settingEnabled, boolean grabbedInput,
            boolean cursorVisible, boolean pointerCaptureHeld, boolean menuCursorActive) {
        return settingEnabled && grabbedInput && !cursorVisible && pointerCaptureHeld && !menuCursorActive;
    }

    // The normalised position a delta moves the cursor to in remote desktop mouse mode,
    // clamped to the stream. The host is sent this same value, so the drawn cursor
    // reading it can't drift from the host's. Checked by GameRulesTest.
    static float mousePositionAfterDelta(float position, float delta, int referenceSize) {
        if (referenceSize <= 1) {
            return position;
        }
        return Math.max(0, Math.min(position + delta / referenceSize, 1));
    }

    // Where a normalised position on the stream lands in the container, with the view
    // scaled about its top-left corner as pan/zoom leaves it. Checked by GameRulesTest.
    static float cursorPositionInContainer(float viewPosition, float normalisedPosition,
                                           int viewSize, float viewScale) {
        return viewPosition + normalisedPosition * viewSize * viewScale;
    }

    // The mouse keeps its pointer capture while the overlay menu is up: releasing it and
    // asking for it back breaks the input pipeline on Samsung's Android 10 stack. Instead
    // the menu shows a software cursor that the captured deltas move, and turns button
    // presses into touches where it points.
    private void enterMenuCursor() {
        boolean takeOver = menuShouldUseSoftwareCursor(grabbedInput, cursorVisible,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && streamView.hasPointerCapture());
        if (!takeOver) {
            return;
        }
        if (menuCursorView == null) {
            FrameLayout container = (FrameLayout) streamView.getParent();
            menuCursorView = new ImageView(this);
            menuCursorView.setImageResource(R.drawable.ic_menu_cursor);
            // The sheet draws at 12dp elevation; without its own elevation the cursor
            // renders underneath it
            menuCursorView.setElevation(10000 * getResources().getDisplayMetrics().density);
            menuCursorView.setVisibility(View.GONE);
            int cursorSize = (int) (24 * getResources().getDisplayMetrics().density);
            container.addView(menuCursorView, new FrameLayout.LayoutParams(cursorSize, cursorSize));
        }
        menuCursorButtonState = 0;
        menuSoftwareCursor = true;
        refreshClientCursor();
        if (!streamView.hasFocus()) {
            streamView.requestFocus();
        }
        // The sheet may not have been laid out yet, so place the cursor at its centre
        // once positions are known rather than guessing
        menuCursorView.post(() -> {
            int[] sheetPos = new int[2];
            int[] containerPos = new int[2];
            overlayMenuView.getLocationOnScreen(sheetPos);
            ((View) menuCursorView.getParent()).getLocationOnScreen(containerPos);
            menuCursorX = sheetPos[0] - containerPos[0] + overlayMenuView.getWidth() / 2f;
            menuCursorY = sheetPos[1] - containerPos[1] + overlayMenuView.getHeight() / 2f;
            moveMenuCursorView();
            menuCursorView.setVisibility(View.VISIBLE);
        });
    }

    private void exitMenuCursor() {
        if (menuSoftwareCursor) {
            menuSoftwareCursor = false;
            menuCursorView.setVisibility(View.GONE);
            refreshClientCursor();
        }
    }

    // The captured mouse's deltas move the software cursor; its button presses become
    // touches where the cursor points, so the sheet clicks like under a real pointer.
    private boolean handleMenuCursorEvent(MotionEvent event) {
        menuCursorX += inputCaptureProvider.getRelativeAxisX(event);
        menuCursorY += inputCaptureProvider.getRelativeAxisY(event);
        moveMenuCursorView();

        if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            // Point the wheel event at the cursor so the sheet's scroll views take it
            MotionEvent scroll = MotionEvent.obtain(event);
            scroll.offsetLocation(menuCursorX - event.getX(), menuCursorY - event.getY());
            scroll.setSource(InputDevice.SOURCE_MOUSE);
            ((View) menuCursorView.getParent()).dispatchGenericMotionEvent(scroll);
            scroll.recycle();
            return true;
        }

        int buttons = event.getButtonState();
        int changed = buttons ^ menuCursorButtonState;
        menuCursorButtonState = buttons;
        lastButtonState = buttons;
        if ((changed & MotionEvent.BUTTON_PRIMARY) != 0) {
            boolean pressed = (buttons & MotionEvent.BUTTON_PRIMARY) != 0;
            if (pressed) {
                menuCursorPressOutside = !isMenuCursorOverSheet();
                if (menuCursorPressOutside) {
                    // Like a dialog, a press off the sheet dismisses it
                    overlayMenuView.closeMenu();
                    return true;
                }
            }
            else if (menuCursorPressOutside) {
                menuCursorPressOutside = false;
                return true;
            }
            dispatchMenuTouch(pressed ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP);
        }
        else if ((buttons & MotionEvent.BUTTON_PRIMARY) != 0) {
            // The button is held, so the sheet's scroll area follows the drag
            dispatchMenuTouch(MotionEvent.ACTION_MOVE);
        }
        return true;
    }

    private boolean isMenuCursorOverSheet() {
        int[] sheetPos = new int[2];
        int[] containerPos = new int[2];
        overlayMenuView.getLocationOnScreen(sheetPos);
        ((View) menuCursorView.getParent()).getLocationOnScreen(containerPos);
        float sheetX = sheetPos[0] - containerPos[0];
        float sheetY = sheetPos[1] - containerPos[1];
        return menuCursorX >= sheetX && menuCursorX <= sheetX + overlayMenuView.getWidth() &&
                menuCursorY >= sheetY && menuCursorY <= sheetY + overlayMenuView.getHeight();
    }

    private void moveMenuCursorView() {
        View container = (View) menuCursorView.getParent();
        menuCursorX = Math.max(0, Math.min(menuCursorX, container.getWidth()));
        menuCursorY = Math.max(0, Math.min(menuCursorY, container.getHeight()));
        menuCursorView.setTranslationX(menuCursorX - menuCursorView.getWidth() * CURSOR_TIP_X);
        menuCursorView.setTranslationY(menuCursorY - menuCursorView.getHeight() * CURSOR_TIP_Y);
    }

    private void dispatchMenuTouch(int action) {
        FrameLayout container = (FrameLayout) menuCursorView.getParent();
        long now = SystemClock.uptimeMillis();
        MotionEvent touch = MotionEvent.obtain(now, now, action, menuCursorX, menuCursorY, 0);
        touch.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        container.dispatchTouchEvent(touch);
        touch.recycle();
    }

    // Called whenever capture, cursor freedom, the menu cursor, or the stream
    // itself changes; position updates no-op while it is hidden.
    private void refreshClientCursor() {
        clientCursorOn = clientCursorShouldShow(prefConfig.showClientCursor, grabbedInput, cursorVisible,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && streamView != null && streamView.hasPointerCapture(),
                menuSoftwareCursor);
        if (!clientCursorOn) {
            if (clientCursorView != null) {
                clientCursorView.setVisibility(View.GONE);
            }
            return;
        }
        if (clientCursorView == null) {
            FrameLayout container = (FrameLayout) streamView.getParent();
            clientCursorView = new ImageView(this);
            clientCursorView.setImageResource(R.drawable.ic_menu_cursor);
            clientCursorView.setVisibility(View.GONE);
            int cursorSize = (int) (24 * getResources().getDisplayMetrics().density);
            container.addView(clientCursorView, new FrameLayout.LayoutParams(cursorSize, cursorSize));
            // Seed once at the centre, matching where the native virtual cursor
            // starts; later shows keep the last position so it stays with the host cursor
            clientCursorView.post(() -> {
                View parent = (View) clientCursorView.getParent();
                clientCursorX = parent.getWidth() / 2f;
                clientCursorY = parent.getHeight() / 2f;
                clampAndMoveClientCursor();
                if (clientCursorOn) {
                    clientCursorView.setVisibility(View.VISIBLE);
                }
            });
        }
        else {
            clientCursorView.setVisibility(View.VISIBLE);
        }
    }

    // The captured mouse's deltas move the drawn cursor, in container pixels.
    private void advanceClientCursor(float deltaX, float deltaY) {
        if (!clientCursorOn || clientCursorView == null) {
            return;
        }
        clientCursorX += deltaX;
        clientCursorY += deltaY;
        clampAndMoveClientCursor();
    }

    // In remote desktop mouse mode the host cursor is placed absolutely: the position is
    // accumulated here and sent with every move, and the drawn cursor reads the same
    // value, so the two can never drift apart.
    private void sendMouseDeltaAsPosition(float deltaX, float deltaY, int referenceWidth, int referenceHeight) {
        if (referenceWidth <= 1 || referenceHeight <= 1) {
            return;
        }
        absMousePosX = mousePositionAfterDelta(absMousePosX, deltaX, referenceWidth);
        absMousePosY = mousePositionAfterDelta(absMousePosY, deltaY, referenceHeight);
        conn.sendMousePosition((short) (absMousePosX * (referenceWidth - 1)),
                (short) (absMousePosY * (referenceHeight - 1)),
                (short) referenceWidth, (short) referenceHeight);
        syncClientCursorToMousePosition();
    }

    // Absolute input reports a position in its own reference frame. Remember it as where
    // the host's cursor now is, so later relative deltas accumulate from the truth.
    private void setAbsMousePosition(float x, float y, float referenceWidth, float referenceHeight) {
        if (referenceWidth <= 0 || referenceHeight <= 0) {
            return;
        }
        absMousePosX = Math.max(0, Math.min(x / referenceWidth, 1));
        absMousePosY = Math.max(0, Math.min(y / referenceHeight, 1));
        syncClientCursorToMousePosition();
    }

    // The video fills the stream view, so a normalised position lands proportionally
    // across it; pan/zoom scales the view about its top-left corner, so the position
    // scales with it, and the view may sit inside its container with a border around it.
    private void syncClientCursorToMousePosition() {
        if (!clientCursorOn || clientCursorView == null) {
            return;
        }
        clientCursorX = cursorPositionInContainer(streamView.getX(), absMousePosX,
                streamView.getWidth(), streamView.getScaleX());
        clientCursorY = cursorPositionInContainer(streamView.getY(), absMousePosY,
                streamView.getHeight(), streamView.getScaleY());
        clampAndMoveClientCursor();
    }

    private void clampAndMoveClientCursor() {
        View container = (View) clientCursorView.getParent();
        if (container == null) {
            return;
        }
        clientCursorX = Math.max(0, Math.min(clientCursorX, container.getWidth()));
        clientCursorY = Math.max(0, Math.min(clientCursorY, container.getHeight()));
        clientCursorView.setTranslationX(clientCursorX - clientCursorView.getWidth() * CURSOR_TIP_X);
        clientCursorView.setTranslationY(clientCursorY - clientCursorView.getHeight() * CURSOR_TIP_Y);
    }

    private void setFloatingButtonShown(boolean shown) {
        floatingButtonShown = shown;
        floatingMenuButton.setVisibility(shown && !isHidingOverlays ? View.VISIBLE : View.GONE);
        if (shown) {
            // The screen may have turned or been resized while the button was hidden
            floatingButton.placeOnNextLayout();
        }
    }

    private void toggleOnscreenController() {
        if (virtualController == null) {
            virtualController = new VirtualController(controllerHandler,
                    (FrameLayout)streamView.getParent(),
                    this);
            virtualController.refreshLayout();
            controllerHandler.setControllerInputListener(virtualController);
            onscreenControllerShown = false;
        }

        onscreenControllerShown = !onscreenControllerShown;
        if (onscreenControllerShown) {
            virtualController.show();
        }
        else {
            virtualController.hide();
        }
    }

    private void rotateScreen() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
        }
        else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
        }
    }

    private static byte getModifierForKey(short key) {
        switch (key) {
            case OverlayMenuView.VK_LSHIFT:
                return KeyboardPacket.MODIFIER_SHIFT;
            case OverlayMenuView.VK_LCONTROL:
                return KeyboardPacket.MODIFIER_CTRL;
            case OverlayMenuView.VK_LMENU:
                return KeyboardPacket.MODIFIER_ALT;
            case OverlayMenuView.VK_LWIN:
                return KeyboardPacket.MODIFIER_META;
            default:
                return 0;
        }
    }

    /**
     * Press a key combination in order, then release it in reverse order (from Artemide).
     * Each key after a modifier is sent with that modifier's flag set.
     */
    private void sendKeys(short[] keys) {
        final byte[] modifiers = {0};

        for (short key : keys) {
            conn.sendKeyboardInput(key, KeyboardPacket.KEY_DOWN, modifiers[0], (byte) 0);
            modifiers[0] |= getModifierForKey(key);
        }

        new Handler().postDelayed(() -> {
            for (int i = keys.length - 1; i >= 0; i--) {
                modifiers[0] &= (byte) ~getModifierForKey(keys[i]);
                conn.sendKeyboardInput(keys[i], KeyboardPacket.KEY_UP, modifiers[0], (byte) 0);
            }
        }, 25);
    }

    /**
     * Show a toast hint about how to open the overlay menu
     */
    private void showOverlayMenuHint() {
        // Get the trigger button name
        int buttonNameResId;
        switch (prefConfig.overlayTriggerButton) {
            case "select":
                buttonNameResId = R.string.overlay_trigger_select;
                break;
            case "start":
                buttonNameResId = R.string.overlay_trigger_start;
                break;
            case "guide":
                buttonNameResId = R.string.overlay_trigger_guide;
                break;
            case "lb_rb":
                buttonNameResId = R.string.overlay_trigger_lb_rb;
                break;
            default:
                buttonNameResId = R.string.overlay_trigger_select;
                break;
        }
        String buttonName = getString(buttonNameResId);

        // Show the toast
        String message = getString(R.string.overlay_menu_hint, buttonName);
        Toast.makeText(this, Html.fromHtml(message), Toast.LENGTH_LONG).show();
    }

    private Runnable buildPostActionRunnable(CustomCommand command) {
        switch (command.getPostAction()) {
            case CustomCommand.POST_ACTION_CLOSE_MENU:
                return () -> overlayMenuView.closeMenu();
            case CustomCommand.POST_ACTION_DISCONNECT:
                return () -> {
                    stopConnection();
                    finish();
                };
            case CustomCommand.POST_ACTION_QUIT:
                return () -> {
                    controllerHandler.pendingApplicationQuit = true;
                    stopConnection();
                    finish();
                };
            case CustomCommand.POST_ACTION_SLEEP:
                return () -> {
                    android.app.admin.DevicePolicyManager dpm =
                        (android.app.admin.DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
                    android.content.ComponentName adminComponent =
                        new android.content.ComponentName(this, SleepDeviceAdmin.class);
                    if (dpm.isAdminActive(adminComponent)) {
                        dpm.lockNow();
                    } else {
                        Intent intent = new Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                        intent.putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent);
                        intent.putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            getString(R.string.sleep_admin_explanation));
                        startActivity(intent);
                    }
                };
            default:
                return null;
        }
    }

    /**
     * Send a custom key command to the server
     */
    private void sendCustomKeyCommand(CustomCommand command, Runnable onComplete) {
        CustomCommand.KeyCombination keyCombination = command.getKeyCombination();

        // Windows virtual key codes for modifier keys
        final short VK_CONTROL = 0x11;
        final short VK_MENU = 0x12;    // Alt key
        final short VK_SHIFT = 0x10;
        final short VK_LWIN = 0x5B;    // Windows/Meta key

        // Build modifier flags
        byte modifierFlags = 0;
        if (keyCombination.isCtrl()) {
            modifierFlags |= KeyboardPacket.MODIFIER_CTRL;
        }
        if (keyCombination.isAlt()) {
            modifierFlags |= KeyboardPacket.MODIFIER_ALT;
        }
        if (keyCombination.isShift()) {
            modifierFlags |= KeyboardPacket.MODIFIER_SHIFT;
        }
        if (keyCombination.isMeta()) {
            modifierFlags |= KeyboardPacket.MODIFIER_META;
        }

        // Translate Android key code to Windows VK code format
        final short translatedKeyCode = keyboardTranslator.translate(keyCombination.getKeyCode(), -1);
        final byte finalModifiers = modifierFlags;

        // Skip if translation failed
        if (translatedKeyCode == 0) {
            return;
        }

        Handler handler = new Handler();

        // Step 1: Send modifier keys DOWN first (to mimic human key press)
        if (keyCombination.isCtrl()) {
            conn.sendKeyboardInput(VK_CONTROL, KeyboardPacket.KEY_DOWN, (byte) 0, (byte) 0);
        }
        if (keyCombination.isAlt()) {
            conn.sendKeyboardInput(VK_MENU, KeyboardPacket.KEY_DOWN, (byte) 0, (byte) 0);
        }
        if (keyCombination.isShift()) {
            conn.sendKeyboardInput(VK_SHIFT, KeyboardPacket.KEY_DOWN, (byte) 0, (byte) 0);
        }
        if (keyCombination.isMeta()) {
            conn.sendKeyboardInput(VK_LWIN, KeyboardPacket.KEY_DOWN, (byte) 0, (byte) 0);
        }

        // Step 2: Wait 50ms, then send main key DOWN (with modifier flags set)
        handler.postDelayed(() -> {
            conn.sendKeyboardInput(translatedKeyCode, KeyboardPacket.KEY_DOWN, finalModifiers, (byte) 0);

            // Step 3: Wait 50ms, then send main key UP (with modifier flags set)
            handler.postDelayed(() -> {
                conn.sendKeyboardInput(translatedKeyCode, KeyboardPacket.KEY_UP, finalModifiers, (byte) 0);

                // Step 4: Wait 50ms, then send modifier keys UP (in reverse order)
                handler.postDelayed(() -> {
                    if (keyCombination.isMeta()) {
                        conn.sendKeyboardInput(VK_LWIN, KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
                    }
                    if (keyCombination.isShift()) {
                        conn.sendKeyboardInput(VK_SHIFT, KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
                    }
                    if (keyCombination.isAlt()) {
                        conn.sendKeyboardInput(VK_MENU, KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
                    }
                    if (keyCombination.isCtrl()) {
                        conn.sendKeyboardInput(VK_CONTROL, KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
                    }

                    if (onComplete != null) {
                        handler.postDelayed(onComplete, 200);
                    }
                }, 50);
            }, 50);
        }, 50);
    }

    /**
     * Send Guide button press to the server
     */
    private void sendGuideButton() {
        // Send Guide button down using ControllerHandler
        controllerHandler.reportOscState(
            ControllerPacket.SPECIAL_BUTTON_FLAG, // buttonFlags - Guide button
            (short) 0, // leftStickX
            (short) 0, // leftStickY
            (short) 0, // rightStickX
            (short) 0, // rightStickY
            (byte) 0,  // leftTrigger
            (byte) 0   // rightTrigger
        );

        // Send Guide button up after a brief delay
        new Handler().postDelayed(() -> {
            controllerHandler.reportOscState(
                0,         // buttonFlags - no buttons pressed
                (short) 0, // leftStickX
                (short) 0, // leftStickY
                (short) 0, // rightStickX
                (short) 0, // rightStickY
                (byte) 0,  // leftTrigger
                (byte) 0   // rightTrigger
            );
        }, 100);
    }
}
