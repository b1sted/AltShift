package ru.b1sted.altshift.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;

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
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.util.concurrent.TimeUnit;

import ru.b1sted.altshift.service.InputMethodSwitcher;
import ru.b1sted.altshift.service.KeyboardNotification;
import ru.b1sted.altshift.service.KeyboardPromptOverlay;

/**
 * Covers the transparent picker trampoline: the launch flags, the delayed
 * picker request, the grading of the dismissed picker and the silent timeout.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class SwitchBackActivityTest {

    private Application application;
    private MockedStatic<KeyboardPromptOverlay> overlay;
    private MockedStatic<KeyboardNotification> notification;
    private MockedStatic<InputMethodSwitcher> switcher;
    private ActivityController<SwitchBackActivity> controller;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();
        overlay = mockStatic(KeyboardPromptOverlay.class);
        notification = mockStatic(KeyboardNotification.class);
        switcher = mockStatic(InputMethodSwitcher.class);
    }

    @After
    public void tearDown() {
        switcher.close();
        notification.close();
        overlay.close();
    }

    @Test
    public void startAddsTheLaunchFlags() {
        SwitchBackActivity.start(application);

        Intent started = shadowOf(application).getNextStartedActivity();
        assertNotNull(started);
        assertEqualsComponent(started);
    }

    @Test
    public void startIgnoresANullContext() {
        SwitchBackActivity.start(null);
    }

    @Test
    public void onCreateDismissesThePromptAndResetsStylusHandwriting() {
        launch();

        overlay.verify(KeyboardPromptOverlay::dismissActive);
        switcher.verify(() -> InputMethodSwitcher.resetStylusHandwritingSession(any()));
    }

    @Test
    public void onCreateRegistersATextEditorClient() {
        SwitchBackActivity activity = launch();

        View root = activity.findViewById(android.R.id.content);
        assertTrue(root instanceof ViewGroup);
        assertTrue(((ViewGroup) root).getChildCount() > 0);
        assertNotNull(ReflectionHelpers.getField(activity, "inputClient"));
    }

    @Test
    public void firstFocusOnlySchedulesThePicker() {
        SwitchBackActivity activity = launch();

        activity.onWindowFocusChanged(true);

        assertTrue(flag(activity, "pickerScheduled"));
        assertFalse(flag(activity, "pickerRequested"));
    }

    @Test
    public void repeatedFocusBeforeTheDelayDoesNotReschedule() {
        SwitchBackActivity activity = launch();

        activity.onWindowFocusChanged(true);
        activity.onWindowFocusChanged(true);

        assertTrue(flag(activity, "pickerScheduled"));
    }

    @Test
    public void focusChurnBeforeThePickerAppearedIsNotGraded() {
        SwitchBackActivity activity = launch();

        activity.onWindowFocusChanged(true);
        activity.onWindowFocusChanged(false);
        activity.onWindowFocusChanged(true);

        notification.verify(() -> KeyboardNotification.showInactiveHeadsUp(any()), never());
        notification.verify(() -> KeyboardNotification.cancel(any()), never());
        assertFalse(activity.isFinishing());
    }

    @Test
    public void dismissedPickerPostsTheHeadsUpReminderWhileAltShiftIsInactive() {
        SwitchBackActivity activity = launch();
        switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);
        requestPicker(activity);

        activity.onWindowFocusChanged(false);
        activity.onWindowFocusChanged(true);

        notification.verify(() -> KeyboardNotification.showInactiveHeadsUp(any()));
        assertTrue(flag(activity, "pickerDismissed"));
        assertTrue(activity.isFinishing());
    }

    @Test
    public void dismissedPickerCancelsTheAlertWhenAltShiftIsActiveAgain() {
        SwitchBackActivity activity = launch();
        switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);
        requestPicker(activity);

        activity.onWindowFocusChanged(false);
        activity.onWindowFocusChanged(true);

        notification.verify(() -> KeyboardNotification.cancel(any()));
        notification.verify(() -> KeyboardNotification.showInactiveHeadsUp(any()), never());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void gradedPickerIsNotGradedTwice() {
        SwitchBackActivity activity = launch();
        switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);
        requestPicker(activity);

        activity.onWindowFocusChanged(false);
        activity.onWindowFocusChanged(true);
        activity.onWindowFocusChanged(false);
        activity.onWindowFocusChanged(true);

        notification.verify(() -> KeyboardNotification.showInactiveHeadsUp(any()));
    }

    @Test
    public void safetyTimeoutFinishesWithoutANotification() {
        SwitchBackActivity activity = launch();

        ShadowLooper.idleMainLooper(15, TimeUnit.SECONDS);

        assertTrue(activity.isFinishing());
        notification.verify(() -> KeyboardNotification.showInactiveHeadsUp(any()), never());
        notification.verify(() -> KeyboardNotification.cancel(any()), never());
    }

    @Test
    public void destroyDropsThePendingPickerRequest() {
        SwitchBackActivity activity = launch();
        activity.onWindowFocusChanged(true);

        controller.destroy();
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);

        assertTrue(activity.isDestroyed());
    }

    private SwitchBackActivity launch() {
        controller = Robolectric.buildActivity(SwitchBackActivity.class).create();

        return controller.get();
    }

    /**
     * Drives the trampoline up to the point where the system picker was
     * requested and the activity waits for focus to come back.
     */
    private static void requestPicker(SwitchBackActivity activity) {
        activity.onWindowFocusChanged(true);
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS);
        assertTrue(flag(activity, "pickerRequested"));
    }

    private static boolean flag(SwitchBackActivity activity, String name) {
        return (Boolean) ReflectionHelpers.getField(activity, name);
    }

    private static void assertEqualsComponent(Intent started) {
        org.junit.Assert.assertEquals(
                SwitchBackActivity.class.getName(), started.getComponent().getClassName());
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0);
    }
}
