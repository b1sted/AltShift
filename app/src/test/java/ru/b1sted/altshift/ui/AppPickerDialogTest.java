package ru.b1sted.altshift.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.RecyclerView;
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
 * Covers the application picker: the launcher query, the list rendering, the
 * empty state with its retry action and the selection callback.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class AppPickerDialogTest {

    private Application application;
    private MainActivity host;
    private AppPickerDialog.Listener listener;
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
        listener = Mockito.mock(AppPickerDialog.Listener.class);
    }

    @After
    public void tearDown() {
        monitorStatic.close();
        repositoryStatic.close();
    }

    @Test
    public void listsTheLaunchableApplicationsSortedByLabel() {
        registerLauncherApp("com.example.beta", "Beta");
        registerLauncherApp("com.example.alpha", "Alpha");

        AlertDialog dialog = show();

        RecyclerView list = dialog.findViewById(R.id.appList);
        awaitItemCount(list, 2);
        assertEquals(View.VISIBLE, list.getVisibility());
        assertEquals(View.GONE, dialog.findViewById(R.id.emptyState).getVisibility());
        assertEquals("Alpha", label(list, 0));
        assertEquals("Beta", label(list, 1));
    }

    @Test
    public void skipsDuplicatedAndOwnPackages() {
        registerLauncherApp("com.example.app", "Example");
        registerLauncherApp("com.example.app", "Example Again");
        registerLauncherApp(application.getPackageName(), "AltShift");

        AlertDialog dialog = show();

        RecyclerView list = dialog.findViewById(R.id.appList);
        awaitItemCount(list, 1);
        assertEquals("com.example.app", packageName(list, 0));
    }

    @Test
    public void fallsBackToThePackageNameWithoutALabel() {
        registerLauncherApp("com.example.app", null);

        AlertDialog dialog = show();

        RecyclerView list = dialog.findViewById(R.id.appList);
        awaitItemCount(list, 1);
        assertEquals("com.example.app", label(list, 0));
    }

    @Test
    public void selectingAnApplicationReportsItAndDismissesTheDialog() {
        registerLauncherApp("com.example.app", "Example");

        AlertDialog dialog = show();
        RecyclerView list = dialog.findViewById(R.id.appList);
        awaitItemCount(list, 1);

        itemView(list, 0).performClick();

        verify(listener).onSelected("Example", "com.example.app");
        assertFalse(dialog.isShowing());
    }

    @Test
    public void showsTheEmptyStateWhenNothingIsLaunchable() {
        AlertDialog dialog = show();

        awaitVisible(dialog, R.id.emptyState);
        assertEquals(host.getString(R.string.no_launchable_apps),
                ((TextView) dialog.findViewById(R.id.emptyView)).getText().toString());
        assertEquals(View.GONE, dialog.findViewById(R.id.appList).getVisibility());
    }

    @Test
    public void retryReloadsTheApplicationList() {
        AlertDialog dialog = show();
        awaitVisible(dialog, R.id.emptyState);

        registerLauncherApp("com.example.app", "Example");
        dialog.findViewById(R.id.retryButton).performClick();

        RecyclerView list = dialog.findViewById(R.id.appList);
        awaitItemCount(list, 1);
        assertEquals(View.GONE, dialog.findViewById(R.id.emptyState).getVisibility());
    }

    @Test
    public void showRejectsANullContext() {
        assertThrows(NullPointerException.class, () -> AppPickerDialog.show(null, listener));
    }

    @Test
    public void showRejectsANullListener() {
        assertThrows(NullPointerException.class, () -> AppPickerDialog.show(host, null));
    }

    private AlertDialog show() {
        AppPickerDialog.show(host, listener);
        ShadowLooper.idleMainLooper();

        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);

        return dialog;
    }

    private void registerLauncherApp(String packageName, String label) {
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = packageName;
        info.activityInfo.name = packageName + ".MainActivity";
        info.activityInfo.applicationInfo = new ApplicationInfo();
        info.activityInfo.applicationInfo.packageName = packageName;
        if (label != null) {
            info.activityInfo.applicationInfo.nonLocalizedLabel = label;
        }

        Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        shadowOf(application.getPackageManager()).addResolveInfoForIntent(launcherIntent, info);
    }

    private static void awaitItemCount(RecyclerView list, int expected) {
        for (int attempt = 0; attempt < 400; attempt++) {
            ShadowLooper.idleMainLooper();
            RecyclerView.Adapter<?> adapter = list.getAdapter();
            if (adapter != null && adapter.getItemCount() == expected) {
                return;
            }

            sleep();
        }

        assertEquals(expected, list.getAdapter() == null ? -1 : list.getAdapter().getItemCount());
    }

    private static void awaitVisible(AlertDialog dialog, int viewId) {
        for (int attempt = 0; attempt < 400; attempt++) {
            ShadowLooper.idleMainLooper();
            if (dialog.findViewById(viewId).getVisibility() == View.VISIBLE) {
                return;
            }

            sleep();
        }

        assertEquals(View.VISIBLE, dialog.findViewById(viewId).getVisibility());
    }

    private static View itemView(RecyclerView list, int position) {
        ViewGroup parent = new FrameLayout(list.getContext());
        RecyclerView.ViewHolder holder =
                list.getAdapter().onCreateViewHolder(parent, 0);
        list.getAdapter().onBindViewHolder(holder, position);

        return holder.itemView;
    }

    private static String label(RecyclerView list, int position) {
        return ((TextView) itemView(list, position).findViewById(R.id.appLabel))
                .getText().toString();
    }

    private static String packageName(RecyclerView list, int position) {
        return ((TextView) itemView(list, position).findViewById(R.id.appPackage))
                .getText().toString();
    }

    private static void sleep() {
        try {
            Thread.sleep(5L);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
