package ru.b1sted.altshift.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowPendingIntent;

import ru.b1sted.altshift.R;

/**
 * Covers {@link KeyboardWarningNotification}: show, refresh and cancel.
 */
@RunWith(RobolectricTestRunner.class)
public final class KeyboardWarningNotificationTest {

    private static final int WARNING_NOTIFICATION_ID = 2001;
    private static final int OTHER_NOTIFICATION_ID = 1001;

    private Application application;
    private ShadowNotificationManager shadow;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();
        NotificationManager manager = (NotificationManager)
                application.getSystemService(Context.NOTIFICATION_SERVICE);
        shadow = Shadows.shadowOf(manager);
        shadow.setNotificationsEnabled(true);
        Shadows.shadowOf(application)
                .grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    @Test
    public void showPostsTheWarningAndReportsSuccess() {
        assertTrue(KeyboardWarningNotification.show(application));

        assertEquals(1, shadow.size());
        assertNotNull(shadow.getNotification(WARNING_NOTIFICATION_ID));
    }

    @Test
    public void showUsesTheSafetyWarningsChannel() {
        KeyboardWarningNotification.show(application);

        Notification notification = posted();

        assertEquals(NotificationChannels.SAFETY_WARNINGS, notification.getChannelId());
        assertEquals(
                application.getString(R.string.notification_no_keyboard_title),
                notification.extras.getCharSequence(Notification.EXTRA_TITLE));
        assertEquals(
                application.getString(R.string.notification_no_keyboard_text),
                notification.extras.getCharSequence(Notification.EXTRA_TEXT));
        assertEquals(
                application.getString(R.string.notification_no_keyboard_text),
                notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        assertEquals(Notification.CATEGORY_STATUS, notification.category);
    }

    @Test
    public void showIsOngoingAndAlertsOnlyOnce() {
        KeyboardWarningNotification.show(application);

        Notification notification = posted();

        assertTrue((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0);
        assertTrue((notification.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0);
        assertFalse((notification.flags & Notification.FLAG_AUTO_CANCEL) != 0);
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_WHEN, true));
    }

    @Test
    public void showUsesHighPriorityAndDefaultAlerts() {
        KeyboardWarningNotification.show(application);

        Notification notification = posted();

        assertEquals(Notification.PRIORITY_HIGH, notification.priority);
        assertEquals(Notification.DEFAULT_ALL, notification.defaults);
    }

    @Test
    public void showTargetsTheInputMethodSettings() {
        KeyboardWarningNotification.show(application);

        Intent intent = contentIntentOf(posted());

        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, intent.getAction());
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void showAddsTheKeyboardSettingsAction() {
        KeyboardWarningNotification.show(application);

        Notification notification = posted();

        assertNotNull(notification.actions);
        assertEquals(1, notification.actions.length);
        assertEquals(
                application.getString(R.string.notification_keyboard_settings),
                notification.actions[0].title);
        assertNotNull(notification.actions[0].actionIntent);
    }

    @Test
    public void showReturnsFalseWithoutPermission() {
        Shadows.shadowOf(application)
                .denyPermissions(Manifest.permission.POST_NOTIFICATIONS);

        assertFalse(KeyboardWarningNotification.show(application));
        assertEquals(0, shadow.size());
    }

    @Test
    public void showReturnsFalseWhenNotificationsAreDisabled() {
        shadow.setNotificationsEnabled(false);

        assertFalse(KeyboardWarningNotification.show(application));
        assertEquals(0, shadow.size());
    }

    @Test
    public void showReturnsFalseForNullContext() {
        assertFalse(KeyboardWarningNotification.show(null));
        assertEquals(0, shadow.size());
    }

    @Test
    public void cancelRemovesTheWarning() {
        assertTrue(KeyboardWarningNotification.show(application));

        KeyboardWarningNotification.cancel(application);

        assertEquals(0, shadow.size());
        assertNull(shadow.getNotification(WARNING_NOTIFICATION_ID));
    }

    @Test
    public void cancelWithoutAPostedWarningDoesNotThrow() {
        KeyboardWarningNotification.cancel(application);

        assertEquals(0, shadow.size());
    }

    @Test
    public void cancelWithNullContextDoesNotThrow() {
        KeyboardWarningNotification.cancel(null);
    }

    @Test
    public void refreshIfPostedKeepsTheVisibleWarning() {
        assertTrue(KeyboardWarningNotification.show(application));

        KeyboardWarningNotification.refreshIfPosted(application);

        assertEquals(1, shadow.size());
        assertNotNull(shadow.getNotification(WARNING_NOTIFICATION_ID));
    }

    @Test
    public void refreshIfPostedDoesNothingWhenTheWarningIsAbsent() {
        KeyboardWarningNotification.refreshIfPosted(application);

        assertEquals(0, shadow.size());
        assertNull(shadow.getNotification(WARNING_NOTIFICATION_ID));
    }

    @Test
    public void refreshIfPostedIgnoresUnrelatedNotifications() {
        KeyboardNotification.showInactive(application);

        KeyboardWarningNotification.refreshIfPosted(application);

        assertEquals(1, shadow.size());
        assertNotNull(shadow.getNotification(OTHER_NOTIFICATION_ID));
        assertNull(shadow.getNotification(WARNING_NOTIFICATION_ID));
    }

    @Test
    public void refreshIfPostedWithNullContextDoesNotThrow() {
        KeyboardWarningNotification.refreshIfPosted(null);
    }

    private Notification posted() {
        Notification notification = shadow.getNotification(WARNING_NOTIFICATION_ID);
        assertNotNull("expected a notification with id " + WARNING_NOTIFICATION_ID, notification);

        return notification;
    }

    private static Intent contentIntentOf(Notification notification) {
        PendingIntent pendingIntent = notification.contentIntent;
        assertNotNull(pendingIntent);

        ShadowPendingIntent shadowPendingIntent = Shadows.shadowOf(pendingIntent);

        return shadowPendingIntent.getSavedIntent();
    }
}
