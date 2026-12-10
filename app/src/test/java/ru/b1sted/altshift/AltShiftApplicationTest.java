package ru.b1sted.altshift;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.LocaleManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.LocaleList;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.util.Locale;

import ru.b1sted.altshift.receiver.BootReceiver;
import ru.b1sted.altshift.service.NotificationChannels;
import ru.b1sted.altshift.storage.HotkeyRepository;

@RunWith(RobolectricTestRunner.class)
public final class AltShiftApplicationTest {

    private static final String PREFS_NAME = "altshift_prefs";
    private static final String KEY_THEME_MODE = "theme_mode";

    private Application application;

    @Before
    public void setUp() {
        application = ApplicationProvider.getApplicationContext();
        preferences().edit().clear().commit();
        resetRepositorySingleton();
        resetScreenUnlockReceiver();
    }

    @After
    public void tearDown() {
        LocaleManager localeManager = application.getSystemService(LocaleManager.class);
        if (localeManager != null) {
            localeManager.setApplicationLocales(new LocaleList());
        }

        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList());
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        resetRepositorySingleton();
        resetScreenUnlockReceiver();
    }

    @Test
    public void manifestDeclaresTheAltShiftApplication() {
        assertTrue(application instanceof AltShiftApplication);
    }

    @Test
    public void onCreateCreatesEveryNotificationChannel() {
        application.onCreate();

        assertNotNull(channel(NotificationChannels.KEYBOARD_ALERTS));
        assertNotNull(channel(NotificationChannels.KEYBOARD_ALERTS_URGENT));
        assertNotNull(channel(NotificationChannels.SAFETY_WARNINGS));
        assertNotNull(channel(NotificationChannels.KEYBOARD_WATCHDOG));
    }

    @Test
    public void onCreateUsesTheExpectedChannelImportance() {
        application.onCreate();

        assertEquals(NotificationManager.IMPORTANCE_DEFAULT,
                channel(NotificationChannels.KEYBOARD_ALERTS).getImportance());
        assertEquals(NotificationManager.IMPORTANCE_HIGH,
                channel(NotificationChannels.KEYBOARD_ALERTS_URGENT).getImportance());
        assertEquals(NotificationManager.IMPORTANCE_HIGH,
                channel(NotificationChannels.SAFETY_WARNINGS).getImportance());
        assertEquals(NotificationManager.IMPORTANCE_MIN,
                channel(NotificationChannels.KEYBOARD_WATCHDOG).getImportance());
    }

    @Test
    public void onCreateKeepsTheWatchdogChannelSilent() {
        application.onCreate();

        NotificationChannel watchdog = channel(NotificationChannels.KEYBOARD_WATCHDOG);

        assertFalse(watchdog.shouldVibrate());
        assertNull(watchdog.getSound());
        assertFalse(watchdog.canShowBadge());
    }

    @Test
    public void onCreateDeletesLegacyNotificationChannels() {
        NotificationManager manager = notificationManager();
        manager.createNotificationChannel(new NotificationChannel(
                "auto_switch", "Legacy", NotificationManager.IMPORTANCE_DEFAULT));
        manager.createNotificationChannel(new NotificationChannel(
                "keyboard_state_v3", "Legacy", NotificationManager.IMPORTANCE_DEFAULT));

        application.onCreate();

        assertNull(manager.getNotificationChannel("auto_switch"));
        assertNull(manager.getNotificationChannel("keyboard_state_v3"));
    }

    @Test
    public void onCreateAppliesThePersistedDarkTheme() {
        preferences().edit().putString(KEY_THEME_MODE, "dark").commit();

        application.onCreate();

        assertEquals(AppCompatDelegate.MODE_NIGHT_YES,
                AppCompatDelegate.getDefaultNightMode());
    }

    @Test
    public void onCreateAppliesThePersistedLightTheme() {
        preferences().edit().putString(KEY_THEME_MODE, "light").commit();

        application.onCreate();

        assertEquals(AppCompatDelegate.MODE_NIGHT_NO,
                AppCompatDelegate.getDefaultNightMode());
    }

    @Test
    public void onCreateFollowsTheSystemThemeWithoutAPersistedChoice() {
        application.onCreate();

        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                AppCompatDelegate.getDefaultNightMode());
    }

    @Test
    public void onCreateFollowsTheSystemThemeForAnUnknownPersistedKey() {
        preferences().edit().putString(KEY_THEME_MODE, "sepia").commit();

        application.onCreate();

        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                AppCompatDelegate.getDefaultNightMode());
    }

    @Test
    public void onCreateRegistersTheScreenUnlockReceiver() {
        application.onCreate();

        assertNotNull(readScreenUnlockReceiver());
    }

    @Test
    public void onCreateKeepsTheApplicationUsableWithoutPreferences() {
        preferences().edit().clear().commit();

        application.onCreate();

        assertNotNull(channel(NotificationChannels.KEYBOARD_ALERTS));
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                AppCompatDelegate.getDefaultNightMode());
    }

    @Test
    public void channelNamesFollowTheSelectedAppLanguage() {
        LocaleManager localeManager = application.getSystemService(LocaleManager.class);
        localeManager.setApplicationLocales(new LocaleList(Locale.forLanguageTag("ru")));

        application.onCreate();

        assertEquals(
                russianContext().getString(R.string.notification_channel_name),
                channel(NotificationChannels.KEYBOARD_ALERTS).getName().toString());
        assertEquals(
                russianContext().getString(R.string.notification_watchdog_channel_name),
                channel(NotificationChannels.KEYBOARD_WATCHDOG).getName().toString());
    }

    @Test
    public void channelNamesFollowTheSystemLanguageByDefault() {
        application.onCreate();

        assertEquals(
                application.getString(R.string.notification_channel_name),
                channel(NotificationChannels.KEYBOARD_ALERTS).getName().toString());
    }

    private NotificationChannel channel(String channelId) {
        return notificationManager().getNotificationChannel(channelId);
    }

    private NotificationManager notificationManager() {
        return application.getSystemService(NotificationManager.class);
    }

    private Context russianContext() {
        Configuration configuration =
                new Configuration(application.getResources().getConfiguration());
        configuration.setLocales(new LocaleList(Locale.forLanguageTag("ru")));

        return application.createConfigurationContext(configuration);
    }

    private SharedPreferences preferences() {
        return application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static void resetRepositorySingleton() {
        try {
            Field field = HotkeyRepository.class.getDeclaredField("instance");
            field.setAccessible(true);
            field.set(null, null);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Unable to reset the repository singleton", exception);
        }
    }

    private static void resetScreenUnlockReceiver() {
        try {
            Field field = BootReceiver.class.getDeclaredField("screenUnlockReceiver");
            field.setAccessible(true);
            field.set(null, null);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Unable to reset the screen-unlock receiver", exception);
        }
    }

    private static BroadcastReceiver readScreenUnlockReceiver() {
        try {
            Field field = BootReceiver.class.getDeclaredField("screenUnlockReceiver");
            field.setAccessible(true);

            return (BroadcastReceiver) field.get(null);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Unable to read the screen-unlock receiver", exception);
        }
    }
}
