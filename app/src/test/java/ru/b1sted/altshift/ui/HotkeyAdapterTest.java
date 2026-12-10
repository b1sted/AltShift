package ru.b1sted.altshift.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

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
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import ru.b1sted.altshift.R;
import ru.b1sted.altshift.model.HotkeyBinding;
import ru.b1sted.altshift.model.LanguageSwitchShortcut;
import ru.b1sted.altshift.model.ThemeMode;
import ru.b1sted.altshift.service.HardwareInputService;
import ru.b1sted.altshift.storage.HotkeyRepository;

/**
 * Covers the hotkey list adapter: the submitted list, the row rendering, the
 * delete callback, the diffing rules and the lazy icon cache.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class HotkeyAdapterTest {

    private Application application;
    private MainActivity host;
    private HotkeyAdapter.OnDeleteListener deleteListener;
    private HotkeyAdapter adapter;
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
        deleteListener = Mockito.mock(HotkeyAdapter.OnDeleteListener.class);
        adapter = new HotkeyAdapter(host, deleteListener);
    }

    @After
    public void tearDown() {
        adapter.shutdown();
        monitorStatic.close();
        repositoryStatic.close();
    }

    @Test
    public void submitsTheBindings() {
        adapter.submit(new HotkeyBinding[]{
                binding(KeyEvent.KEYCODE_A, "com.one", "One"),
                binding(KeyEvent.KEYCODE_B, "com.two", "Two")});

        awaitItemCount(2);
        assertEquals("One", adapter.getCurrentList().get(0).appName());
        assertEquals("Two", adapter.getCurrentList().get(1).appName());
    }

    @Test
    public void rendersTheRow() {
        HotkeyBinding binding = binding(KeyEvent.KEYCODE_A, "com.one", "One");
        adapter.submit(new HotkeyBinding[]{binding});
        awaitItemCount(1);

        HotkeyAdapter.HotkeyViewHolder holder = bind(0);

        assertEquals("One", ((TextView) holder.itemView.findViewById(R.id.appName))
                .getText().toString());
        assertEquals("com.one", ((TextView) holder.itemView.findViewById(R.id.packageName))
                .getText().toString());
        assertEquals(KeyLabelFormatter.format(binding),
                ((TextView) holder.itemView.findViewById(R.id.keyBadge)).getText().toString());
        assertEquals(host.getString(R.string.delete_hotkey_for, "One"),
                holder.itemView.findViewById(R.id.deleteButton).getContentDescription());
    }

    @Test
    public void deleteButtonReportsTheBoundRow() {
        HotkeyBinding binding = binding(KeyEvent.KEYCODE_A, "com.one", "One");
        adapter.submit(new HotkeyBinding[]{binding});
        awaitItemCount(1);

        HotkeyAdapter.HotkeyViewHolder holder = bind(0);
        holder.itemView.findViewById(R.id.deleteButton).performClick();

        verify(deleteListener).onDelete(binding);
    }

    @Test
    public void replacesARowWithTheSameTrigger() {
        adapter.submit(new HotkeyBinding[]{
                binding(KeyEvent.KEYCODE_A, "com.one", "One"),
                binding(KeyEvent.KEYCODE_B, "com.two", "Two")});
        awaitItemCount(2);

        adapter.submit(new HotkeyBinding[]{binding(KeyEvent.KEYCODE_A, "com.three", "Three")});
        awaitItemCount(1);

        assertEquals("com.three", adapter.getCurrentList().get(0).packageName());
    }

    @Test
    public void showsThePlaceholderIconUntilTheIconIsLoaded() {
        adapter.submit(new HotkeyBinding[]{binding(KeyEvent.KEYCODE_A, "com.missing", "Missing")});
        awaitItemCount(1);

        HotkeyAdapter.HotkeyViewHolder holder = bind(0);
        ImageView icon = holder.itemView.findViewById(R.id.appIcon);

        assertNotNull(icon.getDrawable());
        assertNull(iconCache().get("com.missing"));
    }

    @Test
    public void queuesASingleIconRequestPerPackage() {
        adapter.submit(new HotkeyBinding[]{binding(KeyEvent.KEYCODE_A, "com.missing", "Missing")});
        awaitItemCount(1);

        bind(0);
        bind(0);

        assertEquals(1, pendingIcons().size());
        assertTrue(pendingIcons().contains("com.missing"));
    }

    @Test
    public void clearsThePendingIconRequestWhenTheIconIsUnavailable() {
        adapter.submit(new HotkeyBinding[]{binding(KeyEvent.KEYCODE_A, "com.missing", "Missing")});
        awaitItemCount(1);
        bind(0);

        for (int attempt = 0; attempt < 400 && !pendingIcons().isEmpty(); attempt++) {
            ShadowLooper.idleMainLooper();
            sleep();
        }
        ShadowLooper.idleMainLooper();

        assertTrue(pendingIcons().isEmpty());
        assertNull(iconCache().get("com.missing"));
    }

    @Test
    public void submitIsIgnoredAfterShutdown() {
        adapter.shutdown();

        adapter.submit(new HotkeyBinding[]{binding(KeyEvent.KEYCODE_A, "com.one", "One")});

        assertEquals(0, adapter.getItemCount());
    }

    private HotkeyAdapter.HotkeyViewHolder bind(int position) {
        ViewGroup parent = new FrameLayout(host);
        HotkeyAdapter.HotkeyViewHolder holder = adapter.onCreateViewHolder(parent, 0);
        adapter.onBindViewHolder(holder, position);

        return holder;
    }

    private void awaitItemCount(int expected) {
        for (int attempt = 0; attempt < 400; attempt++) {
            ShadowLooper.idleMainLooper();
            if (adapter.getItemCount() == expected) {
                return;
            }

            sleep();
        }

        assertEquals(expected, adapter.getItemCount());
    }

    @SuppressWarnings("unchecked")
    private java.util.Set<String> pendingIcons() {
        return (java.util.Set<String>) ReflectionHelpers.getField(adapter, "pendingIcons");
    }

    @SuppressWarnings("unchecked")
    private LruCache<String, android.graphics.drawable.Drawable> iconCache() {
        return (LruCache<String, android.graphics.drawable.Drawable>)
                ReflectionHelpers.getField(adapter, "iconCache");
    }

    private static void sleep() {
        try {
            Thread.sleep(5L);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static HotkeyBinding binding(int keyCode, String packageName, String appName) {
        return new HotkeyBinding(keyCode, true, false, false, false, packageName, appName);
    }
}
