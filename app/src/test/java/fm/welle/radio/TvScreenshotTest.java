package fm.welle.radio;

import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import static org.robolectric.Shadows.shadowOf;

/**
 * TV-Screenshots (1920x1080). Läuft nur, wenn -Drw.shots=<Ordner> gesetzt ist (siehe
 * app/build.gradle: Umgebungsvariable RW_SHOTS). Logos sind synthetisch (farbige Kreise),
 * die Sender sind Testdaten – kein Netzwerk.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-xhdpi", manifest = Config.DEFAULT_MANIFEST_NAME)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class TvScreenshotTest {
    private static final int W = 1920, H = 1080;
    private static final String[][] STATIONS = {
            {"1LIVE", "Deutschland", "#E4007C"}, {"WDR 2", "Deutschland", "#00A3E0"},
            {"Antenne Bayern", "Deutschland", "#009FE3"}, {"Radio Bob!", "Deutschland", "#E30613"},
            {"BBC Radio 1", "Vereinigtes Königreich", "#FF6A00"}, {"Radio Paradise", "USA", "#3B82F6"},
            {"SWR3", "Deutschland", "#0066B3"}, {"Deutschlandfunk", "Deutschland", "#8A2BE2"},
            {"NDR 2", "Deutschland", "#1D4ED8"}, {"Bayern 3", "Deutschland", "#00B7EB"},
            {"RTL Radio", "Deutschland", "#E11D48"}, {"Rock Antenne", "Deutschland", "#F59E0B"},
            {"Jazz24", "USA", "#10B981"}, {"Klassik Radio", "Deutschland", "#A855F7"},
    };

    public static class ShotActivity extends MainActivity {
        @Override public View getCurrentFocus() { return getWindow().getCurrentFocus(); }
        @Override void checkForUpdate(boolean manual) { }
        @Override void loadRows(String key, String message, boolean focus, RowLoader unused) {
            super.loadRows(key, message, focus, () -> {
                if (key.equals("countries")) {
                    return new ArrayList<Object>(Arrays.asList(new NamedCount("Deutschland", "DE", 5400),
                            new NamedCount("USA", "US", 4200), new NamedCount("Frankreich", "FR", 1800),
                            new NamedCount("Italien", "IT", 1500), new NamedCount("Spanien", "ES", 1200),
                            new NamedCount("Österreich", "AT", 640), new NamedCount("Schweiz", "CH", 590),
                            new NamedCount("Niederlande", "NL", 510), new NamedCount("Polen", "PL", 480)));
                }
                List<Object> rows = new ArrayList<>();
                rows.add("Beliebt in Deutschland");
                for (int i = 0; i < 8; i++) rows.add(station(i));
                rows.add("Weltweit");
                for (int i = 8; i < STATIONS.length; i++) rows.add(station(i));
                return rows;
            });
        }
    }

    @Before public void prepare() {
        shadowOf(RuntimeEnvironment.getApplication().getPackageManager())
                .setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        Prefs.autoplay(RuntimeEnvironment.getApplication(), false);
        PlayerService.current = null;
        PlayerService.playing = false;
        PlayerService.buffering = false;
        PlayerService.trackTitle = "";
        seedLogos();
    }

    private static Station station(int i) throws Exception {
        Station s = Station.local("s" + i, STATIONS[i][0], "https://example.invalid/" + i, STATIONS[i][1], "logo:" + i);
        s.countrycode = "DE";
        return s;
    }

    @SuppressWarnings("unchecked")
    private static void seedLogos() {
        try {
            Field f = ArtLoader.class.getDeclaredField("CACHE");
            f.setAccessible(true);
            android.util.LruCache<String, Bitmap> cache = (android.util.LruCache<String, Bitmap>) f.get(null);
            for (int i = 0; i < STATIONS.length; i++) {
                Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                c.drawColor(Color.parseColor(STATIONS[i][2]));
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(Color.WHITE);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(96);
                p.setTextAlign(Paint.Align.CENTER);
                String label = STATIONS[i][0].replaceAll("[^A-Za-z0-9]", "");
                label = label.length() > 3 ? label.substring(0, 3) : label;
                c.drawText(label, 128, 160, p);
                cache.put("logo:" + i, b);
            }
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(o);
    }

    private static void layout(android.app.Activity a) {
        View decor = a.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, W, H);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void settle(ShotActivity a) throws Exception {
        Future<?> work = (Future<?>) field(a, "contentTask");
        if (work != null) work.get(3, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        layout(a);
        layout(a);
    }

    private static void key(android.app.Activity a, int key) {
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        shadowOf(Looper.getMainLooper()).idle();
        layout(a);
    }

    private static void shot(android.app.Activity a, String name) throws Exception {
        String dir = System.getProperty("rw.shots", System.getenv("RW_SHOTS"));
        Assume.assumeTrue(dir != null && !dir.isEmpty());
        layout(a);
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        a.getWindow().getDecorView().draw(new Canvas(bmp));
        new File(dir).mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** Wie auf dem TV: nach der ersten Taste ist der Touch-Modus aus, alle Knöpfe sind fokussierbar. */
    static void leaveTouchMode(android.app.Activity a) {
        try {
            View decor = a.getWindow().getDecorView();
            Object root = View.class.getMethod("getViewRootImpl").invoke(decor);
            java.lang.reflect.Method m = root.getClass().getDeclaredMethod("ensureTouchMode", boolean.class);
            m.setAccessible(true);
            m.invoke(root, false);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private ActivityController<ShotActivity> start() throws Exception {
        ActivityController<ShotActivity> c = Robolectric.buildActivity(ShotActivity.class).setup().visible().windowFocusChanged(true);
        leaveTouchMode(c.get());
        c.get().findViewById(R.id.tab_discover).requestFocus();
        settle(c.get());
        return c;
    }

    private static void play(Station s) {
        PlayerService.current = s;
        PlayerService.playing = true;
        PlayerService.trackTitle = "Dua Lipa - Houdini";
    }

    @Test public void shotListe() throws Exception {
        play(station(1));
        ActivityController<ShotActivity> c = start();
        ShotActivity a = c.get();
        a.refreshPlayer();
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);   // Menü -> Raster
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        key(a, KeyEvent.KEYCODE_DPAD_DOWN);
        settle(a);
        shot(a, "tv-senderliste");
    }

    @Test public void shotSuche() throws Exception {
        ActivityController<ShotActivity> c = start();
        ShotActivity a = c.get();
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);  // Menü -> Raster
        key(a, KeyEvent.KEYCODE_DPAD_UP);     // Raster -> Suche
        settle(a);
        shot(a, "tv-suche-fokussiert");
    }

    @Test public void shotMiniPlayer() throws Exception {
        play(station(1));
        ActivityController<ShotActivity> c = start();
        ShotActivity a = c.get();
        a.refreshPlayer();
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);   // Menü -> Raster
        for (int i = 0; i < 4; i++) key(a, KeyEvent.KEYCODE_DPAD_RIGHT);   // am Zeilenende -> Play/Pause
        settle(a);
        shot(a, "tv-miniplayer-play-fokussiert");
    }

    @Test public void shotMenue() throws Exception {
        ActivityController<ShotActivity> c = start();
        ShotActivity a = c.get();
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        key(a, KeyEvent.KEYCODE_DPAD_LEFT);
        settle(a);
        shot(a, "tv-menue-fokussiert");
    }

    public static class ShotPlayer extends PlayerActivity {
        @Override public View getCurrentFocus() { return getWindow().getCurrentFocus(); }
    }

    @Test public void shotGrosserPlayer() throws Exception {
        play(station(1));
        ActivityController<ShotPlayer> c = Robolectric.buildActivity(ShotPlayer.class).setup().visible().windowFocusChanged(true);
        ShotPlayer a = c.get();
        leaveTouchMode(a);
        layout(a);
        a.findViewById(R.id.player_play).requestFocus();
        layout(a);
        layout(a);
        shot(a, "tv-grosser-player");
    }

    @Test public void shotLaender() throws Exception {
        ActivityController<ShotActivity> c = start();
        ShotActivity a = c.get();
        a.findViewById(R.id.tab_countries).performClick();
        settle(a);
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        settle(a);
        shot(a, "tv-laender");
    }

    private static View tileOf(android.widget.ListView list, int item) {
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (!(row instanceof android.view.ViewGroup)) continue;
            android.view.ViewGroup group = (android.view.ViewGroup) row;
            for (int k = 0; k < group.getChildCount(); k++) {
                Object tag = group.getChildAt(k).getTag();
                if (tag instanceof Integer && (Integer) tag == item) return group.getChildAt(k);
            }
        }
        return null;
    }

    @Test public void cursorTileStaysFullyVisibleWhileScrollingDownAndUp() throws Exception {
        ActivityController<ShotActivity> c = start();
        ShotActivity a = c.get();
        android.widget.ListView list = a.findViewById(R.id.list);
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        for (int step = 0; step < 3; step++) {   // 4 Kachelzeilen in 2 Abschnitten
            key(a, KeyEvent.KEYCODE_DPAD_DOWN);
            int cursor = (Integer) field(a, "tvCursor");
            View tile = tileOf(list, cursor);
            org.junit.Assert.assertNotNull("Kachel " + cursor + " ist nicht sichtbar", tile);
            android.graphics.Rect r = new android.graphics.Rect();
            list.offsetDescendantRectToMyCoords(tile, r);
            tile.getDrawingRect(r);
            list.offsetDescendantRectToMyCoords(tile, r);
            org.junit.Assert.assertTrue("oben abgeschnitten bei " + cursor, r.top >= 0);
            org.junit.Assert.assertTrue("unten abgeschnitten bei " + cursor, r.bottom <= list.getHeight());
            org.junit.Assert.assertTrue("nicht markiert: Schritt " + step + " Cursor " + cursor + " listFocus=" + list.hasFocus() + " focus=" + a.getCurrentFocus(), tile.isSelected());
        }
        shot(a, "tv-senderliste-gescrollt");
        for (int step = 0; step < 3; step++) key(a, KeyEvent.KEYCODE_DPAD_UP);
        int cursor = (Integer) field(a, "tvCursor");
        View tile = tileOf(list, cursor);
        org.junit.Assert.assertNotNull(tile);
        // Am Anfang steht die Überschrift wieder sichtbar über der ersten Zeile.
        org.junit.Assert.assertEquals(0, list.getFirstVisiblePosition());
    }
}
