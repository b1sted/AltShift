package ru.b1sted.altshift.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import org.junit.Test;

public final class LanguageSwitchShortcutTest {

    @Test
    public void defaultShortcutIsAltShiftOnTheLeftShiftKey() {
        LanguageSwitchShortcut shortcut = LanguageSwitchShortcut.DEFAULT;

        assertEquals(KeyEvent.KEYCODE_SHIFT_LEFT, shortcut.keyCode());
        assertFalse(shortcut.isCtrl());
        assertTrue(shortcut.isAlt());
        assertTrue(shortcut.isShift());
        assertFalse(shortcut.isMeta());
    }

    @Test
    public void defaultShortcutEqualsAnEquivalentInstance() {
        LanguageSwitchShortcut equivalent = new LanguageSwitchShortcut(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, true, true, false);

        assertEquals(LanguageSwitchShortcut.DEFAULT, equivalent);
        assertEquals(LanguageSwitchShortcut.DEFAULT.hashCode(), equivalent.hashCode());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsZeroKeyCode() {
        new LanguageSwitchShortcut(0, false, false, false, false);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNegativeKeyCode() {
        new LanguageSwitchShortcut(-7, false, false, false, false);
    }

    @Test
    public void acceptsAnyPositiveKeyCode() {
        LanguageSwitchShortcut shortcut =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_F1, true, false, false, true);

        assertEquals(KeyEvent.KEYCODE_F1, shortcut.keyCode());
        assertTrue(shortcut.isCtrl());
        assertFalse(shortcut.isAlt());
        assertFalse(shortcut.isShift());
        assertTrue(shortcut.isMeta());
    }

    @Test
    public void equalityIsValueBased() {
        LanguageSwitchShortcut first =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_A, true, false, false, false);
        LanguageSwitchShortcut second =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_A, true, false, false, false);
        LanguageSwitchShortcut differentKey =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_B, true, false, false, false);
        LanguageSwitchShortcut differentMask =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_A, false, true, false, false);

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, differentKey);
        assertNotEquals(first, differentMask);
    }

    @Test
    public void matchesIdenticalKeyCodeAndModifierMask() {
        LanguageSwitchShortcut shortcut =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_F2, true, false, true, false);

        assertTrue(shortcut.matches(KeyEvent.KEYCODE_F2, true, false, true, false));
    }

    @Test
    public void matchesRejectsDifferentModifierMask() {
        LanguageSwitchShortcut shortcut =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_F2, true, false, true, false);

        assertFalse(shortcut.matches(KeyEvent.KEYCODE_F2, false, false, true, false));
        assertFalse(shortcut.matches(KeyEvent.KEYCODE_F2, true, true, true, false));
        assertFalse(shortcut.matches(KeyEvent.KEYCODE_F2, true, false, false, false));
        assertFalse(shortcut.matches(KeyEvent.KEYCODE_F2, true, false, true, true));
    }

    @Test
    public void matchesRejectsDifferentRegularKeyCode() {
        LanguageSwitchShortcut shortcut =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_F2, false, false, false, false);

        assertFalse(shortcut.matches(KeyEvent.KEYCODE_F3, false, false, false, false));
    }

    @Test
    public void matchesEquivalentModifierKeyWhenTheModifierIsActive() {
        assertTrue(LanguageSwitchShortcut.DEFAULT.matches(
                KeyEvent.KEYCODE_SHIFT_RIGHT, false, true, true, false));
        assertTrue(LanguageSwitchShortcut.DEFAULT.matches(
                KeyEvent.KEYCODE_ALT_LEFT, false, true, true, false));
        assertTrue(LanguageSwitchShortcut.DEFAULT.matches(
                KeyEvent.KEYCODE_ALT_RIGHT, false, true, true, false));
    }

    @Test
    public void matchesRejectsInactiveModifierEvent() {
        LanguageSwitchShortcut shortcut =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_SHIFT_LEFT, false, false, false, false);

        assertFalse(shortcut.matches(
                KeyEvent.KEYCODE_ALT_LEFT, false, false, false, false));
    }

    @Test
    public void matchesRejectsRegularKeyEventForModifierShortcut() {
        assertFalse(LanguageSwitchShortcut.DEFAULT.matches(
                KeyEvent.KEYCODE_A, false, true, true, false));
    }

    @Test
    public void matchesRejectsModifierEventForRegularShortcut() {
        LanguageSwitchShortcut shortcut =
                new LanguageSwitchShortcut(KeyEvent.KEYCODE_A, false, true, true, false);

        assertFalse(shortcut.matches(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, true, true, false));
    }
}
