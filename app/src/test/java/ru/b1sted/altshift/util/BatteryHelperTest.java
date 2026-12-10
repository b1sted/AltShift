package ru.b1sted.altshift.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPowerManager;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
public final class BatteryHelperTest {

    private static final String PACKAGE_SCHEME = "package:";

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
    }

    @Test
    public void isIgnoringBatteryOptimizationsReturnsFalseForNullContext() {
        assertFalse(BatteryHelper.isIgnoringBatteryOptimizations(null));
    }

    @Test
    public void isIgnoringBatteryOptimizationsReturnsFalseWithoutPowerManager() {
        Context withoutPowerManager = new SystemServiceContext(context, null);

        assertFalse(BatteryHelper.isIgnoringBatteryOptimizations(withoutPowerManager));
    }

    @Test
    public void isIgnoringBatteryOptimizationsIsFalseWhenThePackageIsNotExempt() {
        shadowPowerManager().setIgnoringBatteryOptimizations(context.getPackageName(), false);

        assertFalse(BatteryHelper.isIgnoringBatteryOptimizations(context));
    }

    @Test
    public void isIgnoringBatteryOptimizationsIsTrueWhenThePackageIsExempt() {
        shadowPowerManager().setIgnoringBatteryOptimizations(context.getPackageName(), true);

        assertTrue(BatteryHelper.isIgnoringBatteryOptimizations(context));
    }

    @Test
    public void isIgnoringBatteryOptimizationsReturnsFalseWhenThePlatformThrows() {
        PowerManager powerManager = mock(PowerManager.class);
        when(powerManager.isIgnoringBatteryOptimizations(anyString()))
                .thenThrow(new IllegalStateException("battery state unavailable"));

        Context failing = new SystemServiceContext(context, powerManager);

        assertFalse(BatteryHelper.isIgnoringBatteryOptimizations(failing));
    }

    @Test
    public void requestIgnoreBatteryOptimizationsReturnsFalseForNullContext() {
        assertFalse(BatteryHelper.requestIgnoreBatteryOptimizations(null));
    }

    @Test
    public void requestIgnoreBatteryOptimizationsStartsThePackageIntent() {
        RecordingContext recording = new RecordingContext(context, null, false);

        assertTrue(BatteryHelper.requestIgnoreBatteryOptimizations(recording));
        assertEquals(1, recording.startedIntents.size());

        Intent started = recording.startedIntents.get(0);
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, started.getAction());
        assertEquals(Uri.parse(PACKAGE_SCHEME + context.getPackageName()), started.getData());
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void requestIgnoreBatteryOptimizationsFallsBackToTheSettingsList() {
        RecordingContext recording = new RecordingContext(
                context, Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, false);

        assertTrue(BatteryHelper.requestIgnoreBatteryOptimizations(recording));
        assertEquals(1, recording.startedIntents.size());

        Intent started = recording.startedIntents.get(0);
        assertEquals(
                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, started.getAction());
        assertNull(started.getData());
    }

    @Test
    public void requestIgnoreBatteryOptimizationsReturnsFalseWhenNoIntentResolves() {
        RecordingContext recording = new RecordingContext(context, null, true);

        assertFalse(BatteryHelper.requestIgnoreBatteryOptimizations(recording));
        assertTrue(recording.startedIntents.isEmpty());
    }

    @Test
    public void requestIgnoreBatteryOptimizationsKeepsActivityIntentsWithoutNewTask() {
        Activity activity = mock(Activity.class);
        when(activity.getPackageName()).thenReturn(context.getPackageName());
        ArgumentCaptor<Intent> started = ArgumentCaptor.forClass(Intent.class);

        assertTrue(BatteryHelper.requestIgnoreBatteryOptimizations(activity));

        verify(activity).startActivity(started.capture());
        assertEquals(0, started.getValue().getFlags());
        assertEquals(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                started.getValue().getAction());
    }

    private ShadowPowerManager shadowPowerManager() {
        PowerManager powerManager = context.getSystemService(PowerManager.class);

        return Shadows.shadowOf(powerManager);
    }

    private static final class SystemServiceContext extends ContextWrapper {

        private final PowerManager powerManager;

        SystemServiceContext(Context base, PowerManager powerManager) {
            super(base);

            this.powerManager = powerManager;
        }

        @Override
        public Object getSystemService(String name) {
            if (Context.POWER_SERVICE.equals(name)
                    || PowerManager.class.getName().equals(name)) {
                return powerManager;
            }

            return super.getSystemService(name);
        }
    }

    private static final class RecordingContext extends ContextWrapper {

        private final List<Intent> startedIntents = new ArrayList<>();
        private final String rejectedAction;
        private final boolean rejectEverything;

        RecordingContext(Context base, String rejectedAction, boolean rejectEverything) {
            super(base);

            this.rejectedAction = rejectedAction;
            this.rejectEverything = rejectEverything;
        }

        @Override
        public void startActivity(Intent intent) {
            if (rejectEverything
                    || (rejectedAction != null && rejectedAction.equals(intent.getAction()))) {
                throw new ActivityNotFoundException("no activity for " + intent.getAction());
            }

            startedIntents.add(intent);
        }
    }
}
