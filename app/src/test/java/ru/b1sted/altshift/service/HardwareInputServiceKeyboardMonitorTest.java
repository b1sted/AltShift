package ru.b1sted.altshift.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowLooper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import ru.b1sted.altshift.storage.HotkeyRepository;
import ru.b1sted.altshift.ui.SwitchBackActivity;

/**
 * Covers the process-wide keyboard monitor nested in {@link HardwareInputService}.
 *
 * <p>The monitor is built through its private constructor and driven directly:
 * every Robolectric background looper is paused, so the input thread never
 * executes a queued task behind the test and all assertions run on the test
 * thread, where the static mocks apply.</p>
 */
@RunWith(RobolectricTestRunner.class)
public final class HardwareInputServiceKeyboardMonitorTest {

    private static final String KEYBOARD_NAME = "Test Keyboard";

    private final List<HandlerThread> inputThreads = new ArrayList<>();

    private Application application;
    private Class<?> monitorClass;

    @Before
    public void setUp() throws Exception {
        application = ApplicationProvider.getApplicationContext();
        monitorClass = monitorClass();

        resetProcessState();
    }

    @After
    public void tearDown() throws Exception {
        for (HandlerThread thread : inputThreads) {
            thread.quit();
        }

        inputThreads.clear();
        resetProcessState();
    }

    @Test
    public void attachedKeyboardSwitchesToAltShiftAndStopsTheWatchdog() throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(true);
        Object monitor = newMonitor();
        attachService(monitor);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            switcher.when(() -> InputMethodSwitcher.switchToAltShift(any())).thenReturn(true);

            invoke(monitor, "applyKeyboardState", booleanTriple(), true, false, true);

            watchdog.verify(() -> KeyboardWatchdogService.stop(any()));
            notification.verify(() -> KeyboardNotification.cancel(any()));
            overlay.verify(KeyboardPromptOverlay::dismissActive);
            overlay.verify(() -> KeyboardPromptOverlay.show(any(), any(), any()), never());
        }
    }

    @Test
    public void attachedKeyboardKeepsTheWatchdogAndPromptsWhenAnotherImeStaysActive()
            throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(true);
        Object monitor = newMonitor();
        attachService(monitor);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            switcher.when(() -> InputMethodSwitcher.switchToAltShift(any())).thenReturn(false);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);
            overlay.when(() -> KeyboardPromptOverlay.show(any(), any(), any())).thenReturn(true);

            invoke(monitor, "applyKeyboardState", booleanTriple(), true, false, true);

            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any(), eq(true)));
            watchdog.verify(() -> KeyboardWatchdogService.stop(any()), never());
            notification.verify(() -> KeyboardNotification.cancel(any()));

            ShadowLooper.idleMainLooper();

            overlay.verify(() -> KeyboardPromptOverlay.show(any(), any(), any()));
            switcher.verify(() -> InputMethodSwitcher.resetStylusHandwritingSession(any()));
        }
    }

    @Test
    public void attachedKeyboardStopsTheWatchdogWhenAltShiftIsAlreadyActive() throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(false);
        Object monitor = newMonitor();
        attachService(monitor);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);

            invoke(monitor, "applyKeyboardState", booleanTriple(), true, false, true);

            watchdog.verify(() -> KeyboardWatchdogService.stop(any()));
            notification.verify(() -> KeyboardNotification.cancel(any()));
            overlay.verify(KeyboardPromptOverlay::dismissActive);
            overlay.verify(() -> KeyboardPromptOverlay.show(any(), any(), any()), never());
        }
    }

    @Test
    public void attachedKeyboardWithoutABoundServiceSkipsTheStylusReset() throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(true);
        Object monitor = newMonitor();
        prepareMonitorState(monitor, true, false, true);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            switcher.when(() -> InputMethodSwitcher.switchToAltShift(any())).thenReturn(false);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);
            overlay.when(() -> KeyboardPromptOverlay.show(any(), any(), any())).thenReturn(true);

            invoke(monitor, "applyKeyboardState", booleanTriple(), true, false, true);
            ShadowLooper.idleMainLooper();

            switcher.verify(
                    () -> InputMethodSwitcher.resetStylusHandwritingSession(any()), never());
            overlay.verify(() -> KeyboardPromptOverlay.show(any(), any(), any()));
        }
    }

    @Test
    public void disabledKeyboardRunsTheDetachHandOffAndPostsOnlyAQuietHint()
            throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(true);
        Object monitor = newMonitor();
        prepareMonitorState(monitor, false, true, true);
        attachService(monitor);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            invoke(monitor, "applyKeyboardState", booleanTriple(), false, true, true);

            watchdog.verify(() -> KeyboardWatchdogService.startWhileDetached(any()));
            notification.verify(
                    () -> KeyboardNotification.showDisabled(any(), eq(KEYBOARD_NAME)));
            overlay.verify(KeyboardPromptOverlay::dismissActive);
            overlay.verify(() -> KeyboardPromptOverlay.show(any(), any(), any()), never());
            switcher.verify(() -> InputMethodSwitcher.switchToAltShift(any()), never());
        }
    }

    @Test
    public void disabledKeyboardWithoutAnAlternativeImeKeepsTheWatchdog() throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(true);
        Object monitor = newMonitor();
        prepareMonitorState(monitor, false, true, false);
        attachService(monitor);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            invoke(monitor, "applyKeyboardState", booleanTriple(), false, true, false);

            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any(), eq(false)));
            watchdog.verify(() -> KeyboardWatchdogService.startWhileDetached(any()), never());
            notification.verify(
                    () -> KeyboardNotification.showDisabled(any(), eq(KEYBOARD_NAME)));
        }
    }

    @Test
    public void detachedKeyboardRespectsAutoSwitchSuppression() throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(true);
        HardwareInputService.setAutoSwitchSuppressed(true);
        Object monitor = newMonitor();
        prepareMonitorState(monitor, false, false, true);
        attachService(monitor);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            invoke(monitor, "applyKeyboardState", booleanTriple(), false, false, true);

            overlay.verify(KeyboardPromptOverlay::dismissActive);
            notification.verify(() -> KeyboardNotification.cancel(any()));
            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any(), eq(false)));
            watchdog.verify(() -> KeyboardWatchdogService.startWhileDetached(any()), never());
            notification.verify(() -> KeyboardNotification.showDisabled(any(), any()), never());
        }
    }

    @Test
    public void detachedKeyboardWithoutTheAutoSwitchPreferenceKeepsTheWatchdog()
            throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(false);
        Object monitor = newMonitor();
        prepareMonitorState(monitor, false, false, true);
        attachService(monitor);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            invoke(monitor, "applyKeyboardState", booleanTriple(), false, false, true);

            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any(), eq(false)));
            watchdog.verify(() -> KeyboardWatchdogService.startWhileDetached(any()), never());
        }
    }

    @Test
    public void reconcilePublishesTheResolvedStateToTheBoundService() throws Exception {
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(true);
        Object monitor = newMonitor();
        prepareMonitorState(monitor, false, false, false);
        HardwareInputService service = attachService(monitor);

        try (MockedStatic<KeyboardPresenceMonitor> presence =
                     mockStatic(KeyboardPresenceMonitor.class);
             MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardWarningNotification> warning =
                     mockStatic(KeyboardWarningNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            presence.when(() -> KeyboardPresenceMonitor.readState(any()))
                    .thenReturn(new KeyboardPresenceMonitor.KeyboardState(
                            true, false, "Desk Keyboard"));
            switcher.when(() -> InputMethodSwitcher.hasAlternativeInputMethod(any()))
                    .thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(false);
            switcher.when(() -> InputMethodSwitcher.switchToAltShift(any())).thenReturn(false);

            invoke(monitor, "reconcile", new Class<?>[0]);

            assertTrue(readBoolean(monitor, "keyboardPresent"));
            assertFalse(readBoolean(monitor, "keyboardDisabled"));
            assertEquals("Desk Keyboard", read(monitor, "keyboardName"));
            assertTrue(readBoolean(service, "keyboardPresent"));
            assertTrue(readBoolean(service, "alternativeImeAvailable"));
            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any(), eq(true), eq(false)));
            notification.verify(() -> KeyboardNotification.cancel(any()));
        }
    }

    @Test
    public void reconcileDoesNotApplyATransitionWhenNothingChanged() throws Exception {
        Object monitor = newMonitor();
        prepareMonitorState(monitor, false, false, true);
        attachService(monitor);

        try (MockedStatic<KeyboardPresenceMonitor> presence =
                     mockStatic(KeyboardPresenceMonitor.class);
             MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class);
             MockedStatic<KeyboardWarningNotification> warning =
                     mockStatic(KeyboardWarningNotification.class);
             MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {

            presence.when(() -> KeyboardPresenceMonitor.readState(any()))
                    .thenReturn(KeyboardPresenceMonitor.KeyboardState.ABSENT);
            switcher.when(() -> InputMethodSwitcher.hasAlternativeInputMethod(any()))
                    .thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(false);

            invoke(monitor, "reconcile", new Class<?>[0]);

            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any(), eq(false), eq(false)));
            notification.verify(() -> KeyboardNotification.cancel(any()));
            notification.verify(() -> KeyboardNotification.showDisabled(any(), any()), never());
            overlay.verify(KeyboardPromptOverlay::dismissActive, never());
        }
    }

    @Test
    public void runReconcileSwallowsRuntimeFailures() throws Exception {
        Object monitor = newMonitor();

        try (MockedStatic<KeyboardPresenceMonitor> presence =
                     mockStatic(KeyboardPresenceMonitor.class)) {
            presence.when(() -> KeyboardPresenceMonitor.readState(any()))
                    .thenThrow(new RuntimeException("device scan failed"));

            invoke(monitor, "runReconcile", new Class<?>[0]);
        }
    }

    @Test
    public void inputMethodSettingsChangeCancelsAlertsAndReconcilesTheWatchdog()
            throws Exception {
        Object monitor = newMonitor();

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class)) {

            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);

            invoke(monitor, "onInputMethodSettingsChanged", new Class<?>[0]);

            notification.verify(() -> KeyboardNotification.cancel(any()));
            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any()));
        }
    }

    @Test
    public void dismissedPromptPostsTheStandardReminderWhileTheKeyboardIsPresent()
            throws Exception {
        Object monitor = newMonitor();
        prepareMonitorState(monitor, true, false, true);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class)) {

            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);

            invoke(monitor, "onPromptDismissed", new Class<?>[0]);

            notification.verify(() -> KeyboardNotification.showInactive(any()));
        }
    }

    @Test
    public void dismissedPromptStaysSilentWhenTheKeyboardIsGone() throws Exception {
        Object monitor = newMonitor();
        prepareMonitorState(monitor, false, false, true);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class)) {

            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);

            invoke(monitor, "onPromptDismissed", new Class<?>[0]);

            notification.verify(() -> KeyboardNotification.showInactive(any()), never());
        }
    }

    @Test
    public void dismissedPromptStaysSilentWhenAltShiftIsActive() throws Exception {
        Object monitor = newMonitor();
        prepareMonitorState(monitor, true, false, true);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class)) {

            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);

            invoke(monitor, "onPromptDismissed", new Class<?>[0]);

            notification.verify(() -> KeyboardNotification.showInactive(any()), never());
        }
    }

    @Test
    public void pickerRequestDismissesTheOverlayAndStartsTheTrampoline() throws Exception {
        Object monitor = newMonitor();

        try (MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class)) {
            invoke(monitor, "requestPickerSwitch", new Class<?>[0]);

            overlay.verify(KeyboardPromptOverlay::dismissActive);
        }

        Intent started = Shadows.shadowOf(application).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(SwitchBackActivity.class.getName(),
                started.getComponent().getClassName());
    }

    @Test
    public void reconnectPromptSurvivesAnUnavailableOverlay() throws Exception {
        Object monitor = newMonitor();

        try (MockedStatic<KeyboardPromptOverlay> overlay =
                     mockStatic(KeyboardPromptOverlay.class);
             MockedStatic<KeyboardNotification> notification =
                     mockStatic(KeyboardNotification.class)) {

            overlay.when(() -> KeyboardPromptOverlay.show(any(), any(), any()))
                    .thenReturn(false);

            invoke(monitor, "showReconnectPrompt", new Class<?>[0]);

            notification.verify(() -> KeyboardNotification.cancel(any()));
            overlay.verify(() -> KeyboardPromptOverlay.show(any(), any(), any()));
        }
    }

    @Test
    public void softKeyboardSwitchOpensSettingsWhenNoAlternativeImeExists() throws Exception {
        Object monitor = newMonitor();
        prepareMonitorState(monitor, false, false, false);

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class)) {
            invoke(monitor, "switchToSoftKeyboard", new Class<?>[]{boolean.class}, true);
            ShadowLooper.idleMainLooper();

            switcher.verify(() -> InputMethodSwitcher.switchToSoftKeyboard(any()), never());
        }

        Intent started = Shadows.shadowOf(application).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, started.getAction());
    }

    @Test
    public void settingsSwitchKeepsTheWatchdogAliveAfterASuccessfulHandOff() throws Exception {
        Object monitor = newMonitor();

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class)) {

            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(any()))
                    .thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.switchToSoftKeyboard(any())).thenReturn(true);

            invoke(monitor, "applySettingsSwitchAndWatchdog", new Class<?>[0]);

            watchdog.verify(() -> KeyboardWatchdogService.startWhileDetached(any()));
        }
    }

    @Test
    public void settingsSwitchFallsBackToTheWatchdogWhenTheWriteIsDenied() throws Exception {
        Object monitor = newMonitor();

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class)) {

            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(any()))
                    .thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.switchToSoftKeyboard(any()))
                    .thenReturn(false);

            invoke(monitor, "applySettingsSwitchAndWatchdog", new Class<?>[0]);

            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any(), eq(false)));
            watchdog.verify(() -> KeyboardWatchdogService.startWhileDetached(any()), never());
        }
    }

    @Test
    public void settingsSwitchIsSkippedWhileAnotherImeIsActive() throws Exception {
        Object monitor = newMonitor();

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class);
             MockedStatic<KeyboardWatchdogService> watchdog =
                     mockStatic(KeyboardWatchdogService.class)) {

            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);

            invoke(monitor, "applySettingsSwitchAndWatchdog", new Class<?>[0]);

            switcher.verify(() -> InputMethodSwitcher.switchToSoftKeyboard(any()), never());
            watchdog.verify(() -> KeyboardWatchdogService.reconcile(any(), eq(false)));
        }
    }

    @Test
    public void singleKeyboardWarningIsPostedOnlyOnce() throws Exception {
        Object monitor = newMonitor();

        try (MockedStatic<KeyboardWarningNotification> warning =
                     mockStatic(KeyboardWarningNotification.class)) {
            warning.when(() -> KeyboardWarningNotification.show(any())).thenReturn(true);

            invoke(monitor, "updateWarningNotification", new Class<?>[]{boolean.class}, true);
            invoke(monitor, "updateWarningNotification", new Class<?>[]{boolean.class}, true);

            warning.verify(() -> KeyboardWarningNotification.show(any()));
            assertTrue(readBoolean(monitor, "warningPosted"));
        }
    }

    @Test
    public void singleKeyboardWarningIsClearedWhenItIsNoLongerRequired() throws Exception {
        Object monitor = newMonitor();
        write(monitor, "warningPosted", Boolean.TRUE);

        try (MockedStatic<KeyboardWarningNotification> warning =
                     mockStatic(KeyboardWarningNotification.class)) {
            invoke(monitor, "updateWarningNotification", new Class<?>[]{boolean.class}, false);

            warning.verify(() -> KeyboardWarningNotification.cancel(any()));
            assertFalse(readBoolean(monitor, "warningPosted"));
        }
    }

    @Test
    public void scheduleCheckIsANoOpWithoutAMonitor() throws Exception {
        invokeStatic("scheduleCheck", new Class<?>[0]);

        assertNull(staticField(monitorClass, "instance").get(null));
    }

    @Test
    public void softKeyboardRequestIsANoOpWithoutAMonitor() throws Exception {
        invokeStatic("requestSoftKeyboardSwitch", new Class<?>[]{boolean.class}, true);

        assertNull(staticField(monitorClass, "instance").get(null));
    }

    @Test
    public void ensureStartedIgnoresANullContext() throws Exception {
        invokeStatic("ensureStarted", new Class<?>[]{Context.class}, new Object[]{null});

        assertNull(staticField(monitorClass, "instance").get(null));
    }

    @Test
    public void acquirePublishesTheMonitorSnapshotAndReleaseDropsTheService()
            throws Exception {
        HardwareInputService service = newService();
        invokeStatic("ensureStarted", new Class<?>[]{Context.class}, new Object[]{application});

        // The constructor's initial check runs on the input thread, so the
        // monitor has to settle before the snapshot can be compared with it.
        Object monitor = staticField(monitorClass, "instance").get(null);
        assertNotNull(monitor);
        inputThreads.add((HandlerThread) read(monitor, "inputThread"));
        quiesce(monitor);

        Object state = invokeStatic(
                "acquire", new Class<?>[]{HardwareInputService.class}, service);

        assertEquals(readBoolean(monitor, "keyboardPresent"),
                stateComponent(state, "keyboardPresent"));
        assertEquals(readBoolean(monitor, "keyboardDisabled"),
                stateComponent(state, "keyboardDisabled"));
        assertEquals(readBoolean(monitor, "alternativeImeAvailable"),
                stateComponent(state, "alternativeImeAvailable"));

        invokeStatic("release", new Class<?>[]{HardwareInputService.class}, service);

        WeakReference<?> reference = (WeakReference<?>) read(monitor, "serviceRef");
        assertNull(reference.get());
    }

    @Test
    public void ensureStartedReusesTheExistingMonitor() throws Exception {
        HardwareInputService service = newService();
        invokeStatic("acquire", new Class<?>[]{HardwareInputService.class}, service);

        Object first = staticField(monitorClass, "instance").get(null);
        quiesce(first);
        inputThreads.add((HandlerThread) read(first, "inputThread"));

        invokeStatic("ensureStarted", new Class<?>[]{Context.class}, application);

        assertSame(first, staticField(monitorClass, "instance").get(null));
    }

    private Object newMonitor() throws Exception {
        Constructor<?> constructor = monitorClass.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);

        Object monitor = constructor.newInstance(application);
        inputThreads.add((HandlerThread) read(monitor, "inputThread"));
        quiesce(monitor);

        return monitor;
    }

    /**
     * The input looper executes posted tasks on its own thread as soon as they
     * are queued, so the initial check posted by the constructor would race
     * with the state a test prepares. Pause the looper, let whatever already
     * started finish, and drop the queued remainder.
     */
    private static void quiesce(Object monitor) throws Exception {
        HandlerThread thread = (HandlerThread) read(monitor, "inputThread");
        ShadowLooper inputLooper = Shadows.shadowOf(thread.getLooper());
        inputLooper.pause();

        Handler inputHandler = (Handler) read(monitor, "inputHandler");
        for (int attempt = 0; attempt < 200 && !inputLooper.isIdle(); attempt++) {
            Thread.sleep(5L);
        }
        inputHandler.removeCallbacksAndMessages(null);
    }

    private HardwareInputService newService() {
        return Robolectric.buildService(
                HardwareInputService.class,
                new Intent(application, HardwareInputService.class)).get();
    }

    private HardwareInputService attachService(Object monitor) throws Exception {
        HardwareInputService service = newService();
        write(monitor, "serviceRef", new WeakReference<>(service));

        return service;
    }

    private static void prepareMonitorState(
            Object monitor, boolean present, boolean disabled, boolean alternative)
            throws Exception {
        write(monitor, "keyboardPresent", present);
        write(monitor, "keyboardDisabled", disabled);
        write(monitor, "alternativeImeAvailable", alternative);
        write(monitor, "keyboardName", KEYBOARD_NAME);
        write(monitor, "initialized", Boolean.TRUE);
        write(monitor, "warningPosted", Boolean.FALSE);
        write(monitor, "serviceRef", new WeakReference<HardwareInputService>(null));
    }

    private Object invoke(Object target, String name, Class<?>[] types, Object... arguments)
            throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);

        return method.invoke(target, arguments);
    }

    private Object invokeStatic(String name, Class<?>[] types, Object... arguments)
            throws Exception {
        Method method = monitorClass.getDeclaredMethod(name, types);
        method.setAccessible(true);

        return method.invoke(null, arguments);
    }

    private static boolean stateComponent(Object state, String name) throws Exception {
        Method accessor = state.getClass().getDeclaredMethod(name);
        accessor.setAccessible(true);

        return (Boolean) accessor.invoke(state);
    }

    private static Class<?>[] booleanTriple() {
        return new Class<?>[]{boolean.class, boolean.class, boolean.class};
    }

    private static void write(Object target, String name, Object value) throws Exception {
        instanceField(target.getClass(), name).set(target, value);
    }

    private static Object read(Object target, String name) throws Exception {
        return instanceField(target.getClass(), name).get(target);
    }

    private static boolean readBoolean(Object target, String name) throws Exception {
        return instanceField(target.getClass(), name).getBoolean(target);
    }

    private static Field instanceField(Class<?> type, String name)
            throws NoSuchFieldException {
        Class<?> current = type;

        while (current != null) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);

                return field;
            } catch (NoSuchFieldException exception) {
                current = current.getSuperclass();
            }
        }

        throw new NoSuchFieldException(name);
    }

    private static Field staticField(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);

        return field;
    }

    private static Class<?> monitorClass() {
        for (Class<?> candidate : HardwareInputService.class.getDeclaredClasses()) {
            if ("KeyboardMonitor".equals(candidate.getSimpleName())) {
                return candidate;
            }
        }

        throw new IllegalStateException("KeyboardMonitor is missing");
    }

    private void resetProcessState() throws Exception {
        staticField(HotkeyRepository.class, "instance").set(null, null);
        staticField(HardwareInputService.class, "autoSwitchSuppressed")
                .set(null, Boolean.FALSE);
        staticField(monitorClass, "instance").set(null, null);
    }
}
