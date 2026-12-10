package ru.b1sted.altshift.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowNotificationManager;

import ru.b1sted.altshift.R;

/**
 * Covers {@link NotificationChannels}: channel identifiers, importance levels and
 * the removal of the legacy channels.
 */
@RunWith(RobolectricTestRunner.class)
public final class NotificationChannelsTest {

    private static final String[] LEGACY_IDS = {
            "auto_switch",
            "keyboard_state",
            "keyboard_state_v2",
            "keyboard_state_v3",
            "warning_channel",
            "warning_channel_v2",
            "altshift_keyboard_alerts"
    };

    private Application application;
    private NotificationManager manager;
    private ShadowNotificationManager shadow;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();
        manager = (NotificationManager)
                application.getSystemService(Context.NOTIFICATION_SERVICE);
        shadow = Shadows.shadowOf(manager);
    }

    @Test
    public void channelIdentifiersAreStable() {
        assertEquals("altshift_keyboard_alerts_v2", NotificationChannels.KEYBOARD_ALERTS);
        assertEquals(
                "altshift_keyboard_alerts_urgent",
                NotificationChannels.KEYBOARD_ALERTS_URGENT);
        assertEquals("altshift_safety_warnings", NotificationChannels.SAFETY_WARNINGS);
        assertEquals("altshift_keyboard_watchdog", NotificationChannels.KEYBOARD_WATCHDOG);
    }

    @Test
    public void initializeCreatesEveryCurrentChannel() {
        NotificationChannels.initialize(application);

        assertNotNull(channel(NotificationChannels.KEYBOARD_ALERTS));
        assertNotNull(channel(NotificationChannels.KEYBOARD_ALERTS_URGENT));
        assertNotNull(channel(NotificationChannels.SAFETY_WARNINGS));
        assertNotNull(channel(NotificationChannels.KEYBOARD_WATCHDOG));
    }

    @Test
    public void keyboardAlertsChannelUsesDefaultImportance() {
        NotificationChannels.initialize(application);

        NotificationChannel channel = channel(NotificationChannels.KEYBOARD_ALERTS);

        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel.getImportance());
        assertTrue(channel.shouldVibrate());
        assertEquals(
                application.getString(R.string.notification_channel_name), channel.getName());
        assertEquals(
                application.getString(R.string.notification_channel_description),
                channel.getDescription());
    }

    @Test
    public void urgentChannelUsesHighImportance() {
        NotificationChannels.initialize(application);

        NotificationChannel channel = channel(NotificationChannels.KEYBOARD_ALERTS_URGENT);

        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.getImportance());
        assertTrue(channel.shouldVibrate());
        assertEquals(
                application.getString(R.string.notification_urgent_channel_name),
                channel.getName());
        assertEquals(
                application.getString(R.string.notification_urgent_channel_description),
                channel.getDescription());
    }

    @Test
    public void safetyWarningsChannelUsesHighImportance() {
        NotificationChannels.initialize(application);

        NotificationChannel channel = channel(NotificationChannels.SAFETY_WARNINGS);

        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.getImportance());
        assertTrue(channel.shouldVibrate());
        assertEquals(
                application.getString(R.string.notification_warning_channel_name),
                channel.getName());
        assertEquals(
                application.getString(R.string.notification_warning_channel_description),
                channel.getDescription());
    }

    @Test
    public void watchdogChannelStaysSilentAndMinimal() {
        NotificationChannels.initialize(application);

        NotificationChannel channel = channel(NotificationChannels.KEYBOARD_WATCHDOG);

        assertEquals(NotificationManager.IMPORTANCE_MIN, channel.getImportance());
        assertFalse(channel.shouldVibrate());
        assertNull(channel.getSound());
        assertFalse(channel.canShowBadge());
        assertEquals(
                application.getString(R.string.notification_watchdog_channel_name),
                channel.getName());
        assertEquals(
                application.getString(R.string.notification_watchdog_channel_description),
                channel.getDescription());
    }

    @Test
    public void initializeRemovesEveryLegacyChannel() {
        for (int index = 0; index < LEGACY_IDS.length; index++) {
            manager.createNotificationChannel(new NotificationChannel(
                    LEGACY_IDS[index], "Legacy", NotificationManager.IMPORTANCE_LOW));
        }

        NotificationChannels.initialize(application);

        for (int index = 0; index < LEGACY_IDS.length; index++) {
            assertTrue(LEGACY_IDS[index], shadow.isChannelDeleted(LEGACY_IDS[index]));
            assertNull(LEGACY_IDS[index], channel(LEGACY_IDS[index]));
        }
    }

    @Test
    public void initializeKeepsTheCurrentChannelsAfterTheLegacyCleanup() {
        for (int index = 0; index < LEGACY_IDS.length; index++) {
            manager.createNotificationChannel(new NotificationChannel(
                    LEGACY_IDS[index], "Legacy", NotificationManager.IMPORTANCE_LOW));
        }

        NotificationChannels.initialize(application);

        assertEquals(4, shadow.getNotificationChannels().size());
    }

    @Test
    public void initializeIsIdempotent() {
        NotificationChannels.initialize(application);
        NotificationChannels.initialize(application);

        assertEquals(4, shadow.getNotificationChannels().size());
        assertEquals(
                NotificationManager.IMPORTANCE_HIGH,
                channel(NotificationChannels.SAFETY_WARNINGS).getImportance());
    }

    @Test
    public void initializeWithNullContextDoesNotThrow() {
        NotificationChannels.initialize(null);
    }

    private NotificationChannel channel(String id) {
        for (NotificationChannel channel : shadow.getNotificationChannels()) {
            if (id.equals(channel.getId())) {
                return channel;
            }
        }

        return null;
    }
}
