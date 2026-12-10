package ru.b1sted.altshift.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import org.junit.Test;

public final class KeyMatcherTest {

    @Test
    public void matchesIdenticalKeyCodeAndModifierMask() {
        assertTrue(matches(
                KeyEvent.KEYCODE_A, true, false, true, false,
                KeyEvent.KEYCODE_A, true, false, true, false));
    }

    @Test
    public void matchesRejectsEverySingleModifierMismatch() {
        assertFalse(matches(
                KeyEvent.KEYCODE_A, true, false, false, false,
                KeyEvent.KEYCODE_A, false, false, false, false));
        assertFalse(matches(
                KeyEvent.KEYCODE_A, false, true, false, false,
                KeyEvent.KEYCODE_A, false, false, false, false));
        assertFalse(matches(
                KeyEvent.KEYCODE_A, false, false, true, false,
                KeyEvent.KEYCODE_A, false, false, false, false));
        assertFalse(matches(
                KeyEvent.KEYCODE_A, false, false, false, true,
                KeyEvent.KEYCODE_A, false, false, false, false));
    }

    @Test
    public void matchesRejectsExtraModifierInEvent() {
        assertFalse(matches(
                KeyEvent.KEYCODE_A, false, false, false, false,
                KeyEvent.KEYCODE_A, false, true, false, false));
    }

    @Test
    public void matchesRejectsDifferentRegularKeyCodes() {
        assertFalse(matches(
                KeyEvent.KEYCODE_A, false, false, false, false,
                KeyEvent.KEYCODE_B, false, false, false, false));
    }

    @Test
    public void matchesAcceptsEveryEquivalentModifierKeyWhenTheModifierIsActive() {
        assertTrue(matches(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, false, true, false,
                KeyEvent.KEYCODE_SHIFT_RIGHT, false, false, true, false));
        assertTrue(matches(
                KeyEvent.KEYCODE_ALT_LEFT, false, true, false, false,
                KeyEvent.KEYCODE_ALT_RIGHT, false, true, false, false));
        assertTrue(matches(
                KeyEvent.KEYCODE_CTRL_LEFT, true, false, false, false,
                KeyEvent.KEYCODE_CTRL_RIGHT, true, false, false, false));
        assertTrue(matches(
                KeyEvent.KEYCODE_META_LEFT, false, false, false, true,
                KeyEvent.KEYCODE_META_RIGHT, false, false, false, true));
    }

    @Test
    public void matchesRequiresTheEventModifierToBeActive() {
        assertTrue(matches(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, true, true, false,
                KeyEvent.KEYCODE_ALT_LEFT, false, true, true, false));
        assertFalse(matches(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, true, true, false,
                KeyEvent.KEYCODE_CTRL_LEFT, false, true, true, false));
    }

    @Test
    public void matchesRejectsModifierEventWhoseOwnModifierIsNotActive() {
        assertFalse(matches(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, false, false, false,
                KeyEvent.KEYCODE_ALT_LEFT, false, false, false, false));
        assertFalse(matches(
                KeyEvent.KEYCODE_CTRL_LEFT, false, false, false, false,
                KeyEvent.KEYCODE_SHIFT_LEFT, false, false, false, false));
    }

    @Test
    public void matchesRejectsModifierEventForRegularBinding() {
        assertFalse(matches(
                KeyEvent.KEYCODE_A, true, true, true, true,
                KeyEvent.KEYCODE_SHIFT_LEFT, true, true, true, true));
    }

    @Test
    public void matchesRejectsRegularEventForModifierBinding() {
        assertFalse(matches(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, false, false, false,
                KeyEvent.KEYCODE_A, false, false, false, false));
    }

    @Test
    public void matchesIgnoresModifierEquivalenceWhenKeyCodesAreEqual() {
        assertTrue(matches(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, false, false, false,
                KeyEvent.KEYCODE_SHIFT_LEFT, false, false, false, false));
    }

    @Test
    public void isModifierKeyAcceptsEveryModifierCode() {
        assertTrue(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_SHIFT_LEFT));
        assertTrue(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_SHIFT_RIGHT));
        assertTrue(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_ALT_LEFT));
        assertTrue(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_ALT_RIGHT));
        assertTrue(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_CTRL_LEFT));
        assertTrue(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_CTRL_RIGHT));
        assertTrue(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_META_LEFT));
        assertTrue(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_META_RIGHT));
    }

    @Test
    public void isModifierKeyRejectsUnknownAndRegularCodes() {
        assertFalse(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_UNKNOWN));
        assertFalse(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_A));
        assertFalse(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_SPACE));
        assertFalse(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_ENTER));
        assertFalse(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_TAB));
        assertFalse(KeyMatcher.isModifierKey(KeyEvent.KEYCODE_CAPS_LOCK));
    }

    @Test
    public void isModifierActiveMapsBothVariantsToTheSameFlag() {
        assertTrue(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_SHIFT_LEFT, false, false, true, false));
        assertTrue(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_SHIFT_RIGHT, false, false, true, false));
        assertTrue(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_ALT_LEFT, false, true, false, false));
        assertTrue(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_ALT_RIGHT, false, true, false, false));
        assertTrue(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_CTRL_LEFT, true, false, false, false));
        assertTrue(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_CTRL_RIGHT, true, false, false, false));
        assertTrue(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_META_LEFT, false, false, false, true));
        assertTrue(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_META_RIGHT, false, false, false, true));
    }

    @Test
    public void isModifierActiveIgnoresUnrelatedFlags() {
        assertFalse(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_SHIFT_LEFT, true, true, false, true));
        assertFalse(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_ALT_LEFT, true, false, true, true));
        assertFalse(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_CTRL_LEFT, false, true, true, true));
        assertFalse(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_META_LEFT, true, true, true, false));
    }

    @Test
    public void isModifierActiveRejectsUnknownAndRegularCodes() {
        assertFalse(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_UNKNOWN, true, true, true, true));
        assertFalse(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_A, true, true, true, true));
        assertFalse(KeyMatcher.isModifierActive(
                KeyEvent.KEYCODE_CAPS_LOCK, true, true, true, true));
    }

    private static boolean matches(
            int bindingKeyCode,
            boolean bindingCtrl,
            boolean bindingAlt,
            boolean bindingShift,
            boolean bindingMeta,
            int eventKeyCode,
            boolean eventCtrl,
            boolean eventAlt,
            boolean eventShift,
            boolean eventMeta) {
        return KeyMatcher.matches(
                bindingKeyCode,
                bindingCtrl,
                bindingAlt,
                bindingShift,
                bindingMeta,
                eventKeyCode,
                eventCtrl,
                eventAlt,
                eventShift,
                eventMeta);
    }
}
