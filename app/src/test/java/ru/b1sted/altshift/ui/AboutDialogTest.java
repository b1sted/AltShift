package ru.b1sted.altshift.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.InputDevice;
import android.view.LayoutInflater;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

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
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.lang.reflect.Constructor;

import ru.b1sted.altshift.BuildConfig;
import ru.b1sted.altshift.R;
import ru.b1sted.altshift.databinding.DialogAboutBinding;
import ru.b1sted.altshift.model.HotkeyBinding;
import ru.b1sted.altshift.model.LanguageSwitchShortcut;
import ru.b1sted.altshift.model.ThemeMode;
import ru.b1sted.altshift.service.HardwareInputService;
import ru.b1sted.altshift.service.InputMethodSwitcher;
import ru.b1sted.altshift.storage.HotkeyRepository;

/**
 * Covers the about dialog: the version block, the asynchronous hardware
 * diagnostics, the diagnostics formatting and the two navigation actions.
 *
 * <p>The diagnostics are resolved on a background thread, where Mockito's
 * thread-local static mocks do not apply, so the asynchronous run is asserted
 * against the real (device-less) Robolectric state and the formatting rules are
 * asserted through the private readers on the test thread.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class AboutDialogTest {

    private static final String REPOSITORY_URL = "https://github.com/b1sted/AltShift";

    private Application application;
    private MainActivity host;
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
    }

    @After
    public void tearDown() {
        monitorStatic.close();
        repositoryStatic.close();
    }

    @Test
    public void rendersTheVersionBlock() {
        AboutDialog.show(host);

        AlertDialog dialog = latestDialog();
        TextView version = dialog.findViewById(R.id.versionText);
        assertEquals(host.getString(
                        R.string.about_version_format,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE),
                version.getText().toString());
    }

    @Test
    public void startsWithLoadingPlaceholders() {
        AboutDialog.show(host);

        AlertDialog dialog = latestDialog();
        assertEquals(host.getString(R.string.about_value_loading),
                text(dialog, R.id.keyboardValue));
        assertEquals(host.getString(R.string.about_value_loading),
                text(dialog, R.id.hardwareIdsValue));
    }

    @Test
    public void publishesDiagnosticsAsynchronously() {
        AboutDialog.show(host);

        AlertDialog dialog = latestDialog();
        awaitText(dialog, R.id.keyboardValue, host.getString(R.string.about_keyboard_none));
        assertEquals(host.getString(R.string.about_hardware_ids_unknown),
                text(dialog, R.id.hardwareIdsValue));

        String autoSwitch = text(dialog, R.id.autoSwitchValue);
        assertTrue(autoSwitch.equals(host.getString(R.string.about_auto_switch_autonomous))
                || autoSwitch.equals(host.getString(R.string.about_auto_switch_interactive)));
        assertFalse(text(dialog, R.id.activeImeValue).isEmpty());
    }

    @Test
    public void repositoryButtonOpensTheProjectUrl() {
        AboutDialog.show(host);

        AlertDialog dialog = latestDialog();
        dialog.findViewById(R.id.githubButton).performClick();

        Intent started = shadowOf(host).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Intent.ACTION_VIEW, started.getAction());
        assertEquals(Uri.parse(REPOSITORY_URL), started.getData());
    }

    @Test
    public void rerunWizardButtonStartsOnboardingWithTheExtra() {
        AboutDialog.show(host);

        AlertDialog dialog = latestDialog();
        dialog.findViewById(R.id.rerunWizardButton).performClick();

        Intent started = shadowOf(host).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(OnboardingActivity.class.getName(),
                started.getComponent().getClassName());
        assertTrue(started.getBooleanExtra(OnboardingActivity.EXTRA_RERUN, false));
        assertFalse(dialog.isShowing());
    }

    @Test
    public void closeButtonDismissesTheDialog() {
        AboutDialog.show(host);

        AlertDialog dialog = latestDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        assertFalse(dialog.isShowing());
    }

    @Test
    public void showRejectsANullContext() {
        assertThrows(NullPointerException.class, () -> AboutDialog.show(null));
    }

    @Test
    public void readKeyboardNameReturnsTheDeviceName() {
        InputDevice device = device("Keychron", 0x17ef, 0x6271);

        assertEquals("Keychron", readKeyboardName(device, false));
    }

    @Test
    public void readKeyboardNameMarksADisabledDevice() {
        InputDevice device = device("Keychron", 0x17ef, 0x6271);

        assertEquals(host.getString(R.string.about_keyboard_disabled_format, "Keychron"),
                readKeyboardName(device, true));
    }

    @Test
    public void readKeyboardNameFallsBackWithoutADevice() {
        assertEquals(host.getString(R.string.about_keyboard_none),
                readKeyboardName(null, false));
    }

    @Test
    public void readKeyboardNameFallsBackForABlankName() {
        InputDevice device = device("", 0x17ef, 0x6271);

        assertEquals(host.getString(R.string.about_value_unknown),
                readKeyboardName(device, false));
    }

    @Test
    public void readHardwareIdsFormatsTheIdentifiers() {
        InputDevice device = device("Keychron", 0x17ef, 0x6271);

        assertEquals(host.getString(R.string.about_hardware_ids_format, 0x17ef, 0x6271),
                readHardwareIds(device));
    }

    @Test
    public void readHardwareIdsFallsBackWithoutIdentifiers() {
        assertEquals(host.getString(R.string.about_hardware_ids_unknown),
                readHardwareIds(null));
        assertEquals(host.getString(R.string.about_hardware_ids_unknown),
                readHardwareIds(device("Keychron", 0, 0)));
    }

    @Test
    public void readActiveInputMethodFallsBackToUnknown() {
        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.readActiveInputMethod(any()))
                    .thenReturn("");

            assertEquals(host.getString(R.string.about_value_unknown),
                    ReflectionHelpers.callStaticMethod(AboutDialog.class,
                            "readActiveInputMethod",
                            ClassParameter.from(Context.class, host)));
        }
    }

    @Test
    public void readAutoSwitchModeFollowsTheSecureSettingsPermission() {
        try (MockedStatic<InputMethodSwitcher> switcher = mockStatic(InputMethodSwitcher.class)) {
            switcher.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(any()))
                    .thenReturn(true);
            assertEquals(host.getString(R.string.about_auto_switch_autonomous),
                    readAutoSwitchMode());

            switcher.when(() -> InputMethodSwitcher.hasSecureSettingsPermission(any()))
                    .thenReturn(false);
            assertEquals(host.getString(R.string.about_auto_switch_interactive),
                    readAutoSwitchMode());
        }
    }

    @Test
    public void publishDiagnosticsSkipsADismissedDialog() {
        AlertDialog dialog = showingDialog();
        DialogAboutBinding binding = DialogAboutBinding.inflate(LayoutInflater.from(host));
        dialog.dismiss();

        publishDiagnostics(dialog, binding, diagnostics(
                "Keychron", "VID: 0x17ef, PID: 0x6271", "ime", "mode"));

        assertEquals(host.getString(R.string.about_value_loading),
                ((TextView) binding.keyboardValue).getText().toString());
    }

    @Test
    public void publishDiagnosticsWritesEveryValue() {
        AlertDialog dialog = showingDialog();
        DialogAboutBinding binding = DialogAboutBinding.inflate(LayoutInflater.from(host));

        publishDiagnostics(dialog, binding, diagnostics(
                "Keychron", "VID: 0x17ef, PID: 0x6271", "ime", "mode"));

        assertEquals("Keychron", binding.keyboardValue.getText().toString());
        assertEquals("VID: 0x17ef, PID: 0x6271", binding.hardwareIdsValue.getText().toString());
        assertEquals("ime", binding.activeImeValue.getText().toString());
        assertEquals("mode", binding.autoSwitchValue.getText().toString());
    }

    @Test
    public void publishFailureWritesTheUnavailablePlaceholder() {
        AlertDialog dialog = showingDialog();
        DialogAboutBinding binding = DialogAboutBinding.inflate(LayoutInflater.from(host));

        ReflectionHelpers.callStaticMethod(AboutDialog.class, "publishFailure",
                ClassParameter.from(AlertDialog.class, dialog),
                ClassParameter.from(DialogAboutBinding.class, binding));

        String unavailable = host.getString(R.string.about_value_unavailable);
        assertEquals(unavailable, binding.keyboardValue.getText().toString());
        assertEquals(unavailable, binding.hardwareIdsValue.getText().toString());
        assertEquals(unavailable, binding.activeImeValue.getText().toString());
        assertEquals(unavailable, binding.autoSwitchValue.getText().toString());
    }

    private static InputDevice device(String name, int vendorId, int productId) {
        InputDevice device = mock(InputDevice.class);
        when(device.getName()).thenReturn(name);
        when(device.getVendorId()).thenReturn(vendorId);
        when(device.getProductId()).thenReturn(productId);

        return device;
    }

    private String readKeyboardName(InputDevice device, boolean disabled) {
        return ReflectionHelpers.callStaticMethod(AboutDialog.class, "readKeyboardName",
                ClassParameter.from(Context.class, host),
                ClassParameter.from(InputDevice.class, device),
                ClassParameter.from(boolean.class, disabled));
    }

    private String readHardwareIds(InputDevice device) {
        return ReflectionHelpers.callStaticMethod(AboutDialog.class, "readHardwareIds",
                ClassParameter.from(Context.class, host),
                ClassParameter.from(InputDevice.class, device));
    }

    private String readAutoSwitchMode() {
        return ReflectionHelpers.callStaticMethod(AboutDialog.class, "readAutoSwitchMode",
                ClassParameter.from(Context.class, host));
    }

    private static void publishDiagnostics(
            AlertDialog dialog, DialogAboutBinding binding, Object diagnostics) {
        ReflectionHelpers.callStaticMethod(AboutDialog.class, "publishDiagnostics",
                ClassParameter.from(AlertDialog.class, dialog),
                ClassParameter.from(DialogAboutBinding.class, binding),
                ClassParameter.from(diagnostics.getClass(), diagnostics));
    }

    private static Object diagnostics(
            String keyboardName, String hardwareIds, String activeIme, String autoSwitchMode) {
        try {
            Class<?> type = Class.forName("ru.b1sted.altshift.ui.AboutDialog$Diagnostics");
            Constructor<?> constructor = type.getDeclaredConstructor(
                    String.class, String.class, String.class, String.class);
            constructor.setAccessible(true);

            return constructor.newInstance(
                    keyboardName, hardwareIds, activeIme, autoSwitchMode);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to build the diagnostics record", exception);
        }
    }

    private AlertDialog showingDialog() {
        AlertDialog dialog = new MaterialAlertDialogBuilder(host)
                .setView(DialogAboutBinding.inflate(LayoutInflater.from(host)).getRoot())
                .create();
        dialog.show();

        return dialog;
    }

    private static AlertDialog latestDialog() {
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    private static String text(AlertDialog dialog, int viewId) {
        return ((TextView) dialog.findViewById(viewId)).getText().toString();
    }

    /**
     * The diagnostics are resolved on a background thread and published on the
     * main looper, so the assertion waits for the published value.
     */
    private static void awaitText(AlertDialog dialog, int viewId, String expected) {
        for (int attempt = 0; attempt < 400; attempt++) {
            ShadowLooper.idleMainLooper();
            if (expected.equals(text(dialog, viewId))) {
                return;
            }

            try {
                Thread.sleep(5L);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();

                break;
            }
        }

        assertEquals(expected, text(dialog, viewId));
    }
}
