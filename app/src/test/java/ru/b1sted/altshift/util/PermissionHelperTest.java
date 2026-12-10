package ru.b1sted.altshift.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.provider.Settings;

import androidx.core.content.ContextCompat;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowSettings;

@RunWith(RobolectricTestRunner.class)
public final class PermissionHelperTest {

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        ShadowSettings.reset();
    }

    @After
    public void tearDown() {
        ShadowSettings.reset();
    }

    @Test
    public void canDrawOverlaysReturnsFalseForNullContext() {
        assertFalse(PermissionHelper.canDrawOverlays(null));
    }

    @Test
    public void canDrawOverlaysIsFalseWhenThePermissionIsNotGranted() {
        ShadowSettings.setCanDrawOverlays(false);

        assertFalse(PermissionHelper.canDrawOverlays(context));
    }

    @Test
    public void canDrawOverlaysIsTrueWhenThePermissionIsGranted() {
        ShadowSettings.setCanDrawOverlays(true);

        assertTrue(PermissionHelper.canDrawOverlays(context));
    }

    @Test
    public void canDrawOverlaysReturnsFalseWhenThePlatformThrows() {
        try (MockedStatic<Settings> settings = mockStatic(Settings.class)) {
            settings.when(() -> Settings.canDrawOverlays(any(Context.class)))
                    .thenThrow(new IllegalStateException("overlay check failed"));

            assertFalse(PermissionHelper.canDrawOverlays(context));
        }
    }

    @Test
    public void hasNotificationPermissionReturnsFalseForNullContext() {
        assertFalse(PermissionHelper.hasNotificationPermission(null));
    }

    @Test
    public void hasNotificationPermissionIsFalseWhenThePermissionIsDenied() {
        shadowApplication().denyPermissions(Manifest.permission.POST_NOTIFICATIONS);

        assertFalse(PermissionHelper.hasNotificationPermission(context));
    }

    @Test
    public void hasNotificationPermissionIsTrueWhenThePermissionIsGranted() {
        shadowApplication().grantPermissions(Manifest.permission.POST_NOTIFICATIONS);

        assertTrue(PermissionHelper.hasNotificationPermission(context));
    }

    @Test
    public void hasNotificationPermissionIgnoresUnrelatedPermissions() {
        shadowApplication().grantPermissions(Manifest.permission.INTERNET);

        assertFalse(PermissionHelper.hasNotificationPermission(context));
    }

    @Test
    public void hasNotificationPermissionReturnsFalseWhenThePlatformThrows() {
        try (MockedStatic<ContextCompat> contextCompat = mockStatic(ContextCompat.class)) {
            contextCompat.when(() -> ContextCompat.checkSelfPermission(
                            any(Context.class), any(String.class)))
                    .thenThrow(new IllegalStateException("permission check failed"));

            assertFalse(PermissionHelper.hasNotificationPermission(context));
        }
    }

    private ShadowApplication shadowApplication() {
        return Shadows.shadowOf((Application) context);
    }
}
