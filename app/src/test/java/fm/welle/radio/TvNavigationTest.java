package fm.welle.radio;

import android.content.pm.PackageManager;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w960dp-h540dp-land-mdpi", manifest = Config.DEFAULT_MANIFEST_NAME)
@LooperMode(LooperMode.Mode.PAUSED)
public class TvNavigationTest {
    public static class TestActivity extends MainActivity {
        // ShadowActivity.getCurrentFocus() is a manually-set stub in Robolectric 4.12.
        // Use the real window focus hierarchy for these interaction tests.
        @Override public View getCurrentFocus() { return getWindow().getCurrentFocus(); }
        int plays;
        String playedId;
        CountDownLatch countryEntered;
        CountDownLatch releaseCountry;
        @Override void checkForUpdate(boolean manual) { }
        @Override public void playStation(Station station) { plays++; playedId = station.id; }
        @Override void loadRows(String key, String message, boolean focus, RowLoader unused) {
            super.loadRows(key, message, focus, () -> {
                if (key.equals("countries") && countryEntered != null) {
                    countryEntered.countDown();
                    // Simulate a provider finishing even after cancellation.
                    boolean waiting = true;
                    while (waiting) {
                        try { releaseCountry.await(); waiting = false; }
                        catch (InterruptedException ignored) { }
                    }
                }
                if (key.equals("countries")) return new ArrayList<>(Arrays.asList(new NamedCount("Deutschland", "DE", 10)));
                if (key.equals("genres")) return new ArrayList<>(Arrays.asList(new NamedCount("Pop", "pop", 12)));
                if (key.startsWith("search:")) return new ArrayList<>(Arrays.asList("Suchergebnisse", station("search")));
                return new ArrayList<>(Arrays.asList("Sender", station("one"), "Weitere", station("two")));
            });
        }
    }

    public static class TestSettingsActivity extends SettingsActivity {
        @Override public View getCurrentFocus() { return getWindow().getCurrentFocus(); }
    }

    @Before public void prepare() {
        shadowOf(RuntimeEnvironment.getApplication().getPackageManager())
                .setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        Prefs.autoplay(RuntimeEnvironment.getApplication(), false);
        PlayerService.current = null;
        PlayerService.playing = false;
        PlayerService.buffering = false;
        PlayerService.trackTitle = "";
    }

    private static Station station(String id) throws Exception {
        return Station.from(new org.json.JSONObject().put("stationuuid", id).put("name", "Radio " + id)
                .put("url", "https://example.invalid/stream").put("url_resolved", "https://example.invalid/stream"));
    }

    private static Object field(Object object, String name) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(object);
    }

    private static void settle(TestActivity activity) throws Exception {
        Future<?> work = (Future<?>) field(activity, "contentTask");
        if (work != null) work.get(3, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        layout(activity);
    }

    private static void layout(android.app.Activity activity) {
        View decor = activity.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, 960, 540);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void key(android.app.Activity activity, int key) {
        activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        shadowOf(Looper.getMainLooper()).idle();
        layout(activity);
    }

    private static int cursor(MainActivity activity) throws Exception { return (Integer) field(activity, "tvCursor"); }

    /** Vom Startfokus (Menü oder Suche) per Pfeiltasten ins Raster. */
    private static void enterList(TestActivity activity) {
        ListView list = activity.findViewById(R.id.list);
        for (int i = 0; i < 6 && !list.hasFocus(); i++) {
            View focus = activity.getCurrentFocus();
            key(activity, focus != null && focus.getId() == R.id.search
                    ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_RIGHT);
        }
    }

    @Test public void tvHasNoGenreBlockAndMiniPlayerOffersTheLastStation() throws Exception {
        Prefs.saveLast(RuntimeEnvironment.getApplication(), station("saved"));
        try (ActivityController<TestActivity> idle = Robolectric.buildActivity(TestActivity.class).setup().visible()) {
            TestActivity activity = idle.get(); settle(activity);
            // Platz gehört den Sendern: kein Genre-/Weiterhören-Block, keine Hilfezeile.
            assertEquals(View.GONE, activity.findViewById(R.id.discover_header).getVisibility());
            assertEquals(View.GONE, activity.findViewById(R.id.tv_help).getVisibility());
            assertEquals("Radio saved", ((TextView) activity.findViewById(R.id.now_title)).getText().toString());
            assertTrue(((TextView) activity.findViewById(R.id.now_meta)).getText().toString().contains("Zuletzt gehört"));
        }
        PlayerService.current = station("live");
        PlayerService.playing = true;
        PlayerService.trackTitle = "BoonT - Anytime";
        try (ActivityController<TestActivity> playing = Robolectric.buildActivity(TestActivity.class).setup().visible()) {
            TestActivity activity = playing.get(); settle(activity);
            assertEquals("Radio live", ((TextView) activity.findViewById(R.id.now_title)).getText().toString());
            assertEquals("BoonT - Anytime", ((TextView) activity.findViewById(R.id.now_meta)).getText().toString());
        }
    }

    @Test public void gridNavigationSkipsHeadingsAndReturnsToSameStation() throws Exception {
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            ListView list = activity.findViewById(R.id.list);
            enterList(activity);
            assertTrue(list.hasFocus());
            assertEquals(1, cursor(activity));
            key(activity, KeyEvent.KEYCODE_DPAD_DOWN);
            assertEquals(3, cursor(activity));
            // Zeilenende -> Play/Pause im Mini-Player (sichtbar, per D-Pad erreichbar).
            key(activity, KeyEvent.KEYCODE_DPAD_RIGHT);
            assertTrue(activity.findViewById(R.id.play).hasFocus());
            key(activity, KeyEvent.KEYCODE_DPAD_LEFT);
            assertTrue(activity.findViewById(R.id.now_info).hasFocus());
            key(activity, KeyEvent.KEYCODE_DPAD_RIGHT);
            key(activity, KeyEvent.KEYCODE_DPAD_UP);
            assertTrue(list.hasFocus());
            assertEquals(3, cursor(activity));
            key(activity, KeyEvent.KEYCODE_DPAD_LEFT);
            assertTrue(activity.findViewById(R.id.tab_discover).hasFocus());
            enterList(activity);
            assertEquals(3, cursor(activity));
        }
    }

    @Test public void searchIsReachableWithTheRemote() throws Exception {
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            enterList(activity);
            key(activity, KeyEvent.KEYCODE_DPAD_UP);          // Zeile 2 -> Zeile 1
            assertEquals(1, cursor(activity));
            key(activity, KeyEvent.KEYCODE_DPAD_UP);          // erste Zeile -> Suche
            assertTrue(activity.findViewById(R.id.search).hasFocus());
            key(activity, KeyEvent.KEYCODE_DPAD_DOWN);        // zurück ins Raster, gleiche Kachel
            assertTrue(activity.findViewById(R.id.list).hasFocus());
            assertEquals(1, cursor(activity));
            key(activity, KeyEvent.KEYCODE_DPAD_UP);
            key(activity, KeyEvent.KEYCODE_DPAD_LEFT);        // am Textanfang -> Menü
            assertTrue(activity.findViewById(R.id.tab_discover).hasFocus());
            key(activity, KeyEvent.KEYCODE_DPAD_RIGHT);
            key(activity, KeyEvent.KEYCODE_DPAD_UP);
            assertTrue(activity.findViewById(R.id.search).hasFocus());
        }
    }

    @Test public void playPauseButtonIsVisibleFocusableAndToggles() throws Exception {
        PlayerService.current = station("live");
        PlayerService.playing = true;
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            View play = activity.findViewById(R.id.play);
            assertEquals(View.VISIBLE, play.getVisibility());
            assertTrue(play.isFocusable());
            assertTrue(play.getWidth() >= 48);
            assertEquals("Wiedergabe pausieren", play.getContentDescription().toString());
            enterList(activity);
            key(activity, KeyEvent.KEYCODE_DPAD_RIGHT);
            assertTrue(play.hasFocus());
            shadowOf(RuntimeEnvironment.getApplication()).clearStartedServices();
            key(activity, KeyEvent.KEYCODE_DPAD_CENTER);
            android.content.Intent started = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
            assertNotNull(started);
            assertEquals(PlayerService.ACTION_TOGGLE, started.getAction());
            assertEquals(0, activity.plays);
        }
    }

    @Test public void playOnTheMiniPlayerStartsTheLastStationWhenNothingRuns() throws Exception {
        Prefs.saveLast(RuntimeEnvironment.getApplication(), station("saved"));
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            enterList(activity);
            key(activity, KeyEvent.KEYCODE_DPAD_RIGHT);
            assertTrue(activity.findViewById(R.id.play).hasFocus());
            key(activity, KeyEvent.KEYCODE_DPAD_CENTER);
            assertEquals(1, activity.plays);
            assertEquals("saved", activity.playedId);
        }
    }

    @Test public void miniPlayerInfoOpensTheBigPlayerOnlyOnDeliberateOk() throws Exception {
        PlayerService.current = station("live");
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            enterList(activity);
            key(activity, KeyEvent.KEYCODE_DPAD_RIGHT);   // Play
            key(activity, KeyEvent.KEYCODE_DPAD_LEFT);    // Titelfeld
            assertTrue(activity.findViewById(R.id.now_info).hasFocus());
            assertNull(shadowOf(activity).getNextStartedActivity());
            key(activity, KeyEvent.KEYCODE_DPAD_CENTER);
            android.content.Intent next = shadowOf(activity).getNextStartedActivity();
            assertNotNull(next);
            assertEquals(PlayerActivity.class.getName(), next.getComponent().getClassName());
        }
    }

    @Test public void okStartsOneStationAndMenuTogglesFavoriteOnce() throws Exception {
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            enterList(activity);
            key(activity, KeyEvent.KEYCODE_DPAD_CENTER);
            assertEquals(1, activity.plays);
            assertEquals("one", activity.playedId);
            key(activity, KeyEvent.KEYCODE_MENU);
            assertTrue(new Favorites(activity).has("one"));
            assertEquals(1, activity.plays);
            assertEquals(1, cursor(activity));
        }
    }

    @Test public void longOkAddsFavoriteWithoutStartingPlayback() throws Exception {
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            enterList(activity);
            long now = android.os.SystemClock.uptimeMillis();
            activity.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
            // Gehaltene Taste: das System schickt wiederholte DOWN-Ereignisse.
            activity.dispatchKeyEvent(new KeyEvent(now, now + 600, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 1));
            shadowOf(Looper.getMainLooper()).idle();
            activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(new Favorites(activity).has("one"));
            assertEquals(0, activity.plays);
        }
    }

    @Test public void lateCountryResultCannotReplaceFavoritesOrStealFocus() throws Exception {
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            activity.countryEntered = new CountDownLatch(1);
            activity.releaseCountry = new CountDownLatch(1);
            activity.findViewById(R.id.tab_countries).performClick();
            assertTrue(activity.countryEntered.await(2, TimeUnit.SECONDS));
            View favorites = activity.findViewById(R.id.tab_favorites);
            favorites.requestFocus(); favorites.performClick();
            activity.releaseCountry.countDown();
            // Drain the executor after the cancelled provider callback has posted.
            java.util.concurrent.ExecutorService io = (java.util.concurrent.ExecutorService) field(activity, "io");
            io.shutdown(); assertTrue(io.awaitTermination(3, TimeUnit.SECONDS));
            shadowOf(Looper.getMainLooper()).idle(); layout(activity);
            assertEquals("favorites", field(activity, "contentKey"));
            assertEquals(0, ((ListView)activity.findViewById(R.id.list)).getCount());
            assertTrue(favorites.hasFocus());
        }
    }

    @Test public void searchClosesIntoResultsAndOkPlaysTheResult() throws Exception {
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            android.widget.EditText search = activity.findViewById(R.id.search);
            search.requestFocus(); search.setText("test");
            search.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            settle(activity);
            ListView list = activity.findViewById(R.id.list);
            assertTrue(list.hasFocus());
            assertEquals(1, cursor(activity));
            key(activity, KeyEvent.KEYCODE_DPAD_CENTER);
            assertEquals("search", activity.playedId);
            assertEquals(1, activity.plays);
        }
    }

    private static TextView findText(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView)view).getText())) return (TextView)view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView match = findText(group.getChildAt(i), text);
                if (match != null) return match;
            }
        }
        return null;
    }

    @Test public void settingsKeepsFocusAndScrollAfterChangingTimerAndTheme() {
        try (ActivityController<TestSettingsActivity> controller = Robolectric.buildActivity(TestSettingsActivity.class).setup().visible().windowFocusChanged(true)) {
            SettingsActivity activity = controller.get(); layout(activity);
            TextView ninety = findText(activity.getWindow().getDecorView(), "90");
            assertNotNull(ninety); assertTrue(ninety.requestFocus());
            shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
            assertSame(ninety, activity.getCurrentFocus());
            int control = ninety.getId();
            View ancestor = ninety;
            while (!(ancestor instanceof ScrollView)) ancestor = (View) ancestor.getParent();
            int scrollOffset = ((ScrollView) ancestor).getScrollY();
            ninety.performClick(); shadowOf(Looper.getMainLooper()).idle(); layout(activity);
            assertEquals(90, Prefs.sleepMin(activity));
            assertEquals(control, activity.getCurrentFocus().getId());
            ancestor = activity.getCurrentFocus();
            while (!(ancestor instanceof ScrollView)) ancestor = (View) ancestor.getParent();
            assertEquals(scrollOffset, ((ScrollView) ancestor).getScrollY());
            assertEquals(1f, activity.getCurrentFocus().getScaleX(), 0f);
            TextView theme = findText(activity.getWindow().getDecorView(), "Ozean");
            assertNotNull(theme);
            View tile = (View)theme.getParent(); tile.requestFocus(); shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
            control = tile.getId(); tile.performClick();
            shadowOf(Looper.getMainLooper()).idle(); layout(activity);
            assertEquals("ozean", Theme.current(activity).id);
            assertEquals(control, activity.getCurrentFocus().getId());
        }
    }

    public static class TestPlayerActivity extends PlayerActivity {
        @Override public View getCurrentFocus() { return getWindow().getCurrentFocus(); }
    }

    @Test public void playQueuePreviousNextWalksStations() throws Exception {
        Station a = station("a"); Station b = station("b"); Station c = station("c");
        PlayQueue.set(java.util.Arrays.asList(a, b, c), b);
        assertTrue(PlayQueue.hasPrevious());
        assertTrue(PlayQueue.hasNext());
        assertEquals("a", PlayQueue.previous().id);
        assertFalse(PlayQueue.hasPrevious());
        assertEquals("b", PlayQueue.next().id);
        assertEquals("c", PlayQueue.next().id);
        assertFalse(PlayQueue.hasNext());
    }

    @Test public void playerScreenFocusesPlayAndBackLeavesPlayback() throws Exception {
        Station s = station("live");
        PlayerService.current = s;
        PlayerService.playing = true;
        PlayQueue.set(java.util.Arrays.asList(s, station("two")), s);
        try (ActivityController<TestPlayerActivity> controller =
                     Robolectric.buildActivity(TestPlayerActivity.class).setup().visible().windowFocusChanged(true)) {
            TestPlayerActivity activity = controller.get();
            layout(activity);
            View play = activity.findViewById(R.id.player_play);
            assertTrue(play.requestFocus());
            shadowOf(Looper.getMainLooper()).idle();
            layout(activity);
            assertTrue(play.hasFocus());
            assertEquals("Radio live", ((android.widget.TextView) activity.findViewById(R.id.player_title)).getText().toString());
            assertTrue(activity.findViewById(R.id.player_prev).isFocusable());
            assertTrue(activity.findViewById(R.id.player_next).isFocusable());
            assertTrue(activity.findViewById(R.id.player_fav).isFocusable());
            activity.onBackPressed();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(activity.isFinishing());
            assertTrue(PlayerService.playing);
            assertSame(s, PlayerService.current);
        }
    }

    @Test public void genresTabOpensStationsForTheChosenGenre() throws Exception {
        try (ActivityController<TestActivity> controller = Robolectric.buildActivity(TestActivity.class).setup().visible().windowFocusChanged(true)) {
            TestActivity activity = controller.get(); settle(activity);
            activity.findViewById(R.id.tab_genres).performClick();
            settle(activity);
            assertEquals("genres", field(activity, "contentKey"));
            ListView list = activity.findViewById(R.id.list);
            assertEquals("Pop", ((NamedCount) ((java.util.List<?>) field(activity, "rows")).get(0)).name);
            enterList(activity);
            assertEquals(0, cursor(activity));
            key(activity, KeyEvent.KEYCODE_DPAD_CENTER);
            settle(activity);
            assertEquals("genre:pop", field(activity, "contentKey"));
            assertEquals(1, cursor(activity));
            assertTrue(((java.util.List<?>) field(activity, "rows")).get(1) instanceof Station);
        }
    }

    @Test public void playerShowsStreamTitleWhenTheStationSendsOne() throws Exception {
        Station s = station("live");
        PlayerService.current = s;
        PlayerService.playing = true;
        PlayerService.trackTitle = "Artist - Song";
        try (ActivityController<TestPlayerActivity> controller =
                     Robolectric.buildActivity(TestPlayerActivity.class).setup().visible().windowFocusChanged(true)) {
            TestPlayerActivity activity = controller.get();
            layout(activity);
            assertEquals("Artist - Song", ((android.widget.TextView) activity.findViewById(R.id.player_title)).getText().toString());
            assertTrue(((android.widget.TextView) activity.findViewById(R.id.player_meta)).getText().toString().contains("Radio live"));
        }
    }

    @Test public void playerSleepAndBufferChipsAreFocusable() throws Exception {
        PlayerService.current = station("live");
        try (ActivityController<TestPlayerActivity> controller =
                     Robolectric.buildActivity(TestPlayerActivity.class).setup().visible().windowFocusChanged(true)) {
            TestPlayerActivity activity = controller.get();
            layout(activity);
            View sleep = activity.findViewById(R.id.sleep_30);
            assertTrue(sleep.isFocusable());
            assertTrue(sleep.requestFocus());
            sleep.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(30, Prefs.sleepMin(activity));
            assertEquals(1f, sleep.getScaleX(), 0f);
            assertNotNull(activity.findViewById(R.id.vol_seek));
        }
    }

}
