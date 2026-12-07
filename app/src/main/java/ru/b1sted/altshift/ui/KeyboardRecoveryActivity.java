package ru.b1sted.altshift.ui;

import android.content.Context;
import android.content.Intent;
import android.hardware.input.InputManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.databinding.ActivityKeyboardRecoveryBinding;
import ru.b1sted.altshift.service.HardwareInputService;
import ru.b1sted.altshift.service.KeyboardPresenceMonitor;

/**
 * Explains how to re-enable a physical keyboard that Android disabled at the
 * input layer. The app cannot enable the device itself: the platform protects
 * {@code InputManager.enableInputDevice} with a signature permission.
 */
public final class KeyboardRecoveryActivity extends AppCompatActivity {

    private static final String TAG = "AltShift";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService statusExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "altshift-recovery");
        thread.setDaemon(true);

        return thread;
    });
    private final InputManager.InputDeviceListener deviceListener =
            new InputManager.InputDeviceListener() {
                @Override
                public void onInputDeviceAdded(int deviceId) {
                    refreshStatus();
                }

                @Override
                public void onInputDeviceRemoved(int deviceId) {
                    refreshStatus();
                }

                @Override
                public void onInputDeviceChanged(int deviceId) {
                    refreshStatus();
                }
            };

    private ActivityKeyboardRecoveryBinding binding;
    private InputManager inputManager;
    private int statusGeneration;

    public static void start(Context context) {
        if (context == null) {
            return;
        }

        Intent intent = new Intent(context, KeyboardRecoveryActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);

        try {
            context.startActivity(intent);
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to open the keyboard recovery screen", exception);
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityKeyboardRecoveryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setSupportActionBar(binding.toolbar);
        binding.toolbar.setNavigationOnClickListener(view -> finish());

        binding.retryButton.setOnClickListener(view -> {
            HardwareInputService.startKeyboardMonitor(this);
            refreshStatus();
        });
        binding.settingsButton.setOnClickListener(view -> openKeyboardSettings());
        binding.closeButton.setOnClickListener(view -> finish());

        HardwareInputService.startKeyboardMonitor(this);
        registerDeviceListener();
        refreshStatus();
    }

    @Override
    protected void onDestroy() {
        unregisterDeviceListener();
        statusExecutor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        binding = null;

        super.onDestroy();
    }

    private void registerDeviceListener() {
        try {
            inputManager = getSystemService(InputManager.class);
            if (inputManager != null) {
                inputManager.registerInputDeviceListener(deviceListener, mainHandler);
            }
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to register the recovery device listener", exception);
        }
    }

    private void unregisterDeviceListener() {
        InputManager manager = inputManager;
        inputManager = null;
        if (manager == null) {
            return;
        }

        try {
            manager.unregisterInputDeviceListener(deviceListener);
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to unregister the recovery device listener", exception);
        }
    }

    private void refreshStatus() {
        if (binding == null) {
            return;
        }

        int generation = ++statusGeneration;
        Context appContext = getApplicationContext();

        try {
            statusExecutor.execute(() -> {
                KeyboardPresenceMonitor.KeyboardState state =
                        KeyboardPresenceMonitor.readState(appContext);
                mainHandler.post(() -> applyStatus(generation, state));
            });
        } catch (RejectedExecutionException exception) {
            Log.w(TAG, "Recovery status refresh rejected during teardown", exception);
        }
    }

    private void applyStatus(
            int generation, KeyboardPresenceMonitor.KeyboardState state) {
        if (generation != statusGeneration || binding == null) {
            return;
        }

        if (state.present()) {
            binding.toolbar.setTitle(R.string.keyboard_recovery_active_title);
            binding.recoveryHeading.setText(R.string.keyboard_recovery_active_heading);
            binding.recoveryMessage.setText(R.string.keyboard_recovery_active_message);
            binding.recoveryStatus.setText(R.string.keyboard_recovery_active_status);
            binding.retryButton.setEnabled(false);

            return;
        }

        binding.toolbar.setTitle(R.string.keyboard_recovery_title);
        binding.recoveryHeading.setText(state.disabled()
                ? R.string.keyboard_recovery_heading
                : R.string.keyboard_recovery_absent_heading);

        String message;
        if (state.disabled()) {
            message = TextUtils.isEmpty(state.deviceName())
                    ? getString(R.string.keyboard_recovery_message_generic)
                    : getString(R.string.keyboard_recovery_message_named, state.deviceName());
        } else {
            message = getString(R.string.keyboard_recovery_absent_message);
        }

        binding.recoveryMessage.setText(message);
        binding.recoveryStatus.setText(state.disabled()
                ? R.string.keyboard_recovery_still_disabled
                : R.string.keyboard_recovery_waiting);
        binding.retryButton.setEnabled(true);
    }

    private void openKeyboardSettings() {
        Intent intent = new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS);
        try {
            startActivity(intent);
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to open keyboard settings", exception);
        }
    }
}
