package ru.b1sted.altshift.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.hardware.input.InputManager;
import android.view.InputDevice;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * Covers the device scan and the {@code KeyboardState} resolution of
 * {@link KeyboardPresenceMonitor}.
 */
@RunWith(RobolectricTestRunner.class)
public final class KeyboardPresenceMonitorTest {

    private static final String KEYBOARD_NAME = "Keychron K1";
    private static final String OTHER_KEYBOARD_NAME = "Logitech K380";

    @Test
    public void readStateReturnsAbsentForNullContext() {
        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(null));
    }

    @Test
    public void readStateReturnsAbsentWithoutAnyInputDevice() {
        Context context = contextWith(managerWith(), noKeyboardConfiguration());

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateReportsAnEnabledKeyboard() {
        InputDevice device = keyboard(KEYBOARD_NAME, true);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        KeyboardPresenceMonitor.KeyboardState state = KeyboardPresenceMonitor.readState(context);

        assertEquals(
                new KeyboardPresenceMonitor.KeyboardState(true, false, KEYBOARD_NAME),
                state);
    }

    @Test
    public void readStateReportsADisabledKeyboardAsPresentFalseDisabledTrue() {
        InputDevice device = keyboard(KEYBOARD_NAME, false);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        KeyboardPresenceMonitor.KeyboardState state = KeyboardPresenceMonitor.readState(context);

        assertEquals(
                new KeyboardPresenceMonitor.KeyboardState(false, true, KEYBOARD_NAME),
                state);
    }

    @Test
    public void readStatePrefersAnEnabledKeyboardOverADisabledOne() {
        InputDevice disabled = keyboard(OTHER_KEYBOARD_NAME, false);
        InputDevice enabled = keyboard(KEYBOARD_NAME, true);
        Context context = contextWith(managerWith(disabled, enabled), noKeyboardConfiguration());

        KeyboardPresenceMonitor.KeyboardState state = KeyboardPresenceMonitor.readState(context);

        assertEquals(
                new KeyboardPresenceMonitor.KeyboardState(true, false, KEYBOARD_NAME),
                state);
    }

    @Test
    public void readStateKeepsTheFirstDisabledKeyboardWhenNoneIsEnabled() {
        InputDevice first = keyboard(KEYBOARD_NAME, false);
        InputDevice second = keyboard(OTHER_KEYBOARD_NAME, false);
        Context context = contextWith(managerWith(first, second), noKeyboardConfiguration());

        KeyboardPresenceMonitor.KeyboardState state = KeyboardPresenceMonitor.readState(context);

        assertEquals(
                new KeyboardPresenceMonitor.KeyboardState(false, true, KEYBOARD_NAME),
                state);
    }

    @Test
    public void readStateFallsBackToTheConfiguration() {
        Context context = contextWith(managerWith(), attachedKeyboardConfiguration());

        KeyboardPresenceMonitor.KeyboardState state = KeyboardPresenceMonitor.readState(context);

        assertEquals(new KeyboardPresenceMonitor.KeyboardState(true, false, null), state);
    }

    @Test
    public void readStateIgnoresAHiddenConfigurationKeyboard() {
        Configuration configuration = configuration(
                Configuration.KEYBOARD_QWERTY, Configuration.HARDKEYBOARDHIDDEN_YES);
        Context context = contextWith(managerWith(), configuration);

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateIgnoresAConfigurationWithoutKeys() {
        Configuration configuration = configuration(
                Configuration.KEYBOARD_NOKEYS, Configuration.HARDKEYBOARDHIDDEN_NO);
        Context context = contextWith(managerWith(), configuration);

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateReturnsAbsentWhenTheInputManagerIsMissing() {
        Context context = contextWith(null, attachedKeyboardConfiguration());

        assertEquals(
                new KeyboardPresenceMonitor.KeyboardState(true, false, null),
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateReturnsAbsentWhenTheDeviceIdArrayIsNull() {
        InputManager manager = mock(InputManager.class);
        when(manager.getInputDeviceIds()).thenReturn(null);
        Context context = contextWith(manager, noKeyboardConfiguration());

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateSurvivesAnEnumerationFailure() {
        InputManager manager = mock(InputManager.class);
        when(manager.getInputDeviceIds()).thenThrow(new IllegalStateException("binder died"));
        Context context = contextWith(manager, attachedKeyboardConfiguration());

        assertEquals(
                new KeyboardPresenceMonitor.KeyboardState(true, false, null),
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateSkipsUnknownDeviceIds() {
        InputManager manager = mock(InputManager.class);
        when(manager.getInputDeviceIds()).thenReturn(new int[]{7});
        when(manager.getInputDevice(7)).thenReturn(null);
        Context context = contextWith(manager, noKeyboardConfiguration());

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateSkipsVirtualKeyboards() {
        InputDevice device = keyboard(KEYBOARD_NAME, true);
        when(device.isVirtual()).thenReturn(true);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateSkipsDevicesWithoutTheKeyboardSource() {
        InputDevice device = keyboard(KEYBOARD_NAME, true);
        when(device.getSources()).thenReturn(InputDevice.SOURCE_GAMEPAD);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateSkipsTouchscreenKeyboards() {
        InputDevice device = keyboard(KEYBOARD_NAME, true);
        when(device.getSources()).thenReturn(
                InputDevice.SOURCE_KEYBOARD | InputDevice.SOURCE_TOUCHSCREEN);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateSkipsNonAlphabeticKeyboards() {
        InputDevice device = keyboard(KEYBOARD_NAME, true);
        when(device.getKeyboardType()).thenReturn(InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertSame(
                KeyboardPresenceMonitor.KeyboardState.ABSENT,
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateReportsNoNameForAnEmptyDeviceName() {
        InputDevice device = keyboard("", true);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertEquals(
                new KeyboardPresenceMonitor.KeyboardState(true, false, null),
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void readStateReportsNoNameForANullDeviceName() {
        InputDevice device = keyboard(null, false);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertEquals(
                new KeyboardPresenceMonitor.KeyboardState(false, true, null),
                KeyboardPresenceMonitor.readState(context));
    }

    @Test
    public void isPhysicalKeyboardAvailableIsTrueForAnEnabledKeyboard() {
        Context context = contextWith(managerWith(keyboard(KEYBOARD_NAME, true)),
                noKeyboardConfiguration());

        assertTrue(KeyboardPresenceMonitor.isPhysicalKeyboardAvailable(context));
    }

    @Test
    public void isPhysicalKeyboardAvailableIsFalseForADisabledKeyboard() {
        Context context = contextWith(managerWith(keyboard(KEYBOARD_NAME, false)),
                noKeyboardConfiguration());

        assertFalse(KeyboardPresenceMonitor.isPhysicalKeyboardAvailable(context));
    }

    @Test
    public void isPhysicalKeyboardAvailableIsFalseForNullContext() {
        assertFalse(KeyboardPresenceMonitor.isPhysicalKeyboardAvailable(null));
    }

    @Test
    public void isPhysicalKeyboardDisabledIsTrueForADisabledKeyboard() {
        Context context = contextWith(managerWith(keyboard(KEYBOARD_NAME, false)),
                noKeyboardConfiguration());

        assertTrue(KeyboardPresenceMonitor.isPhysicalKeyboardDisabled(context));
    }

    @Test
    public void isPhysicalKeyboardDisabledIsFalseForAnEnabledKeyboard() {
        Context context = contextWith(managerWith(keyboard(KEYBOARD_NAME, true)),
                noKeyboardConfiguration());

        assertFalse(KeyboardPresenceMonitor.isPhysicalKeyboardDisabled(context));
    }

    @Test
    public void isPhysicalKeyboardDisabledIsFalseForNullContext() {
        assertFalse(KeyboardPresenceMonitor.isPhysicalKeyboardDisabled(null));
    }

    @Test
    public void hasKeyboardInputDeviceIsTrueForAnEnabledKeyboard() {
        Context context = contextWith(managerWith(keyboard(KEYBOARD_NAME, true)),
                noKeyboardConfiguration());

        assertTrue(KeyboardPresenceMonitor.hasKeyboardInputDevice(context));
    }

    @Test
    public void hasKeyboardInputDeviceIsFalseForADisabledKeyboard() {
        Context context = contextWith(managerWith(keyboard(KEYBOARD_NAME, false)),
                attachedKeyboardConfiguration());

        assertFalse(KeyboardPresenceMonitor.hasKeyboardInputDevice(context));
    }

    @Test
    public void hasKeyboardInputDeviceIsFalseForNullContext() {
        assertFalse(KeyboardPresenceMonitor.hasKeyboardInputDevice(null));
    }

    @Test
    public void findPhysicalKeyboardReturnsTheEnabledDevice() {
        InputDevice device = keyboard(KEYBOARD_NAME, true);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertSame(device, KeyboardPresenceMonitor.findPhysicalKeyboard(context));
    }

    @Test
    public void findPhysicalKeyboardSkipsADisabledDeviceByDefault() {
        InputDevice device = keyboard(KEYBOARD_NAME, false);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertNull(KeyboardPresenceMonitor.findPhysicalKeyboard(context));
    }

    @Test
    public void findPhysicalKeyboardReturnsADisabledDeviceWhenRequested() {
        InputDevice device = keyboard(KEYBOARD_NAME, false);
        Context context = contextWith(managerWith(device), noKeyboardConfiguration());

        assertSame(device, KeyboardPresenceMonitor.findPhysicalKeyboard(context, true));
    }

    @Test
    public void findPhysicalKeyboardPrefersTheEnabledDeviceEvenWhenDisabledIsIncluded() {
        InputDevice disabled = keyboard(OTHER_KEYBOARD_NAME, false);
        InputDevice enabled = keyboard(KEYBOARD_NAME, true);
        Context context = contextWith(managerWith(disabled, enabled), noKeyboardConfiguration());

        assertSame(enabled, KeyboardPresenceMonitor.findPhysicalKeyboard(context, true));
    }

    @Test
    public void findPhysicalKeyboardReturnsNullWhenNoDeviceMatches() {
        Context context = contextWith(managerWith(), attachedKeyboardConfiguration());

        assertNull(KeyboardPresenceMonitor.findPhysicalKeyboard(context, true));
    }

    @Test
    public void findPhysicalKeyboardReturnsNullForNullContext() {
        assertNull(KeyboardPresenceMonitor.findPhysicalKeyboard(null));
        assertNull(KeyboardPresenceMonitor.findPhysicalKeyboard(null, true));
    }

    @Test
    public void isKeyboardReportedByConfigurationIsFalseForNullContext() {
        assertFalse(KeyboardPresenceMonitor.isKeyboardReportedByConfiguration(null));
    }

    @Test
    public void isKeyboardReportedByConfigurationIsTrueForAnExposedKeyboard() {
        Context context = contextWith(managerWith(), attachedKeyboardConfiguration());

        assertTrue(KeyboardPresenceMonitor.isKeyboardReportedByConfiguration(context));
    }

    @Test
    public void isKeyboardReportedByConfigurationIsFalseForAHiddenKeyboard() {
        Configuration configuration = configuration(
                Configuration.KEYBOARD_QWERTY, Configuration.HARDKEYBOARDHIDDEN_YES);
        Context context = contextWith(managerWith(), configuration);

        assertFalse(KeyboardPresenceMonitor.isKeyboardReportedByConfiguration(context));
    }

    @Test
    public void isKeyboardReportedByConfigurationIsFalseWithoutKeys() {
        Configuration configuration = configuration(
                Configuration.KEYBOARD_NOKEYS, Configuration.HARDKEYBOARDHIDDEN_NO);
        Context context = contextWith(managerWith(), configuration);

        assertFalse(KeyboardPresenceMonitor.isKeyboardReportedByConfiguration(context));
    }

    @Test
    public void isKeyboardReportedByConfigurationSurvivesAFailingResources() {
        Resources resources = mock(Resources.class);
        when(resources.getConfiguration()).thenThrow(new IllegalStateException("no resources"));
        Context context = contextWithResources(managerWith(), resources);

        assertFalse(KeyboardPresenceMonitor.isKeyboardReportedByConfiguration(context));
    }

    @Test
    public void absentConstantCarriesNoKeyboard() {
        KeyboardPresenceMonitor.KeyboardState absent = KeyboardPresenceMonitor.KeyboardState.ABSENT;

        assertFalse(absent.present());
        assertFalse(absent.disabled());
        assertNull(absent.deviceName());
    }

    private static InputDevice keyboard(String name, boolean enabled) {
        InputDevice device = mock(InputDevice.class);
        when(device.isVirtual()).thenReturn(false);
        when(device.getSources()).thenReturn(InputDevice.SOURCE_KEYBOARD);
        when(device.getKeyboardType()).thenReturn(InputDevice.KEYBOARD_TYPE_ALPHABETIC);
        when(device.isEnabled()).thenReturn(enabled);
        when(device.getName()).thenReturn(name);

        return device;
    }

    private static InputManager managerWith(InputDevice... devices) {
        InputManager manager = mock(InputManager.class);
        int[] ids = new int[devices.length];

        for (int index = 0; index < devices.length; index++) {
            ids[index] = index + 1;
            when(manager.getInputDevice(ids[index])).thenReturn(devices[index]);
        }

        when(manager.getInputDeviceIds()).thenReturn(ids);

        return manager;
    }

    private static Configuration configuration(int keyboard, int hardKeyboardHidden) {
        Configuration configuration = new Configuration();
        configuration.keyboard = keyboard;
        configuration.hardKeyboardHidden = hardKeyboardHidden;

        return configuration;
    }

    private static Configuration noKeyboardConfiguration() {
        return configuration(
                Configuration.KEYBOARD_NOKEYS, Configuration.HARDKEYBOARDHIDDEN_YES);
    }

    private static Configuration attachedKeyboardConfiguration() {
        return configuration(
                Configuration.KEYBOARD_QWERTY, Configuration.HARDKEYBOARDHIDDEN_NO);
    }

    private static Context contextWith(InputManager manager, Configuration configuration) {
        Resources resources = mock(Resources.class);
        when(resources.getConfiguration()).thenReturn(configuration);

        return contextWithResources(manager, resources);
    }

    private static Context contextWithResources(InputManager manager, Resources resources) {
        Context base = ApplicationProvider.getApplicationContext();

        return new ContextWrapper(base) {
            @Override
            public Object getSystemService(String name) {
                if (Context.INPUT_SERVICE.equals(name)) {
                    return manager;
                }

                return super.getSystemService(name);
            }

            @Override
            public Resources getResources() {
                return resources;
            }
        };
    }
}
