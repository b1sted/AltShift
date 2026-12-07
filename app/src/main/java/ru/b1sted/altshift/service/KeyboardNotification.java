package ru.b1sted.altshift.service;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.text.TextUtils;
import android.util.Log;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.ui.KeyboardRecoveryActivity;
import ru.b1sted.altshift.ui.LocaleController;
import ru.b1sted.altshift.ui.SwitchBackActivity;
import ru.b1sted.altshift.util.PermissionHelper;

/**
 * Posts a status notification when a deliberate switch attempt failed.
 */
public final class KeyboardNotification {

    private static final String TAG = "AltShift";
    private static final int NOTIFICATION_ID = 1001;
    private static final int REQUEST_CODE = 1002;
    private static final int REQUEST_CODE_DISABLED = 1003;

    private KeyboardNotification() {
    }

    public static void showInactive(Context context) {
        post(context, NotificationChannels.KEYBOARD_ALERTS, false);
    }

    /**
     * Explains that the keyboard is physically connected but disabled by the
     * platform, so AltShift cannot receive key events from it.
     */
    public static void showDisabled(Context context, String keyboardName) {
        if (context == null) {
            return;
        }

        if (!PermissionHelper.hasNotificationPermission(context)) {
            Log.w(TAG, "Notification permission is not granted");

            return;
        }

        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(
                            Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return;
            }

            if (!manager.areNotificationsEnabled()) {
                Log.w(TAG, "Notifications are disabled for the application");

                return;
            }

            Intent intent = new Intent(context, KeyboardRecoveryActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);

            Context localized = LocaleController.localizedContext(context);
            String title = localized.getString(R.string.notification_keyboard_disabled_title);
            String body = TextUtils.isEmpty(keyboardName)
                    ? localized.getString(R.string.notification_keyboard_disabled_text)
                    : localized.getString(
                            R.string.notification_keyboard_disabled_text_named, keyboardName);
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    context,
                    REQUEST_CODE_DISABLED,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Notification.Builder builder =
                    new Notification.Builder(localized, NotificationChannels.KEYBOARD_ALERTS);
            builder.setSmallIcon(R.drawable.ic_notification_keyboard)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body))
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setShowWhen(false)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .setOnlyAlertOnce(true)
                    .addAction(new Notification.Action.Builder(
                            Icon.createWithResource(localized, R.drawable.ic_notification_keyboard),
                            localized.getString(R.string.notification_keyboard_disabled_action),
                            pendingIntent).build());

            manager.notify(NOTIFICATION_ID, builder.build());
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to post the disabled keyboard notification", exception);
        }
    }

    /**
     * Heads-up variant used when the user opens the picker and cancels it
     * without reactivating AltShift, so the failed attempt is immediately
     * visible instead of waiting in the shade.
     */
    public static void showInactiveHeadsUp(Context context) {
        post(context, NotificationChannels.KEYBOARD_ALERTS_URGENT, true);
    }

    private static void post(Context context, String channelId, boolean headsUp) {
        if (context == null) {
            return;
        }

        if (!PermissionHelper.hasNotificationPermission(context)) {
            Log.w(TAG, "Notification permission is not granted");

            return;
        }

        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(
                            Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return;
            }

            if (!manager.areNotificationsEnabled()) {
                Log.w(TAG, "Notifications are disabled for the application");

                return;
            }

            Intent intent = new Intent(context, SwitchBackActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);

            Context localized = LocaleController.localizedContext(context);
            String title = localized.getString(R.string.notification_inactive_title);
            String body = localized.getString(R.string.notification_inactive_text);
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    context,
                    REQUEST_CODE,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Notification.Builder builder =
                    new Notification.Builder(localized, channelId);
            builder.setSmallIcon(R.drawable.ic_notification_keyboard)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body))
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setShowWhen(false)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .addAction(new Notification.Action.Builder(
                            Icon.createWithResource(localized, R.drawable.ic_notification_keyboard),
                            localized.getString(R.string.notification_switch_back),
                            pendingIntent).build());

            if (headsUp) {
                // No setOnlyAlertOnce(true): a repeated picker cancellation
                // must pop up again, not stay silent because the ID is reused.
                builder.setPriority(Notification.PRIORITY_HIGH)
                        .setDefaults(Notification.DEFAULT_ALL);
            } else {
                builder.setOnlyAlertOnce(true);
            }

            manager.notify(NOTIFICATION_ID, builder.build());
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to post keyboard notification", exception);
        }
    }

    public static void cancel(Context context) {
        if (context == null) {
            return;
        }

        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(
                            Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.cancel(NOTIFICATION_ID);
            }
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to cancel keyboard notification", exception);
        }
    }

    public static boolean canPost(Context context) {
        if (context == null || !PermissionHelper.hasNotificationPermission(context)) {
            return false;
        }

        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(
                            Context.NOTIFICATION_SERVICE);

            return manager != null && manager.areNotificationsEnabled();
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to verify notification availability", exception);

            return false;
        }
    }
}
