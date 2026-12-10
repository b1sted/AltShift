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

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowPendingIntent;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.ui.KeyboardRecoveryActivity;
import ru.b1sted.altshift.ui.SwitchBackActivity;

/**
 * Covers {@link KeyboardNotification}: channel selection, content intent targets,
 * action presence and the permission gate.
 */
@RunWith(RobolectricTestRunner.class)
public final class KeyboardNotificationTest {

    private static final int SHARED_NOTIFICATION_ID = 1001;
    private static final String KEYBOARD_NAME = "Keychron K1";

    private Application application;
    private ShadowNotificationManager shadow;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();
        NotificationManager manager = (NotificationManager)
                application.getSystemService(Context.NOTIFICATION_SERVICE);
        shadow = Shadows.shadowOf(manager);
        shadow.setNotificationsEnabled(true);
        grantNotificationPermission();
    }

    @Test
    public void showInactivePostsOnTheKeyboardAlertsChannel() {
        KeyboardNotification.showInactive(application);

        Notification notification = posted();

        assertEquals(NotificationChannels.KEYBOARD_ALERTS, notification.getChannelId());
        assertEquals(
                application.getString(R.string.notification_inactive_title),
                notification.extras.getCharSequence(Notification.EXTRA_TITLE));
        assertEquals(
                application.getString(R.string.notification_inactive_text),
                notification.extras.getCharSequence(Notification.EXTRA_TEXT));
        assertEquals(
                application.getString(R.string.notification_inactive_text),
                notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        assertEquals(Notification.CATEGORY_STATUS, notification.category);
    }

    @Test
    public void showInactiveTargetsSwitchBackActivity() {
        KeyboardNotification.showInactive(application);

        Intent intent = contentIntentOf(posted());

        assertEquals(SwitchBackActivity.class.getName(), intent.getComponent().getClassName());
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0);
    }

    @Test
    public void showInactiveAddsTheSwitchBackAction() {
        KeyboardNotification.showInactive(application);

        Notification notification = posted();

        assertNotNull(notification.actions);
        assertEquals(1, notification.actions.length);
        assertEquals(
                application.getString(R.string.notification_switch_back),
                notification.actions[0].title);
        assertNotNull(notification.actions[0].actionIntent);
    }

    @Test
    public void showInactiveStaysSilentAndSwipeDismissible() {
        KeyboardNotification.showInactive(application);

        Notification notification = posted();

        assertTrue((notification.flags & Notification.FLAG_AUTO_CANCEL) != 0);
        assertTrue((notification.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0);
        assertFalse((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0);
        assertFalse((notification.defaults & Notification.DEFAULT_ALL) != 0);
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_WHEN, true));
    }

    @Test
    public void showInactiveHeadsUpUsesTheUrgentChannel() {
        KeyboardNotification.showInactiveHeadsUp(application);

        Notification notification = posted();

        assertEquals(NotificationChannels.KEYBOARD_ALERTS_URGENT, notification.getChannelId());
        assertEquals(
                application.getString(R.string.notification_inactive_title),
                notification.extras.getCharSequence(Notification.EXTRA_TITLE));
    }

    @Test
    public void showInactiveHeadsUpAlertsAgainOnEveryPost() {
        KeyboardNotification.showInactiveHeadsUp(application);

        Notification notification = posted();

        assertEquals(Notification.PRIORITY_HIGH, notification.priority);
        assertEquals(Notification.DEFAULT_ALL, notification.defaults);
        assertFalse((notification.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0);
        assertTrue((notification.flags & Notification.FLAG_AUTO_CANCEL) != 0);
        assertFalse((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0);
    }

    @Test
    public void showInactiveHeadsUpTargetsSwitchBackActivity() {
        KeyboardNotification.showInactiveHeadsUp(application);

        Intent intent = contentIntentOf(posted());

        assertEquals(SwitchBackActivity.class.getName(), intent.getComponent().getClassName());
    }

    @Test
    public void showInactiveHeadsUpAddsTheSwitchBackAction() {
        KeyboardNotification.showInactiveHeadsUp(application);

        Notification notification = posted();

        assertEquals(1, notification.actions.length);
        assertEquals(
                application.getString(R.string.notification_switch_back),
                notification.actions[0].title);
    }

    @Test
    public void showDisabledUsesTheKeyboardAlertsChannel() {
        KeyboardNotification.showDisabled(application, KEYBOARD_NAME);

        Notification notification = posted();

        assertEquals(NotificationChannels.KEYBOARD_ALERTS, notification.getChannelId());
        assertEquals(
                application.getString(R.string.notification_keyboard_disabled_title),
                notification.extras.getCharSequence(Notification.EXTRA_TITLE));
        assertEquals(Notification.CATEGORY_STATUS, notification.category);
    }

    @Test
    public void showDisabledTargetsKeyboardRecoveryActivity() {
        KeyboardNotification.showDisabled(application, KEYBOARD_NAME);

        Intent intent = contentIntentOf(posted());

        assertEquals(KeyboardRecoveryActivity.class.getName(), intent.getComponent().getClassName());
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0);
    }

    @Test
    public void showDisabledEmbedsTheKeyboardName() {
        KeyboardNotification.showDisabled(application, KEYBOARD_NAME);

        Notification notification = posted();

        String expected = application.getString(
                R.string.notification_keyboard_disabled_text_named, KEYBOARD_NAME);
        assertEquals(expected, notification.extras.getCharSequence(Notification.EXTRA_TEXT));
        assertEquals(expected, notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
    }

    @Test
    public void showDisabledUsesTheGenericTextWithoutAName() {
        KeyboardNotification.showDisabled(application, null);

        assertEquals(
                application.getString(R.string.notification_keyboard_disabled_text),
                posted().extras.getCharSequence(Notification.EXTRA_TEXT));
    }

    @Test
    public void showDisabledUsesTheGenericTextForABlankName() {
        KeyboardNotification.showDisabled(application, "");

        assertEquals(
                application.getString(R.string.notification_keyboard_disabled_text),
                posted().extras.getCharSequence(Notification.EXTRA_TEXT));
    }

    @Test
    public void showDisabledAddsTheRecoveryAction() {
        KeyboardNotification.showDisabled(application, KEYBOARD_NAME);

        Notification notification = posted();

        assertEquals(1, notification.actions.length);
        assertEquals(
                application.getString(R.string.notification_keyboard_disabled_action),
                notification.actions[0].title);
        assertNotNull(notification.actions[0].actionIntent);
    }

    @Test
    public void showDisabledStaysSilentAndSwipeDismissible() {
        KeyboardNotification.showDisabled(application, KEYBOARD_NAME);

        Notification notification = posted();

        assertTrue((notification.flags & Notification.FLAG_AUTO_CANCEL) != 0);
        assertTrue((notification.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0);
        assertFalse((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0);
    }

    @Test
    public void inactiveAndDisabledRemindersShareOneNotificationId() {
        KeyboardNotification.showInactive(application);
        KeyboardNotification.showDisabled(application, KEYBOARD_NAME);

        assertEquals(1, shadow.size());
        assertEquals(
                application.getString(R.string.notification_keyboard_disabled_title),
                posted().extras.getCharSequence(Notification.EXTRA_TITLE));
    }

    @Test
    public void cancelRemovesTheNotification() {
        KeyboardNotification.showInactive(application);
        assertEquals(1, shadow.size());

        KeyboardNotification.cancel(application);

        assertEquals(0, shadow.size());
        assertNull(shadow.getNotification(SHARED_NOTIFICATION_ID));
    }

    @Test
    public void cancelWithoutAPostedNotificationDoesNotThrow() {
        KeyboardNotification.cancel(application);

        assertEquals(0, shadow.size());
    }

    @Test
    public void cancelWithNullContextDoesNotThrow() {
        KeyboardNotification.cancel(null);
    }

    @Test
    public void showInactiveWithNullContextPostsNothing() {
        KeyboardNotification.showInactive(null);

        assertEquals(0, shadow.size());
    }

    @Test
    public void showInactiveHeadsUpWithNullContextPostsNothing() {
        KeyboardNotification.showInactiveHeadsUp(null);

        assertEquals(0, shadow.size());
    }

    @Test
    public void showDisabledWithNullContextPostsNothing() {
        KeyboardNotification.showDisabled(null, KEYBOARD_NAME);

        assertEquals(0, shadow.size());
    }

    @Test
    public void showInactivePostsNothingWithoutPermission() {
        denyNotificationPermission();

        KeyboardNotification.showInactive(application);

        assertEquals(0, shadow.size());
    }

    @Test
    public void showInactiveHeadsUpPostsNothingWithoutPermission() {
        denyNotificationPermission();

        KeyboardNotification.showInactiveHeadsUp(application);

        assertEquals(0, shadow.size());
    }

    @Test
    public void showDisabledPostsNothingWithoutPermission() {
        denyNotificationPermission();

        KeyboardNotification.showDisabled(application, KEYBOARD_NAME);

        assertEquals(0, shadow.size());
    }

    @Test
    public void showInactivePostsNothingWhenNotificationsAreDisabled() {
        shadow.setNotificationsEnabled(false);

        KeyboardNotification.showInactive(application);

        assertEquals(0, shadow.size());
    }

    @Test
    public void showInactiveHeadsUpPostsNothingWhenNotificationsAreDisabled() {
        shadow.setNotificationsEnabled(false);

        KeyboardNotification.showInactiveHeadsUp(application);

        assertEquals(0, shadow.size());
    }

    @Test
    public void showDisabledPostsNothingWhenNotificationsAreDisabled() {
        shadow.setNotificationsEnabled(false);

        KeyboardNotification.showDisabled(application, KEYBOARD_NAME);

        assertEquals(0, shadow.size());
    }

    @Test
    public void canPostIsTrueWithPermissionAndEnabledNotifications() {
        assertTrue(KeyboardNotification.canPost(application));
    }

    @Test
    public void canPostIsFalseWithoutPermission() {
        denyNotificationPermission();

        assertFalse(KeyboardNotification.canPost(application));
    }

    @Test
    public void canPostIsFalseWhenNotificationsAreDisabled() {
        shadow.setNotificationsEnabled(false);

        assertFalse(KeyboardNotification.canPost(application));
    }

    @Test
    public void canPostIsFalseForNullContext() {
        assertFalse(KeyboardNotification.canPost(null));
    }

    private Notification posted() {
        Notification notification = shadow.getNotification(SHARED_NOTIFICATION_ID);
        assertNotNull("expected a notification with id " + SHARED_NOTIFICATION_ID, notification);

        return notification;
    }

    private static Intent contentIntentOf(Notification notification) {
        PendingIntent pendingIntent = notification.contentIntent;
        assertNotNull(pendingIntent);

        ShadowPendingIntent shadowPendingIntent = Shadows.shadowOf(pendingIntent);

        return shadowPendingIntent.getSavedIntent();
    }

    private void grantNotificationPermission() {
        Shadows.shadowOf(application)
                .grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    private void denyNotificationPermission() {
        Shadows.shadowOf(application)
                .denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }
}
