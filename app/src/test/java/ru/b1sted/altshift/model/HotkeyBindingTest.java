package ru.b1sted.altshift.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import org.junit.Test;

public final class HotkeyBindingTest {

    @Test(expected = IllegalArgumentException.class)
    public void rejectsZeroKeyCode() {
        new HotkeyBinding(0, false, false, false, false, "com.example", "Example");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNegativeKeyCode() {
        new HotkeyBinding(-3, false, false, false, false, "com.example", "Example");
    }

    @Test(expected = NullPointerException.class)
    public void rejectsNullPackageName() {
        new HotkeyBinding(KeyEvent.KEYCODE_A, false, false, false, false, null, "Example");
    }

    @Test(expected = NullPointerException.class)
    public void rejectsNullAppName() {
        new HotkeyBinding(KeyEvent.KEYCODE_A, false, false, false, false, "com.example", null);
    }

    @Test
    public void acceptsEmptyNames() {
        HotkeyBinding binding =
                new HotkeyBinding(KeyEvent.KEYCODE_A, false, false, false, false, "", "");

        assertEquals("", binding.packageName());
        assertEquals("", binding.appName());
    }

    @Test
    public void exposesEveryComponent() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_B, true, false, true, true, "com.example", "Example");

        assertEquals(KeyEvent.KEYCODE_B, binding.keyCode());
        assertTrue(binding.isCtrl());
        assertFalse(binding.isAlt());
        assertTrue(binding.isShift());
        assertTrue(binding.isMeta());
        assertEquals("com.example", binding.packageName());
        assertEquals("Example", binding.appName());
    }

    @Test
    public void equalityIsValueBased() {
        HotkeyBinding first = new HotkeyBinding(
                KeyEvent.KEYCODE_A, true, false, false, false, "com.example", "Example");
        HotkeyBinding second = new HotkeyBinding(
                KeyEvent.KEYCODE_A, true, false, false, false, "com.example", "Example");
        HotkeyBinding differentPackage = new HotkeyBinding(
                KeyEvent.KEYCODE_A, true, false, false, false, "com.other", "Example");
        HotkeyBinding differentMask = new HotkeyBinding(
                KeyEvent.KEYCODE_A, false, true, false, false, "com.example", "Example");

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, differentPackage);
        assertNotEquals(first, differentMask);
    }

    @Test
    public void matchesIdenticalKeyCodeAndModifierMask() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_A, true, false, true, false, "com.example", "Example");

        assertTrue(binding.matches(KeyEvent.KEYCODE_A, true, false, true, false));
    }

    @Test
    public void matchesRejectsDifferentModifierMask() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_A, true, false, true, false, "com.example", "Example");

        assertFalse(binding.matches(KeyEvent.KEYCODE_A, false, false, true, false));
        assertFalse(binding.matches(KeyEvent.KEYCODE_A, true, true, true, false));
        assertFalse(binding.matches(KeyEvent.KEYCODE_A, true, false, false, false));
        assertFalse(binding.matches(KeyEvent.KEYCODE_A, true, false, true, true));
    }

    @Test
    public void matchesRejectsDifferentRegularKeyCode() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_A, false, false, false, false, "com.example", "Example");

        assertFalse(binding.matches(KeyEvent.KEYCODE_B, false, false, false, false));
    }

    @Test
    public void matchesEquivalentModifierKeyWhenTheModifierIsActive() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, true, true, false,
                "com.example", "Example");

        assertTrue(binding.matches(KeyEvent.KEYCODE_SHIFT_RIGHT, false, true, true, false));
        assertTrue(binding.matches(KeyEvent.KEYCODE_ALT_LEFT, false, true, true, false));
    }

    @Test
    public void matchesRejectsInactiveModifierEvent() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, false, false, false,
                "com.example", "Example");

        assertFalse(binding.matches(KeyEvent.KEYCODE_CTRL_LEFT, false, false, false, false));
    }

    @Test
    public void conflictsWithShortcutSharingTheTrigger() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, true, true, false,
                "com.example", "Example");

        assertTrue(binding.conflictsWith(LanguageSwitchShortcut.DEFAULT));
    }

    @Test
    public void conflictsWithShortcutUsingAnEquivalentModifierKey() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_ALT_RIGHT, false, true, true, false,
                "com.example", "Example");

        assertTrue(binding.conflictsWith(LanguageSwitchShortcut.DEFAULT));
    }

    @Test
    public void doesNotConflictWithShortcutUsingADifferentMask() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, true, false, false,
                "com.example", "Example");

        assertFalse(binding.conflictsWith(LanguageSwitchShortcut.DEFAULT));
    }

    @Test
    public void doesNotConflictWithShortcutUsingARegularKeyCode() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_A, false, true, true, false, "com.example", "Example");

        assertFalse(binding.conflictsWith(LanguageSwitchShortcut.DEFAULT));
    }

    @Test(expected = NullPointerException.class)
    public void conflictsWithRejectsNullShortcut() {
        HotkeyBinding binding = new HotkeyBinding(
                KeyEvent.KEYCODE_A, false, false, false, false, "com.example", "Example");

        binding.conflictsWith(null);
    }
}
