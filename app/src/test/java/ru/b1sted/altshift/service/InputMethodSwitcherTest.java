package ru.b1sted.altshift.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.inputmethodservice.InputMethodService;
import android.os.IBinder;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

import java.lang.reflect.Field;
import java.util.List;

import ru.b1sted.altshift.storage.HotkeyRepository;

/**
 * Covers the static helpers of {@link InputMethodSwitcher}.
 */
@RunWith(RobolectricTestRunner.class)
public final class InputMethodSwitcherTest {

    private static final String ALTSHIFT_ID = InputMethodSwitcher.ALTSHIFT_IME_ID;
    private static final String ALTSHIFT_OTHER_ID = "ru.b1sted.altshift/.service.OtherIme";
    private static final String SOFT_KEYBOARD_ID = "com.example.keyboard/.LatinIme";
    private static final String OTHER_SOFT_KEYBOARD_ID = "com.example.other/.LatinIme";
    private static final String REMOVED_SOFT_KEYBOARD_ID = "com.example.gone/.LatinIme";

    private Application application;
    private InputMethodManager inputMethodManager;
    private Context context;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();
        inputMethodManager = mock(InputMethodManager.class);
        context = new InputMethodSwitcherTestContext(application, inputMethodManager);

        resetHotkeyRepository();
        denySecureSettingsPermission();
    }

    @Test
    public void hasSecureSettingsPermissionIsFalseForNullContext() {
        assertFalse(InputMethodSwitcher.hasSecureSettingsPermission(null));
    }

    @Test
    public void hasSecureSettingsPermissionIsFalseWhenDenied() {
        assertFalse(InputMethodSwitcher.hasSecureSettingsPermission(context));
    }

    @Test
    public void hasSecureSettingsPermissionIsTrueWhenGranted() {
        grantSecureSettingsPermission();

        assertTrue(InputMethodSwitcher.hasSecureSettingsPermission(context));
    }

    @Test
    public void hasSecureSettingsPermissionIsNeverCached() {
        grantSecureSettingsPermission();
        assertTrue(InputMethodSwitcher.hasSecureSettingsPermission(context));

        denySecureSettingsPermission();

        assertFalse(InputMethodSwitcher.hasSecureSettingsPermission(context));
    }

    @Test
    public void readActiveInputMethodIsNullForNullContext() {
        assertNull(InputMethodSwitcher.readActiveInputMethod(null));
    }

    @Test
    public void readActiveInputMethodIsNullWhenUnset() {
        assertNull(InputMethodSwitcher.readActiveInputMethod(context));
    }

    @Test
    public void readActiveInputMethodReturnsTheStoredValue() {
        putActiveInputMethod(SOFT_KEYBOARD_ID);

        assertEquals(SOFT_KEYBOARD_ID, InputMethodSwitcher.readActiveInputMethod(context));
    }

    @Test
    public void isAltShiftActiveIsFalseForNullContext() {
        assertFalse(InputMethodSwitcher.isAltShiftActive(null));
    }

    @Test
    public void isAltShiftActiveIsFalseWhenUnset() {
        assertFalse(InputMethodSwitcher.isAltShiftActive(context));
    }

    @Test
    public void isAltShiftActiveIsTrueForTheAltShiftId() {
        putActiveInputMethod(ALTSHIFT_ID);

        assertTrue(InputMethodSwitcher.isAltShiftActive(context));
    }

    @Test
    public void isAltShiftActiveIsTrueForAnyAltShiftComponent() {
        putActiveInputMethod(ALTSHIFT_OTHER_ID);

        assertTrue(InputMethodSwitcher.isAltShiftActive(context));
    }

    @Test
    public void isAltShiftActiveIsFalseForAForeignId() {
        putActiveInputMethod(SOFT_KEYBOARD_ID);

        assertFalse(InputMethodSwitcher.isAltShiftActive(context));
    }

    @Test
    public void isAltShiftEnabledIsFalseForNullContext() {
        assertFalse(InputMethodSwitcher.isAltShiftEnabled(null));
    }

    @Test
    public void isAltShiftEnabledIsFalseWithoutAnInputMethodManager() {
        Context withoutManager = new InputMethodSwitcherTestContext(application, null);

        assertFalse(InputMethodSwitcher.isAltShiftEnabled(withoutManager));
    }

    @Test
    public void isAltShiftEnabledIsTrueForTheAltShiftId() {
        enableMethods(method(SOFT_KEYBOARD_ID), method(ALTSHIFT_ID));

        assertTrue(InputMethodSwitcher.isAltShiftEnabled(context));
    }

    @Test
    public void isAltShiftEnabledIsTrueForAnyAltShiftComponent() {
        enableMethods(method(ALTSHIFT_OTHER_ID));

        assertTrue(InputMethodSwitcher.isAltShiftEnabled(context));
    }

    @Test
    public void isAltShiftEnabledIsFalseForForeignMethodsOnly() {
        enableMethods(method(SOFT_KEYBOARD_ID), method(OTHER_SOFT_KEYBOARD_ID));

        assertFalse(InputMethodSwitcher.isAltShiftEnabled(context));
    }

    @Test
    public void isAltShiftEnabledIsFalseForAnEmptyList() {
        enableMethods();

        assertFalse(InputMethodSwitcher.isAltShiftEnabled(context));
    }

    @Test
    public void isAltShiftEnabledIsFalseWhenTheQueryFails() {
        when(inputMethodManager.getEnabledInputMethodList())
                .thenThrow(new IllegalStateException("binder died"));

        assertFalse(InputMethodSwitcher.isAltShiftEnabled(context));
    }

    @Test
    public void hasAlternativeInputMethodIsFalseForNullContext() {
        assertFalse(InputMethodSwitcher.hasAlternativeInputMethod(null));
    }

    @Test
    public void hasAlternativeInputMethodIsFalseWhenOnlyAltShiftIsEnabled() {
        enableMethods(method(ALTSHIFT_ID), method(ALTSHIFT_OTHER_ID));

        assertFalse(InputMethodSwitcher.hasAlternativeInputMethod(context));
    }

    @Test
    public void hasAlternativeInputMethodIsTrueWhenAnotherMethodIsEnabled() {
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));

        assertTrue(InputMethodSwitcher.hasAlternativeInputMethod(context));
    }

    @Test
    public void hasAlternativeInputMethodIsTrueWithoutAltShift() {
        enableMethods(method(SOFT_KEYBOARD_ID));

        assertTrue(InputMethodSwitcher.hasAlternativeInputMethod(context));
    }

    @Test
    public void hasAlternativeInputMethodIsFalseForAnEmptyList() {
        enableMethods();

        assertFalse(InputMethodSwitcher.hasAlternativeInputMethod(context));
    }

    @Test
    public void hasAlternativeInputMethodIsFalseWhenTheQueryFails() {
        when(inputMethodManager.getEnabledInputMethodList())
                .thenThrow(new IllegalStateException("binder died"));

        assertFalse(InputMethodSwitcher.hasAlternativeInputMethod(context));
    }

    @Test
    public void resolveSoftKeyboardIdIsNullForNullContext() {
        assertNull(InputMethodSwitcher.resolveSoftKeyboardId(null));
    }

    @Test
    public void resolveSoftKeyboardIdIsNullForAnEmptyList() {
        enableMethods();

        assertNull(InputMethodSwitcher.resolveSoftKeyboardId(context));
    }

    @Test
    public void resolveSoftKeyboardIdIsNullWhenOnlyAltShiftIsEnabled() {
        enableMethods(method(ALTSHIFT_ID));

        assertNull(InputMethodSwitcher.resolveSoftKeyboardId(context));
    }

    @Test
    public void resolveSoftKeyboardIdIsNullWhenTheQueryFails() {
        when(inputMethodManager.getEnabledInputMethodList())
                .thenThrow(new IllegalStateException("binder died"));

        assertNull(InputMethodSwitcher.resolveSoftKeyboardId(context));
    }

    @Test
    public void resolveSoftKeyboardIdPrefersTheRememberedKeyboard() {
        enableMethods(
                method(ALTSHIFT_ID),
                method(SOFT_KEYBOARD_ID),
                method(OTHER_SOFT_KEYBOARD_ID));
        rememberInputMethod(OTHER_SOFT_KEYBOARD_ID);

        assertEquals(OTHER_SOFT_KEYBOARD_ID, InputMethodSwitcher.resolveSoftKeyboardId(context));
    }

    @Test
    public void resolveSoftKeyboardIdFallsBackWhenNothingWasRemembered() {
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));

        assertEquals(SOFT_KEYBOARD_ID, InputMethodSwitcher.resolveSoftKeyboardId(context));
    }

    @Test
    public void resolveSoftKeyboardIdFallsBackWhenAltShiftWasRemembered() {
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        rememberInputMethod(ALTSHIFT_ID);

        assertEquals(SOFT_KEYBOARD_ID, InputMethodSwitcher.resolveSoftKeyboardId(context));
    }

    @Test
    public void resolveSoftKeyboardIdFallsBackWhenTheRememberedKeyboardIsGone() {
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        rememberInputMethod(REMOVED_SOFT_KEYBOARD_ID);

        assertEquals(SOFT_KEYBOARD_ID, InputMethodSwitcher.resolveSoftKeyboardId(context));
    }

    @Test
    public void switchToAltShiftIsFalseForNullContext() {
        assertFalse(InputMethodSwitcher.switchToAltShift(null));
    }

    @Test
    public void switchToAltShiftIsFalseWithoutPermission() {
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        putActiveInputMethod(SOFT_KEYBOARD_ID);

        assertFalse(InputMethodSwitcher.switchToAltShift(context));
        assertEquals(SOFT_KEYBOARD_ID, activeInputMethod());
    }

    @Test
    public void switchToAltShiftIsFalseWhenAltShiftIsNotEnabled() {
        grantSecureSettingsPermission();
        enableMethods(method(SOFT_KEYBOARD_ID));
        putActiveInputMethod(SOFT_KEYBOARD_ID);

        assertFalse(InputMethodSwitcher.switchToAltShift(context));
        assertEquals(SOFT_KEYBOARD_ID, activeInputMethod());
    }

    @Test
    public void switchToAltShiftIsTrueWhenAlreadyActive() {
        grantSecureSettingsPermission();
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        putActiveInputMethod(ALTSHIFT_ID);

        assertTrue(InputMethodSwitcher.switchToAltShift(context));
        assertEquals(ALTSHIFT_ID, activeInputMethod());
        assertNull(previousInputMethod());
    }

    @Test
    public void switchToAltShiftWritesTheAltShiftId() {
        grantSecureSettingsPermission();
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        putActiveInputMethod(SOFT_KEYBOARD_ID);

        assertTrue(InputMethodSwitcher.switchToAltShift(context));
        assertEquals(ALTSHIFT_ID, activeInputMethod());
    }

    @Test
    public void switchToAltShiftRemembersThePreviousSoftKeyboard() {
        grantSecureSettingsPermission();
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        putActiveInputMethod(SOFT_KEYBOARD_ID);

        InputMethodSwitcher.switchToAltShift(context);

        assertEquals(SOFT_KEYBOARD_ID, previousInputMethod());
    }

    @Test
    public void switchToSoftKeyboardIsFalseForNullContext() {
        assertFalse(InputMethodSwitcher.switchToSoftKeyboard(null));
    }

    @Test
    public void switchToSoftKeyboardIsFalseWithoutPermission() {
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        putActiveInputMethod(ALTSHIFT_ID);

        assertFalse(InputMethodSwitcher.switchToSoftKeyboard(context));
        assertEquals(ALTSHIFT_ID, activeInputMethod());
    }

    @Test
    public void switchToSoftKeyboardIsFalseWithoutAnySoftKeyboard() {
        grantSecureSettingsPermission();
        enableMethods(method(ALTSHIFT_ID));
        putActiveInputMethod(ALTSHIFT_ID);

        assertFalse(InputMethodSwitcher.switchToSoftKeyboard(context));
        assertEquals(ALTSHIFT_ID, activeInputMethod());
    }

    @Test
    public void switchToSoftKeyboardIsTrueWhenAlreadySelected() {
        grantSecureSettingsPermission();
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        putActiveInputMethod(SOFT_KEYBOARD_ID);

        assertTrue(InputMethodSwitcher.switchToSoftKeyboard(context));
        assertEquals(SOFT_KEYBOARD_ID, activeInputMethod());
    }

    @Test
    public void switchToSoftKeyboardWritesTheResolvedId() {
        grantSecureSettingsPermission();
        enableMethods(method(ALTSHIFT_ID), method(SOFT_KEYBOARD_ID));
        putActiveInputMethod(ALTSHIFT_ID);

        assertTrue(InputMethodSwitcher.switchToSoftKeyboard(context));
        assertEquals(SOFT_KEYBOARD_ID, activeInputMethod());
    }

    @Test
    public void rememberCurrentSoftKeyboardIgnoresNullContext() {
        InputMethodSwitcher.rememberCurrentSoftKeyboard(null);

        assertNull(previousInputMethod());
    }

    @Test
    public void rememberCurrentSoftKeyboardIgnoresAltShift() {
        putActiveInputMethod(ALTSHIFT_ID);

        InputMethodSwitcher.rememberCurrentSoftKeyboard(context);

        assertNull(previousInputMethod());
    }

    @Test
    public void rememberCurrentSoftKeyboardIgnoresAnEmptyValue() {
        putActiveInputMethod("");

        InputMethodSwitcher.rememberCurrentSoftKeyboard(context);

        assertNull(previousInputMethod());
    }

    @Test
    public void rememberCurrentSoftKeyboardStoresTheActiveMethod() {
        putActiveInputMethod(SOFT_KEYBOARD_ID);

        InputMethodSwitcher.rememberCurrentSoftKeyboard(context);

        assertEquals(SOFT_KEYBOARD_ID, previousInputMethod());
    }

    @Test
    public void resetStylusHandwritingSessionIgnoresNullContext() {
        InputMethodSwitcher.resetStylusHandwritingSession(null);
    }

    @Test
    public void resetStylusHandwritingSessionIgnoresPlainContexts() {
        InputMethodSwitcher.resetStylusHandwritingSession(application);
    }

    @Test
    public void resetStylusHandwritingSessionFinishesTheImeSession() {
        InputMethodService service = mock(InputMethodService.class);

        InputMethodSwitcher.resetStylusHandwritingSession(service);

        verify(service).finishStylusHandwriting();
    }

    @Test
    public void resetStylusHandwritingSessionSwallowsImeFailures() {
        InputMethodService service = mock(InputMethodService.class);
        doThrow(new IllegalStateException("session already closed"))
                .when(service).finishStylusHandwriting();

        InputMethodSwitcher.resetStylusHandwritingSession(service);

        verify(service).finishStylusHandwriting();
    }

    @Test
    public void resetStylusHandwritingSessionDefersTheDismissForAnActivity() {
        View decorView = mock(View.class);
        Activity activity = activityWith(decorView);

        InputMethodSwitcher.resetStylusHandwritingSession(activity);

        verify(decorView).post(any(Runnable.class));
    }

    @Test
    public void resetStylusHandwritingSessionHidesTheInputMethodWindow() {
        View decorView = mock(View.class);
        IBinder windowToken = mock(IBinder.class);
        InputMethodManager manager = mock(InputMethodManager.class);
        Activity activity = activityWith(decorView);
        when(decorView.getWindowToken()).thenReturn(windowToken);
        attachInputMethodManager(activity, manager);

        InputMethodSwitcher.resetStylusHandwritingSession(activity);
        runPostedRunnable(decorView);

        verify(manager).hideSoftInputFromWindow(windowToken, 0);
    }

    @Test
    public void resetStylusHandwritingSessionSkipsUnattachedWindows() {
        View decorView = mock(View.class);
        InputMethodManager manager = mock(InputMethodManager.class);
        Activity activity = activityWith(decorView);
        when(decorView.getWindowToken()).thenReturn(null);
        attachInputMethodManager(activity, manager);

        InputMethodSwitcher.resetStylusHandwritingSession(activity);
        runPostedRunnable(decorView);

        verifyNoInteractions(manager);
    }

    @Test
    public void resetStylusHandwritingSessionSkipsFinishingActivities() {
        View decorView = mock(View.class);
        IBinder windowToken = mock(IBinder.class);
        InputMethodManager manager = mock(InputMethodManager.class);
        Activity activity = activityWith(decorView);
        when(activity.isFinishing()).thenReturn(true);
        when(decorView.getWindowToken()).thenReturn(windowToken);
        attachInputMethodManager(activity, manager);

        InputMethodSwitcher.resetStylusHandwritingSession(activity);
        runPostedRunnable(decorView);

        verify(manager, never()).hideSoftInputFromWindow(windowToken, 0);
    }

    @Test
    public void resetStylusHandwritingSessionSkipsDestroyedActivities() {
        View decorView = mock(View.class);
        IBinder windowToken = mock(IBinder.class);
        InputMethodManager manager = mock(InputMethodManager.class);
        Activity activity = activityWith(decorView);
        when(activity.isDestroyed()).thenReturn(true);
        when(decorView.getWindowToken()).thenReturn(windowToken);
        attachInputMethodManager(activity, manager);

        InputMethodSwitcher.resetStylusHandwritingSession(activity);
        runPostedRunnable(decorView);

        verify(manager, never()).hideSoftInputFromWindow(windowToken, 0);
    }

    private static Activity activityWith(View decorView) {
        Activity activity = mock(Activity.class);
        Window window = mock(Window.class);
        when(activity.getWindow()).thenReturn(window);
        when(window.getDecorView()).thenReturn(decorView);

        return activity;
    }

    /**
     * Routes the final {@code Context.getSystemService(Class)} overload through the
     * two overridable hooks it delegates to.
     */
    private static void attachInputMethodManager(Activity activity, InputMethodManager manager) {
        when(activity.getSystemServiceName(InputMethodManager.class))
                .thenReturn(Context.INPUT_METHOD_SERVICE);
        when(activity.getSystemService(Context.INPUT_METHOD_SERVICE)).thenReturn(manager);
        // The inline mock maker also intercepts the final typed overload, so it
        // has to be stubbed explicitly.
        when(activity.getSystemService(InputMethodManager.class)).thenReturn(manager);
    }

    private static void runPostedRunnable(View decorView) {
        ArgumentCaptor<Runnable> captor = ArgumentCaptor.forClass(Runnable.class);
        verify(decorView).post(captor.capture());

        captor.getValue().run();
    }

    private static InputMethodInfo method(String id) {
        InputMethodInfo info = mock(InputMethodInfo.class);
        when(info.getId()).thenReturn(id);

        return info;
    }

    private void enableMethods(InputMethodInfo... methods) {
        when(inputMethodManager.getEnabledInputMethodList()).thenReturn(List.of(methods));
    }

    private void putActiveInputMethod(String id) {
        Settings.Secure.putString(
                application.getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD,
                id);
    }

    private String activeInputMethod() {
        return Settings.Secure.getString(
                application.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
    }

    private void grantSecureSettingsPermission() {
        Shadows.shadowOf(application)
                .grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
    }

    private void denySecureSettingsPermission() {
        Shadows.shadowOf(application)
                .denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
    }

    private static void resetHotkeyRepository() {
        try {
            Field field = HotkeyRepository.class.getDeclaredField("instance");
            field.setAccessible(true);
            field.set(null, null);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to reset HotkeyRepository", exception);
        }

        HotkeyRepository.getInstance(ApplicationProvider.getApplicationContext())
                .savePreviousInputMethod(null);
    }

    private static void rememberInputMethod(String id) {
        HotkeyRepository.getInstance(ApplicationProvider.getApplicationContext())
                .savePreviousInputMethod(id);
    }

    private static String previousInputMethod() {
        return HotkeyRepository.getInstance(ApplicationProvider.getApplicationContext())
                .getPreviousInputMethod();
    }

    /**
     * Supplies a controllable {@link InputMethodManager} so the enabled input method
     * list can be inspected without touching the platform registry.
     */
    private static final class InputMethodSwitcherTestContext extends ContextWrapper {

        private final InputMethodManager manager;

        InputMethodSwitcherTestContext(Context base, InputMethodManager manager) {
            super(base);
            this.manager = manager;
        }

        @Override
        public Object getSystemService(String name) {
            if (Context.INPUT_METHOD_SERVICE.equals(name)) {
                return manager;
            }

            return super.getSystemService(name);
        }

        @Override
        public String getSystemServiceName(Class<?> serviceClass) {
            if (serviceClass == InputMethodManager.class) {
                return Context.INPUT_METHOD_SERVICE;
            }

            return super.getSystemServiceName(serviceClass);
        }
    }
}
