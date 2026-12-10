package ru.b1sted.altshift.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSettings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import ru.b1sted.altshift.R;

/**
 * Covers the reconnect capsule: permission gating, the single-active-overlay
 * rule, the two dismissal paths and the public API surface.
 */
@RunWith(RobolectricTestRunner.class)
public final class KeyboardPromptOverlayTest {

    private Application application;

    @Before
    public void setUp() throws Exception {
        application = ApplicationProvider.getApplicationContext();

        clearActiveOverlay();
        ShadowSettings.setCanDrawOverlays(false);
    }

    @After
    public void tearDown() throws Exception {
        clearActiveOverlay();
    }

    @Test
    public void showReturnsFalseWithoutTheOverlayPermission() throws Exception {
        assertFalse(KeyboardPromptOverlay.show(application, () -> { }));

        assertNull(activeOverlay());
    }

    @Test
    public void showReturnsFalseForANullContext() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        assertFalse(KeyboardPromptOverlay.show(null, () -> { }));
        assertNull(activeOverlay());
    }

    @Test
    public void showReturnsFalseForANullAction() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        assertFalse(KeyboardPromptOverlay.show(application, null));
        assertNull(activeOverlay());
    }

    @Test
    public void showReturnsFalseOffTheMainThread() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        AtomicReference<Boolean> result = new AtomicReference<>();
        Thread worker = new Thread(
                () -> result.set(KeyboardPromptOverlay.show(application, () -> { })));
        worker.start();
        worker.join(5000L);

        assertEquals(Boolean.FALSE, result.get());
        assertNull(activeOverlay());
    }

    @Test
    public void showAddsTheCapsuleWhenThePermissionIsGranted() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        assertTrue(KeyboardPromptOverlay.show(application, () -> { }));

        Object overlay = activeOverlay();
        assertNotNull(overlay);
        assertTrue(readBoolean(overlay, "shown"));
    }

    @Test
    public void showReusesTheAlreadyVisibleOverlay() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        assertTrue(KeyboardPromptOverlay.show(application, () -> { }));
        Object first = activeOverlay();

        assertTrue(KeyboardPromptOverlay.show(application, () -> { }));

        assertSame(first, activeOverlay());
    }

    @Test
    public void actionButtonRunsTheSwitchCallbackAndDismissesTheOverlay() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        AtomicInteger switches = new AtomicInteger();
        AtomicInteger dismissed = new AtomicInteger();
        assertTrue(KeyboardPromptOverlay.show(
                application, switches::incrementAndGet, dismissed::incrementAndGet));

        View action = overlayRoot().findViewById(R.id.promptAction);
        assertNotNull(action);
        action.performClick();

        assertEquals(1, switches.get());
        assertEquals(0, dismissed.get());
        assertNull(activeOverlay());
    }

    @Test
    public void closeButtonRunsTheDismissedCallback() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        AtomicInteger switches = new AtomicInteger();
        AtomicInteger dismissed = new AtomicInteger();
        assertTrue(KeyboardPromptOverlay.show(
                application, switches::incrementAndGet, dismissed::incrementAndGet));

        View close = overlayRoot().findViewById(R.id.promptClose);
        assertNotNull(close);
        close.performClick();

        assertEquals(0, switches.get());
        assertEquals(1, dismissed.get());
        assertNull(activeOverlay());
    }

    @Test
    public void programmaticDismissNeverRunsTheDismissedCallback() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        AtomicInteger dismissed = new AtomicInteger();
        assertTrue(KeyboardPromptOverlay.show(application, () -> { }, dismissed::incrementAndGet));

        KeyboardPromptOverlay.dismissActive();

        assertNull(activeOverlay());
        assertEquals(0, dismissed.get());
    }

    @Test
    public void dismissActiveIsANoOpWithoutAnActiveOverlay() throws Exception {
        KeyboardPromptOverlay.dismissActive();

        assertNull(activeOverlay());
    }

    @Test
    public void autoDismissTimerClosesTheOverlayAndNotifiesTheCaller() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);

        AtomicInteger dismissed = new AtomicInteger();
        assertTrue(KeyboardPromptOverlay.show(application, () -> { }, dismissed::incrementAndGet));

        ShadowLooper.idleMainLooper(13, TimeUnit.SECONDS);

        assertNull(activeOverlay());
        assertEquals(1, dismissed.get());
    }

    @Test
    public void publicApiExposesOnlyTheReconnectPrompt() {
        Set<String> publicStatics = new HashSet<>();

        for (Method method : KeyboardPromptOverlay.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers())
                    && Modifier.isStatic(method.getModifiers())) {
                publicStatics.add(
                        method.getName() + Arrays.toString(method.getParameterTypes()));
            }
        }

        Set<String> expected = new HashSet<>(Arrays.asList(
                "show[class android.content.Context, interface java.lang.Runnable]",
                "show[class android.content.Context, interface java.lang.Runnable,"
                        + " interface java.lang.Runnable]",
                "dismissActive[]"));
        assertEquals(expected, publicStatics);
    }

    @Test
    public void noDisabledKeyboardVariantIsLeftInTheOverlay() {
        for (Method method : KeyboardPromptOverlay.class.getDeclaredMethods()) {
            String name = method.getName().toLowerCase(Locale.ROOT);

            assertFalse(name, name.contains("disabled"));
            assertFalse(name, name.contains("reconnect"));
        }
    }

    private static View overlayRoot() throws Exception {
        Object overlay = activeOverlay();
        assertNotNull(overlay);

        Object binding = read(overlay, "binding");
        assertNotNull(binding);

        Method getRoot = binding.getClass().getMethod("getRoot");
        getRoot.setAccessible(true);

        return (View) getRoot.invoke(binding);
    }

    private static Object activeOverlay() throws Exception {
        Field field = KeyboardPromptOverlay.class.getDeclaredField("active");
        field.setAccessible(true);

        return field.get(null);
    }

    private static void clearActiveOverlay() throws Exception {
        KeyboardPromptOverlay.dismissActive();

        Field field = KeyboardPromptOverlay.class.getDeclaredField("active");
        field.setAccessible(true);
        field.set(null, null);
    }

    private static Object read(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);

        return field.get(target);
    }

    private static boolean readBoolean(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);

        return field.getBoolean(target);
    }
}
