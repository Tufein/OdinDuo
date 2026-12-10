package nl.retroid.touchguard;

import android.Manifest;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.graphics.drawable.Icon;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.view.InputDevice;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public final class MainActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status;
    private TextView device;
    private TextView sessionInfo;
    private TextView title;
    private Chip stateChip;
    private MaterialButton start;
    private MaterialButton stop;
    private MaterialButton update;
    private MaterialButton detailsToggle;
    private View detailsPanel;
    private TextView detailsBody;
    private boolean detailsExpanded;
    private String localError;
    private MaterialSwitch automatic;
    private TextView automaticSummary;
    private boolean updatingSwitch;
    private Boolean pendingAutomatic;
    private long modeRequestedAt;
    private boolean pendingStart;
    private boolean pendingStop;
    private long actionRequestedAt;
    private static final long REQUEST_TIMEOUT_MS = 10000;
    private boolean notificationRequestPending;
    private androidx.appcompat.app.AlertDialog setupDialog;
    private androidx.appcompat.app.AlertDialog dashboardDialog;
    private final Runnable firstSetup = () -> {
        if (!isFinishing() && !isDestroyed() && !notificationRequestPending
                && getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                && getSupportFragmentManager().findFragmentByTag(DisplayHelpDialog.TAG) == null
                && (dashboardDialog == null || !dashboardDialog.isShowing()) && OnboardingDialog.pending(this)) {
            OnboardingDialog.open(this, false);
        }
    };

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            refreshStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        detailsExpanded = saved != null && saved.getBoolean("details_expanded");
        if (saved != null) {
            localError = saved.getString("local_error");
            if (SessionClock.sameBoot(saved.getString("request_boot"), BootIdentity.current(this))) {
                pendingStart = saved.getBoolean("pending_start");
                pendingStop = saved.getBoolean("pending_stop");
                actionRequestedAt = saved.getLong("action_requested_at");
                if (saved.containsKey("pending_automatic")) pendingAutomatic = saved.getBoolean("pending_automatic");
                modeRequestedAt = saved.getLong("mode_requested_at");
                notificationRequestPending = saved.getBoolean("notification_request_pending")
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
            }
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        View root = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
        status = findViewById(R.id.status);
        device = findViewById(R.id.device);
        sessionInfo = findViewById(R.id.session_info);
        title = findViewById(R.id.state_title);
        stateChip = findViewById(R.id.state_chip);
        start = findViewById(R.id.start);
        stop = findViewById(R.id.stop);
        update = findViewById(R.id.update);
        update.setOnClickListener(view -> startGuard());
        detailsToggle = findViewById(R.id.details_toggle);
        detailsPanel = findViewById(R.id.details_panel);
        detailsBody = findViewById(R.id.details_body);
        detailsToggle.setOnClickListener(view -> setDetailsExpanded(!detailsExpanded));
        detailsPanel.setVisibility(detailsExpanded ? View.VISIBLE : View.GONE);
        detailsToggle.setText(detailsExpanded ? R.string.details_hide : R.string.details_show);
        detailsToggle.setIconResource(detailsExpanded ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
        automatic = findViewById(R.id.automatic);
        automaticSummary = findViewById(R.id.automatic_summary);
        ((TextView) findViewById(R.id.version)).setText(getString(R.string.version_label,
                BuildConfig.VERSION_NAME, getString(R.string.compatibility)));
        start.setOnClickListener(view -> startGuard());
        stop.setOnClickListener(view -> {
            if (pendingStop) return;
            try {
                startService(new Intent(this, GuardService.class).setAction(GuardService.STOP));
                pendingStop = true;
                actionRequestedAt = android.os.SystemClock.elapsedRealtime();
                refreshStatus();
            } catch (RuntimeException exception) {
                EventLog.write(this, "service stop request failed " + exception);
                Toast.makeText(this, R.string.stop_request_error, Toast.LENGTH_LONG).show();
            }
        });
        automatic.setOnCheckedChangeListener((button, enabled) -> {
            if (!updatingSwitch) setAutomatic(enabled);
        });
        findViewById(R.id.appearance).setOnClickListener(view -> chooseAppearance());
        findViewById(R.id.onboarding).setOnClickListener(view -> OnboardingDialog.open(this, true));
        findViewById(R.id.screen_help).setOnClickListener(view -> showDisplayHelp());
        findViewById(R.id.brightness).setOnClickListener(view -> showBrightnessHelp());
        findViewById(R.id.help).setOnClickListener(view -> showHelp());
        findViewById(R.id.setup).setOnClickListener(view -> showSetup());
        findViewById(R.id.error_setup).setOnClickListener(view -> showSetup());
        findViewById(R.id.error_diagnostics).setOnClickListener(view -> shareDiagnostics());
        findViewById(R.id.history).setOnClickListener(view -> showHistory());
        findViewById(R.id.connection_test).setOnClickListener(view -> showConnectionTest());
        findViewById(R.id.notification_hint).setOnClickListener(view -> requestNotificationAccess());
        refreshStatus();
        if (saved == null) handleIntent(getIntent());
    }

    private void refreshStatus() {
        GuardStatusStore.Status snapshot = GuardStatusStore.read(this);
        long now = android.os.SystemClock.elapsedRealtime();
        boolean enabled = GuardPreferences.automatic(this);
        if (pendingAutomatic != null) {
            if (enabled == pendingAutomatic) {
                pendingAutomatic = null;
            } else if (now < modeRequestedAt || now - modeRequestedAt > REQUEST_TIMEOUT_MS) {
                pendingAutomatic = null;
                Toast.makeText(this, R.string.status_settings_error, Toast.LENGTH_LONG).show();
            }
        }
        if (pendingStart && snapshot.running && !VendorBridge.helperOutdated(this)) pendingStart = false;
        if (pendingStop && (!snapshot.running || "stopping".equals(snapshot.state))) pendingStop = false;
        if ((pendingStart || pendingStop) && (now < actionRequestedAt || now - actionRequestedAt > REQUEST_TIMEOUT_MS)) {
            pendingStart = false;
            pendingStop = false;
            Toast.makeText(this, R.string.action_timeout, Toast.LENGTH_LONG).show();
        }
        String message = localError != null && !snapshot.running ? localError : snapshot.text;
        String state = localError != null && !snapshot.running ? "error" : snapshot.state;
        // A helper from an earlier APK still runs after an update. Ask once; never replace it silently.
        boolean outdated = VendorBridge.helperOutdated(this);
        if (outdated && !"error".equals(state)) { state = "outdated"; message = getString(R.string.status_outdated); }
        if (pendingStart) { state = "starting"; message = getString(R.string.status_starting); }
        if (pendingStop) { state = "stopping"; message = getString(R.string.status_stopping); }
        if (!android.text.TextUtils.equals(status.getText(), message)) status.setText(message);
        boolean busy = snapshot.running || pendingStart || pendingStop;
        update.setVisibility("outdated".equals(state) ? View.VISIBLE : View.GONE);
        update.setEnabled(!pendingStart && !pendingStop);
        start.setEnabled(!busy && pendingAutomatic == null);
        start.setText(pendingStart ? R.string.starting_protection
                : "error".equals(state) ? R.string.retry_protection : R.string.start_protection);
        start.setVisibility(snapshot.running || pendingStop ? View.GONE : View.VISIBLE);
        stop.setVisibility(snapshot.running || pendingStop ? View.VISIBLE : View.GONE);
        stop.setEnabled(snapshot.running && !pendingStart && !pendingStop && !"stopping".equals(state));
        stop.setText("stopping".equals(state) ? R.string.stopping_protection : R.string.stop_protection);
        boolean working = "starting".equals(state) || "recovering".equals(state) || "stopping".equals(state);
        findViewById(R.id.progress).setVisibility(working ? View.VISIBLE : View.GONE);
        findViewById(R.id.error_actions).setVisibility("error".equals(state) ? View.VISIBLE : View.GONE);
        title.setText(titleResource(state));
        stateChip.setText(chipResource(state));
        boolean present = isDisplayConnected();
        String battery = batterySummary();
        device.setText(present ? R.string.device_connected : R.string.device_disconnected);
        sessionInfo.setText(sessionSummary(snapshot, battery));
        if (detailsExpanded) detailsBody.setText(detailsSummary(snapshot, present, battery));
        updatingSwitch = true;
        automatic.setChecked(pendingAutomatic != null ? pendingAutomatic : enabled);
        automatic.setEnabled(pendingAutomatic == null && !pendingStart && !"stopping".equals(state));
        updatingSwitch = false;
        automaticSummary.setText(pendingAutomatic != null ? R.string.automatic_updating
                : enabled ? (busy ? R.string.automatic_on : R.string.automatic_paused) : R.string.automatic_off);
        findViewById(R.id.notification_hint).setVisibility(
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                        ? View.GONE : View.VISIBLE);
    }

    private void setStatus(String state, String value) {
        localError = "error".equals(state) ? value : null;
        status.setText(value);
        title.setText("error".equals(state) ? R.string.title_error : R.string.title_idle);
        stateChip.setText("error".equals(state) ? R.string.chip_error : R.string.chip_idle);
        start.setEnabled(true);
        stop.setEnabled(false);
        pendingAutomatic = null;
        pendingStart = false;
        pendingStop = false;
        refreshStatus();
    }

    private void startGuard() {
        // An outdated helper counts as not running: starting the service replaces it with this version.
        if (pendingStart || pendingStop || pendingAutomatic != null
                || (GuardStatusStore.read(this).running && !VendorBridge.helperOutdated(this))) return;
        localError = null;
        EventLog.write(this, "power protection requested");
        if (!VendorBridge.available()) {
            setStatus("error", getString(R.string.status_vendor_unavailable));
            return;
        }
        try {
            startForegroundService(new Intent(this, GuardService.class));
            pendingStart = true;
            actionRequestedAt = android.os.SystemClock.elapsedRealtime();
            refreshStatus();
        } catch (RuntimeException exception) {
            setStatus("error", getString(R.string.status_start_error, exception.getMessage()));
            EventLog.write(this, "service start failed " + exception);
        }
    }

    private void setAutomatic(boolean enabled) {
        localError = null;
        if (enabled && !VendorBridge.available()) {
            setStatus("error", getString(R.string.status_vendor_unavailable));
            return;
        }
        pendingAutomatic = enabled;
        modeRequestedAt = android.os.SystemClock.elapsedRealtime();
        automatic.setEnabled(false);
        try {
            startForegroundService(new Intent(this, GuardService.class).setAction(
                    enabled ? GuardService.AUTOMATIC_ON : GuardService.AUTOMATIC_OFF));
            refreshStatus();
        } catch (RuntimeException exception) {
            setStatus("error", getString(R.string.status_start_error, exception.getMessage()));
        }
    }

    private void handleIntent(Intent intent) {
        boolean requested = intent.getBooleanExtra("start_guard", false);
        intent.removeExtra("start_guard");
        if (requested) startGuard();
        if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction()) && GuardPreferences.automatic(this)) {
            UsbDevice usb = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice.class);
            if (usb != null && UsbIdentity.matches(usb.getVendorId(), usb.getProductId())) startGuard();
        }
    }

    private void chooseAppearance() {
        int current = getSharedPreferences("appearance", MODE_PRIVATE).getInt("theme", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        int selected = current == AppCompatDelegate.MODE_NIGHT_NO ? 1 : current == AppCompatDelegate.MODE_NIGHT_YES ? 2 : 0;
        showDashboardDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.appearance_title)
                .setSingleChoiceItems(new String[]{getString(R.string.theme_system), getString(R.string.theme_light),
                        getString(R.string.theme_dark)}, selected, (dialog, which) -> {
                    int mode = which == 1 ? AppCompatDelegate.MODE_NIGHT_NO : which == 2
                            ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
                    getSharedPreferences("appearance", MODE_PRIVATE).edit().putInt("theme", mode).apply();
                    dialog.dismiss();
                    AppCompatDelegate.setDefaultNightMode(mode);
                }).setNegativeButton(android.R.string.cancel, null));
    }

    private void showBrightnessHelp() {
        showDashboardDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.brightness_title)
                .setMessage(R.string.brightness_body)
                .setPositiveButton(R.string.display_settings, (dialog, which) -> openDisplaySettings())
                .setNegativeButton(android.R.string.cancel, null));
    }

    void openDisplaySettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS));
        } catch (android.content.ActivityNotFoundException exception) {
            Toast.makeText(this, R.string.display_settings_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    void showDisplayHelp() {
        androidx.fragment.app.FragmentManager manager = getSupportFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag(DisplayHelpDialog.TAG) == null)
            new DisplayHelpDialog().showNow(manager, DisplayHelpDialog.TAG);
    }

    void requestNotificationAccess() {
        if (notificationRequestPending
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        if (getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("notifications_asked", false)) {
            openAppSettings();
        } else {
            notificationRequestPending = true;
            getSharedPreferences("appearance", MODE_PRIVATE).edit().putBoolean("notifications_asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private void showHelp() {
        showDashboardDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.help_title).setMessage(R.string.help_body)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(R.string.setup_title, (dialog, which) -> showSetup())
                .setNeutralButton(R.string.share_diagnostics, (dialog, which) -> shareDiagnostics()));
    }

    private void showSetup() {
        if (setupDialog != null && setupDialog.isShowing()) return;
        setupDialog = showDashboardDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.setup_title).setMessage(SetupReport.read(this))
                .setPositiveButton(R.string.tile_add, (dialog, which) -> addQuickTile())
                .setNeutralButton(R.string.app_settings, (dialog, which) -> openAppSettings())
                .setNegativeButton(android.R.string.cancel, null));
    }

    private androidx.appcompat.app.AlertDialog showDashboardDialog(MaterialAlertDialogBuilder builder) {
        dashboardDialog = builder.show();
        return dashboardDialog;
    }

    private void showHistory() {
        showDashboardDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.history_title)
                .setMessage(HistoryStore.display(this))
                .setPositiveButton(R.string.share_diagnostics, (dialog, which) -> shareDiagnostics())
                .setNeutralButton(R.string.history_clear, (dialog, which) ->
                        showDashboardDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.history_clear_title)
                                .setMessage(R.string.history_clear_body)
                                .setPositiveButton(R.string.history_clear, (confirm, ignored) -> {
                                    boolean cleared = HistoryStore.clear(this);
                                    Toast.makeText(this, cleared ? R.string.history_cleared : R.string.history_clear_error,
                                            Toast.LENGTH_SHORT).show();
                                }).setNegativeButton(android.R.string.cancel, null)))
                .setNegativeButton(android.R.string.cancel, null));
    }

    private void showConnectionTest() {
        String[] steps = {getString(R.string.test_touch_now), getString(R.string.test_touch_wake),
                getString(R.string.test_touch_reconnect)};
        boolean[] checked = new boolean[steps.length];
        android.widget.LinearLayout content = new android.widget.LinearLayout(this);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding / 2, padding, padding / 2);
        TextView instructions = new TextView(this);
        instructions.setText(R.string.connection_test_body);
        content.addView(instructions);
        for (int index = 0; index < steps.length; index++) {
            final int step = index;
            com.google.android.material.checkbox.MaterialCheckBox check =
                    new com.google.android.material.checkbox.MaterialCheckBox(this);
            check.setText(steps[index]);
            check.setOnCheckedChangeListener((button, selected) -> checked[step] = selected);
            content.addView(check);
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(content);
        showDashboardDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.connection_test_title)
                .setView(scroll)
                .setPositiveButton(R.string.connection_test_save, (dialog, which) -> {
                    int passed = 0;
                    for (boolean value : checked) if (value) passed++;
                    String result = getString(R.string.connection_test_result, passed, steps.length);
                    HistoryStore.record(this, result);
                    Toast.makeText(this, result, Toast.LENGTH_LONG).show();
                    refreshStatus();
                }).setNegativeButton(android.R.string.cancel, null));
    }

    private String sessionSummary(GuardStatusStore.Status snapshot, String battery) {
        if (snapshot.running && snapshot.sessionElapsed >= 0L) {
            return getString(R.string.session_summary, DateUtils.formatElapsedTime(snapshot.sessionElapsed / 1000L), battery);
        }
        return getString(R.string.session_latest, HistoryStore.latest(this), battery);
    }

    private void setDetailsExpanded(boolean expanded) {
        detailsExpanded = expanded;
        detailsPanel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        detailsToggle.setText(expanded ? R.string.details_hide : R.string.details_show);
        detailsToggle.setIconResource(expanded ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
        if (expanded) refreshStatus();
    }

    private String detailsSummary(GuardStatusStore.Status snapshot, boolean present, String battery) {
        String helper = VendorBridge.guardAlive(this) ? getString(R.string.detail_running) : getString(R.string.detail_stopped);
        String session = snapshot.running && snapshot.sessionElapsed >= 0L
                ? DateUtils.formatElapsedTime(snapshot.sessionElapsed / 1000L)
                : getString(R.string.detail_not_active);
        String display = present ? getString(R.string.detail_connected) : getString(R.string.detail_disconnected);
        String last = snapshot.changedAt > 0L
                ? DateUtils.getRelativeTimeSpanString(snapshot.changedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                : getString(R.string.detail_unknown);
        String automatic = GuardPreferences.automatic(this) ? getString(R.string.setup_on) : getString(R.string.setup_off);
        return getString(R.string.details_body, helper, session, display, battery, last, BuildConfig.VERSION_NAME);
    }

    private boolean isDisplayConnected() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice input = InputDevice.getDevice(id);
            if (input != null && UsbIdentity.matches(input.getVendorId(), input.getProductId())) return true;
        }
        return false;
    }

    private static int titleResource(String state) {
        switch (state) {
            case "waiting": return R.string.title_waiting;
            case "starting": return R.string.title_starting;
            case "recovering": return R.string.title_recovering;
            case "active": return R.string.title_active;
            case "stopping": return R.string.title_stopping;
            case "error": return R.string.title_error;
            case "outdated": return R.string.title_outdated;
            default: return R.string.title_idle;
        }
    }

    private static int chipResource(String state) {
        switch (state) {
            case "waiting": return R.string.chip_waiting;
            case "starting": return R.string.chip_starting;
            case "recovering": return R.string.chip_recovering;
            case "active": return R.string.chip_active;
            case "stopping": return R.string.chip_stopping;
            case "error": return R.string.chip_error;
            case "outdated": return R.string.chip_outdated;
            default: return R.string.chip_idle;
        }
    }

    private String supportSummary(String state, boolean present) {
        String automatic = GuardPreferences.automatic(this) ? getString(R.string.setup_on) : getString(R.string.setup_off);
        String helper = VendorBridge.guardAlive(this) ? getString(R.string.detail_running) : getString(R.string.detail_stopped);
        String display = present ? getString(R.string.detail_connected) : getString(R.string.detail_disconnected);
        int next;
        switch (state) {
            case "active": next = R.string.support_next_active; break;
            case "waiting": next = R.string.support_next_waiting; break;
            case "outdated": next = R.string.support_next_outdated; break;
            case "error": next = R.string.support_next_error; break;
            case "starting":
            case "stopping":
            case "recovering": next = R.string.support_next_busy; break;
            default: next = R.string.support_next_idle; break;
        }
        return getString(R.string.support_summary_title) + "\n"
                + getString(R.string.support_protection, getString(titleResource(state))) + "\n"
                + getString(R.string.support_auto, automatic) + "\n"
                + getString(R.string.support_display, display) + "\n"
                + getString(R.string.support_helper, helper) + "\n"
                + getString(R.string.support_next, getString(next));
    }

    private String batterySummary() {
        BatteryManager battery = getSystemService(BatteryManager.class);
        int level = battery == null ? 0 : battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        if (battery == null || level < 0 || level > 100) return getString(R.string.battery_unavailable);
        return getString(R.string.battery_level, level);
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName())));
        } catch (android.content.ActivityNotFoundException exception) {
            Toast.makeText(this, R.string.app_settings_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    private void addQuickTile() {
        try {
            getSystemService(StatusBarManager.class).requestAddTileService(
                    new ComponentName(this, ProtectionTileService.class), getString(R.string.app_name),
                    Icon.createWithResource(this, R.drawable.ic_touch), getMainExecutor(), result -> {
                        if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
                                || result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                            Toast.makeText(this, R.string.tile_added, Toast.LENGTH_LONG).show();
                        } else if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) {
                            Toast.makeText(this, R.string.tile_add_manual, Toast.LENGTH_LONG).show();
                        }
                    });
        } catch (RuntimeException exception) {
            EventLog.write(this, "Quick Settings tile request failed " + exception);
            Toast.makeText(this, R.string.tile_add_manual, Toast.LENGTH_LONG).show();
        }
    }

    void shareDiagnostics() {
        try {
            GuardStatusStore.Status snapshot = GuardStatusStore.read(this);
            String state = snapshot.state;
            if (localError != null && !snapshot.running) state = "error";
            if (VendorBridge.helperOutdated(this) && !"error".equals(state)) state = "outdated";
            String report = supportSummary(state, isDisplayConnected())
                    + (localError == null ? "" : "\n" + getString(R.string.support_app_message, localError))
                    + "\n\nOdinDuo " + BuildConfig.VERSION_NAME + "\nAndroid " + android.os.Build.VERSION.RELEASE
                    + "\nDevice: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                    + "\nFirmware: " + android.os.Build.DISPLAY + "\nCaptured at: " + java.time.Instant.now()
                    + "\nAuto protect: " + GuardPreferences.automatic(this) + "\nState: " + snapshot.state
                    + "\n" + snapshot.text + "\n\nPower guard\n" + VendorBridge.readLog(this);
            report += "\n\nSetup checks\n" + SetupReport.read(AppLanguage.english(this));
            report += "\n\n" + DisplayReport.read(this);
            report += "\n\nSession history\n" + HistoryStore.export(this);
            File events = new File(getFilesDir(), "guard-events.txt");
            if (events.isFile()) {
                try (java.io.RandomAccessFile input = new java.io.RandomAccessFile(events, "r")) {
                    int length = (int) Math.min(input.length(), 32768);
                    input.seek(input.length() - length);
                    byte[] bytes = new byte[length];
                    input.readFully(bytes);
                    report += "\nApp events\n" + new String(bytes, StandardCharsets.UTF_8);
                }
            }
            report = report.replaceAll("(?i)\\b[a-f0-9]{32}\\b", "[session]");
            File directory = new File(getCacheDir(), "diagnostics");
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IllegalStateException("Cannot create export directory");
            File output = new File(directory, "OdinDuo-diagnostics.txt");
            Files.write(output.toPath(), report.getBytes(StandardCharsets.UTF_8));
            android.net.Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".diagnostics", output);
            Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(android.content.ClipData.newRawUri("OdinDuo diagnostics", uri));
            startActivity(Intent.createChooser(share, getString(R.string.share_chooser)));
        } catch (Exception exception) {
            EventLog.write(this, "diagnostics export failed " + exception);
            Toast.makeText(this, R.string.share_error, Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onSaveInstanceState(Bundle saved) {
        saved.putString("local_error", localError);
        saved.putString("request_boot", BootIdentity.current(this));
        saved.putBoolean("pending_start", pendingStart);
        saved.putBoolean("pending_stop", pendingStop);
        saved.putLong("action_requested_at", actionRequestedAt);
        if (pendingAutomatic != null) saved.putBoolean("pending_automatic", pendingAutomatic);
        saved.putLong("mode_requested_at", modeRequestedAt);
        saved.putBoolean("notification_request_pending", notificationRequestPending);
        saved.putBoolean("details_expanded", detailsExpanded);
        super.onSaveInstanceState(saved);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override protected void onResume() {
        super.onResume();
        ProtectionTileService.refresh(this);
        GuardStatusStore.Status snapshot = GuardStatusStore.read(this);
        if (GuardPreferences.automatic(this) && !snapshot.running && !"error".equals(snapshot.state)) startGuard();
        handler.post(refresh);
        handler.postDelayed(firstSetup, 450);
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 1) {
            notificationRequestPending = false;
            androidx.fragment.app.Fragment fragment = getSupportFragmentManager().findFragmentByTag(OnboardingDialog.TAG);
            if (fragment instanceof OnboardingDialog) ((OnboardingDialog) fragment).refreshPage();
            refreshStatus();
            if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                handler.postDelayed(firstSetup, 450);
        }
    }
    @Override protected void onPause() {
        handler.removeCallbacks(refresh);
        handler.removeCallbacks(firstSetup);
        super.onPause();
    }
}
