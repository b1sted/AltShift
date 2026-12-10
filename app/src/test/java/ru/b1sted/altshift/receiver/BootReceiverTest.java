package ru.b1sted.altshift.receiver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowApplication;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import ru.b1sted.altshift.service.HardwareInputService;
import ru.b1sted.altshift.service.InputMethodSwitcher;
import ru.b1sted.altshift.service.KeyboardNotification;
import ru.b1sted.altshift.service.KeyboardPresenceMonitor;
import ru.b1sted.altshift.service.KeyboardPromptOverlay;
import ru.b1sted.altshift.service.KeyboardWatchdogService;
import ru.b1sted.altshift.storage.HotkeyRepository;
import ru.b1sted.altshift.ui.SwitchBackActivity;
import ru.b1sted.altshift.util.PermissionHelper;

@RunWith(RobolectricTestRunner.class)
public final class BootReceiverTest {

    private static final KeyboardPresenceMonitor.KeyboardState PRESENT =
            new KeyboardPresenceMonitor.KeyboardState(true, false, "Keyboard");
    private static final KeyboardPresenceMonitor.KeyboardState ABSENT =
            new KeyboardPresenceMonitor.KeyboardState(false, false, null);
    private static final KeyboardPresenceMonitor.KeyboardState DISABLED =
            new KeyboardPresenceMonitor.KeyboardState(false, true, "Keyboard");

    private Context context;
    private HotkeyRepository repository;

    private MockedStatic<HotkeyRepository> repositoryStatic;
    private MockedStatic<InputMethodSwitcher> switcherStatic;
    private MockedStatic<PermissionHelper> permissionStatic;
    private MockedStatic<KeyboardNotification> notificationStatic;
    private MockedStatic<KeyboardPresenceMonitor> presenceStatic;
    private MockedStatic<HardwareInputService> hardwareStatic;
    private MockedStatic<KeyboardWatchdogService> watchdogStatic;
    private MockedStatic<KeyboardPromptOverlay> overlayStatic;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        resetScreenUnlockReceiver();

        repository = mock(HotkeyRepository.class);
        when(repository.isOnboardingCompleted()).thenReturn(true);
        when(repository.isAutoSwitchEnabled()).thenReturn(true);

        repositoryStatic = Mockito.mockStatic(HotkeyRepository.class);
        repositoryStatic.when(() -> HotkeyRepository.getInstance(any(Context.class)))
                .thenReturn(repository);

        switcherStatic = Mockito.mockStatic(InputMethodSwitcher.class);
        switcherStatic.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(
                        any(Context.class)))
                .thenReturn(true);
        switcherStatic.when(() -> InputMethodSwitcher.switchToAltShift(any(Context.class)))
                .thenReturn(true);
        switcherStatic.when(() -> InputMethodSwitcher.isAltShiftActive(any(Context.class)))
                .thenReturn(false);

        permissionStatic = Mockito.mockStatic(PermissionHelper.class);
        permissionStatic.when(() -> PermissionHelper.canDrawOverlays(any(Context.class)))
                .thenReturn(true);

        notificationStatic = Mockito.mockStatic(KeyboardNotification.class);
        notificationStatic.when(() -> KeyboardNotification.canPost(any(Context.class)))
                .thenReturn(true);

        presenceStatic = Mockito.mockStatic(KeyboardPresenceMonitor.class);
        presenceStatic.when(() -> KeyboardPresenceMonitor.readState(any(Context.class)))
                .thenReturn(PRESENT);
        presenceStatic.when(() -> KeyboardPresenceMonitor.isPhysicalKeyboardAvailable(
                        any(Context.class)))
                .thenReturn(true);

        hardwareStatic = Mockito.mockStatic(HardwareInputService.class);

        watchdogStatic = Mockito.mockStatic(KeyboardWatchdogService.class);

        overlayStatic = Mockito.mockStatic(KeyboardPromptOverlay.class);
        overlayStatic.when(() -> KeyboardPromptOverlay.show(
                        any(Context.class), any(Runnable.class), any(Runnable.class)))
                .thenReturn(true);
    }

    @After
    public void tearDown() {
        overlayStatic.close();
        watchdogStatic.close();
        hardwareStatic.close();
        presenceStatic.close();
        notificationStatic.close();
        permissionStatic.close();
        switcherStatic.close();
        repositoryStatic.close();
        resetScreenUnlockReceiver();
    }

    @Test
    public void ignoresNullIntent() {
        new BootReceiver().onReceive(context, null);

        assertNothingWasTouched();
    }

    @Test
    public void ignoresNullContext() {
        new BootReceiver().onReceive(null, new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertNothingWasTouched();
    }

    @Test
    public void ignoresUnrelatedAction() {
        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_SCREEN_ON));

        assertNothingWasTouched();
    }

    @Test
    public void ignoresUnknownAction() {
        new BootReceiver().onReceive(context, new Intent("ru.b1sted.altshift.CUSTOM"));

        assertNothingWasTouched();
    }

    @Test
    public void restoresAltShiftAfterBootCompleted() {
        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        hardwareStatic.verify(() -> HardwareInputService.startKeyboardMonitor(any(Context.class)));
        switcherStatic.verify(() -> InputMethodSwitcher.switchToAltShift(any(Context.class)));
        overlayStatic.verify(KeyboardPromptOverlay::dismissActive);
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(true)));
    }

    @Test
    public void restoresAltShiftAfterUserPresent() {
        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_USER_PRESENT));

        hardwareStatic.verify(() -> HardwareInputService.startKeyboardMonitor(any(Context.class)));
        switcherStatic.verify(() -> InputMethodSwitcher.switchToAltShift(any(Context.class)));
        overlayStatic.verify(KeyboardPromptOverlay::dismissActive);
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(true)));
    }

    @Test
    public void stopsWhenOnboardingIsIncomplete() {
        when(repository.isOnboardingCompleted()).thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        switcherStatic.verifyNoInteractions();
        permissionStatic.verifyNoInteractions();
        notificationStatic.verifyNoInteractions();
        assertKeyboardStateWasNeverResolved();
    }

    @Test
    public void stopsWhenNoRecoveryPathIsUsable() {
        switcherStatic.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(
                        any(Context.class)))
                .thenReturn(false);
        permissionStatic.when(() -> PermissionHelper.canDrawOverlays(any(Context.class)))
                .thenReturn(false);
        notificationStatic.when(() -> KeyboardNotification.canPost(any(Context.class)))
                .thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertKeyboardStateWasNeverResolved();
    }

    @Test
    public void proceedsWhenOnlyTheNotificationPathIsUsable() {
        switcherStatic.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(
                        any(Context.class)))
                .thenReturn(false);
        permissionStatic.when(() -> PermissionHelper.canDrawOverlays(any(Context.class)))
                .thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        hardwareStatic.verify(() -> HardwareInputService.startKeyboardMonitor(any(Context.class)));
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(true)));
    }

    @Test
    public void proceedsWhenOnlyTheOverlayPathIsUsable() {
        switcherStatic.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(
                        any(Context.class)))
                .thenReturn(false);
        notificationStatic.when(() -> KeyboardNotification.canPost(any(Context.class)))
                .thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        hardwareStatic.verify(() -> HardwareInputService.startKeyboardMonitor(any(Context.class)));
        overlayStatic.verify(() -> KeyboardPromptOverlay.show(
                any(Context.class), any(Runnable.class), any(Runnable.class)));
    }

    @Test
    public void proceedsWhenOnlyTheAutomaticSwitchPathIsUsable() {
        permissionStatic.when(() -> PermissionHelper.canDrawOverlays(any(Context.class)))
                .thenReturn(false);
        notificationStatic.when(() -> KeyboardNotification.canPost(any(Context.class)))
                .thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        switcherStatic.verify(() -> InputMethodSwitcher.switchToAltShift(any(Context.class)));
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(true)));
    }

    @Test
    public void requiresBothThePreferenceAndTheSecureSettingsPermission() {
        when(repository.isAutoSwitchEnabled()).thenReturn(false);
        permissionStatic.when(() -> PermissionHelper.canDrawOverlays(any(Context.class)))
                .thenReturn(false);
        notificationStatic.when(() -> KeyboardNotification.canPost(any(Context.class)))
                .thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertKeyboardStateWasNeverResolved();
    }

    @Test
    public void requiresTheSecureSettingsPermissionForTheAutomaticSwitch() {
        switcherStatic.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(
                        any(Context.class)))
                .thenReturn(false);
        permissionStatic.when(() -> PermissionHelper.canDrawOverlays(any(Context.class)))
                .thenReturn(false);
        notificationStatic.when(() -> KeyboardNotification.canPost(any(Context.class)))
                .thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertKeyboardStateWasNeverResolved();
    }

    @Test
    public void reconcilesAMissingKeyboardAsDetached() {
        presenceStatic.when(() -> KeyboardPresenceMonitor.readState(any(Context.class)))
                .thenReturn(ABSENT);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        hardwareStatic.verify(() -> HardwareInputService.startKeyboardMonitor(any(Context.class)));
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(false)));
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), anyBoolean(), anyBoolean()), never());
        switcherStatic.verify(
                () -> InputMethodSwitcher.switchToAltShift(any(Context.class)), never());
        overlayStatic.verifyNoInteractions();
    }

    @Test
    public void reconcilesADisabledKeyboardExactlyLikeAMissingOne() {
        presenceStatic.when(() -> KeyboardPresenceMonitor.readState(any(Context.class)))
                .thenReturn(DISABLED);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        hardwareStatic.verify(() -> HardwareInputService.startKeyboardMonitor(any(Context.class)));
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(false)));
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), anyBoolean(), anyBoolean()), never());
        switcherStatic.verify(
                () -> InputMethodSwitcher.switchToAltShift(any(Context.class)), never());
        overlayStatic.verifyNoInteractions();
    }

    @Test
    public void keepsMonitoringWhenTheSwitchFails() {
        switcherStatic.when(() -> InputMethodSwitcher.switchToAltShift(any(Context.class)))
                .thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        switcherStatic.verify(() -> InputMethodSwitcher.switchToAltShift(any(Context.class)));
        overlayStatic.verify(KeyboardPromptOverlay::dismissActive, never());
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(true)));
    }

    @Test
    public void showsTheReconnectPromptWhenAltShiftIsInactive() {
        when(repository.isAutoSwitchEnabled()).thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        notificationStatic.verify(() -> KeyboardNotification.cancel(any(Context.class)));
        overlayStatic.verify(() -> KeyboardPromptOverlay.show(
                any(Context.class), any(Runnable.class), any(Runnable.class)));
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(true)));
        switcherStatic.verify(
                () -> InputMethodSwitcher.switchToAltShift(any(Context.class)), never());
    }

    @Test
    public void skipsThePromptWhenAltShiftIsAlreadyActive() {
        when(repository.isAutoSwitchEnabled()).thenReturn(false);
        switcherStatic.when(() -> InputMethodSwitcher.isAltShiftActive(any(Context.class)))
                .thenReturn(true);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        notificationStatic.verify(() -> KeyboardNotification.cancel(any(Context.class)), never());
        overlayStatic.verifyNoInteractions();
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(true)));
    }

    @Test
    public void promptSwitchActionOpensTheSwitchBackActivity() {
        when(repository.isAutoSwitchEnabled()).thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        ArgumentCaptor<Runnable> onSwitch = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Runnable> onDismissed = ArgumentCaptor.forClass(Runnable.class);
        overlayStatic.verify(() -> KeyboardPromptOverlay.show(
                any(Context.class), onSwitch.capture(), onDismissed.capture()));

        onSwitch.getValue().run();

        Intent started = shadowApplication().getNextStartedActivity();
        assertNotNull(started);
        assertEquals(SwitchBackActivity.class.getName(), started.getComponent().getClassName());
    }

    @Test
    public void dismissedPromptPostsTheReminderWhileTheKeyboardStaysAttached() {
        when(repository.isAutoSwitchEnabled()).thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        captureDismissedAction().run();

        notificationStatic.verify(() -> KeyboardNotification.showInactive(any(Context.class)));
    }

    @Test
    public void dismissedPromptStaysSilentWhenTheKeyboardIsDetached() {
        when(repository.isAutoSwitchEnabled()).thenReturn(false);
        presenceStatic.when(() -> KeyboardPresenceMonitor.isPhysicalKeyboardAvailable(
                        any(Context.class)))
                .thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        captureDismissedAction().run();

        notificationStatic.verify(
                () -> KeyboardNotification.showInactive(any(Context.class)), never());
    }

    @Test
    public void dismissedPromptStaysSilentWhenAltShiftBecameActive() {
        when(repository.isAutoSwitchEnabled()).thenReturn(false);

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        Runnable dismissed = captureDismissedAction();
        switcherStatic.when(() -> InputMethodSwitcher.isAltShiftActive(any(Context.class)))
                .thenReturn(true);

        dismissed.run();

        notificationStatic.verify(
                () -> KeyboardNotification.showInactive(any(Context.class)), never());
    }

    @Test
    public void survivesARepositoryFailure() {
        repositoryStatic.when(() -> HotkeyRepository.getInstance(any(Context.class)))
                .thenThrow(new IllegalStateException("preferences unavailable"));

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertKeyboardStateWasNeverResolved();
    }

    @Test
    public void survivesAKeyboardScanFailure() {
        presenceStatic.when(() -> KeyboardPresenceMonitor.readState(any(Context.class)))
                .thenThrow(new IllegalStateException("input manager unavailable"));

        new BootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        watchdogStatic.verifyNoInteractions();
        overlayStatic.verifyNoInteractions();
    }

    @Test
    public void registersTheScreenUnlockReceiverOnce() {
        RecordingReceiverContext recording =
                new RecordingReceiverContext(context, true, false);

        BootReceiver.registerScreenUnlockReceiver(recording);
        BootReceiver.registerScreenUnlockReceiver(recording);

        assertEquals(1, recording.receivers.size());
        assertEquals(Intent.ACTION_USER_PRESENT, recording.filters.get(0).getAction(0));
        assertEquals(Context.RECEIVER_EXPORTED, recording.flags.get(0).intValue());
    }

    @Test
    public void ignoresNullContextWhenRegistering() {
        BootReceiver.registerScreenUnlockReceiver(null);

        assertNull(readScreenUnlockReceiver());
    }

    @Test
    public void ignoresAContextWithoutApplicationContext() {
        RecordingReceiverContext recording =
                new RecordingReceiverContext(context, false, false);

        BootReceiver.registerScreenUnlockReceiver(recording);

        assertTrue(recording.receivers.isEmpty());
        assertNull(readScreenUnlockReceiver());
    }

    @Test
    public void survivesARegistrationFailure() {
        RecordingReceiverContext failing =
                new RecordingReceiverContext(context, true, true);

        BootReceiver.registerScreenUnlockReceiver(failing);

        assertNull(readScreenUnlockReceiver());
    }

    @Test
    public void registeredReceiverHandlesUserPresent() {
        RecordingReceiverContext recording =
                new RecordingReceiverContext(context, true, false);
        BootReceiver.registerScreenUnlockReceiver(recording);

        recording.receivers.get(0).onReceive(
                context, new Intent(Intent.ACTION_USER_PRESENT));

        hardwareStatic.verify(() -> HardwareInputService.startKeyboardMonitor(any(Context.class)));
        watchdogStatic.verify(() -> KeyboardWatchdogService.reconcile(
                any(Context.class), eq(true)));
    }

    @Test
    public void registeredReceiverIgnoresUnrelatedActions() {
        RecordingReceiverContext recording =
                new RecordingReceiverContext(context, true, false);
        BootReceiver.registerScreenUnlockReceiver(recording);

        recording.receivers.get(0).onReceive(context, new Intent(Intent.ACTION_SCREEN_OFF));

        assertNothingWasTouched();
    }

    private Runnable captureDismissedAction() {
        ArgumentCaptor<Runnable> onSwitch = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Runnable> onDismissed = ArgumentCaptor.forClass(Runnable.class);
        overlayStatic.verify(() -> KeyboardPromptOverlay.show(
                any(Context.class), onSwitch.capture(), onDismissed.capture()));

        return onDismissed.getValue();
    }

    private void assertNothingWasTouched() {
        repositoryStatic.verifyNoInteractions();
        switcherStatic.verifyNoInteractions();
        permissionStatic.verifyNoInteractions();
        notificationStatic.verifyNoInteractions();
        presenceStatic.verifyNoInteractions();
        hardwareStatic.verifyNoInteractions();
        watchdogStatic.verifyNoInteractions();
        overlayStatic.verifyNoInteractions();
    }

    private void assertKeyboardStateWasNeverResolved() {
        presenceStatic.verifyNoInteractions();
        hardwareStatic.verifyNoInteractions();
        watchdogStatic.verifyNoInteractions();
        overlayStatic.verifyNoInteractions();
    }

    private ShadowApplication shadowApplication() {
        return Shadows.shadowOf((Application) context);
    }

    private static void resetScreenUnlockReceiver() {
        try {
            Field field = BootReceiver.class.getDeclaredField("screenUnlockReceiver");
            field.setAccessible(true);
            field.set(null, null);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Unable to reset the screen-unlock receiver", exception);
        }
    }

    private static BroadcastReceiver readScreenUnlockReceiver() {
        try {
            Field field = BootReceiver.class.getDeclaredField("screenUnlockReceiver");
            field.setAccessible(true);

            return (BroadcastReceiver) field.get(null);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Unable to read the screen-unlock receiver", exception);
        }
    }

    private static final class RecordingReceiverContext extends ContextWrapper {

        private final List<BroadcastReceiver> receivers = new ArrayList<>();
        private final List<IntentFilter> filters = new ArrayList<>();
        private final List<Integer> flags = new ArrayList<>();
        private final boolean hasApplicationContext;
        private final boolean failRegistration;

        RecordingReceiverContext(
                Context base, boolean hasApplicationContext, boolean failRegistration) {
            super(base);

            this.hasApplicationContext = hasApplicationContext;
            this.failRegistration = failRegistration;
        }

        @Override
        public Context getApplicationContext() {
            return hasApplicationContext ? this : null;
        }

        @Override
        public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) {
            return record(receiver, filter, 0);
        }

        @Override
        public Intent registerReceiver(
                BroadcastReceiver receiver, IntentFilter filter, int receiverFlags) {
            return record(receiver, filter, receiverFlags);
        }

        private Intent record(BroadcastReceiver receiver, IntentFilter filter, int receiverFlags) {
            if (failRegistration) {
                throw new IllegalStateException("receiver registration denied");
            }

            receivers.add(receiver);
            filters.add(filter);
            flags.add(receiverFlags);

            return null;
        }
    }
}
