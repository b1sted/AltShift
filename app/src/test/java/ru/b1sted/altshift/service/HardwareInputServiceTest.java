package ru.b1sted.altshift.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethod;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.databinding.ViewImeFallbackBinding;
import ru.b1sted.altshift.model.HotkeyBinding;
import ru.b1sted.altshift.model.LanguageSwitchShortcut;
import ru.b1sted.altshift.storage.HotkeyRepository;
import ru.b1sted.altshift.ui.KeyboardRecoveryActivity;

/**
 * Covers the reachable parts of {@link HardwareInputService}: the keystroke
 * dispatch path, the language toggle, hotkey launches, the fallback view state
 * machine and the defensive guards.
 *
 * <p>The service is attached through the Robolectric service controller but
 * never created, so the process-wide keyboard monitor and its input thread
 * stay out of the way and every test runs on the test thread.</p>
 */
@RunWith(RobolectricTestRunner.class)
public final class HardwareInputServiceTest {

    private static final String TARGET_PACKAGE = "com.example.target";
    private static final String TARGET_ACTIVITY = "com.example.target.MainActivity";
    private static final String ABSENT_PACKAGE = "com.example.absent";

    private Application application;

    @Before
    public void setUp() throws Exception {
        application = ApplicationProvider.getApplicationContext();

        resetProcessState();
        registerLaunchableActivity(TARGET_PACKAGE, TARGET_ACTIVITY);
    }

    @After
    public void tearDown() throws Exception {
        resetProcessState();
    }

    @Test
    public void onKeyDownReturnsFalseForNullEvent() {
        HardwareInputService service = newService();

        assertFalse(service.onKeyDown(KeyEvent.KEYCODE_A, null));
    }

    @Test
    public void onKeyDownTogglesRussianModeOnTheConfiguredShortcut() throws Exception {
        HardwareInputService service = newService();
        write(service, "languageShortcut", LanguageSwitchShortcut.DEFAULT);

        KeyEvent event = keyDown(
                KeyEvent.KEYCODE_SHIFT_LEFT,
                KeyEvent.META_ALT_ON | KeyEvent.META_SHIFT_ON);

        assertTrue(service.onKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT, event));
        assertTrue(readBoolean(service, "isRussian"));

        assertTrue(service.onKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT, event));
        assertFalse(readBoolean(service, "isRussian"));
    }

    @Test
    public void onKeyDownIgnoresShortcutsOnRepeatedEvents() throws Exception {
        HardwareInputService service = newService();
        write(service, "languageShortcut", LanguageSwitchShortcut.DEFAULT);

        KeyEvent repeated = new KeyEvent(
                0L,
                0L,
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_SHIFT_LEFT,
                1,
                KeyEvent.META_ALT_ON | KeyEvent.META_SHIFT_ON);

        assertFalse(service.onKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT, repeated));
        assertFalse(readBoolean(service, "isRussian"));
    }

    @Test
    public void onKeyDownCommitsTheLowercaseRussianLetter() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);
        write(service, "isRussian", Boolean.TRUE);

        assertTrue(service.onKeyDown(
                KeyEvent.KEYCODE_A, keyDown(KeyEvent.KEYCODE_A, 0)));

        verify(connection).commitText("ф", 1);
    }

    @Test
    public void onKeyDownCommitsTheUppercaseRussianLetterWhenShiftIsHeld() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);
        write(service, "isRussian", Boolean.TRUE);

        assertTrue(service.onKeyDown(
                KeyEvent.KEYCODE_A,
                keyDown(KeyEvent.KEYCODE_A, KeyEvent.META_SHIFT_ON)));

        verify(connection).commitText("Ф", 1);
    }

    @Test
    public void onKeyDownInvertsTheLetterCaseWhenCapsLockIsOn() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);
        write(service, "isRussian", Boolean.TRUE);

        assertTrue(service.onKeyDown(
                KeyEvent.KEYCODE_A,
                keyDown(KeyEvent.KEYCODE_A, KeyEvent.META_CAPS_LOCK_ON)));

        verify(connection).commitText("Ф", 1);
    }

    @Test
    public void onKeyDownCommitsMappedSymbolsWithoutCaseInversion() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);
        write(service, "isRussian", Boolean.TRUE);

        assertTrue(service.onKeyDown(
                KeyEvent.KEYCODE_SLASH,
                keyDown(KeyEvent.KEYCODE_SLASH, KeyEvent.META_CAPS_LOCK_ON)));

        verify(connection).commitText(".", 1);
    }

    @Test
    public void onKeyDownSkipsTransliterationWhileRussianModeIsOff() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);

        assertFalse(service.onKeyDown(
                KeyEvent.KEYCODE_F, keyDown(KeyEvent.KEYCODE_F, 0)));

        verifyNoInteractions(connection);
    }

    @Test
    public void onKeyDownSkipsTransliterationWhileAModifierIsHeld() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);
        write(service, "isRussian", Boolean.TRUE);

        assertFalse(service.onKeyDown(
                KeyEvent.KEYCODE_F,
                keyDown(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)));

        verifyNoInteractions(connection);
    }

    @Test
    public void onKeyDownSkipsTransliterationForUnmappedKeys() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);
        write(service, "isRussian", Boolean.TRUE);

        assertFalse(service.onKeyDown(
                KeyEvent.KEYCODE_F1, keyDown(KeyEvent.KEYCODE_F1, 0)));

        verifyNoInteractions(connection);
    }

    @Test
    public void onKeyUpNeverCommitsTransliteratedText() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);
        write(service, "isRussian", Boolean.TRUE);

        KeyEvent event = new KeyEvent(
                0L, 0L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_F, 0, 0);

        assertFalse(service.onKeyUp(KeyEvent.KEYCODE_F, event));
        verifyNoInteractions(connection);
    }

    @Test
    public void onKeyDownLaunchesTheBoundApplication() throws Exception {
        HardwareInputService service = newService();
        write(service, "bindings", new HotkeyBinding[]{
                binding(KeyEvent.KEYCODE_K, true, false, false, false, TARGET_PACKAGE)
        });

        assertTrue(service.onKeyDown(
                KeyEvent.KEYCODE_K,
                keyDown(KeyEvent.KEYCODE_K, KeyEvent.META_CTRL_ON)));

        Intent started = Shadows.shadowOf(application).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(TARGET_PACKAGE, started.getComponent().getPackageName());
        assertEquals(TARGET_ACTIVITY, started.getComponent().getClassName());
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void onKeyDownConsumesAHotkeyWithoutALaunchIntent() throws Exception {
        HardwareInputService service = newService();
        write(service, "bindings", new HotkeyBinding[]{
                binding(KeyEvent.KEYCODE_K, true, false, false, false, ABSENT_PACKAGE)
        });

        assertTrue(service.onKeyDown(
                KeyEvent.KEYCODE_K,
                keyDown(KeyEvent.KEYCODE_K, KeyEvent.META_CTRL_ON)));

        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void onKeyDownIgnoresShiftOnlyHotkeys() throws Exception {
        HardwareInputService service = newService();
        write(service, "bindings", new HotkeyBinding[]{
                binding(KeyEvent.KEYCODE_K, false, false, true, false, TARGET_PACKAGE)
        });

        assertFalse(service.onKeyDown(
                KeyEvent.KEYCODE_K,
                keyDown(KeyEvent.KEYCODE_K, KeyEvent.META_SHIFT_ON)));

        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void onKeyDownRequiresAnExactModifierMatch() throws Exception {
        HardwareInputService service = newService();
        write(service, "bindings", new HotkeyBinding[]{
                binding(KeyEvent.KEYCODE_K, true, false, false, false, TARGET_PACKAGE)
        });

        assertFalse(service.onKeyDown(
                KeyEvent.KEYCODE_K,
                keyDown(KeyEvent.KEYCODE_K,
                        KeyEvent.META_CTRL_ON | KeyEvent.META_SHIFT_ON)));

        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void onKeyDownIgnoresHotkeysOnRepeatedEvents() throws Exception {
        HardwareInputService service = newService();
        write(service, "bindings", new HotkeyBinding[]{
                binding(KeyEvent.KEYCODE_K, true, false, false, false, TARGET_PACKAGE)
        });

        KeyEvent repeated = new KeyEvent(
                0L,
                0L,
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_K,
                1,
                KeyEvent.META_CTRL_ON);

        assertFalse(service.onKeyDown(KeyEvent.KEYCODE_K, repeated));
        assertNull(Shadows.shadowOf(application).getNextStartedActivity());
    }

    @Test
    public void commitMappedReturnsFalseWithoutAnInputConnection() throws Exception {
        HardwareInputService service = newService();

        assertEquals(Boolean.FALSE, invokeCommitMapped(service, "ф"));
    }

    @Test
    public void commitMappedReturnsFalseWhenTheConnectionThrows() throws Exception {
        HardwareInputService service = newService();
        InputConnection connection = attachConnection(service);
        when(connection.commitText(any(CharSequence.class), anyInt()))
                .thenThrow(new RuntimeException("connection died"));

        assertEquals(Boolean.FALSE, invokeCommitMapped(service, "ф"));
    }

    @Test
    public void onEvaluateInputViewShownFollowsTheCachedKeyboardState() throws Exception {
        HardwareInputService service = newService();

        write(service, "keyboardPresent", Boolean.FALSE);
        assertTrue(service.onEvaluateInputViewShown());

        write(service, "keyboardPresent", Boolean.TRUE);
        assertFalse(service.onEvaluateInputViewShown());
    }

    @Test
    public void onShowInputRequestedRejectsRequestsWhileTheKeyboardIsPresent() throws Exception {
        HardwareInputService service = newService();
        write(service, "keyboardPresent", Boolean.TRUE);

        assertFalse(service.onShowInputRequested(InputMethod.SHOW_EXPLICIT, false));
    }

    @Test
    public void onShowInputRequestedAcceptsExplicitRequestsWhileTheKeyboardIsAbsent()
            throws Exception {
        HardwareInputService service = newService();
        write(service, "keyboardPresent", Boolean.FALSE);

        assertTrue(service.onShowInputRequested(InputMethod.SHOW_EXPLICIT, false));
    }

    @Test
    public void applyFallbackStateOffersTheSwitchActionWhenAnAlternativeImeExists()
            throws Exception {
        HardwareInputService service = newService();
        ViewImeFallbackBinding binding = inflateFallback(service);

        setKeyboardState(service, false, false, true);
        applyFallbackState(service);

        assertEquals(application.getString(R.string.ime_fallback_message),
                textOf(binding.fallbackMessage));
        assertEquals(View.VISIBLE, binding.switchKeyboardButton.getVisibility());
        assertEquals(View.GONE, binding.openKeyboardSettingsButton.getVisibility());
        assertEquals(application.getString(R.string.ime_fallback_settings_action),
                textOf(binding.openKeyboardSettingsButton));
    }

    @Test
    public void applyFallbackStateHidesTheSwitchActionWhenNoAlternativeImeExists()
            throws Exception {
        HardwareInputService service = newService();
        ViewImeFallbackBinding binding = inflateFallback(service);

        setKeyboardState(service, false, false, false);
        applyFallbackState(service);

        assertEquals(application.getString(R.string.ime_fallback_no_keyboard_message),
                textOf(binding.fallbackMessage));
        assertEquals(View.GONE, binding.switchKeyboardButton.getVisibility());
        assertEquals(View.VISIBLE, binding.openKeyboardSettingsButton.getVisibility());
        assertEquals(application.getString(R.string.ime_fallback_settings_action),
                textOf(binding.openKeyboardSettingsButton));
    }

    @Test
    public void applyFallbackStateShowsTheRecoveryActionForADisabledKeyboard()
            throws Exception {
        HardwareInputService service = newService();
        ViewImeFallbackBinding binding = inflateFallback(service);

        setKeyboardState(service, false, true, true);
        applyFallbackState(service);

        assertEquals(
                application.getString(R.string.ime_fallback_keyboard_disabled_message),
                textOf(binding.fallbackMessage));
        assertEquals(View.VISIBLE, binding.switchKeyboardButton.getVisibility());
        assertEquals(View.VISIBLE, binding.openKeyboardSettingsButton.getVisibility());
        assertEquals(application.getString(R.string.ime_fallback_recovery_action),
                textOf(binding.openKeyboardSettingsButton));
    }

    @Test
    public void applyFallbackStateHidesTheSwitchActionForADisabledKeyboardWithoutAlternative()
            throws Exception {
        HardwareInputService service = newService();
        ViewImeFallbackBinding binding = inflateFallback(service);

        setKeyboardState(service, false, true, false);
        applyFallbackState(service);

        assertEquals(View.GONE, binding.switchKeyboardButton.getVisibility());
        assertEquals(View.VISIBLE, binding.openKeyboardSettingsButton.getVisibility());
        assertEquals(application.getString(R.string.ime_fallback_recovery_action),
                textOf(binding.openKeyboardSettingsButton));
    }

    @Test
    public void applyFallbackStateOpensTheRecoveryScreenForADisabledKeyboard()
            throws Exception {
        HardwareInputService service = newService();
        ViewImeFallbackBinding binding = inflateFallback(service);

        setKeyboardState(service, false, true, true);
        applyFallbackState(service);
        binding.openKeyboardSettingsButton.performClick();

        Intent started = Shadows.shadowOf(application).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(KeyboardRecoveryActivity.class.getName(),
                started.getComponent().getClassName());
    }

    @Test
    public void applyFallbackStateOpensKeyboardSettingsWhenStranded() throws Exception {
        HardwareInputService service = newService();
        ViewImeFallbackBinding binding = inflateFallback(service);

        setKeyboardState(service, false, false, false);
        applyFallbackState(service);
        binding.openKeyboardSettingsButton.performClick();

        Intent started = Shadows.shadowOf(application).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, started.getAction());
    }

    @Test
    public void onKeyboardStateReconciledUpdatesTheCachedState() throws Exception {
        HardwareInputService service = newService();

        invoke(service, "onKeyboardStateReconciled", booleanTriple(), true, false, true);

        assertTrue(readBoolean(service, "keyboardPresent"));
        assertFalse(readBoolean(service, "keyboardDisabled"));
        assertTrue(readBoolean(service, "alternativeImeAvailable"));
    }

    @Test
    public void onKeyboardStateReconciledIsIgnoredWhileShuttingDown() throws Exception {
        HardwareInputService service = newService();
        write(service, "shuttingDown", Boolean.TRUE);

        invoke(service, "onKeyboardStateReconciled", booleanTriple(), true, false, true);

        assertFalse(readBoolean(service, "keyboardPresent"));
    }

    @Test
    public void switchToSoftKeyboardFromImeIsRefusedWhileShuttingDown() throws Exception {
        HardwareInputService service = newService();
        write(service, "shuttingDown", Boolean.TRUE);

        assertFalse(service.switchToSoftKeyboardFromIme());
    }

    @Test
    public void switchToSoftKeyboardFromImeResolvesTheSoftKeyboardId() {
        HardwareInputService service = newService();

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.resolveSoftKeyboardId(any()))
                    .thenReturn("com.example.soft/.Ime");

            // The unbound IME session cannot switch to the previous input
            // method, so the resolved soft keyboard id is applied instead.
            assertTrue(service.switchToSoftKeyboardFromIme());
            switcher.verify(() -> InputMethodSwitcher.resolveSoftKeyboardId(any()));
        }
    }

    @Test
    public void switchToSoftKeyboardFromImeFailsWithoutASoftKeyboard() {
        HardwareInputService service = newService();

        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.resolveSoftKeyboardId(any()))
                    .thenReturn(null);

            assertFalse(service.switchToSoftKeyboardFromIme());
        }
    }

    @Test
    public void reloadConfigurationReadsThePersistedRepositoryState() throws Exception {
        HotkeyRepository repository = HotkeyRepository.getInstance(application);
        HotkeyBinding persisted = binding(
                KeyEvent.KEYCODE_B, true, false, false, false, TARGET_PACKAGE);
        LanguageSwitchShortcut shortcut = new LanguageSwitchShortcut(
                KeyEvent.KEYCODE_F12, true, false, false, false);
        repository.saveBinding(persisted);
        repository.saveLanguageShortcut(shortcut);

        HardwareInputService service = newService();
        write(service, "repository", repository);
        invoke(service, "reloadConfiguration", new Class<?>[0]);

        HotkeyBinding[] bindings = (HotkeyBinding[]) read(service, "bindings");
        assertEquals(1, bindings.length);
        assertEquals(persisted, bindings[0]);
        assertEquals(shortcut, read(service, "languageShortcut"));
    }

    @Test
    public void reloadConfigurationIgnoresAMissingRepository() throws Exception {
        HardwareInputService service = newService();

        invoke(service, "reloadConfiguration", new Class<?>[0]);

        assertEquals(0, ((HotkeyBinding[]) read(service, "bindings")).length);
    }

    @Test
    public void startKeyboardMonitorIgnoresANullContext() {
        HardwareInputService.startKeyboardMonitor(null);
    }

    private HardwareInputService newService() {
        return Robolectric.buildService(
                HardwareInputService.class,
                new Intent(application, HardwareInputService.class)).get();
    }

    private InputConnection attachConnection(HardwareInputService service) throws Exception {
        InputConnection connection = mock(InputConnection.class);
        when(connection.commitText(any(CharSequence.class), anyInt())).thenReturn(true);

        instanceField(HardwareInputService.class, "mInputConnection").set(service, connection);
        instanceField(HardwareInputService.class, "mStartedInputConnection")
                .set(service, connection);

        return connection;
    }

    private static ViewImeFallbackBinding inflateFallback(HardwareInputService service)
            throws Exception {
        View view = service.onCreateInputView();
        assertNotNull(view);

        Object binding = read(service, "fallbackBinding");
        assertNotNull("The Material fallback layout must inflate in the JVM", binding);

        return (ViewImeFallbackBinding) binding;
    }

    private void registerLaunchableActivity(String packageName, String className) {
        ShadowPackageManager shadow = Shadows.shadowOf(application.getPackageManager());
        ComponentName component = new ComponentName(packageName, className);
        shadow.addActivityIfNotPresent(component);

        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_LAUNCHER);
        shadow.addIntentFilterForActivity(component, filter);
    }

    private static HotkeyBinding binding(
            int keyCode, boolean ctrl, boolean alt, boolean shift, boolean meta,
            String packageName) {
        return new HotkeyBinding(
                keyCode, ctrl, alt, shift, meta, packageName, "Target");
    }

    private static KeyEvent keyDown(int keyCode, int metaState) {
        return new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, 0, metaState);
    }

    private static Class<?>[] booleanTriple() {
        return new Class<?>[]{boolean.class, boolean.class, boolean.class};
    }

    private static String textOf(TextView view) {
        return view.getText().toString();
    }

    private static void setKeyboardState(
            HardwareInputService service,
            boolean present,
            boolean disabled,
            boolean alternative) throws Exception {
        write(service, "keyboardPresent", present);
        write(service, "keyboardDisabled", disabled);
        write(service, "alternativeImeAvailable", alternative);
    }

    private static void applyFallbackState(HardwareInputService service) throws Exception {
        invoke(service, "applyFallbackState", new Class<?>[0]);
    }

    private static Object invokeCommitMapped(HardwareInputService service, String mapped)
            throws Exception {
        Method method = HardwareInputService.class.getDeclaredMethod(
                "commitMapped", String.class);
        method.setAccessible(true);

        return method.invoke(service, mapped);
    }

    private static Object invoke(
            Object target, String name, Class<?>[] types, Object... arguments)
            throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);

        return method.invoke(target, arguments);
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

    private static void resetProcessState() throws Exception {
        staticField(HotkeyRepository.class, "instance").set(null, null);
        staticField(HardwareInputService.class, "autoSwitchSuppressed")
                .set(null, Boolean.FALSE);
        staticField(monitorClass(), "instance").set(null, null);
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
}
