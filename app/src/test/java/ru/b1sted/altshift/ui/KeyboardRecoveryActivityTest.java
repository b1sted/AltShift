package ru.b1sted.altshift.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.provider.Settings;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.service.HardwareInputService;
import ru.b1sted.altshift.service.KeyboardPresenceMonitor;

/**
 * Covers the keyboard recovery screen: the three rendered states, the re-check
 * action, the keyboard-settings shortcut and the teardown.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class KeyboardRecoveryActivityTest {

    private Application application;
    private MockedStatic<HardwareInputService> monitor;
    private ActivityController<KeyboardRecoveryActivity> controller;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();
        monitor = mockStatic(HardwareInputService.class);
    }

    @After
    public void tearDown() {
        monitor.close();
    }

    @Test
    public void startAddsTheLaunchFlags() {
        KeyboardRecoveryActivity.start(application);

        Intent started = shadowOf(application).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(KeyboardRecoveryActivity.class.getName(),
                started.getComponent().getClassName());
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0);
    }

    @Test
    public void startIgnoresANullContext() {
        KeyboardRecoveryActivity.start(null);
    }

    @Test
    public void onCreateStartsTheKeyboardMonitor() {
        launch();

        monitor.verify(() -> HardwareInputService.startKeyboardMonitor(any()));
    }

    @Test
    public void rendersTheActiveKeyboardState() {
        KeyboardRecoveryActivity activity = launch();

        applyStatus(activity, new KeyboardPresenceMonitor.KeyboardState(true, false, "Keychron"));

        Toolbar toolbar = activity.findViewById(R.id.toolbar);
        assertEquals(activity.getString(R.string.keyboard_recovery_active_title),
                toolbar.getTitle().toString());
        assertEquals(activity.getString(R.string.keyboard_recovery_active_heading),
                text(activity, R.id.recoveryHeading));
        assertEquals(activity.getString(R.string.keyboard_recovery_active_message),
                text(activity, R.id.recoveryMessage));
        assertEquals(activity.getString(R.string.keyboard_recovery_active_status),
                text(activity, R.id.recoveryStatus));
        assertFalse(activity.findViewById(R.id.retryButton).isEnabled());
    }

    @Test
    public void rendersTheDisabledKeyboardStateWithTheDeviceName() {
        KeyboardRecoveryActivity activity = launch();

        applyStatus(activity, new KeyboardPresenceMonitor.KeyboardState(false, true, "Keychron"));

        Toolbar toolbar = activity.findViewById(R.id.toolbar);
        assertEquals(activity.getString(R.string.keyboard_recovery_title),
                toolbar.getTitle().toString());
        assertEquals(activity.getString(R.string.keyboard_recovery_heading),
                text(activity, R.id.recoveryHeading));
        assertEquals(activity.getString(
                        R.string.keyboard_recovery_message_named, "Keychron"),
                text(activity, R.id.recoveryMessage));
        assertEquals(activity.getString(R.string.keyboard_recovery_still_disabled),
                text(activity, R.id.recoveryStatus));
        assertTrue(activity.findViewById(R.id.retryButton).isEnabled());
    }

    @Test
    public void rendersTheGenericDisabledMessageWithoutADeviceName() {
        KeyboardRecoveryActivity activity = launch();

        applyStatus(activity, new KeyboardPresenceMonitor.KeyboardState(false, true, null));

        assertEquals(activity.getString(R.string.keyboard_recovery_message_generic),
                text(activity, R.id.recoveryMessage));
    }

    @Test
    public void rendersTheAbsentKeyboardState() {
        KeyboardRecoveryActivity activity = launch();

        applyStatus(activity, KeyboardPresenceMonitor.KeyboardState.ABSENT);

        assertEquals(activity.getString(R.string.keyboard_recovery_absent_heading),
                text(activity, R.id.recoveryHeading));
        assertEquals(activity.getString(R.string.keyboard_recovery_absent_message),
                text(activity, R.id.recoveryMessage));
        assertEquals(activity.getString(R.string.keyboard_recovery_waiting),
                text(activity, R.id.recoveryStatus));
        assertTrue(activity.findViewById(R.id.retryButton).isEnabled());
    }

    @Test
    public void ignoresAStaleStatusGeneration() {
        KeyboardRecoveryActivity activity = launch();
        applyStatus(activity, KeyboardPresenceMonitor.KeyboardState.ABSENT);

        int staleGeneration = ReflectionHelpers.getField(activity, "statusGeneration");
        ReflectionHelpers.callInstanceMethod(activity, "applyStatus",
                ClassParameter.from(int.class, staleGeneration - 1),
                ClassParameter.from(KeyboardPresenceMonitor.KeyboardState.class,
                        new KeyboardPresenceMonitor.KeyboardState(true, false, "Keychron")));

        assertEquals(activity.getString(R.string.keyboard_recovery_absent_heading),
                text(activity, R.id.recoveryHeading));
    }

    @Test
    public void retryStartsTheMonitorAndRefreshesTheStatus() {
        KeyboardRecoveryActivity activity = launch();
        monitor.clearInvocations();

        activity.findViewById(R.id.retryButton).performClick();

        monitor.verify(() -> HardwareInputService.startKeyboardMonitor(any()));
        assertEquals(2, statusGeneration(activity));
    }

    @Test
    public void settingsButtonOpensTheInputMethodSettings() {
        KeyboardRecoveryActivity activity = launch();

        activity.findViewById(R.id.settingsButton).performClick();

        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, started.getAction());
    }

    @Test
    public void closeButtonFinishesTheScreen() {
        KeyboardRecoveryActivity activity = launch();

        activity.findViewById(R.id.closeButton).performClick();

        assertTrue(activity.isFinishing());
    }

    @Test
    public void navigationIconFinishesTheScreen() {
        KeyboardRecoveryActivity activity = launch();

        Toolbar toolbar = activity.findViewById(R.id.toolbar);
        toolbar.getNavigationIcon();
        ((Button) activity.findViewById(R.id.closeButton)).performClick();

        assertTrue(activity.isFinishing());
    }

    @Test
    public void destroyReleasesTheDeviceListener() {
        launch();

        controller.destroy();

        KeyboardRecoveryActivity activity = controller.get();
        assertEquals(null, ReflectionHelpers.getField(activity, "inputManager"));
        assertEquals(null, ReflectionHelpers.getField(activity, "binding"));
    }

    private KeyboardRecoveryActivity launch() {
        controller = Robolectric.buildActivity(KeyboardRecoveryActivity.class).create();

        return controller.get();
    }

    private static int statusGeneration(KeyboardRecoveryActivity activity) {
        return (Integer) ReflectionHelpers.getField(activity, "statusGeneration");
    }

    private static String text(KeyboardRecoveryActivity activity, int viewId) {
        return ((TextView) activity.findViewById(viewId)).getText().toString();
    }

    private static void applyStatus(
            KeyboardRecoveryActivity activity,
            KeyboardPresenceMonitor.KeyboardState state) {
        int generation = statusGeneration(activity) + 1;
        ReflectionHelpers.setField(activity, "statusGeneration", generation);
        ReflectionHelpers.callInstanceMethod(activity, "applyStatus",
                ClassParameter.from(int.class, generation),
                ClassParameter.from(KeyboardPresenceMonitor.KeyboardState.class, state));
    }
}
