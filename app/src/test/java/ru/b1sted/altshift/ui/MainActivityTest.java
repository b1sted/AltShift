package ru.b1sted.altshift.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.model.AppLanguage;
import ru.b1sted.altshift.model.HotkeyBinding;
import ru.b1sted.altshift.model.LanguageSwitchShortcut;
import ru.b1sted.altshift.model.ThemeMode;
import ru.b1sted.altshift.service.HardwareInputService;
import ru.b1sted.altshift.service.KeyboardPresenceMonitor;
import ru.b1sted.altshift.storage.HotkeyRepository;

/**
 * Covers the dashboard: status badge rendering, the theme and language
 * selectors, hotkey list rendering, the onboarding redirect and the shortcut
 * conflict rules.
 *
 * <p>The badge is rendered by the private {@code applyStatus} step. It is
 * invoked directly because {@code refreshStatus} resolves the keyboard state on
 * a background worker and the physical keyboard state cannot be produced by
 * Robolectric's input-device shadows.</p>
 *
 * <p>Activities are built on API 35: the API 34 android-all jar of Robolectric
 * ships a {@code VirtualDeviceManager} whose constructor references a nested
 * listener type that the same jar does not contain, so creating a decor
 * context fails with {@code NoClassDefFoundError} on SDK 34.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class MainActivityTest {

    private Application application;
    private HotkeyRepository repository;
    private MockedStatic<HotkeyRepository> repositoryStatic;
    private MockedStatic<HardwareInputService> monitorStatic;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);

        repository = mock(HotkeyRepository.class);
        when(repository.isOnboardingCompleted()).thenReturn(true);
        when(repository.isAutoSwitchEnabled()).thenReturn(false);
        when(repository.getBindings()).thenReturn(new HotkeyBinding[0]);
        when(repository.getLanguageShortcut()).thenReturn(LanguageSwitchShortcut.DEFAULT);
        when(repository.getThemeMode()).thenReturn(ThemeMode.FOLLOW_SYSTEM);

        repositoryStatic = Mockito.mockStatic(HotkeyRepository.class);
        repositoryStatic.when(() -> HotkeyRepository.getInstance(any()))
                .thenReturn(repository);

        // The process-wide keyboard monitor owns Binder-backed threads and
        // receivers that are irrelevant for the dashboard rendering.
        monitorStatic = Mockito.mockStatic(HardwareInputService.class);
    }

    @After
    public void tearDown() {
        monitorStatic.close();
        repositoryStatic.close();
    }

    @Test
    public void redirectsToOnboardingWhenSetupIsIncomplete() {
        when(repository.isOnboardingCompleted()).thenReturn(false);

        MainActivity activity = launch();

        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(OnboardingActivity.class.getName(),
                started.getComponent().getClassName());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void rendersConnectedKeyboardBadge() {
        MainActivity activity = launch();

        applyStatus(activity, true, false, "Keychron", true);

        TextView status = activity.findViewById(R.id.statusText);
        assertEquals(activity.getString(R.string.status_badge_format,
                activity.getString(R.string.status_keyboard_connected),
                activity.getString(R.string.status_ime_active)),
                status.getText().toString());
        assertFalse(status.hasOnClickListeners());
    }

    @Test
    public void rendersDisconnectedKeyboardBadge() {
        MainActivity activity = launch();

        applyStatus(activity, false, false, null, false);

        TextView status = activity.findViewById(R.id.statusText);
        assertEquals(activity.getString(R.string.status_badge_format,
                activity.getString(R.string.status_keyboard_disconnected),
                activity.getString(R.string.status_ime_inactive)),
                status.getText().toString());
        assertFalse(status.hasOnClickListeners());
    }

    @Test
    public void rendersDisabledKeyboardBadgeWithRecoveryTarget() {
        MainActivity activity = launch();

        applyStatus(activity, false, true, "Keychron", false);

        TextView status = activity.findViewById(R.id.statusText);
        assertEquals(activity.getString(R.string.status_badge_format,
                activity.getString(R.string.status_keyboard_disabled),
                activity.getString(R.string.status_ime_inactive)),
                status.getText().toString());
        assertTrue(status.hasOnClickListeners());

        status.performClick();

        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(KeyboardRecoveryActivity.class.getName(),
                started.getComponent().getClassName());
    }

    @Test
    public void rendersStoredHotkeys() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_A, true, false, false, false,
                "com.example.app", "Example");
        when(repository.getBindings()).thenReturn(new HotkeyBinding[]{binding});

        MainActivity activity = launch();

        RecyclerView list = activity.findViewById(R.id.hotkeyList);
        assertNotNull(list.getAdapter());
        assertEquals(1, list.getAdapter().getItemCount());
        assertEquals(View.GONE, activity.findViewById(R.id.emptyView).getVisibility());
    }

    @Test
    public void showsEmptyStateWithoutHotkeys() {
        MainActivity activity = launch();

        RecyclerView list = activity.findViewById(R.id.hotkeyList);
        assertEquals(0, list.getAdapter().getItemCount());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.emptyView).getVisibility());
    }

    @Test
    public void rendersStoredLanguageShortcut() {
        when(repository.getLanguageShortcut()).thenReturn(
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_A, true, false, false, false));

        MainActivity activity = launch();

        TextView shortcut = activity.findViewById(R.id.languageShortcutText);
        assertEquals("Ctrl+A", shortcut.getText().toString());
    }

    @Test
    public void themeSelectorAppliesTheSelectedMode() {
        MainActivity activity = launch();

        try (MockedStatic<ThemeController> themes = Mockito.mockStatic(ThemeController.class)) {
            activity.findViewById(R.id.themeButton).performClick();

            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            clickListItem(dialog, ThemeMode.DARK.ordinal());

            themes.verify(() -> ThemeController.saveAndApply(activity, ThemeMode.DARK));
        }
    }

    @Test
    public void languageSelectorAppliesTheSelectedLanguage() {
        MainActivity activity = launch();

        try (MockedStatic<LocaleController> locales = Mockito.mockStatic(LocaleController.class)) {
            locales.when(() -> LocaleController.getSelected(any()))
                    .thenReturn(AppLanguage.FOLLOW_SYSTEM);

            activity.findViewById(R.id.languageButton).performClick();

            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            clickListItem(dialog, AppLanguage.RUSSIAN.ordinal());

            locales.verify(() -> LocaleController.applySelection(activity, AppLanguage.RUSSIAN));
        }
    }

    @Test
    public void savesCapturedLanguageShortcut() {
        MainActivity activity = launch();

        try (MockedStatic<KeyCaptureDialog> capture = Mockito.mockStatic(KeyCaptureDialog.class)) {
            activity.findViewById(R.id.languageShortcutButton).performClick();

            LanguageSwitchShortcut expected = new LanguageSwitchShortcut(
                    KeyEvent.KEYCODE_A, true, false, false, false);
            capturedListener(capture).onCaptured(
                    KeyEvent.KEYCODE_A, true, false, false, false);

            verify(repository).saveLanguageShortcut(expected);
            assertTrue(ShadowToast.showedToast(
                    activity.getString(R.string.shortcut_saved)));
        }
    }

    @Test
    public void rejectsLanguageShortcutThatConflictsWithAnAppHotkey() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_A, true, false, false, false,
                "com.example.app", "Example");
        when(repository.getBindings()).thenReturn(new HotkeyBinding[]{binding});

        MainActivity activity = launch();

        try (MockedStatic<KeyCaptureDialog> capture = Mockito.mockStatic(KeyCaptureDialog.class)) {
            activity.findViewById(R.id.languageShortcutButton).performClick();

            capturedListener(capture).onCaptured(
                    KeyEvent.KEYCODE_A, true, false, false, false);

            verify(repository, never()).saveLanguageShortcut(any());
            assertTrue(ShadowToast.showedToast(
                    activity.getString(R.string.shortcut_conflict_hotkey)));
        }
    }

    @Test
    public void rejectsHotkeyThatConflictsWithTheLanguageShortcut() {
        MainActivity activity = launch();

        try (MockedStatic<KeyCaptureDialog> capture = Mockito.mockStatic(KeyCaptureDialog.class);
             MockedStatic<AppPickerDialog> picker = Mockito.mockStatic(AppPickerDialog.class)) {
            activity.findViewById(R.id.addHotkeyFab).performClick();

            capturedListener(capture).onCaptured(
                    KeyEvent.KEYCODE_SHIFT_LEFT, false, true, true, false);

            verify(repository, never()).saveBinding(any());
            assertTrue(ShadowToast.showedToast(
                    activity.getString(R.string.shortcut_conflict_language)));
        }
    }

    @Test
    public void savesHotkeyForThePickedApplication() {
        MainActivity activity = launch();

        try (MockedStatic<KeyCaptureDialog> capture = Mockito.mockStatic(KeyCaptureDialog.class);
             MockedStatic<AppPickerDialog> picker = Mockito.mockStatic(AppPickerDialog.class)) {
            activity.findViewById(R.id.addHotkeyFab).performClick();

            capturedListener(capture).onCaptured(
                    KeyEvent.KEYCODE_A, true, false, false, false);

            ArgumentCaptor<AppPickerDialog.Listener> appListener =
                    ArgumentCaptor.forClass(AppPickerDialog.Listener.class);
            picker.verify(() -> AppPickerDialog.show(any(), appListener.capture()));
            appListener.getValue().onSelected("Example", "com.example.app");

            verify(repository).saveBinding(new HotkeyBinding(
                    KeyEvent.KEYCODE_A, true, false, false, false,
                    "com.example.app", "Example"));
            assertTrue(ShadowToast.showedToast(
                    activity.getString(R.string.shortcut_saved)));
        }
    }

    private MainActivity launch() {
        return Robolectric.buildActivity(MainActivity.class).create().get();
    }

    private static void applyStatus(
            MainActivity activity,
            boolean present,
            boolean disabled,
            String deviceName,
            boolean imeActive) {
        int generation = ReflectionHelpers.getField(activity, "statusGeneration");
        ReflectionHelpers.callInstanceMethod(activity, "applyStatus",
                ClassParameter.from(int.class, generation),
                ClassParameter.from(KeyboardPresenceMonitor.KeyboardState.class,
                        new KeyboardPresenceMonitor.KeyboardState(
                                present, disabled, deviceName)),
                ClassParameter.from(boolean.class, imeActive));
    }

    private static KeyCaptureDialog.Listener capturedListener(
            MockedStatic<KeyCaptureDialog> capture) {
        ArgumentCaptor<KeyCaptureDialog.Listener> captor =
                ArgumentCaptor.forClass(KeyCaptureDialog.Listener.class);
        capture.verify(() -> KeyCaptureDialog.show(
                any(), any(), captor.capture(), anyBoolean()));

        return captor.getValue();
    }

    private static void clickListItem(AlertDialog dialog, int index) {
        ListView list = dialog.getListView();
        assertNotNull(list);
        list.performItemClick(null, index, index);
    }
}
