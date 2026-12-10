package ru.b1sted.altshift.storage;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;

import ru.b1sted.altshift.model.HotkeyBinding;
import ru.b1sted.altshift.model.LanguageSwitchShortcut;
import ru.b1sted.altshift.model.ThemeMode;

@RunWith(RobolectricTestRunner.class)
public final class HotkeyRepositoryTest {

    private static final String PREFS_NAME = "altshift_prefs";
    private static final String KEY_HOTKEYS = "hotkeys";
    private static final String KEY_LANGUAGE_SHORTCUT = "language_shortcut";
    private static final String KEY_ONBOARDING_COMPLETED = "onboarding_completed";
    private static final String KEY_AUTO_SWITCH_ENABLED = "auto_switch_enabled";
    private static final String KEY_PREVIOUS_INPUT_METHOD = "previous_input_method";
    private static final String KEY_THEME_MODE = "theme_mode";

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        preferences().edit().clear().commit();
        resetRepositorySingleton();
    }

    @After
    public void tearDown() {
        resetRepositorySingleton();
    }

    @Test
    public void freshPreferencesExposeDefaults() {
        HotkeyRepository repository = newRepository();

        assertEquals(0, repository.getBindings().length);
        assertEquals(LanguageSwitchShortcut.DEFAULT, repository.getLanguageShortcut());
        assertFalse(repository.isOnboardingCompleted());
        assertTrue(repository.isAutoSwitchEnabled());
        assertNull(repository.getPreviousInputMethod());
        assertEquals(ThemeMode.FOLLOW_SYSTEM, repository.getThemeMode());
    }

    @Test
    public void getInstanceCachesTheSingleton() {
        HotkeyRepository first = HotkeyRepository.getInstance(context);
        HotkeyRepository second = HotkeyRepository.getInstance(context);

        assertSame(first, second);
    }

    @Test(expected = NullPointerException.class)
    public void getInstanceRejectsNullContext() {
        HotkeyRepository.getInstance(null);
    }

    @Test
    public void getInstanceReadsPreferencesFromTheApplicationContext() {
        RecordingContext applicationContext = new RecordingContext(context, context);
        RecordingContext caller = new RecordingContext(context, applicationContext);

        HotkeyRepository repository = HotkeyRepository.getInstance(caller);

        assertEquals(PREFS_NAME, applicationContext.requestedName);
        assertEquals(Context.MODE_PRIVATE, applicationContext.requestedMode);
        assertSame(repository, HotkeyRepository.getInstance(context));
    }

    @Test
    public void saveBindingPersistsAcrossInstances() {
        HotkeyBinding first = binding(KeyEvent.KEYCODE_A, true, false, false, false, "com.one", "One");
        HotkeyBinding second =
                binding(KeyEvent.KEYCODE_B, false, true, false, true, "com.two", "Two");

        HotkeyRepository repository = newRepository();
        repository.saveBinding(first);
        repository.saveBinding(second);

        HotkeyRepository reloaded = newRepository();
        assertArrayEquals(new HotkeyBinding[]{first, second}, reloaded.getBindings());
    }

    @Test
    public void saveBindingReplacesTheBindingWithTheSameTrigger() {
        HotkeyBinding original =
                binding(KeyEvent.KEYCODE_A, true, false, false, false, "com.one", "One");
        HotkeyBinding replacement =
                binding(KeyEvent.KEYCODE_A, true, false, false, false, "com.two", "Two");

        HotkeyRepository repository = newRepository();
        repository.saveBinding(original);
        repository.saveBinding(replacement);

        assertArrayEquals(new HotkeyBinding[]{replacement}, repository.getBindings());
        assertArrayEquals(
                new HotkeyBinding[]{replacement}, newRepository().getBindings());
    }

    @Test
    public void saveBindingKeepsTheSnapshotForAnIdenticalBinding() {
        HotkeyBinding stored =
                binding(KeyEvent.KEYCODE_A, true, false, false, false, "com.one", "One");
        HotkeyBinding equivalent =
                binding(KeyEvent.KEYCODE_A, true, false, false, false, "com.one", "One");

        HotkeyRepository repository = newRepository();
        repository.saveBinding(stored);
        HotkeyBinding[] snapshot = repository.getBindings();
        String storedJson = preferences().getString(KEY_HOTKEYS, null);

        repository.saveBinding(equivalent);

        assertSame(snapshot, repository.getBindings());
        assertEquals(storedJson, preferences().getString(KEY_HOTKEYS, null));
    }

    @Test(expected = NullPointerException.class)
    public void saveBindingRejectsNull() {
        newRepository().saveBinding(null);
    }

    @Test
    public void deleteBindingPersistsAcrossInstances() {
        HotkeyBinding first = binding(KeyEvent.KEYCODE_A, true, false, false, false, "com.one", "One");
        HotkeyBinding second =
                binding(KeyEvent.KEYCODE_B, false, true, false, false, "com.two", "Two");

        HotkeyRepository repository = newRepository();
        repository.saveBinding(first);
        repository.saveBinding(second);
        repository.deleteBinding(first);

        assertArrayEquals(new HotkeyBinding[]{second}, repository.getBindings());
        assertArrayEquals(new HotkeyBinding[]{second}, newRepository().getBindings());
    }

    @Test
    public void deleteBindingKeepsTheSnapshotForAnUnknownTrigger() {
        HotkeyBinding stored =
                binding(KeyEvent.KEYCODE_A, true, false, false, false, "com.one", "One");
        HotkeyBinding unknown =
                binding(KeyEvent.KEYCODE_B, true, false, false, false, "com.two", "Two");

        HotkeyRepository repository = newRepository();
        repository.saveBinding(stored);
        HotkeyBinding[] snapshot = repository.getBindings();
        String storedJson = preferences().getString(KEY_HOTKEYS, null);

        repository.deleteBinding(unknown);

        assertSame(snapshot, repository.getBindings());
        assertEquals(storedJson, preferences().getString(KEY_HOTKEYS, null));
    }

    @Test(expected = NullPointerException.class)
    public void deleteBindingRejectsNull() {
        newRepository().deleteBinding(null);
    }

    @Test
    public void savedBindingsRoundTripEveryField() {
        HotkeyBinding stored = new HotkeyBinding(
                KeyEvent.KEYCODE_SHIFT_LEFT, true, true, true, true, "com.example", "Example");

        HotkeyRepository repository = newRepository();
        repository.saveBinding(stored);

        assertEquals(stored, newRepository().getBindings()[0]);
    }

    @Test
    public void bindingsSkipEntriesWithInvalidFields() {
        preferences().edit()
                .putString(KEY_HOTKEYS, "["
                        + "{\"keyCode\":0,\"packageName\":\"p\",\"appName\":\"A\"},"
                        + "{\"keyCode\":29,\"packageName\":\"\",\"appName\":\"A\"},"
                        + "{\"keyCode\":30,\"packageName\":\"p\",\"appName\":\"\"},"
                        + "\"plain string\","
                        + "42,"
                        + "null,"
                        + "{\"keyCode\":31,\"packageName\":\"com.kept\",\"appName\":\"Kept\"}"
                        + "]")
                .apply();

        HotkeyBinding[] bindings = newRepository().getBindings();

        assertEquals(1, bindings.length);
        assertEquals(
                new HotkeyBinding(
                        KeyEvent.KEYCODE_C, false, false, false, false, "com.kept", "Kept"),
                bindings[0]);
    }

    @Test
    public void bindingsDefaultMissingModifierFlagsToFalse() {
        preferences().edit()
                .putString(KEY_HOTKEYS,
                        "[{\"keyCode\":29,\"packageName\":\"com.example\",\"appName\":\"Example\"}]")
                .apply();

        HotkeyBinding[] bindings = newRepository().getBindings();

        assertEquals(1, bindings.length);
        assertFalse(bindings[0].isCtrl());
        assertFalse(bindings[0].isAlt());
        assertFalse(bindings[0].isShift());
        assertFalse(bindings[0].isMeta());
    }

    @Test
    public void bindingsFallBackToEmptyForCorruptJson() {
        preferences().edit().putString(KEY_HOTKEYS, "{ not json").apply();

        assertEquals(0, newRepository().getBindings().length);
    }

    @Test
    public void bindingsFallBackToEmptyForAnEmptyValue() {
        preferences().edit().putString(KEY_HOTKEYS, "").apply();

        assertEquals(0, newRepository().getBindings().length);
    }

    @Test
    public void bindingsFallBackToEmptyForAStoredValueOfAnotherType() {
        preferences().edit().putInt(KEY_HOTKEYS, 42).apply();

        assertEquals(0, newRepository().getBindings().length);
    }

    @Test
    public void saveLanguageShortcutPersistsAcrossInstances() {
        LanguageSwitchShortcut shortcut = new LanguageSwitchShortcut(
                KeyEvent.KEYCODE_F2, true, false, true, false);

        HotkeyRepository repository = newRepository();
        repository.saveLanguageShortcut(shortcut);

        assertEquals(shortcut, repository.getLanguageShortcut());
        assertEquals(shortcut, newRepository().getLanguageShortcut());
    }

    @Test
    public void saveLanguageShortcutKeepsTheStoredJsonForAnEqualShortcut() {
        HotkeyRepository repository = newRepository();

        repository.saveLanguageShortcut(LanguageSwitchShortcut.DEFAULT);

        assertEquals(LanguageSwitchShortcut.DEFAULT, repository.getLanguageShortcut());
        assertFalse(preferences().contains(KEY_LANGUAGE_SHORTCUT));
    }

    @Test(expected = NullPointerException.class)
    public void saveLanguageShortcutRejectsNull() {
        newRepository().saveLanguageShortcut(null);
    }

    @Test
    public void languageShortcutDefaultsAltAndShiftWhenJsonOmitsThem() {
        preferences().edit()
                .putString(KEY_LANGUAGE_SHORTCUT, "{\"keyCode\":59}")
                .apply();

        LanguageSwitchShortcut shortcut = newRepository().getLanguageShortcut();

        assertEquals(KeyEvent.KEYCODE_SHIFT_LEFT, shortcut.keyCode());
        assertFalse(shortcut.isCtrl());
        assertTrue(shortcut.isAlt());
        assertTrue(shortcut.isShift());
        assertFalse(shortcut.isMeta());
    }

    @Test
    public void languageShortcutReadsStoredModifierFlags() {
        preferences().edit()
                .putString(KEY_LANGUAGE_SHORTCUT,
                        "{\"keyCode\":60,\"ctrl\":true,\"alt\":false,\"shift\":false,\"meta\":true}")
                .apply();

        LanguageSwitchShortcut shortcut = newRepository().getLanguageShortcut();

        assertEquals(KeyEvent.KEYCODE_SHIFT_RIGHT, shortcut.keyCode());
        assertTrue(shortcut.isCtrl());
        assertFalse(shortcut.isAlt());
        assertFalse(shortcut.isShift());
        assertTrue(shortcut.isMeta());
    }

    @Test
    public void languageShortcutFallsBackToDefaultForANonPositiveKeyCode() {
        preferences().edit()
                .putString(KEY_LANGUAGE_SHORTCUT, "{\"keyCode\":0}")
                .apply();

        assertEquals(LanguageSwitchShortcut.DEFAULT, newRepository().getLanguageShortcut());
    }

    @Test
    public void languageShortcutFallsBackToDefaultForCorruptJson() {
        preferences().edit().putString(KEY_LANGUAGE_SHORTCUT, "{oops").apply();

        assertEquals(LanguageSwitchShortcut.DEFAULT, newRepository().getLanguageShortcut());
    }

    @Test
    public void languageShortcutFallsBackToDefaultForAnEmptyValue() {
        preferences().edit().putString(KEY_LANGUAGE_SHORTCUT, "").apply();

        assertEquals(LanguageSwitchShortcut.DEFAULT, newRepository().getLanguageShortcut());
    }

    @Test
    public void languageShortcutFallsBackToDefaultForAStoredValueOfAnotherType() {
        preferences().edit().putInt(KEY_LANGUAGE_SHORTCUT, 7).apply();

        assertEquals(LanguageSwitchShortcut.DEFAULT, newRepository().getLanguageShortcut());
    }

    @Test
    public void onboardingFlagPersistsAcrossInstances() {
        HotkeyRepository repository = newRepository();

        repository.setOnboardingCompleted(true);
        assertTrue(repository.isOnboardingCompleted());
        assertTrue(newRepository().isOnboardingCompleted());

        repository.setOnboardingCompleted(false);
        assertFalse(repository.isOnboardingCompleted());
        assertFalse(newRepository().isOnboardingCompleted());
    }

    @Test
    public void onboardingFlagDoesNotRewriteAnUnchangedValue() {
        HotkeyRepository repository = newRepository();

        repository.setOnboardingCompleted(false);

        assertFalse(preferences().contains(KEY_ONBOARDING_COMPLETED));
    }

    @Test
    public void autoSwitchDefaultsToEnabledAndPersists() {
        HotkeyRepository repository = newRepository();

        repository.saveAutoSwitchEnabled(false);
        assertFalse(repository.isAutoSwitchEnabled());
        assertFalse(newRepository().isAutoSwitchEnabled());

        repository.saveAutoSwitchEnabled(true);
        assertTrue(repository.isAutoSwitchEnabled());
        assertTrue(newRepository().isAutoSwitchEnabled());
    }

    @Test
    public void autoSwitchDoesNotRewriteAnUnchangedValue() {
        HotkeyRepository repository = newRepository();

        repository.saveAutoSwitchEnabled(true);

        assertFalse(preferences().contains(KEY_AUTO_SWITCH_ENABLED));
    }

    @Test
    public void previousInputMethodPersistsAcrossInstances() {
        HotkeyRepository repository = newRepository();

        repository.savePreviousInputMethod("com.other/.Ime");

        assertEquals("com.other/.Ime", repository.getPreviousInputMethod());
        assertEquals("com.other/.Ime", newRepository().getPreviousInputMethod());
    }

    @Test
    public void previousInputMethodRemovesTheStoredValueForEmptyInput() {
        HotkeyRepository repository = newRepository();
        repository.savePreviousInputMethod("com.other/.Ime");

        repository.savePreviousInputMethod(null);

        assertNull(repository.getPreviousInputMethod());
        assertFalse(preferences().contains(KEY_PREVIOUS_INPUT_METHOD));
        assertNull(newRepository().getPreviousInputMethod());
    }

    @Test
    public void previousInputMethodRemovesTheStoredValueForAnEmptyString() {
        HotkeyRepository repository = newRepository();
        repository.savePreviousInputMethod("com.other/.Ime");

        repository.savePreviousInputMethod("");

        assertEquals("", repository.getPreviousInputMethod());
        assertFalse(preferences().contains(KEY_PREVIOUS_INPUT_METHOD));
        assertNull(newRepository().getPreviousInputMethod());
    }

    @Test
    public void previousInputMethodDoesNotRewriteAnUnchangedValue() {
        HotkeyRepository repository = newRepository();

        repository.savePreviousInputMethod(null);

        assertFalse(preferences().contains(KEY_PREVIOUS_INPUT_METHOD));
    }

    @Test
    public void previousInputMethodFallsBackToNullForAStoredValueOfAnotherType() {
        preferences().edit().putInt(KEY_PREVIOUS_INPUT_METHOD, 3).apply();

        assertNull(newRepository().getPreviousInputMethod());
    }

    @Test
    public void themeModePersistsAcrossInstances() {
        HotkeyRepository repository = newRepository();

        repository.saveThemeMode(ThemeMode.DARK);
        assertEquals(ThemeMode.DARK, repository.getThemeMode());
        assertEquals("dark", preferences().getString(KEY_THEME_MODE, null));
        assertEquals(ThemeMode.DARK, newRepository().getThemeMode());

        repository.saveThemeMode(ThemeMode.LIGHT);
        assertEquals(ThemeMode.LIGHT, newRepository().getThemeMode());
    }

    @Test
    public void themeModeFallsBackToFollowSystemForAnUnknownKey() {
        preferences().edit().putString(KEY_THEME_MODE, "sepia").apply();

        assertEquals(ThemeMode.FOLLOW_SYSTEM, newRepository().getThemeMode());
    }

    @Test
    public void themeModeFallsBackToFollowSystemForAStoredValueOfAnotherType() {
        preferences().edit().putInt(KEY_THEME_MODE, 5).apply();

        assertEquals(ThemeMode.FOLLOW_SYSTEM, newRepository().getThemeMode());
    }

    @Test
    public void saveThemeModeDoesNotRewriteAnUnchangedValue() {
        HotkeyRepository repository = newRepository();

        repository.saveThemeMode(ThemeMode.FOLLOW_SYSTEM);

        assertFalse(preferences().contains(KEY_THEME_MODE));
    }

    @Test(expected = NullPointerException.class)
    public void saveThemeModeRejectsNull() {
        newRepository().saveThemeMode(null);
    }

    @Test
    public void booleansFallBackToDefaultsForAStoredValueOfAnotherType() {
        preferences().edit()
                .putString(KEY_ONBOARDING_COMPLETED, "yes")
                .putString(KEY_AUTO_SWITCH_ENABLED, "no")
                .apply();

        HotkeyRepository repository = newRepository();

        assertFalse(repository.isOnboardingCompleted());
        assertTrue(repository.isAutoSwitchEnabled());
    }

    @Test
    public void bindingsSnapshotIsNotSharedBetweenInstances() {
        HotkeyBinding stored =
                binding(KeyEvent.KEYCODE_A, true, false, false, false, "com.one", "One");

        HotkeyRepository repository = newRepository();
        repository.saveBinding(stored);

        assertNotSame(repository.getBindings(), newRepository().getBindings());
    }

    private SharedPreferences preferences() {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static HotkeyRepository newRepository() {
        resetRepositorySingleton();

        return HotkeyRepository.getInstance(ApplicationProvider.getApplicationContext());
    }

    private static void resetRepositorySingleton() {
        try {
            Field field = HotkeyRepository.class.getDeclaredField("instance");
            field.setAccessible(true);
            field.set(null, null);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Unable to reset the repository singleton", exception);
        }
    }

    private static HotkeyBinding binding(
            int keyCode,
            boolean ctrl,
            boolean alt,
            boolean shift,
            boolean meta,
            String packageName,
            String appName) {
        return new HotkeyBinding(keyCode, ctrl, alt, shift, meta, packageName, appName);
    }

    private static final class RecordingContext extends ContextWrapper {

        private final Context applicationContext;
        private String requestedName;
        private int requestedMode = -1;

        RecordingContext(Context base, Context applicationContext) {
            super(base);

            this.applicationContext = applicationContext;
        }

        @Override
        public Context getApplicationContext() {
            return applicationContext;
        }

        @Override
        public SharedPreferences getSharedPreferences(String name, int mode) {
            requestedName = name;
            requestedMode = mode;

            return super.getSharedPreferences(name, mode);
        }
    }
}
