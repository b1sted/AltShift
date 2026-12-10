package ru.b1sted.altshift.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowService;
import org.robolectric.shadows.ShadowSettings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.storage.HotkeyRepository;
import ru.b1sted.altshift.ui.KeyboardRecoveryActivity;

/**
 * Covers the watchdog start/stop decision logic, the three notification
 * variants and the guarded foreground-service promotion.
 */
@RunWith(RobolectricTestRunner.class)
public final class KeyboardWatchdogServiceTest {

    private static final int NOTIFICATION_ID = 3001;
    private static final String EXTRA_KEYBOARD_PRESENT = "keyboard_present";
    private static final String EXTRA_KEYBOARD_DISABLED = "keyboard_disabled";
    private static final String EXTRA_HANDOFF = "handoff";

    private Application application;

    @Before
    public void setUp() throws Exception {
        application = ApplicationProvider.getApplicationContext();

        resetProcessState();
    }

    @After
    public void tearDown() throws Exception {
        resetProcessState();
    }

    @Test
    public void startResolvesTheKeyboardStateAndStartsTheForegroundService() {
        try (MockedStatic<KeyboardPresenceMonitor> presence =
                     mockStatic(KeyboardPresenceMonitor.class)) {
            presence.when(() -> KeyboardPresenceMonitor.readState(any()))
                    .thenReturn(new KeyboardPresenceMonitor.KeyboardState(true, false, null));

            KeyboardWatchdogService.start(application);
        }

        Intent started = Shadows.shadowOf(application).getNextStartedService();
        assertNotNull(started);
        assertEquals(KeyboardWatchdogService.class.getName(),
                started.getComponent().getClassName());
        assertTrue(started.getBooleanExtra(EXTRA_KEYBOARD_PRESENT, false));
        assertFalse(started.getBooleanExtra(EXTRA_KEYBOARD_DISABLED, true));
        assertFalse(started.getBooleanExtra(EXTRA_HANDOFF, true));
    }

    @Test
    public void startWithAnExplicitStateForwardsBothFlags() {
        KeyboardWatchdogService.start(application, false, true);

        Intent started = Shadows.shadowOf(application).getNextStartedService();
        assertNotNull(started);
        assertFalse(started.getBooleanExtra(EXTRA_KEYBOARD_PRESENT, true));
        assertTrue(started.getBooleanExtra(EXTRA_KEYBOARD_DISABLED, false));
    }

    @Test
    public void startIgnoresANullContext() {
        KeyboardWatchdogService.start(null);

        assertNull(Shadows.shadowOf(application).getNextStartedService());
    }

    @Test
    public void startWhileDetachedStopsTheServiceWhenMonitoringIsUnavailable() {
        KeyboardWatchdogService.startWhileDetached(application);

        assertNull(Shadows.shadowOf(application).getNextStartedService());
        Intent stopped = Shadows.shadowOf(application).getNextStoppedService();
        assertNotNull(stopped);
        assertEquals(KeyboardWatchdogService.class.getName(),
                stopped.getComponent().getClassName());
    }

    @Test
    public void startWhileDetachedMarksTheHandOffExtra() {
        prepareMonitoringAvailable();

        try (MockedStatic<KeyboardPresenceMonitor> presence =
                     mockStatic(KeyboardPresenceMonitor.class);
             MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {

            presence.when(() -> KeyboardPresenceMonitor.readState(any()))
                    .thenReturn(KeyboardPresenceMonitor.KeyboardState.ABSENT);
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);

            KeyboardWatchdogService.startWhileDetached(application);
        }

        Intent started = Shadows.shadowOf(application).getNextStartedService();
        assertNotNull(started);
        assertTrue(started.getBooleanExtra(EXTRA_HANDOFF, false));
        assertFalse(started.getBooleanExtra(EXTRA_KEYBOARD_PRESENT, true));
    }

    @Test
    public void startWhileDetachedIgnoresANullContext() {
        KeyboardWatchdogService.startWhileDetached(null);

        assertNull(Shadows.shadowOf(application).getNextStartedService());
        assertNull(Shadows.shadowOf(application).getNextStoppedService());
    }

    @Test
    public void stopStopsTheWatchdogService() {
        KeyboardWatchdogService.stop(application);

        Intent stopped = Shadows.shadowOf(application).getNextStoppedService();
        assertNotNull(stopped);
        assertEquals(KeyboardWatchdogService.class.getName(),
                stopped.getComponent().getClassName());
    }

    @Test
    public void stopIgnoresANullContext() {
        KeyboardWatchdogService.stop(null);

        assertNull(Shadows.shadowOf(application).getNextStoppedService());
    }

    @Test
    public void reconcileStopsTheServiceWhenAltShiftIsActive() {
        prepareMonitoringAvailable();

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);

            KeyboardWatchdogService.reconcile(application, false, false);
        }

        assertNull(Shadows.shadowOf(application).getNextStartedService());
        assertNotNull(Shadows.shadowOf(application).getNextStoppedService());
    }

    @Test
    public void reconcileStartsTheServiceWithTheResolvedState() {
        prepareMonitoringAvailable();

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);

            KeyboardWatchdogService.reconcile(application, true, false);
        }

        Intent started = Shadows.shadowOf(application).getNextStartedService();
        assertNotNull(started);
        assertTrue(started.getBooleanExtra(EXTRA_KEYBOARD_PRESENT, false));
        assertFalse(started.getBooleanExtra(EXTRA_HANDOFF, true));
    }

    @Test
    public void reconcileReadsTheKeyboardStateWhenNoneIsProvided() {
        prepareMonitoringAvailable();

        try (MockedStatic<KeyboardPresenceMonitor> presence =
                     mockStatic(KeyboardPresenceMonitor.class);
             MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {

            presence.when(() -> KeyboardPresenceMonitor.readState(any()))
                    .thenReturn(new KeyboardPresenceMonitor.KeyboardState(false, true, null));
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);

            KeyboardWatchdogService.reconcile(application);
        }

        Intent started = Shadows.shadowOf(application).getNextStartedService();
        assertNotNull(started);
        assertFalse(started.getBooleanExtra(EXTRA_KEYBOARD_PRESENT, true));
        assertTrue(started.getBooleanExtra(EXTRA_KEYBOARD_DISABLED, false));
    }

    @Test
    public void reconcileIgnoresANullContext() {
        KeyboardWatchdogService.reconcile(null);

        assertNull(Shadows.shadowOf(application).getNextStartedService());
        assertNull(Shadows.shadowOf(application).getNextStoppedService());
    }

    @Test
    public void isMonitoringRequiredIsFalseWhileAltShiftIsActive() {
        prepareMonitoringAvailable();

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);

            assertFalse(KeyboardWatchdogService.isMonitoringRequired(application, true));
        }
    }

    @Test
    public void isMonitoringRequiredIgnoresTheKeyboardState() {
        prepareMonitoringAvailable();

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);

            assertTrue(KeyboardWatchdogService.isMonitoringRequired(application, true));
            assertTrue(KeyboardWatchdogService.isMonitoringRequired(application, false));
        }
    }

    @Test
    public void isMonitoringRequiredIsFalseForANullContext() {
        assertFalse(KeyboardWatchdogService.isMonitoringRequired(null, false));
    }

    @Test
    public void isMonitoringAvailableRequiresCompletedOnboarding() {
        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);

            assertFalse(KeyboardWatchdogService.isMonitoringAvailable(application));
        }
    }

    @Test
    public void isMonitoringAvailableRequiresAnEnabledAltShift() {
        HotkeyRepository.getInstance(application).setOnboardingCompleted(true);

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(false);

            assertFalse(KeyboardWatchdogService.isMonitoringAvailable(application));
        }
    }

    @Test
    public void isMonitoringAvailableAcceptsTheOverlayPath() {
        HotkeyRepository.getInstance(application).setOnboardingCompleted(true);
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(false);
        ShadowSettings.setCanDrawOverlays(true);

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);

            assertTrue(KeyboardWatchdogService.isMonitoringAvailable(application));
        }
    }

    @Test
    public void isMonitoringAvailableAcceptsTheNotificationOnlyPath() {
        HotkeyRepository.getInstance(application).setOnboardingCompleted(true);
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(false);
        ShadowSettings.setCanDrawOverlays(false);
        Shadows.shadowOf(application)
                .grantPermissions(Manifest.permission.POST_NOTIFICATIONS);

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);

            assertTrue(KeyboardWatchdogService.isMonitoringAvailable(application));
        }
    }

    @Test
    public void isMonitoringAvailableRejectsAStateWithoutAnyPath() {
        HotkeyRepository.getInstance(application).setOnboardingCompleted(true);
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(false);
        ShadowSettings.setCanDrawOverlays(false);
        notificationManager().setNotificationsEnabled(false);

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);

            assertFalse(KeyboardWatchdogService.isMonitoringAvailable(application));
        }
    }

    @Test
    public void isMonitoringAvailableIsFalseForANullContext() {
        assertFalse(KeyboardWatchdogService.isMonitoringAvailable(null));
    }

    @Test
    public void absentKeyboardNotificationUsesTheWaitingText() throws Exception {
        Notification notification = buildNotification(application, false, false);

        assertNotNull(notification);
        assertEquals(application.getString(R.string.notification_watchdog_title),
                notification.extras.getString(Notification.EXTRA_TITLE));
        assertEquals(application.getString(R.string.notification_watchdog_text),
                notification.extras.getString(Notification.EXTRA_TEXT));
        assertEquals(NotificationChannels.KEYBOARD_WATCHDOG, notification.getChannelId());
        assertNull(notification.contentIntent);
        assertNull(notification.actions);
    }

    @Test
    public void presentKeyboardNotificationUsesTheMonitoringText() throws Exception {
        Notification notification = buildNotification(application, true, false);

        assertNotNull(notification);
        assertEquals(application.getString(R.string.notification_watchdog_monitoring_title),
                notification.extras.getString(Notification.EXTRA_TITLE));
        assertEquals(application.getString(R.string.notification_watchdog_monitoring_text),
                notification.extras.getString(Notification.EXTRA_TEXT));
        assertNull(notification.contentIntent);
    }

    @Test
    public void disabledKeyboardNotificationUsesTheDisabledText() throws Exception {
        Notification notification = buildNotification(application, false, true);

        assertNotNull(notification);
        assertEquals(application.getString(R.string.notification_watchdog_disabled_title),
                notification.extras.getString(Notification.EXTRA_TITLE));
        assertEquals(application.getString(R.string.notification_watchdog_disabled_text),
                notification.extras.getString(Notification.EXTRA_TEXT));
    }

    @Test
    public void disabledKeyboardNotificationOffersTheRecoveryAction() throws Exception {
        Notification notification = buildNotification(application, false, true);

        assertNotNull(notification);
        assertNotNull(notification.contentIntent);
        assertNotNull(notification.actions);
        assertEquals(1, notification.actions.length);

        Intent saved = Shadows.shadowOf(notification.contentIntent).getSavedIntent();
        assertNotNull(saved);
        assertEquals(KeyboardRecoveryActivity.class.getName(),
                saved.getComponent().getClassName());
        assertTrue((saved.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void notificationStaysOngoingAndSilent() throws Exception {
        Notification notification = buildNotification(application, true, false);

        assertNotNull(notification);
        assertTrue((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0);
        assertEquals(NotificationChannels.KEYBOARD_WATCHDOG, notification.getChannelId());
    }

    @Test
    public void onCreateInitializesTheWatchdogChannel() throws Exception {
        KeyboardWatchdogService service = Robolectric.buildService(
                KeyboardWatchdogService.class,
                new Intent(application, KeyboardWatchdogService.class)).create().get();

        assertTrue(channelIds().contains(NotificationChannels.KEYBOARD_WATCHDOG));
        assertTrue(readStaticBoolean("running"));
        assertNotNull(service);
    }

    @Test
    public void onStartCommandPromotesTheResolvedNotification() throws Exception {
        Intent intent = new Intent(application, KeyboardWatchdogService.class);
        intent.putExtra(EXTRA_KEYBOARD_PRESENT, true);
        intent.putExtra(EXTRA_KEYBOARD_DISABLED, false);
        intent.putExtra(EXTRA_HANDOFF, true);

        KeyboardWatchdogService service = Robolectric.buildService(
                KeyboardWatchdogService.class, intent).create().get();
        int result = service.onStartCommand(intent, 0, 1);

        ShadowService shadow = Shadows.shadowOf(service);
        assertEquals(Service.START_NOT_STICKY, result);
        assertEquals(NOTIFICATION_ID, shadow.getLastForegroundNotificationId());
        assertNotNull(shadow.getLastForegroundNotification());
        assertEquals(application.getString(R.string.notification_watchdog_monitoring_title),
                shadow.getLastForegroundNotification()
                        .extras.getString(Notification.EXTRA_TITLE));
        assertTrue(readStaticBoolean("postedKeyboardPresent"));
        assertFalse(readStaticBoolean("postedKeyboardDisabled"));
    }

    @Test
    public void onStartCommandStopsItselfWhenTheForegroundPromotionIsDenied() throws Exception {
        Intent intent = new Intent(application, KeyboardWatchdogService.class);
        intent.putExtra(EXTRA_KEYBOARD_PRESENT, false);
        intent.putExtra(EXTRA_KEYBOARD_DISABLED, false);
        intent.putExtra(EXTRA_HANDOFF, true);

        KeyboardWatchdogService service = Robolectric.buildService(
                KeyboardWatchdogService.class, intent).create().get();
        Shadows.shadowOf(service)
                .setThrowInStartForeground(new SecurityException("denied"));

        int result = service.onStartCommand(intent, 0, 1);

        assertEquals(Service.START_NOT_STICKY, result);
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void onDestroyClearsTheRunningState() throws Exception {
        KeyboardWatchdogService service = Robolectric.buildService(
                KeyboardWatchdogService.class,
                new Intent(application, KeyboardWatchdogService.class)).create().get();

        assertTrue(readStaticBoolean("running"));

        service.onDestroy();

        assertFalse(readStaticBoolean("running"));
        assertFalse(readStaticBoolean("postedKeyboardPresent"));
    }

    @Test
    public void conditionCheckStopsTheServiceWhenMonitoringIsNoLongerRequired()
            throws Exception {
        KeyboardWatchdogService service = Robolectric.buildService(
                KeyboardWatchdogService.class,
                new Intent(application, KeyboardWatchdogService.class)).create().get();

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(true);

            invokeStopIfNotRequired(service);
        }

        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void conditionCheckKeepsTheServiceWhileMonitoringIsRequired() throws Exception {
        prepareMonitoringAvailable();

        KeyboardWatchdogService service = Robolectric.buildService(
                KeyboardWatchdogService.class,
                new Intent(application, KeyboardWatchdogService.class)).create().get();

        try (MockedStatic<InputMethodSwitcher> switcher =
                     mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.isAltShiftEnabled(any())).thenReturn(true);
            switcher.when(() -> InputMethodSwitcher.isAltShiftActive(any())).thenReturn(false);

            invokeStopIfNotRequired(service);
        }

        assertFalse(Shadows.shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void startRepostsTheNotificationOnlyWhenTheKeyboardStateChanged() throws Exception {
        setStaticBoolean("running", true);
        setStaticBoolean("postedKeyboardPresent", false);
        setStaticBoolean("postedKeyboardDisabled", false);

        KeyboardWatchdogService.start(application, true, false);

        assertNull(Shadows.shadowOf(application).getNextStartedService());
        assertEquals(1, notificationManager().size());
        assertEquals(application.getString(R.string.notification_watchdog_monitoring_title),
                notificationManager().getNotification(NOTIFICATION_ID)
                        .extras.getString(Notification.EXTRA_TITLE));
        assertTrue(readStaticBoolean("postedKeyboardPresent"));
    }

    @Test
    public void startKeepsThePostedNotificationWhileTheStateIsUnchanged() throws Exception {
        setStaticBoolean("running", true);
        setStaticBoolean("postedKeyboardPresent", true);
        setStaticBoolean("postedKeyboardDisabled", false);

        KeyboardWatchdogService.start(application, true, false);

        assertNull(Shadows.shadowOf(application).getNextStartedService());
        assertEquals(0, notificationManager().size());
    }

    @Test
    public void refreshNotificationIsANoOpWhileTheServiceIsNotRunning() {
        KeyboardWatchdogService.refreshNotificationIfRunning(application);

        assertEquals(0, notificationManager().size());
    }

    @Test
    public void refreshNotificationRepostsTheCurrentVariant() throws Exception {
        setStaticBoolean("running", true);
        setStaticBoolean("postedKeyboardPresent", false);
        setStaticBoolean("postedKeyboardDisabled", true);

        KeyboardWatchdogService.refreshNotificationIfRunning(application);

        assertEquals(1, notificationManager().size());
        assertEquals(application.getString(R.string.notification_watchdog_disabled_title),
                notificationManager().getNotification(NOTIFICATION_ID)
                        .extras.getString(Notification.EXTRA_TITLE));
    }

    private void prepareMonitoringAvailable() {
        HotkeyRepository.getInstance(application).setOnboardingCompleted(true);
        HotkeyRepository.getInstance(application).saveAutoSwitchEnabled(false);
        ShadowSettings.setCanDrawOverlays(true);
    }

    private ShadowNotificationManager notificationManager() {
        NotificationManager manager = (NotificationManager)
                application.getSystemService(Context.NOTIFICATION_SERVICE);

        return Shadows.shadowOf(manager);
    }

    private List<String> channelIds() {
        List<String> ids = new ArrayList<>();
        for (NotificationChannel channel : notificationManager().getNotificationChannels()) {
            ids.add(channel.getId());
        }

        return ids;
    }

    private static Notification buildNotification(
            Context context, boolean keyboardPresent, boolean keyboardDisabled)
            throws Exception {
        Method method = KeyboardWatchdogService.class.getDeclaredMethod(
                "buildNotification", Context.class, boolean.class, boolean.class);
        method.setAccessible(true);

        return (Notification) method.invoke(null, context, keyboardPresent, keyboardDisabled);
    }

    private static void invokeStopIfNotRequired(KeyboardWatchdogService service)
            throws Exception {
        Method method = KeyboardWatchdogService.class.getDeclaredMethod("stopIfNotRequired");
        method.setAccessible(true);
        method.invoke(service);
    }

    private static boolean readStaticBoolean(String name) throws Exception {
        return staticField(name).getBoolean(null);
    }

    private static void setStaticBoolean(String name, boolean value) throws Exception {
        staticField(name).setBoolean(null, value);
    }

    private static Field staticField(String name) throws NoSuchFieldException {
        Field field = KeyboardWatchdogService.class.getDeclaredField(name);
        field.setAccessible(true);

        return field;
    }

    private static void resetProcessState() throws Exception {
        setStaticBoolean("running", false);
        setStaticBoolean("postedKeyboardPresent", false);
        setStaticBoolean("postedKeyboardDisabled", false);

        Field repository = HotkeyRepository.class.getDeclaredField("instance");
        repository.setAccessible(true);
        repository.set(null, null);
    }
}
