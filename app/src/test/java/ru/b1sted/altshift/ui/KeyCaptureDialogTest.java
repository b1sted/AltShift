package ru.b1sted.altshift.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.model.HotkeyBinding;
import ru.b1sted.altshift.model.LanguageSwitchShortcut;
import ru.b1sted.altshift.model.ThemeMode;
import ru.b1sted.altshift.service.HardwareInputService;
import ru.b1sted.altshift.storage.HotkeyRepository;

/**
 * Covers the key-capture dialog: the pre-filled shortcut, the captured
 * combination, the validation rules and the ignored key events.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class KeyCaptureDialogTest {

    private Application application;
    private MainActivity host;
    private KeyCaptureDialog.Listener listener;
    private MockedStatic<HotkeyRepository> repositoryStatic;
    private MockedStatic<HardwareInputService> monitorStatic;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();

        HotkeyRepository repository = mock(HotkeyRepository.class);
        when(repository.isOnboardingCompleted()).thenReturn(true);
        when(repository.isAutoSwitchEnabled()).thenReturn(false);
        when(repository.getBindings()).thenReturn(new HotkeyBinding[0]);
        when(repository.getLanguageShortcut()).thenReturn(LanguageSwitchShortcut.DEFAULT);
        when(repository.getThemeMode()).thenReturn(ThemeMode.FOLLOW_SYSTEM);

        repositoryStatic = Mockito.mockStatic(HotkeyRepository.class);
        repositoryStatic.when(() -> HotkeyRepository.getInstance(any()))
                .thenReturn(repository);
        monitorStatic = Mockito.mockStatic(HardwareInputService.class);

        host = Robolectric.buildActivity(MainActivity.class).create().get();
        listener = Mockito.mock(KeyCaptureDialog.Listener.class);
    }

    @After
    public void tearDown() {
        monitorStatic.close();
        repositoryStatic.close();
    }

    @Test
    public void preFillsTheCurrentShortcut() {
        LanguageSwitchShortcut current = new LanguageSwitchShortcut(
                KeyEvent.KEYCODE_A, true, false, false, false);

        AlertDialog dialog = show(current, true);
        assertEquals(KeyLabelFormatter.format(current), capturedText(dialog));
        assertTrue(positiveButton(dialog).isEnabled());
    }

    @Test
    public void startsEmptyWithoutACurrentShortcut() {
        AlertDialog dialog = show(null, true);
        assertEquals(host.getString(R.string.capture_key_none), capturedText(dialog));
        assertFalse(positiveButton(dialog).isEnabled());
    }

    @Test
    public void capturesTheCombinationAndReportsItOnSave() {
        AlertDialog dialog = show(null, true);
        dispatch(dialog, KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON, KeyEvent.ACTION_DOWN, 0);

        assertEquals(KeyLabelFormatter.format(KeyEvent.KEYCODE_A, true, false, false, false),
                capturedText(dialog));
        assertTrue(positiveButton(dialog).isEnabled());

        positiveButton(dialog).performClick();

        verify(listener).onCaptured(KeyEvent.KEYCODE_A, true, false, false, false);
        assertFalse(dialog.isShowing());
    }

    @Test
    public void rejectsAShiftOnlyCombinationWhenAModifierIsRequired() {
        AlertDialog dialog = show(null, true);
        dispatch(dialog, KeyEvent.KEYCODE_A, KeyEvent.META_SHIFT_ON, KeyEvent.ACTION_DOWN, 0);

        assertFalse(positiveButton(dialog).isEnabled());
        positiveButton(dialog).performClick();

        verify(listener, never()).onCaptured(
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    public void acceptsAShiftOnlyCombinationWhenNoModifierIsRequired() {
        AlertDialog dialog = show(null, false);
        dispatch(dialog, KeyEvent.KEYCODE_A, KeyEvent.META_SHIFT_ON, KeyEvent.ACTION_DOWN, 0);

        assertTrue(positiveButton(dialog).isEnabled());
        positiveButton(dialog).performClick();

        verify(listener).onCaptured(KeyEvent.KEYCODE_A, false, false, true, false);
    }

    @Test
    public void ignoresKeyUpEvents() {
        AlertDialog dialog = show(null, true);
        dispatch(dialog, KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON, KeyEvent.ACTION_UP, 0);

        assertEquals(host.getString(R.string.capture_key_none), capturedText(dialog));
    }

    @Test
    public void ignoresRepeatedKeyEvents() {
        AlertDialog dialog = show(null, true);
        dispatch(dialog, KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON, KeyEvent.ACTION_DOWN, 2);

        assertEquals(host.getString(R.string.capture_key_none), capturedText(dialog));
    }

    @Test
    public void ignoresUnknownKeyCodes() {
        AlertDialog dialog = show(null, true);
        dispatch(dialog, KeyEvent.KEYCODE_UNKNOWN, 0, KeyEvent.ACTION_DOWN, 0);

        assertEquals(host.getString(R.string.capture_key_none), capturedText(dialog));
    }

    @Test
    public void leavesTheBackKeyToTheDialog() {
        AlertDialog dialog = show(null, true);
        dispatch(dialog, KeyEvent.KEYCODE_BACK, 0, KeyEvent.ACTION_DOWN, 0);

        assertEquals(host.getString(R.string.capture_key_none), capturedText(dialog));
    }

    @Test
    public void cancelButtonKeepsTheDialogDismissible() {
        AlertDialog dialog = show(null, true);
        assertNotNull(dialog.getButton(AlertDialog.BUTTON_NEGATIVE));
    }

    @Test
    public void showRejectsANullContext() {
        assertThrows(NullPointerException.class,
                () -> KeyCaptureDialog.show(null, null, listener, true));
    }

    @Test
    public void showRejectsANullListener() {
        assertThrows(NullPointerException.class,
                () -> KeyCaptureDialog.show(host, null, null, true));
    }

    /**
     * The dialog wires its buttons from the show listener, which is delivered
     * as a message on the main looper.
     */
    private AlertDialog show(LanguageSwitchShortcut current, boolean requireModifier) {
        KeyCaptureDialog.show(host, current, listener, requireModifier);
        ShadowLooper.idleMainLooper();

        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    private static String capturedText(AlertDialog dialog) {
        return ((TextView) dialog.findViewById(R.id.capturedText)).getText().toString();
    }

    private static Button positiveButton(AlertDialog dialog) {
        return dialog.getButton(AlertDialog.BUTTON_POSITIVE);
    }

    private static void dispatch(
            AlertDialog dialog, int keyCode, int metaState, int action, int repeat) {
        dialog.dispatchKeyEvent(new KeyEvent(
                0L, 0L, action, keyCode, repeat, metaState));
    }
}
