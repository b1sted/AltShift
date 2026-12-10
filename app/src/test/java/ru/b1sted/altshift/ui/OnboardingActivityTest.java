package ru.b1sted.altshift.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.concurrent.ExecutorService;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.service.HardwareInputService;
import ru.b1sted.altshift.storage.HotkeyRepository;

/**
 * Covers the setup wizard: the onboarding redirect, the three steps, the state
 * resolution, the permission actions and the back navigation.
 *
 * <p>The wizard resolves the IME state on a background executor. The executor
 * is shut down right after the activity is created so every test drives the
 * private {@code applyState} step directly and nothing overwrites it
 * asynchronously.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class OnboardingActivityTest {

    private static final String STATE_CURRENT_STEP = "current_step";

    private Application application;
    private HotkeyRepository repository;
    private ActivityController<OnboardingActivity> controller;

    @Before
    public void setUp() throws Exception {
        application = ApplicationProvider.getApplicationContext();
        resetStatics();

        repository = HotkeyRepository.getInstance(application);
        repository.setOnboardingCompleted(false);
        ShadowSettings.setCanDrawOverlays(false);
        shadowOf(application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    @After
    public void tearDown() throws Exception {
        resetStatics();
    }

    @Test
    public void redirectsToTheDashboardWhenOnboardingIsComplete() {
        repository.setOnboardingCompleted(true);

        OnboardingActivity activity = launch(false, null);

        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(MainActivity.class.getName(), started.getComponent().getClassName());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void rerunStartsOnTheFirstStep() {
        repository.setOnboardingCompleted(true);

        OnboardingActivity activity = launch(true, null);

        assertEquals(activity.getString(R.string.onboarding_step_label, 1), stepLabel(activity));
        assertFalse(activity.isFinishing());
    }

    @Test
    public void resolvesTheFirstIncompleteStepAfterTheInitialRefresh() {
        OnboardingActivity activity = launchPending(false, null);

        applyState(activity, true, false, true);

        assertEquals(activity.getString(R.string.onboarding_step_label, 2), stepLabel(activity));
        assertEquals(activity.getString(R.string.onboarding_step_select_title),
                ((TextView) activity.findViewById(R.id.stepTitle)).getText().toString());
    }

    @Test
    public void enableStepOffersTheEnableActionWhileTheImeIsDisabled() {
        OnboardingActivity activity = launch(false, null);

        applyState(activity, false, false, true);

        assertEquals(activity.getString(R.string.onboarding_step_enable_action),
                primaryText(activity));
        assertEquals(activity.getString(R.string.onboarding_step_enable_status_pending),
                statusText(activity));
    }

    @Test
    public void enableStepWarnsAboutAMissingSoftKeyboard() {
        OnboardingActivity activity = launch(false, null);

        applyState(activity, true, false, false);

        assertEquals(activity.getString(R.string.onboarding_enable_soft_keyboard_action),
                primaryText(activity));
        assertEquals(activity.getString(
                        R.string.onboarding_step_enable_status_no_soft_keyboard),
                statusText(activity));
    }

    @Test
    public void enableStepOffersContinueWhenTheImeIsReady() {
        OnboardingActivity activity = launch(false, null);

        applyState(activity, true, false, true);

        assertEquals(activity.getString(R.string.onboarding_step_continue), primaryText(activity));
        assertEquals(activity.getString(R.string.onboarding_step_enable_status_ok),
                statusText(activity));
    }

    @Test
    public void primaryActionOpensTheInputMethodSettingsWhileTheImeIsDisabled() {
        OnboardingActivity activity = launch(false, null);
        applyState(activity, false, false, true);

        activity.findViewById(R.id.primaryButton).performClick();

        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, started.getAction());
    }

    @Test
    public void primaryActionAdvancesToTheSelectStep() {
        OnboardingActivity activity = launch(false, null);
        applyState(activity, true, false, true);

        activity.findViewById(R.id.primaryButton).performClick();

        assertEquals(activity.getString(R.string.onboarding_step_label, 2), stepLabel(activity));
    }

    @Test
    public void selectStepOffersThePickerActionWhileAltShiftIsInactive() {
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 1);

        applyState(activity, true, false, true);

        assertEquals(activity.getString(R.string.onboarding_step_select_action),
                primaryText(activity));
        assertEquals(activity.getString(R.string.onboarding_step_select_status_pending),
                statusText(activity));
    }

    @Test
    public void selectStepIsBlockedWhileTheImeIsDisabled() {
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 1);

        applyState(activity, false, false, true);

        assertEquals(activity.getString(R.string.onboarding_step_enable_action),
                primaryText(activity));
        assertEquals(activity.getString(R.string.onboarding_step_select_status_blocked),
                statusText(activity));
    }

    @Test
    public void selectStepAdvancesWhenAltShiftIsActive() {
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 1);
        applyState(activity, true, true, true);

        activity.findViewById(R.id.primaryButton).performClick();

        assertEquals(activity.getString(R.string.onboarding_step_label, 3), stepLabel(activity));

        applyState(activity, true, true, true);
        assertEquals(View.VISIBLE,
                activity.findViewById(R.id.permissionsCard).getVisibility());
    }

    @Test
    public void permissionsStepRendersTheGrantedStatuses() {
        ShadowSettings.setCanDrawOverlays(true);
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 2);

        applyState(activity, true, true, true);

        assertEquals(activity.getString(R.string.onboarding_overlay_granted),
                ((TextView) activity.findViewById(R.id.overlayStatus)).getText().toString());
        assertEquals(activity.getString(R.string.onboarding_notifications_granted),
                ((TextView) activity.findViewById(R.id.notificationsStatus)).getText().toString());
        assertEquals(activity.getString(R.string.onboarding_step_finish), primaryText(activity));
        assertEquals(View.GONE,
                activity.findViewById(R.id.secondaryButton).getVisibility());
    }

    @Test
    public void permissionsStepRequestsTheNotificationPermission() {
        ShadowSettings.setCanDrawOverlays(true);
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 2);
        controller.resume();

        applyState(activity, true, true, true);

        assertEquals(activity.getString(R.string.onboarding_notifications_action),
                primaryText(activity));
        assertEquals(View.VISIBLE,
                activity.findViewById(R.id.secondaryButton).getVisibility());
        assertNotNull(shadowOf(activity).getLastRequestedPermission());
    }

    @Test
    public void primaryActionOpensTheOverlaySettingsWhileTheOverlayIsMissing() {
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 2);
        applyState(activity, true, true, true);

        activity.findViewById(R.id.primaryButton).performClick();

        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, started.getAction());
    }

    @Test
    public void finishCompletesTheOnboarding() {
        ShadowSettings.setCanDrawOverlays(true);
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 2);
        applyState(activity, true, true, true);

        activity.findViewById(R.id.primaryButton).performClick();

        assertTrue(repository.isOnboardingCompleted());
        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(MainActivity.class.getName(), started.getComponent().getClassName());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void secondaryActionCompletesTheOnboardingWithoutNotifications() {
        ShadowSettings.setCanDrawOverlays(true);
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 2);
        applyState(activity, true, true, true);

        activity.findViewById(R.id.secondaryButton).performClick();

        assertTrue(repository.isOnboardingCompleted());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void backPressReturnsToThePreviousStep() {
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 2);

        activity.getOnBackPressedDispatcher().onBackPressed();
        assertEquals(activity.getString(R.string.onboarding_step_label, 2), stepLabel(activity));

        activity.getOnBackPressedDispatcher().onBackPressed();
        assertEquals(activity.getString(R.string.onboarding_step_label, 1), stepLabel(activity));
        assertFalse(activity.isFinishing());
    }

    @Test
    public void backPressFinishesOnTheFirstStep() {
        OnboardingActivity activity = launch(false, null);

        activity.getOnBackPressedDispatcher().onBackPressed();

        assertTrue(activity.isFinishing());
    }

    @Test
    public void restoresTheSavedStep() {
        Bundle state = new Bundle();
        state.putInt(STATE_CURRENT_STEP, 2);

        OnboardingActivity activity = launch(false, state);

        assertEquals(activity.getString(R.string.onboarding_step_label, 3), stepLabel(activity));
    }

    @Test
    public void batteryRationaleOpensTheOptimizationSettings() {
        ShadowSettings.setCanDrawOverlays(true);
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        OnboardingActivity activity = launch(false, null);
        showStep(activity, 2);
        applyState(activity, true, true, true);

        activity.findViewById(R.id.batteryButton).performClick();
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertTrue(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS.equals(started.getAction())
                || Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS.equals(
                        started.getAction()));
    }

    private OnboardingActivity launch(boolean rerun, Bundle savedState) {
        OnboardingActivity activity = launchPending(rerun, savedState);

        // The pending first-step resolution only belongs to the initial
        // refresh, so every other test settles on the step it drives.
        ReflectionHelpers.setField(activity, "initialStepPending", Boolean.FALSE);

        return activity;
    }

    private OnboardingActivity launchPending(boolean rerun, Bundle savedState) {
        Intent intent = new Intent(application, OnboardingActivity.class);
        if (rerun) {
            intent.putExtra(OnboardingActivity.EXTRA_RERUN, true);
        }

        controller = Robolectric.buildActivity(OnboardingActivity.class, intent);
        controller.create(savedState).start();
        OnboardingActivity activity = controller.get();

        // Nothing may resolve the IME state in the background while a test
        // drives the wizard by hand.
        ExecutorService executor = ReflectionHelpers.getField(activity, "stateExecutor");
        executor.shutdownNow();

        return activity;
    }

    private static void showStep(OnboardingActivity activity, int step) {
        ReflectionHelpers.setField(activity, "initialStepPending", Boolean.FALSE);
        ReflectionHelpers.callInstanceMethod(activity, "showStep",
                ClassParameter.from(int.class, step));
    }

    private static void applyState(
            OnboardingActivity activity,
            boolean imeEnabled,
            boolean imeActive,
            boolean alternativeAvailable) {
        int generation = (Integer) ReflectionHelpers.getField(activity, "stateGeneration");
        ReflectionHelpers.callInstanceMethod(activity, "applyState",
                ClassParameter.from(int.class, generation),
                ClassParameter.from(boolean.class, imeEnabled),
                ClassParameter.from(boolean.class, imeActive),
                ClassParameter.from(boolean.class, alternativeAvailable));
    }

    private static String stepLabel(OnboardingActivity activity) {
        return ((TextView) activity.findViewById(R.id.stepLabel)).getText().toString();
    }

    private static String primaryText(OnboardingActivity activity) {
        return ((Button) activity.findViewById(R.id.primaryButton)).getText().toString();
    }

    private static String statusText(OnboardingActivity activity) {
        return ((TextView) activity.findViewById(R.id.stepStatus)).getText().toString();
    }

    private static void resetStatics() throws Exception {
        ReflectionHelpers.setStaticField(HotkeyRepository.class, "instance", null);
        ReflectionHelpers.setStaticField(
                HardwareInputService.class, "autoSwitchSuppressed", Boolean.FALSE);
    }
}
