package ru.b1sted.altshift.service;

import android.content.Context;
import android.content.res.Configuration;
import android.hardware.input.InputManager;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;
import android.view.InputDevice;

/**
 * Detects whether a usable physical keyboard is currently attached.
 */
public final class KeyboardPresenceMonitor {

    private static final String TAG = "AltShift";

    private KeyboardPresenceMonitor() {
    }

    /**
     * A physical keyboard can be absent, enabled, or present but disabled by
     * the platform. A disabled device is still enumerated by InputManager but
     * cannot deliver key events until it is enabled again.
     *
     * <p>A detached or folded-back keyboard looks exactly the same on vendor
     * ROMs: the device stays enumerated with {@code isEnabled()} returning
     * false, and the configuration flag is not a reliable discriminator. The
     * state is therefore reported for every disabled keyboard, and callers
     * must treat it as a keyboard that cannot deliver keys: the soft keyboard
     * stays available and only a status notification explains the recovery.</p>
     */
    public record KeyboardState(boolean present, boolean disabled, String deviceName) {
        public static final KeyboardState ABSENT = new KeyboardState(false, false, null);
    }

    public static KeyboardState readState(Context context) {
        if (context == null) {
            return KeyboardState.ABSENT;
        }

        ScanResult scan = scanPhysicalKeyboards(context);
        if (scan.enabled != null) {
            return new KeyboardState(true, false, deviceName(scan.enabled));
        }

        if (scan.disabled != null) {
            return new KeyboardState(false, true, deviceName(scan.disabled));
        }

        if (isKeyboardReportedByConfiguration(context)) {
            return new KeyboardState(true, false, null);
        }

        return KeyboardState.ABSENT;
    }

    public static boolean isPhysicalKeyboardAvailable(Context context) {
        return readState(context).present();
    }

    public static boolean isPhysicalKeyboardDisabled(Context context) {
        return readState(context).disabled();
    }

    public static boolean hasKeyboardInputDevice(Context context) {
        return scanPhysicalKeyboards(context).enabled != null;
    }

    /**
     * Resolves the first usable physical keyboard. Performs Binder IPC, so call
     * it off the main thread whenever possible.
     */
    public static InputDevice findPhysicalKeyboard(Context context) {
        return findPhysicalKeyboard(context, false);
    }

    /**
     * Resolves a physical keyboard. When {@code includeDisabled} is true, a
     * keyboard that Android has disabled at the input layer is returned too.
     */
    public static InputDevice findPhysicalKeyboard(Context context, boolean includeDisabled) {
        ScanResult scan = scanPhysicalKeyboards(context);
        if (scan.enabled != null) {
            return scan.enabled;
        }

        return includeDisabled ? scan.disabled : null;
    }

    private static ScanResult scanPhysicalKeyboards(Context context) {
        ScanResult result = new ScanResult();
        if (context == null) {
            return result;
        }

        try {
            InputManager manager =
                    (InputManager) context.getSystemService(Context.INPUT_SERVICE);
            if (manager == null) {
                return result;
            }

            int[] deviceIds = manager.getInputDeviceIds();
            if (deviceIds == null) {
                return result;
            }

            for (int index = 0; index < deviceIds.length; index++) {
                InputDevice device = manager.getInputDevice(deviceIds[index]);
                if (!isPhysicalKeyboard(device)) {
                    continue;
                }

                if (isEnabled(device)) {
                    result.enabled = device;
                    result.disabled = null;

                    return result;
                }

                if (result.disabled == null) {
                    result.disabled = device;
                }
            }
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to enumerate input devices", exception);
        }

        return result;
    }

    private static boolean isPhysicalKeyboard(InputDevice device) {
        if (device == null || device.isVirtual()) {
            return false;
        }

        int sources = device.getSources();
        if ((sources & InputDevice.SOURCE_KEYBOARD) != InputDevice.SOURCE_KEYBOARD) {
            return false;
        }

        if ((sources & InputDevice.SOURCE_TOUCHSCREEN) == InputDevice.SOURCE_TOUCHSCREEN) {
            return false;
        }

        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC;
    }

    private static boolean isEnabled(InputDevice device) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1 || device.isEnabled();
    }

    private static String deviceName(InputDevice device) {
        String name = device == null ? null : device.getName();

        return TextUtils.isEmpty(name) ? null : name;
    }

    /**
     * Cheap configuration-only check. Safe to call on the main thread because it
     * performs no Binder IPC.
     */
    public static boolean isKeyboardReportedByConfiguration(Context context) {
        if (context == null) {
            return false;
        }

        try {
            Configuration configuration = context.getResources().getConfiguration();

            return configuration.keyboard != Configuration.KEYBOARD_NOKEYS
                    && configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO;
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to read keyboard configuration", exception);

            return false;
        }
    }

    private static final class ScanResult {
        private InputDevice enabled;
        private InputDevice disabled;
    }
}
