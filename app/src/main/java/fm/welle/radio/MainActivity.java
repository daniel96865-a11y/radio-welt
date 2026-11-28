package fm.welle.radio;

import android.Manifest;
import android.content.pm.PackageManager;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.content.ContextCompat;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import java.util.HashMap;
import java.util.Map;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class MainActivity extends ComponentActivity {
    public static final String STATE = "fm.welle.radio.STATE";
    private static final String SCOPE_STATIONS = "stations";
    private static final String SCOPE_GENRES = "genres";
    private static final String SCOPE_COUNTRIES = "countries";
    private static final int[] TAB_ICONS = {
            R.drawable.ic_nav_home, R.drawable.ic_nav_countries, R.drawable.ic_nav_languages,
            R.drawable.ic_note, R.drawable.ic_nav_favorites
    };
    private static final String[] PHONE_TAB_LABELS = {"Start", "Länder", "Sprachen", "Genres", "Favoriten"};
    private static final int[] PHONE_TAB_ORDER = {0, 3, 1, 2, 4};
    private static final int[][] GENRE_GRADIENTS = {
            {0xFFD946EF, 0xFF6D28D9}, {0xFFF59E0B, 0xFF92400E}, {0xFF3B82F6, 0xFF3730A3}, {0xFF06B6D4, 0xFF0F766E}
    };
    private static final String[] TABS = {"discover", "countries", "languages", "genres", "favorites"};
    private static final String[][] GENRE_SHORTCUTS = {
            {"Pop", "pop"}, {"Jazz", "jazz"}, {"Klassik", "classical"}, {"Techno", "techno"}
    };
    private boolean television;
    private boolean loading;
    private int contentRequest;
    private Future<?> contentTask;
    private int playbackRequest;
    private int lastListPosition;
    private String contentKey = "";
    private String searchQuery = "";
    private final Map<String, ContentPosition> positions = new HashMap<>();

    private static class ContentPosition {
        final Parcelable state;
        final int selected;
        ContentPosition(Parcelable state, int selected) {
            this.state = state;
            this.selected = selected;
        }
    }

    interface RowLoader { List<Object> load() throws Exception; }

    private RowAdapter adapter;
    private ProgressBar busy;
    private float density;
    private TextView empty;
    private Favorites favorites;
    private ListView list;
    private ImageView nowArt;
    private TextView nowMeta;
    private TextView nowTitle;
    private ImageButton play;
    private EditText search;
    private ImageButton settingsBtn;
    private TextView settingsLabel;
    private TextView brandWelt;
    private LinearLayout discoverHeader;
    private boolean headerInList;
    private TextView genreAll;
    private LinearLayout bottomNav;
    private View searchChipsScroll;
    private TextView[] searchChips;
    private String searchScope = SCOPE_STATIONS;
    private TextView continueLabel;
    private LinearLayout continueCard;
    private ImageView continueArt;
    private TextView continueTitle;
    private TextView continueMeta;
    private TextView continueTrack;
    private ImageButton continuePlay;
    private TextView genreLabel;
    private LinearLayout genreRow;
    private final ArrayList<TextView> genreTiles = new ArrayList<>();
    private TextView[] tabViews;
    private Theme theme;
    // TV-Raster: Fokus ist ein Index in rows (nicht die ListView-Auswahl).
    private TvGrid grid;
    private int tvCursor;
    private int tvCol;
    private int tvColumns = 4;
    private boolean okLongDone;
    private View nowInfo;
    private LinearLayout updateBar;
    private TextView updateGo;
    private TextView updateText;
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Object> rows = new ArrayList();
    private String tab = "discover";
    private String detailCode = "";
    private String detailTitle = "";
    private String updateUrl = "";
    private final BroadcastReceiver stateRx = new BroadcastReceiver() {
        @Override
    public void onReceive(Context context, Intent intent) {
            MainActivity.this.refreshPlayer();
            MainActivity.this.adapter.notifyDataSetChanged();
        }
    };

    public static void broadcastState(Context context) {
        context.sendBroadcast(new Intent(STATE).setPackage(context.getPackageName()));
    }

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        setContentView(R.layout.activity_main);
        SystemBars.edgeToEdge(this, findViewById(R.id.root));
        // Zurück-Taste/-Geste über den OnBackPressedDispatcher (ab targetSdk 36 ruft
        // Android onBackPressed() wegen „Predictive Back“ nicht mehr auf).
        getOnBackPressedDispatcher().addCallback(this, this.backCallback);
        this.television = Prefs.isTelevision(this);
        this.favorites = new Favorites(this);
        this.density = getResources().getDisplayMetrics().density;
        ArtLoader.init(this);
        this.list = (ListView) findViewById(R.id.list);
        this.empty = (TextView) findViewById(R.id.empty);
        this.busy = (ProgressBar) findViewById(R.id.busy);
        this.nowTitle = (TextView) findViewById(R.id.now_title);
        this.nowMeta = (TextView) findViewById(R.id.now_meta);
        this.nowArt = (ImageView) findViewById(R.id.now_art);
        this.nowInfo = findViewById(R.id.now_info);
        this.play = (ImageButton) findViewById(R.id.play);
        this.settingsBtn = (ImageButton) findViewById(R.id.settings);
        this.search = (EditText) findViewById(R.id.search);
        this.brandWelt = (TextView) findViewById(R.id.brand_welt);
        this.discoverHeader = (LinearLayout) findViewById(R.id.discover_header);
        this.continueLabel = (TextView) findViewById(R.id.continue_label);
        this.continueCard = (LinearLayout) findViewById(R.id.continue_card);
        this.continueArt = (ImageView) findViewById(R.id.continue_art);
        this.continueTitle = (TextView) findViewById(R.id.continue_title);
        this.continueMeta = (TextView) findViewById(R.id.continue_meta);
        this.continueTrack = (TextView) findViewById(R.id.continue_track);
        this.continuePlay = (ImageButton) findViewById(R.id.continue_play);
        this.genreLabel = (TextView) findViewById(R.id.genre_label);
        this.genreRow = (LinearLayout) findViewById(R.id.genre_row);
        this.genreAll = (TextView) findViewById(R.id.genre_all);
        this.bottomNav = (LinearLayout) findViewById(R.id.bottom_nav);
        this.searchChipsScroll = findViewById(R.id.search_chips_scroll);
        this.searchChips = new TextView[]{
                (TextView) findViewById(R.id.chip_stations),
                (TextView) findViewById(R.id.chip_genres),
                (TextView) findViewById(R.id.chip_countries)
        };
        this.updateBar = (LinearLayout) findViewById(R.id.update_bar);
        this.updateText = (TextView) findViewById(R.id.update_text);
        TextView textView = (TextView) findViewById(R.id.update_go);
        this.updateGo = textView;
        textView.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View view) {
                MainActivity.this.onUpdateClick(view);
            }
        });
        this.updateBar.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View view) {
                MainActivity.this.onUpdateBarClick(view);
            }
        });
        this.tabViews = new TextView[]{
                (TextView) findViewById(R.id.tab_discover),
                (TextView) findViewById(R.id.tab_countries),
                (TextView) findViewById(R.id.tab_languages),
                (TextView) findViewById(R.id.tab_genres),
                (TextView) findViewById(R.id.tab_favorites)
        };
        RowAdapter rowAdapter = new RowAdapter();
        this.adapter = rowAdapter;
        this.list.setAdapter((ListAdapter) rowAdapter);
        this.list.setItemsCanFocus(!this.television);
        this.list.setChoiceMode(ListView.CHOICE_MODE_NONE);
        this.list.setOnItemClickListener((parent, view, position, id) -> activateRow(rowIndex(position)));
        this.list.setOnItemLongClickListener((parent, view, position, id) -> {
            int row = rowIndex(position);
            if (!loading && row >= 0 && row < rows.size() && rows.get(row) instanceof Station) {
                toggleFavorite((Station) rows.get(row));
                return true;
            }
            return false;
        });
        this.list.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!television && !loading && position >= 0) lastListPosition = position;
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        mountHeaderInList();
        int i = 0;
        while (true) {
            TextView[] textViewArr = this.tabViews;
            if (i >= textViewArr.length) {
                break;
            }
            final String str = TABS[i];
            textViewArr[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public final void onClick(View view) {
                    MainActivity.this.onTabClick(str, view);
                }
            });
            i++;
        }
        this.play.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View view) {
                MainActivity.this.onPlayerClick(view);
            }
        });
        this.play.setOnLongClickListener(view -> {
            if (PlayerService.current != null) {
                openPlayerScreen();
                return true;
            }
            return false;
        });
        View.OnClickListener openPlayer = view -> {
            if (PlayerService.current != null) openPlayerScreen();
            else Toast.makeText(this, "Wähle zuerst einen Sender", Toast.LENGTH_SHORT).show();
        };
        this.nowArt.setOnClickListener(openPlayer);
        this.nowTitle.setOnClickListener(openPlayer);
        this.nowMeta.setOnClickListener(openPlayer);
        this.nowArt.setClickable(true);
        this.nowTitle.setClickable(true);
        this.nowMeta.setClickable(true);
        // Mini-player cover/title are the intentional path into the full player (tap / TV OK).
        if (this.television) {
            // TV: ein einziges Feld (Cover + Titel) öffnet den großen Player, dazu der Play/Pause-Knopf.
            this.nowArt.setFocusable(false);
            this.nowTitle.setFocusable(false);
            this.nowMeta.setFocusable(false);
            this.nowInfo.setFocusable(true);
            this.nowInfo.setFocusableInTouchMode(false);
            this.nowInfo.setClickable(true);
            this.nowInfo.setOnClickListener(openPlayer);
        } else {
            this.nowArt.setFocusable(true);
            this.nowArt.setFocusableInTouchMode(false);
            this.nowTitle.setFocusable(true);
            this.nowTitle.setFocusableInTouchMode(false);
        }
        this.settingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public final void onClick(View view) {
                MainActivity.this.onSettingsClick(view);
            }
        });
        this.search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public final boolean onEditorAction(TextView textView2, int i2, KeyEvent keyEvent) {
                boolean onSearchSubmit;
                onSearchSubmit = MainActivity.this.onSearchSubmit(textView2, i2, keyEvent);
                return onSearchSubmit;
            }
        });
        this.continueCard.setOnClickListener(v -> onContinueCard());
        this.continuePlay.setOnClickListener(v -> onContinuePlay());
        buildGenreShortcuts();
        if (this.television) mountTvRail(); else mountBottomNav();
        wireSearchChips();
        this.genreAll.setOnClickListener(v -> selectTab("genres"));
        if (this.television) this.genreAll.setVisibility(View.GONE);
        selectTab("discover");
        applyTheme();
        refreshPlayer();
        maybeAutoplay();
        checkForUpdate(false);
        wireTvNavigation();
        if (this.television) {
            setupTvLayout();
            activeTab().requestFocus();
        }
    }

    public void onUpdateClick(View view) {
        if (this.updateUrl.isEmpty()) {
            return;
        }
        UpdateChecker.open(this, this.updateUrl);
    }

    public void onUpdateBarClick(View view) {
        this.updateGo.performClick();
    }

    public void onTabClick(String str, View view) {
        selectTab(str);
    }

    public void onPlayerClick(View view) {
        if (PlayerService.current == null) {
            Station last = this.television ? Prefs.last(this) : null;
            if (last != null) playStation(last);
            else Toast.makeText(this, "Wähle zuerst einen Sender", Toast.LENGTH_SHORT).show();
        } else {
            PlayerService.toggle(this);
        }
    }

    public void onSettingsClick(View view) {
        startActivity(new Intent(this, (Class<?>) SettingsActivity.class));
    }

    public boolean onSearchSubmit(TextView textView, int action, KeyEvent event) {
        if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                && (event == null || event.getKeyCode() != KeyEvent.KEYCODE_ENTER)) return false;
        if (event != null && (event.getAction() != KeyEvent.ACTION_UP || event.isCanceled())) return true;
        String query = this.search.getText().toString().trim();
        if (query.isEmpty()) return true;
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(this.search.getWindowToken(), 0);
        runSearch(query);
        return true;
    }

    private void maybeAutoplay() {
        Station last;
        if (!Prefs.autoplay(this) || PlayerService.playing || PlayerService.buffering || (last = Prefs.last(this)) == null) {
            return;
        }
        startPlayback(last, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter intentFilter = new IntentFilter(STATE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(this.stateRx, intentFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            // Vor Android 13 gibt es kein Export-Flag; der Broadcast ist per setPackage()
            // ohnehin nur an diese App adressiert und löst nur ein UI-Refresh aus.
            registerReceiverLegacy(this.stateRx, intentFilter);
        }
        applyTheme();
        refreshPlayer();
        RowAdapter rowAdapter = this.adapter;
        if (rowAdapter != null) {
            rowAdapter.notifyDataSetChanged();
        }
        checkForUpdate(false);
    }

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerReceiverLegacy(BroadcastReceiver receiver, IntentFilter filter) {
        registerReceiver(receiver, filter);
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            unregisterReceiver(this.stateRx);
        } catch (Exception unused) {
        }
    }

    private final OnBackPressedCallback backCallback = new OnBackPressedCallback(true) {
        @Override
        public void handleOnBackPressed() {
            handleBack();
        }
    };

    private void handleBack() {
        if (!this.searchQuery.isEmpty()) {
            this.searchQuery = "";
            this.search.setText("");
            selectTab("discover");
        } else if (!this.detailCode.isEmpty()) {
            selectTab(this.tab);
        } else if (this.television && !activeTab().hasFocus()) {
            activeTab().requestFocus();
        } else {
            // Nichts mehr zu schließen: Standardverhalten des Systems (App in den Hintergrund).
            this.backCallback.setEnabled(false);
            getOnBackPressedDispatcher().onBackPressed();
            this.backCallback.setEnabled(true);
        }
    }

    @Override
    protected void onDestroy() {
        ++this.contentRequest;
        ++this.playbackRequest;
        this.io.shutdownNow();
        this.ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isFavoriteKey(keyCode) && this.list.hasFocus()) {
            if (event.getRepeatCount() == 0) toggleFavoriteOnFocusedRow();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
                || keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            if (event.getRepeatCount() > 0) return true;
            if (keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (PlayerService.playing || PlayerService.buffering) PlayerService.toggle(this);
            } else if (PlayerService.current == null) {
                playFocusedOrFirstStation();
            } else if (keyCode != KeyEvent.KEYCODE_MEDIA_PLAY
                    || (!PlayerService.playing && !PlayerService.buffering)) {
                PlayerService.toggle(this);
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private boolean isFavoriteKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_INFO
                || keyCode == KeyEvent.KEYCODE_PROG_YELLOW || keyCode == KeyEvent.KEYCODE_BOOKMARK;
    }

    private void playFocusedOrFirstStation() {
        if (this.loading) return;
        int pos = selectedRowIndex();
        if (pos >= 0 && pos < this.rows.size() && this.rows.get(pos) instanceof Station) {
            playStation((Station) this.rows.get(pos));
            return;
        }
        for (Object row : this.rows) {
            if (row instanceof Station) {
                playStation((Station) row);
                return;
            }
        }
        Toast.makeText(this, "Wähle zuerst einen Sender", Toast.LENGTH_SHORT).show();
    }

    private TextView activeTab() {
        for (int i = 0; i < TABS.length; i++) if (TABS[i].equals(this.tab)) return this.tabViews[i];
        return this.tabViews[0];
    }

    private int enabledPosition(int from, int direction) {
        for (int i = from; i >= 0 && i < this.rows.size(); i += direction) {
            if (!(this.rows.get(i) instanceof String)) return i;
        }
        return -1;
    }

    private int selectedRowIndex() {
        return this.television ? this.tvCursor : this.list.getSelectedItemPosition();
    }

    private void focusList() {
        if (this.television) {
            focusGrid();
            return;
        }
        int position = enabledPosition(Math.min(this.lastListPosition, this.rows.size() - 1), 1);
        if (position < 0) position = enabledPosition(this.rows.size() - 1, -1);
        if (position < 0) {
            this.play.requestFocus();
            return;
        }
        this.list.requestFocus();
        if (this.list.getSelectedItemPosition() != position) selectListPosition(position);
    }

    private void selectListPosition(int position) {
        if (this.television) {
            setCursor(position, true);
            return;
        }
        this.lastListPosition = position;
        this.list.setSelection(position);
    }

    private void mountTvRail() {
        LinearLayout rail = (LinearLayout) findViewById(R.id.tv_rail);
        rail.setVisibility(View.VISIBLE);
        findViewById(R.id.tabs_scroll).setVisibility(View.GONE);
        findViewById(R.id.logo).setVisibility(View.GONE);
        LinearLayout tabs = (LinearLayout) findViewById(R.id.tabs);
        ((ViewGroup) tabs.getParent()).removeView(tabs);
        tabs.setOrientation(LinearLayout.VERTICAL);
        tabs.setPadding(dp(8), dp(4), dp(12), dp(4));
        rail.addView(tabs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (TextView tab : this.tabViews) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
            lp.bottomMargin = dp(4);
            lp.setMarginEnd(0);
            tab.setLayoutParams(lp);
            tab.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            tab.setPadding(dp(10), 0, dp(8), 0);
            tab.setTextSize(19);
        }
        ((ViewGroup) this.settingsBtn.getParent()).removeView(this.settingsBtn);
        LinearLayout settingsRow = new LinearLayout(this);
        settingsRow.setOrientation(LinearLayout.HORIZONTAL);
        settingsRow.setGravity(Gravity.CENTER_VERTICAL);
        settingsRow.setPadding(dp(8), dp(8), dp(8), dp(8));
        this.settingsBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        settingsRow.addView(this.settingsBtn);
        TextView label = new TextView(this);
        label.setText("Einstellungen");
        label.setTextSize(14);
        label.setSingleLine(true);
        label.setPadding(dp(6), 0, 0, 0);
        label.setFocusable(false);
        this.settingsLabel = label;
        settingsRow.addView(label);
        rail.addView(settingsRow);
    }

    private void mountBottomNav() {
        View scroll = findViewById(R.id.tabs_scroll);
        LinearLayout tabs = (LinearLayout) findViewById(R.id.tabs);
        ((ViewGroup) tabs.getParent()).removeView(tabs);
        scroll.setVisibility(View.GONE);
        tabs.removeAllViews();
        tabs.setPadding(dp(4), dp(6), dp(4), dp(6));
        tabs.setGravity(Gravity.CENTER);
        for (int index : PHONE_TAB_ORDER) {
            TextView tab = this.tabViews[index];
            tab.setText(PHONE_TAB_LABELS[index]);
            tab.setTextSize(11);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(2), dp(6), dp(2), dp(6));
            tab.setCompoundDrawablePadding(dp(2));
            tab.setSingleLine(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            tab.setLayoutParams(lp);
            tabs.addView(tab);
        }
        this.bottomNav.addView(tabs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        this.bottomNav.setVisibility(View.VISIBLE);
        ViewGroup.MarginLayoutParams player = (ViewGroup.MarginLayoutParams) findViewById(R.id.player).getLayoutParams();
        player.bottomMargin = dp(8);
    }

    private void wireSearchChips() {
        if (this.television) return;
        String[] scopes = {SCOPE_STATIONS, SCOPE_GENRES, SCOPE_COUNTRIES};
        for (int i = 0; i < this.searchChips.length; i++) {
            final String scope = scopes[i];
            this.searchChips[i].setOnClickListener(v -> {
                if (this.searchQuery.isEmpty() || this.searchScope.equals(scope)) return;
                this.searchScope = scope;
                runSearch(this.searchQuery);
            });
        }
    }

    private int tabIndex(TextView tab) {
        for (int i = 0; i < this.tabViews.length; i++) if (this.tabViews[i] == tab) return i;
        return 0;
    }

    private String categoryTab() {
        if (this.searchQuery.isEmpty()) return this.tab;
        return SCOPE_GENRES.equals(this.searchScope) ? "genres" : "countries";
    }

    private void paintSearchChips() {
        if (this.theme == null || this.searchChips == null) return;
        String[] scopes = {SCOPE_STATIONS, SCOPE_GENRES, SCOPE_COUNTRIES};
        for (int i = 0; i < this.searchChips.length; i++) {
            boolean selected = scopes[i].equals(this.searchScope);
            int fill = selected ? this.theme.accent : this.theme.chip;
            this.searchChips[i].setBackground(focusableRound(fill, brighten(fill, 0.22f),
                    this.theme.accent, this.density * 20.0f, 3));
            this.searchChips[i].setTextColor(selected ? this.theme.onAccent : this.theme.fg);
        }
    }

    private int genreTileWidth() {
        if (this.television) return dp(88);
        int available = getResources().getDisplayMetrics().widthPixels - dp(32);
        int fit = (available - dp(8) * (GENRE_SHORTCUTS.length - 1)) / GENRE_SHORTCUTS.length;
        return Math.max(dp(72), fit);
    }

    private void buildGenreShortcuts() {
        this.genreRow.removeAllViews();
        this.genreTiles.clear();
        for (String[] item : GENRE_SHORTCUTS) {
            TextView tile = new TextView(this);
            tile.setText(item[0]);
            tile.setGravity(Gravity.CENTER);
            tile.setTextSize(13);
            tile.setFocusable(true);
            tile.setFocusableInTouchMode(false);
            tile.setClickable(true);
            tile.setCompoundDrawablePadding(dp(6));
            tile.setPadding(dp(8), dp(10), dp(8), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(genreTileWidth(), dp(88));
            lp.setMarginEnd(dp(8));
            tile.setLayoutParams(lp);
            NamedCount genre = new NamedCount(item[0], item[1], 0);
            tile.setOnClickListener(v -> openGenre(genre));
            this.genreRow.addView(tile);
            this.genreTiles.add(tile);
        }
    }

    private void onContinueCard() {
        Station station = featuredStation();
        if (station == null) return;
        if (PlayerService.current != null && station.id != null && station.id.equals(PlayerService.current.id)) {
            openPlayerScreen();
        } else {
            playStation(station);
        }
    }

    private void onContinuePlay() {
        if (PlayerService.current != null) PlayerService.toggle(this);
        else {
            Station last = Prefs.last(this);
            if (last != null) playStation(last);
        }
    }

    private Station featuredStation() {
        return PlayerService.current != null ? PlayerService.current : Prefs.last(this);
    }

    // On the phone the genre block is the first row of the list, so it scrolls away
    // together with the stations instead of resizing while the list moves.
    private void mountHeaderInList() {
        if (this.television || this.discoverHeader == null) return;
        ViewGroup parent = (ViewGroup) this.discoverHeader.getParent();
        if (parent != null) parent.removeView(this.discoverHeader);
        this.discoverHeader.setPadding(dp(8), 0, dp(8), dp(6));
        this.discoverHeader.setVisibility(View.VISIBLE);
        this.discoverHeader.setLayoutParams(new AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void showHeaderInList(boolean show) {
        if (this.television || this.discoverHeader == null || this.headerInList == show) return;
        if (show) this.list.addHeaderView(this.discoverHeader, null, false);
        else this.list.removeHeaderView(this.discoverHeader);
        this.headerInList = show;
    }

    private boolean headerShown() {
        return this.television ? this.discoverHeader.getVisibility() == View.VISIBLE : this.headerInList;
    }

    private int rowIndex(int position) {
        return position - this.list.getHeaderViewsCount();
    }

    private void updateDiscoverHeader() {
        if (this.discoverHeader == null) return;
        boolean home = "discover".equals(this.tab) && this.detailCode.isEmpty() && this.searchQuery.isEmpty();
        if (this.television) {
            // TV: kein Genre-/Weiterhören-Block, der Platz gehört den Sendern.
            this.discoverHeader.setVisibility(View.GONE);
            return;
        }
        showHeaderInList(home);
        if (this.searchChipsScroll != null) {
            this.searchChipsScroll.setVisibility(!this.television && !this.searchQuery.isEmpty() ? View.VISIBLE : View.GONE);
            paintSearchChips();
        }
        if (!home) return;
        // The mini player already shows the running station. This card is only the
        // resume shortcut while nothing is playing.
        Station station = PlayerService.current == null ? Prefs.last(this) : null;
        boolean show = station != null;
        this.continueLabel.setVisibility(show ? View.VISIBLE : View.GONE);
        this.continueCard.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        Theme current = this.theme != null ? this.theme : Theme.current(this);
        this.continueTitle.setText(station.name);
        String meta = station.meta();
        this.continueMeta.setText(meta == null ? "" : meta);
        boolean live = PlayerService.current != null && station.id != null && station.id.equals(PlayerService.current.id);
        String track = TrackTitle.clean(PlayerService.trackTitle);
        if (live && PlayerService.buffering) this.continueTrack.setText("Verbindet…");
        else if (live && !track.isEmpty()) this.continueTrack.setText(track);
        else if (live) this.continueTrack.setText("Live");
        else this.continueTrack.setText("Zuletzt gehört");
        boolean playingHere = live && (PlayerService.playing || PlayerService.buffering);
        this.continuePlay.setImageResource(playingHere
                ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        ArtLoader.bind(this.continueArt, station.favicon, station.name, current);
        roundClip(this.continueArt, this.density * 12f);
    }

    private void focusPrimaryContent() {
        if (this.updateBar.getVisibility() == View.VISIBLE) this.updateGo.requestFocus();
        else if (this.continueCard.getVisibility() == View.VISIBLE) this.continueCard.requestFocus();
        else if (headerShown() && !this.genreTiles.isEmpty()) {
            this.genreTiles.get(0).requestFocus();
        } else focusList();
    }

    private void focusGenresOrList() {
        if (headerShown() && !this.genreTiles.isEmpty()) {
            this.genreTiles.get(0).requestFocus();
        } else focusList();
    }

    private boolean dpad(int key) {
        return key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT
                || key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN;
    }

    private void wireTvNavigation() {
        if (!this.television) return;
        // Suche: Pfeil runter ins Raster, links am Textanfang zum Menü, sonst bewegt sich der Cursor im Text.
        this.search.setOnKeyListener((v, key, event) -> {
            if (!dpad(key)) return false;
            int caret = this.search.getSelectionStart();
            int length = this.search.getText().length();
            if (key == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) focusGridOrPlayer();
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_UP) return true;
            if (key == KeyEvent.KEYCODE_DPAD_LEFT && caret <= 0) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) activeTab().requestFocus();
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_RIGHT && caret >= length) return true;
            return false;
        });
        this.settingsBtn.setOnKeyListener((v, key, event) -> {
            if (!dpad(key)) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (key == KeyEvent.KEYCODE_DPAD_UP) this.tabViews[this.tabViews.length - 1].requestFocus();
                else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) focusPrimaryContent();
                else if (key == KeyEvent.KEYCODE_DPAD_DOWN) this.play.requestFocus();
            }
            return true;
        });
        for (int i = 0; i < this.tabViews.length; i++) {
            final int index = i;
            TextView chip = this.tabViews[i];
            chip.setOnKeyListener((v, key, event) -> {
                if (!dpad(key)) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                        int next = index + (key == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                        if (next >= 0 && next < this.tabViews.length) this.tabViews[next].requestFocus();
                        else if (key == KeyEvent.KEYCODE_DPAD_DOWN) this.settingsBtn.requestFocus();
                    } else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        focusPrimaryContent();
                    }
                }
                return true;
            });
        }
        this.list.setOnFocusChangeListener((v, hasFocus) -> paintSelection());
        this.list.setOnKeyListener((v, key, event) -> {
            if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
                    || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return onGridOk(event);
            }
            if (!dpad(key)) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) moveCursor(key);
            return true;
        });
        this.nowInfo.setOnKeyListener((v, key, event) -> {
            if (!dpad(key)) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (key == KeyEvent.KEYCODE_DPAD_LEFT) activeTab().requestFocus();
                else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) this.play.requestFocus();
                else if (key == KeyEvent.KEYCODE_DPAD_UP) focusGridOrSearch();
            }
            return true;
        });
        this.play.setOnKeyListener((v, key, event) -> {
            if (!dpad(key)) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (key == KeyEvent.KEYCODE_DPAD_LEFT) this.nowInfo.requestFocus();
                else if (key == KeyEvent.KEYCODE_DPAD_UP) focusGridOrSearch();
            }
            return true;
        });
        this.updateBar.setFocusable(false);
        this.updateGo.setOnKeyListener((v, key, event) -> {
            if (!dpad(key)) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (key == KeyEvent.KEYCODE_DPAD_UP) this.search.requestFocus();
                else if (key == KeyEvent.KEYCODE_DPAD_DOWN) focusList();
                else if (key == KeyEvent.KEYCODE_DPAD_LEFT) activeTab().requestFocus();
            }
            return true;
        });
    }

    // ---- TV-Raster -------------------------------------------------------------------------

    private void setupTvLayout() {
        int railWidth = dp(176);
        int sidePad = dp(24);
        findViewById(R.id.tv_rail).getLayoutParams().width = railWidth;
        findViewById(R.id.main_column).setPadding(sidePad, dp(12), dp(32), dp(8));
        findViewById(R.id.tv_help).setVisibility(View.GONE);
        findViewById(R.id.brand_box).setVisibility(View.GONE);
        this.discoverHeader.setVisibility(View.GONE);
        // Suchfeld: groß, steht immer oben und ist mit Pfeil hoch erreichbar.
        View topBar = findViewById(R.id.top_bar);
        topBar.setPadding(0, 0, 0, dp(10));
        LinearLayout.LayoutParams searchLp = (LinearLayout.LayoutParams) this.search.getLayoutParams();
        searchLp.height = dp(52);
        searchLp.setMarginStart(0);
        this.search.setLayoutParams(searchLp);
        this.search.setTextSize(19);
        this.search.setPadding(dp(24), 0, dp(24), 0);
        this.search.setHint("Suche: Sender, Genre oder Land");
        // Liste: Kacheln füllen die Breite, keine Scrollleiste, Platz für Fokusrand.
        int gap = dp(TILE_GAP + 4);
        this.list.setPadding(0, 0, 0, dp(8));
        this.list.setClipToPadding(false);
        this.list.setVerticalScrollBarEnabled(false);
        this.list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        this.list.setItemsCanFocus(false);
        int available = getResources().getDisplayMetrics().widthPixels - railWidth - sidePad - dp(32);
        this.tvColumns = TvGrid.columnsFor(available, dp(168), gap);
        // Mini-Player: breit, deutlich lesbar, Play/Pause groß.
        View player = findViewById(R.id.player);
        LinearLayout.LayoutParams playerLp = (LinearLayout.LayoutParams) player.getLayoutParams();
        playerLp.height = dp(78);
        playerLp.setMargins(0, dp(8), 0, 0);
        player.setLayoutParams(playerLp);
        player.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams artLp = (LinearLayout.LayoutParams) this.nowArt.getLayoutParams();
        artLp.width = dp(56);
        artLp.height = dp(56);
        artLp.setMarginEnd(dp(16));
        this.nowArt.setLayoutParams(artLp);
        this.nowTitle.setTextSize(22);
        this.nowTitle.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        this.nowMeta.setTextSize(16);
        LinearLayout.LayoutParams playLp = (LinearLayout.LayoutParams) this.play.getLayoutParams();
        playLp.width = dp(64);
        playLp.height = dp(64);
        this.play.setLayoutParams(playLp);
        this.play.setPadding(dp(16), dp(16), dp(16), dp(16));
        ViewGroup.MarginLayoutParams infoLp = (ViewGroup.MarginLayoutParams) this.nowInfo.getLayoutParams();
        this.nowInfo.setLayoutParams(infoLp);
        this.nowInfo.setPadding(dp(8), dp(6), dp(8), dp(6));
        // Update-Leiste: größere Schrift.
        this.updateText.setTextSize(18);
        this.updateGo.setTextSize(18);
        ((ViewGroup.MarginLayoutParams) this.updateBar.getLayoutParams()).setMargins(0, 0, 0, dp(12));
    }

    private void rowsChanged() {
        if (this.television) {
            this.grid = new TvGrid(this.rows, this.tvColumns);
            int item = this.grid.nearestSelectable(this.tvCursor, this.rows);
            if (item >= 0) {
                this.tvCursor = item;
                this.tvCol = this.grid.columnOf(item);
                this.lastListPosition = item;
            }
        }
        if (this.adapter != null) this.adapter.notifyDataSetChanged();
    }

    private void focusGrid() {
        int item = this.grid == null ? -1 : this.grid.nearestSelectable(this.tvCursor, this.rows);
        if (item < 0) {
            this.play.requestFocus();
            return;
        }
        this.list.requestFocus();
        setCursor(item, true);
    }

    private void focusGridOrPlayer() {
        if (this.grid != null && this.grid.nearestSelectable(this.tvCursor, this.rows) >= 0) focusGrid();
        else this.play.requestFocus();
    }

    /** Von unten (Mini-Player) zurück: Raster, sonst das Suchfeld. */
    private void focusGridOrSearch() {
        if (this.grid != null && this.grid.nearestSelectable(this.tvCursor, this.rows) >= 0) focusGrid();
        else this.search.requestFocus();
    }

    /** Erste Zeile des Rasters, Pfeil hoch: Update-Hinweis (falls sichtbar), sonst die Suche. */
    private void focusAboveGrid() {
        if (this.updateBar.getVisibility() == View.VISIBLE) this.updateGo.requestFocus();
        else this.search.requestFocus();
    }

    private void moveCursor(int key) {
        if (this.grid == null) return;
        int target;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                target = this.grid.left(this.tvCursor);
                if (target == TvGrid.EXIT) { activeTab().requestFocus(); return; }
                setCursor(target, true);
                return;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                target = this.grid.right(this.tvCursor);
                if (target == TvGrid.EXIT) { this.play.requestFocus(); return; }
                setCursor(target, true);
                return;
            case KeyEvent.KEYCODE_DPAD_UP:
                target = this.grid.up(this.tvCursor, this.tvCol);
                if (target == TvGrid.EXIT) { focusAboveGrid(); return; }
                setCursor(target, false);
                return;
            default:
                target = this.grid.down(this.tvCursor, this.tvCol);
                if (target == TvGrid.EXIT) { this.play.requestFocus(); return; }
                setCursor(target, false);
        }
    }

    private void setCursor(int item, boolean resetColumn) {
        if (this.grid == null || item < 0 || item >= this.rows.size()) return;
        this.tvCursor = item;
        if (resetColumn) this.tvCol = this.grid.columnOf(item);
        this.lastListPosition = item;
        scrollToCursor();
        paintSelection();
    }

    private static final int TILE_H = 154;
    private static final int TILE_GAP = 12;

    private int tileRowHeight() {
        return dp(TILE_H + TILE_GAP);
    }

    /** Hält die Zeile des Cursors (beim ersten Kachelrang eines Abschnitts samt Überschrift) sichtbar. */
    private void scrollToCursor() {
        if (this.grid == null) return;
        int row = this.grid.displayRowOf(this.tvCursor);
        if (row < 0) return;
        int top = row;
        if (row > 0 && this.grid.row(row - 1).isHeader()) top = row - 1;
        int first = this.list.getFirstVisiblePosition();
        int last = this.list.getLastVisiblePosition();
        View firstView = this.list.getChildAt(0);
        View lastView = this.list.getChildAt(this.list.getChildCount() - 1);
        int bottomLimit = this.list.getHeight() - this.list.getPaddingBottom();
        if (firstView == null || lastView == null || this.list.getHeight() <= 0) {
            this.list.setSelectionFromTop(top, 0);
        } else if (top < first || (top == first && firstView.getTop() < 0)) {
            this.list.setSelectionFromTop(top, 0);
        } else if (row > last || (row == last && lastView.getBottom() > bottomLimit)) {
            this.list.setSelectionFromTop(row, Math.max(0, bottomLimit - tileRowHeight()));
        }
    }

    private void paintSelection() {
        boolean focused = this.list.hasFocus();
        for (int i = 0; i < this.list.getChildCount(); i++) {
            View child = this.list.getChildAt(i);
            if (!(child instanceof TileRow)) continue;
            TileRow row = (TileRow) child;
            for (int k = 0; k < row.getChildCount(); k++) {
                View tile = row.getChildAt(k);
                Object tag = tile.getTag();
                tile.setSelected(focused && tag instanceof Integer && (Integer) tag == this.tvCursor);
            }
        }
    }

    /** OK: Sender starten (beim Loslassen), OK gehalten: Favorit umschalten. */
    private boolean onGridOk(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) this.okLongDone = false;
            else if (!this.okLongDone) {
                this.okLongDone = true;
                toggleFavoriteOnFocusedRow();
            }
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_UP) {
            if (!this.okLongDone && !event.isCanceled() && !this.loading) activateRow(this.tvCursor);
            this.okLongDone = false;
        }
        return true;
    }

    /** Eine Zeile Kacheln. Auswahl/Druck gehören den einzelnen Kacheln, nicht der ganzen Zeile. */
    static final class TileRow extends LinearLayout {
        TileRow(Context context) { super(context); }
        @Override public void dispatchSetSelected(boolean selected) { }
        @Override public void dispatchSetPressed(boolean pressed) { }
        @Override public void setPressed(boolean pressed) { }
    }

    private void attachFocusScale(View view, float ignoredScale) {
        // Keep the hit targets and layout stationary; the drawable supplies the focus ring.
        view.animate().cancel();
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setElevation(0f);
        view.setOnFocusChangeListener(null);
    }

    private boolean toggleFavoriteOnFocusedRow() {
        int position = selectedRowIndex();
        if (!this.loading && position >= 0 && position < this.rows.size()
                && this.rows.get(position) instanceof Station) {
            toggleFavorite((Station) this.rows.get(position));
            return true;
        }
        return false;
    }

    private void toggleFavorite(Station station) {
        boolean now = !this.favorites.has(station.id);
        this.favorites.toggle(station);
        Toast.makeText(this, now ? "Zu Favoriten" : "Favorit entfernt", Toast.LENGTH_SHORT).show();
        if (this.tab.equals("favorites") && this.detailCode.isEmpty()) {
            showFavorites();
        } else if (this.adapter != null) {
            this.adapter.notifyDataSetChanged();
        }
    }

    private void activateRow(int position) {
        if (this.loading || position < 0 || position >= this.rows.size()) {
            return;
        }
        Object obj = this.rows.get(position);
        if (obj instanceof Station) {
            playStation((Station) obj);
        } else if (obj instanceof NamedCount) {
            NamedCount namedCount = (NamedCount) obj;
            if ("languages".equals(categoryTab())) {
                openLanguage(namedCount);
            } else if ("genres".equals(categoryTab())) {
                openGenre(namedCount);
            } else {
                openCountry(namedCount);
            }
        }
    }

    private void selectTab(String str) {
        this.tab = str;
        this.detailCode = "";
        this.detailTitle = "";
        this.searchQuery = "";
        this.searchScope = SCOPE_STATIONS;
        for (int i = 0; i < this.tabViews.length; i++) {
            boolean equals = TABS[i].equals(str);
            if (this.theme != null) {
                paintTab(this.tabViews[i], equals);
            } else {
                this.tabViews[i].setBackgroundResource(equals ? R.drawable.bg_tab_on : R.drawable.bg_tab_focus);
                this.tabViews[i].setTextColor(getColor(equals ? R.color.ink : R.color.paper));
            }
        }
        if ("favorites".equals(str)) {
            showFavorites();
        } else if ("discover".equals(str)) {
            loadDiscover();
        } else if ("countries".equals(str)) {
            loadCountries();
        } else if ("languages".equals(str)) {
            loadLanguages();
        } else if ("genres".equals(str)) {
            loadGenres();
        }
        updateDiscoverHeader();
    }

    private void loadDiscover() {
        loadRows("discover", "Keine Sender gefunden", false, () -> {
            List<Object> result = buildPersonal(ListenHistory.get(this));
            result.add("TECHNO4EVER");
            result.addAll(Featured.techno4ever());
            result.add("Beliebt in Deutschland");
            result.addAll(RadioApi.search(null, "DE", null, null, 20));
            result.add("Weltweit");
            result.addAll(RadioApi.search(null, null, null, null, 30));
            return result;
        });
    }

    private int beginContent(String key) {
        if (this.contentTask != null) this.contentTask.cancel(true);
        if (!this.loading && !this.contentKey.isEmpty()) {
            positions.put(this.contentKey, new ContentPosition(this.list.onSaveInstanceState(), this.lastListPosition));
        }
        this.contentKey = key;
        ContentPosition saved = this.positions.get(key);
        this.lastListPosition = saved == null ? 0 : saved.selected;
        this.loading = true;
        this.rows.clear();
        this.tvCursor = this.lastListPosition;
        rowsChanged();
        setBusy(true);
        return ++this.contentRequest;
    }

    void loadRows(String key, String emptyMessage, boolean focusResult, RowLoader loader) {
        final View focusOwner = getCurrentFocus();
        final int request = beginContent(key);
        this.contentTask = this.io.submit(() -> {
            try {
                List<Object> result = loader.load();
                this.ui.post(() -> {
                    if (request != this.contentRequest || isDestroyed()) return;
                    this.rows.addAll(result);
                    done(emptyMessage);
                    if (this.television && focusResult && getCurrentFocus() == focusOwner) {
                        if (enabledPosition(0, 1) >= 0) focusList(); else activeTab().requestFocus();
                    }
                });
            } catch (Exception error) {
                this.ui.post(() -> {
                    if (request == this.contentRequest && !isDestroyed()) fail(error);
                });
            }
        });
    }

    private List<Object> buildPersonal(ListenHistory listenHistory) {
        ArrayList arrayList = new ArrayList();
        List<Station> pVar = listenHistory.top(6);
        if (pVar.isEmpty()) {
            return arrayList;
        }
        Set<String> knownIds = listenHistory.knownIds();
        arrayList.add("Oft gehört");
        arrayList.addAll(pVar);
        String str = listenHistory.topCountry();
        String str2 = listenHistory.topCountryName();
        String str3 = listenHistory.topTag();
        String str4 = listenHistory.topLanguage();
        if (str != null) {
            try {
                List<Station> takeNew = takeNew(RadioApi.search(null, str, null, null, 18), knownIds, 8);
                if (!takeNew.isEmpty()) {
                    StringBuilder sb = new StringBuilder("Weil du ");
                    if (str2 != null) {
                        str = str2;
                    }
                    arrayList.add(sb.append(str).append(" hörst").toString());
                    arrayList.addAll(takeNew);
                }
            } catch (Exception unused) {
            }
        }
        if (str3 != null) {
            try {
                List<Station> takeNew2 = takeNew(RadioApi.search(null, null, null, str3, 16), knownIds, 6);
                if (!takeNew2.isEmpty()) {
                    arrayList.add("Weil du " + (str3.substring(0, 1).toUpperCase() + str3.substring(1)) + " hörst");
                    arrayList.addAll(takeNew2);
                }
            } catch (Exception unused) {
            }
        } else if (str4 != null) {
            try {
                List<Station> takeNew3 = takeNew(RadioApi.search(null, null, str4, null, 16), knownIds, 6);
                if (!takeNew3.isEmpty()) {
                    arrayList.add("Auf " + (str4.substring(0, 1).toUpperCase() + str4.substring(1)));
                    arrayList.addAll(takeNew3);
                }
            } catch (Exception unused) {
            }
        }
        return arrayList;
    }

    private List<Station> takeNew(List<Station> list, Set<String> set, int i) {
        ArrayList arrayList = new ArrayList();
        if (list == null) {
            return arrayList;
        }
        for (Station station : list) {
            if (station != null && station.id != null && set.add(station.id)) {
                arrayList.add(station);
                if (arrayList.size() >= i) {
                    break;
                }
            }
        }
        return arrayList;
    }

    private void loadCountries() {
        loadRows("countries", "Keine Länder gefunden", false, () -> new ArrayList<Object>(RadioApi.countries()));
    }

    private void loadLanguages() {
        loadRows("languages", "Keine Sprachen gefunden", false, () -> new ArrayList<Object>(RadioApi.languages()));
    }

    private void loadGenres() {
        loadRows("genres", "Keine Genres gefunden", false, () -> new ArrayList<Object>(RadioApi.tags()));
    }

    public void showFavorites() {
        boolean hadListFocus = this.list.hasFocus();
        beginContent("favorites");
        this.rows.addAll(this.favorites.all());
        done(this.television ? "Noch keine Favoriten. Bei einem Sender OK gedrückt halten oder die Menü-Taste drücken."
                : "Noch keine Favoriten — tippe den Stern bei einem Sender.");
        if (this.television && hadListFocus) {
            if (enabledPosition(0, 1) >= 0) focusList(); else activeTab().requestFocus();
        }
    }

    private void runSearch(final String query) {
        this.tab = "discover";
        this.detailCode = "";
        this.detailTitle = "";
        this.searchQuery = query;
        for (int i = 0; i < this.tabViews.length; i++) paintTab(this.tabViews[i], TABS[i].equals(this.tab));
        updateDiscoverHeader();
        if (!this.television && SCOPE_GENRES.equals(this.searchScope)) {
            loadRows("search:genres:" + query, "Kein Genre gefunden für „" + query + "“", true,
                    () -> new ArrayList<Object>(RadioApi.tagsMatching(query)));
            return;
        }
        if (!this.television && SCOPE_COUNTRIES.equals(this.searchScope)) {
            loadRows("search:countries:" + query, "Kein Land gefunden für „" + query + "“", true,
                    () -> new ArrayList<Object>(RadioApi.countriesMatching(query)));
            return;
        }
        loadRows("search:" + query, "Nichts gefunden für „" + query + "“", true, () -> {
            List<Object> found = new ArrayList<>();
            if (Featured.matchesSearch(query)) found.addAll(Featured.techno4ever());
            found.addAll(RadioApi.search(query, null, null, null, 50));
            List<Object> result = new ArrayList<>();
            result.add(resultsHeading(found.size()));
            result.addAll(found);
            return result;
        });
    }

    private static String resultsHeading(int count) {
        return "Ergebnisse (" + count + (count >= 50 ? "+" : "") + ")";
    }

    public void openCountry(final NamedCount country) {
        this.searchQuery = "";
        this.detailCode = country.code;
        this.detailTitle = country.name;
        updateDiscoverHeader();
        loadRows("country:" + country.code, "Keine Sender", true, () -> {
            List<Object> result = new ArrayList<>();
            result.add(country.name);
            result.addAll(RadioApi.search(null, country.code, null, null, 60));
            return result;
        });
    }

    public void openLanguage(final NamedCount language) {
        this.searchQuery = "";
        this.detailCode = language.name;
        this.detailTitle = language.name;
        updateDiscoverHeader();
        loadRows("language:" + language.name, "Keine Sender", true, () -> {
            List<Object> result = new ArrayList<>();
            result.add(language.name);
            result.addAll(RadioApi.search(null, null, language.name, null, 60));
            return result;
        });
    }

    public void openGenre(final NamedCount genre) {
        this.searchQuery = "";
        this.detailCode = genre.code;
        this.detailTitle = genre.name;
        updateDiscoverHeader();
        loadRows("genre:" + genre.code, "Keine Sender in diesem Genre", true, () -> {
            List<Object> result = new ArrayList<>();
            result.add(genre.name);
            result.addAll(RadioApi.search(null, null, null, genre.code, 60));
            return result;
        });
    }

    public void playStation(final Station station) {
        maybeAskNotificationPermission();
        // Play in the list + mini-player; full PlayerActivity only on deliberate open.
        startPlayback(station, false);
    }

    private void startPlayback(final Station station, final boolean openPlayer) {
        PlayQueue.setFromRows(this.rows, station);
        final int request = ++this.playbackRequest;
        Prefs.saveLast(this, station);
        Toast.makeText(this, "Verbindet " + station.name, Toast.LENGTH_SHORT).show();
        this.io.execute(() -> {
            String url = RadioApi.resolve(station.id, station.url);
            this.ui.post(() -> {
                if (request != this.playbackRequest || isDestroyed()) return;
                PlayerService.play(this, station, url);
                if (openPlayer) openPlayerScreen();
            });
        });
    }

    private boolean notificationPermissionAsked;

    /**
     * Android 13+: Erlaubnis für die Wiedergabe-Benachrichtigung erst fragen, wenn der Nutzer
     * selbst einen Sender startet – nicht beim App-Start. Auf dem Fernseher nie fragen.
     */
    private void maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || this.television || this.notificationPermissionAsked) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        this.notificationPermissionAsked = true;
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    void openPlayerScreen() {
        startActivity(new Intent(this, PlayerActivity.class));
    }

    private void setBusy(boolean z) {
        this.busy.setVisibility(z ? View.VISIBLE : View.GONE);
        if (z) {
            this.empty.setVisibility(View.GONE);
        }
    }

    private void done(String str) {
        setBusy(false);
        this.loading = false;
        rowsChanged();
        ContentPosition saved = this.positions.get(this.contentKey);
        if (saved != null) this.list.onRestoreInstanceState(saved.state);
        boolean z = true;
        if (!this.rows.isEmpty() && (this.rows.size() != 1 || !(this.rows.get(0) instanceof String))) {
            z = false;
        }
        this.empty.setText(str);
        this.empty.setVisibility(z ? View.VISIBLE : View.GONE);

    }
    public void fail(Exception exc) {
        this.loading = false;
        setBusy(false);
        this.rows.clear();
        rowsChanged();
        this.empty.setText("Verzeichnis nicht erreichbar. Prüfe deine Verbindung.");
        this.empty.setVisibility(View.VISIBLE);
        if (this.television && this.list.hasFocus()) activeTab().requestFocus();
    }

    private void applyTheme() {
        this.theme = Theme.current(this);
        findViewById(R.id.root).setBackgroundColor(this.theme.bg);
        SystemBars.style(getWindow(), this.theme.bg, this.theme.light);
        TextView brand = (TextView) findViewById(R.id.brand);
        brand.setTextColor(this.theme.fg);
        brand.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        this.brandWelt.setTextColor(this.theme.accent);
        this.brandWelt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        this.search.setBackground(focusableRound(this.theme.surface, brighten(this.theme.surface, 0.18f),
                this.theme.accent, this.density * 22.0f, 3));
        this.search.setTextColor(this.theme.fg);
        this.search.setHintTextColor(this.theme.muted);
        this.settingsBtn.setColorFilter(this.theme.fg);
        this.settingsBtn.setBackground(focusableOval(Color.TRANSPARENT, this.theme.accent, this.theme.chip));
        if (this.settingsLabel != null) this.settingsLabel.setTextColor(this.theme.fg);
        findViewById(R.id.tv_rail).setBackgroundColor(this.theme.surface);
        this.empty.setTextColor(this.theme.muted);
        ((TextView) findViewById(R.id.tv_help)).setTextColor(this.theme.muted);
        if (this.television) {
            // Der Fokusrand wird von den Kacheln selbst gemalt, nicht vom ListView-Selector.
            this.list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        }
        GradientDrawable playerBg = new GradientDrawable();
        playerBg.setColor(this.theme.surface);
        playerBg.setCornerRadius(this.density * 22f);
        findViewById(R.id.player).setBackground(playerBg);
        this.nowTitle.setTextColor(this.theme.fg);
        this.nowMeta.setTextColor(this.theme.muted);
        if (this.television) {
            this.nowInfo.setBackground(focusableRound(Color.TRANSPARENT, tvCardFocus(),
                    this.theme.fg, dp(14), 4));
        }
        this.play.setBackground(focusableOval(this.theme.accent, this.theme.fg, this.theme.accent));
        this.play.setColorFilter(this.theme.onAccent);
        this.continueLabel.setTextColor(this.theme.muted);
        this.genreLabel.setTextColor(this.theme.muted);
        this.continueTitle.setTextColor(this.theme.fg);
        this.continueMeta.setTextColor(this.theme.muted);
        this.continueTrack.setTextColor(this.theme.accent);
        this.continueCard.setBackground(heroBackground());
        this.continueLabel.setTextColor(this.theme.accent);
        this.genreAll.setTextColor(this.theme.accent);
        this.bottomNav.setBackgroundColor(this.theme.line);
        if (!this.television) findViewById(R.id.tabs).setBackgroundColor(this.theme.bg);
        paintSearchChips();
        this.continuePlay.setBackground(focusableOval(this.theme.accent, this.theme.fg, this.theme.accent));
        this.continuePlay.setColorFilter(this.theme.onAccent);
        paintGenreTiles();
        this.list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        this.list.setDividerHeight(0);
        for (int i = 0; i < this.tabViews.length; i++) {
            paintTab(this.tabViews[i], TABS[i].equals(this.tab));
        }
        LinearLayout linearLayout = this.updateBar;
        if (linearLayout != null) {
            linearLayout.setBackground(focusableRound(this.theme.accent, brighten(this.theme.accent, 0.15f),
                    Color.WHITE, 0f, 3));
            this.updateText.setTextColor(this.theme.onAccent);
            this.updateGo.setTextColor(this.theme.onAccent);
            this.updateGo.setBackground(focusableRound(Color.argb(40, 255, 255, 255),
                    Color.argb(90, 255, 255, 255), Color.WHITE, this.density * 8.0f, 3));
        }
        roundClip(this.nowArt);
        if (this.television) applyTvTheme();
    }

    // ---- TV-Farben: echtes Schwarz, getönte Karten, kräftiger Fokus ---------------------------

    private int mutedColor() {
        if (this.television && this.theme != null) return tvMeta();
        return this.theme != null ? this.theme.muted : getColor(R.color.muted);
    }

    private Theme tvTheme() {
        return this.theme != null ? this.theme : Theme.current(this);
    }

    private int tvBg() {
        Theme t = tvTheme();
        return t.light ? t.bg : Color.BLACK;
    }

    private int tvRail() {
        Theme t = tvTheme();
        return t.light ? t.surface : blend(Color.BLACK, t.accent, 0.10f);
    }

    private int tvCard() {
        Theme t = tvTheme();
        return t.light ? t.surface : blend(Color.BLACK, t.accent, 0.16f);
    }

    private int tvCardFocus() {
        Theme t = tvTheme();
        return t.light ? blend(t.surface, t.accent, 0.35f) : blend(Color.BLACK, t.accent, 0.40f);
    }

    private int tvMeta() {
        Theme t = tvTheme();
        return t.light ? t.muted : blend(t.fg, t.accent, 0.30f);
    }

    private void applyTvTheme() {
        Theme t = tvTheme();
        findViewById(R.id.root).setBackgroundColor(tvBg());
        SystemBars.style(getWindow(), tvBg(), t.light);
        findViewById(R.id.tv_rail).setBackgroundColor(tvRail());
        this.search.setBackground(focusableRound(tvCard(), tvCardFocus(), t.fg, dp(28), 4));
        this.search.setHintTextColor(tvMeta());
        GradientDrawable playerBg = new GradientDrawable();
        playerBg.setColor(tvCard());
        playerBg.setCornerRadius(dp(22));
        findViewById(R.id.player).setBackground(playerBg);
        this.nowMeta.setTextColor(tvMeta());
        this.empty.setTextColor(tvMeta());
        this.empty.setTextSize(22);
        this.play.setBackground(focusableOval(t.accent, t.fg, t.accent));
        if (this.settingsLabel != null) this.settingsLabel.setTextColor(t.fg);
        this.settingsBtn.setBackground(focusableOval(Color.TRANSPARENT, t.fg, tvCardFocus()));
        for (int i = 0; i < this.tabViews.length; i++) paintTab(this.tabViews[i], TABS[i].equals(this.tab));
    }

    private Drawable tvTileDrawable() {
        Theme t = tvTheme();
        float radius = dp(18);
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(tvCard());
        normal.setCornerRadius(radius);
        GradientDrawable playing = new GradientDrawable();
        playing.setColor(tvCard());
        playing.setCornerRadius(radius);
        playing.setStroke(dp(3), t.accent);
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(tvCardFocus());
        focused.setCornerRadius(radius);
        focused.setStroke(dp(5), t.fg);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected}, focused);
        states.addState(new int[]{android.R.attr.state_activated}, playing);
        states.addState(new int[]{}, normal);
        return states;
    }

    private FrameLayout newTile() {
        FrameLayout tile = new FrameLayout(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(8), dp(12), dp(8), dp(6));
        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setContentDescription(null);
        box.addView(art, new LinearLayout.LayoutParams(dp(80), dp(80)));
        TextView title = new TextView(this);
        title.setTextSize(19);
        title.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = dp(8);
        box.addView(title, titleLp);
        TextView meta = new TextView(this);
        meta.setTextSize(14);
        meta.setSingleLine(true);
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        meta.setGravity(Gravity.CENTER);
        box.addView(meta, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tile.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageView star = new ImageView(this);
        FrameLayout.LayoutParams starLp = new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP | Gravity.END);
        starLp.setMargins(0, dp(8), dp(8), 0);
        tile.addView(star, starLp);
        tile.setFocusable(false);
        return tile;
    }

    private TileRow newTileRow() {
        TileRow row = new TileRow(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, 0, dp(TILE_GAP));
        row.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tileRowHeight()));
        for (int k = 0; k < this.tvColumns; k++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(TILE_H), 1f);
            lp.setMarginStart(k == 0 ? 0 : dp(TILE_GAP + 4));
            row.addView(newTile(), lp);
        }
        return row;
    }

    View tvRowView(int position, View convertView) {
        TvGrid.Row r = this.grid.row(position);
        Theme t = tvTheme();
        if (r.isHeader()) {
            TextView h = convertView instanceof TextView ? (TextView) convertView : new TextView(this);
            h.setText(((String) this.rows.get(r.header)).toUpperCase(Locale.GERMANY));
            h.setTextColor(t.accent);
            h.setTextSize(18);
            h.setLetterSpacing(0.08f);
            h.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
            h.setPadding(dp(4), dp(6), 0, dp(10));
            h.setFocusable(false);
            h.setClickable(false);
            return h;
        }
        TileRow row = convertView instanceof TileRow && ((TileRow) convertView).getChildCount() == this.tvColumns
                ? (TileRow) convertView : newTileRow();
        boolean focused = this.list.hasFocus();
        for (int k = 0; k < this.tvColumns; k++) {
            FrameLayout tile = (FrameLayout) row.getChildAt(k);
            if (k < r.count) {
                tile.setVisibility(View.VISIBLE);
                bindTile(tile, r.start + k, focused);
            } else {
                tile.setVisibility(View.INVISIBLE);
                tile.setTag(null);
                tile.setOnClickListener(null);
                tile.setOnLongClickListener(null);
                tile.setClickable(false);
            }
        }
        return row;
    }

    private void bindTile(FrameLayout tile, final int index, boolean focused) {
        Object obj = this.rows.get(index);
        Theme t = tvTheme();
        LinearLayout box = (LinearLayout) tile.getChildAt(0);
        ImageView art = (ImageView) box.getChildAt(0);
        TextView title = (TextView) box.getChildAt(1);
        TextView meta = (TextView) box.getChildAt(2);
        ImageView star = (ImageView) tile.getChildAt(1);
        boolean playing = false;
        boolean flag = false;
        boolean favorite = false;
        LinearLayout.LayoutParams artLp = (LinearLayout.LayoutParams) art.getLayoutParams();
        if (obj instanceof Station) {
            Station station = (Station) obj;
            playing = PlayerService.current != null && station.id != null
                    && station.id.equals(PlayerService.current.id);
            favorite = this.favorites.has(station.id);
            title.setText(station.name);
            meta.setText(station.country == null || station.country.isEmpty() ? station.meta() : station.country);
            ArtLoader.bind(art, station.favicon, station.name, t);
            tile.setOnLongClickListener(v -> { toggleFavorite(station); return true; });
        } else if (obj instanceof NamedCount) {
            NamedCount named = (NamedCount) obj;
            flag = categoryTab().equals("countries") && named.code.length() == 2;
            title.setText(named.name);
            meta.setText(named.count + " Sender");
            ArtLoader.bind(art, flag ? "https://flagcdn.com/160x120/" + named.code.toLowerCase() + ".png" : "",
                    named.name, t);
            tile.setOnLongClickListener(null);
        }
        artLp.height = dp(flag ? 60 : 80);
        artLp.topMargin = flag ? dp(10) : 0;
        art.setLayoutParams(artLp);
        art.setScaleType(flag ? ImageView.ScaleType.FIT_XY : ImageView.ScaleType.CENTER_CROP);
        roundClip(art, dp(flag ? 8 : 14));
        title.setTextColor(playing ? t.accent : t.fg);
        meta.setTextColor(tvMeta());
        star.setImageResource(R.drawable.ic_star);
        star.setColorFilter(t.accent);
        star.setVisibility(favorite ? View.VISIBLE : View.GONE);
        tile.setBackground(tvTileDrawable());
        tile.setActivated(playing);
        tile.setSelected(focused && index == this.tvCursor);
        tile.setTag(index);
        tile.setOnClickListener(v -> {
            setCursor(index, true);
            activateRow(index);
        });
        tile.setFocusable(false);
    }

    private void paintTab(TextView tab, boolean selected) {
        if (this.television) {
            paintRailTab(tab, selected);
            return;
        }
        int index = tabIndex(tab);
        int color = selected ? this.theme.accent : this.theme.muted;
        int fill = selected ? Color.argb(40, Color.red(this.theme.accent), Color.green(this.theme.accent),
                Color.blue(this.theme.accent)) : Color.TRANSPARENT;
        tab.setBackground(focusableRound(fill, brighten(this.theme.surface, 0.25f),
                this.theme.accent, this.density * 14.0f, 2));
        tab.setTextColor(color);
        tab.setTypeface(Typeface.SANS_SERIF, selected ? Typeface.BOLD : Typeface.NORMAL);
        Drawable icon = getDrawable(TAB_ICONS[index]);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(color);
            int size = dp(22);
            icon.setBounds(0, 0, size, size);
            tab.setCompoundDrawables(null, icon, null, null);
        }
    }

    private void paintRailTab(TextView tab, boolean selected) {
        int fill = selected ? blend(tvRail(), this.theme.accent, 0.20f) : Color.TRANSPARENT;
        tab.setBackground(focusableRound(fill, tvCardFocus(), this.theme.fg, dp(14), 3));
        tab.setTextColor(selected ? this.theme.accent : this.theme.fg);
        tab.setTypeface(Typeface.SANS_SERIF, selected ? Typeface.BOLD : Typeface.NORMAL);
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(selected ? this.theme.accent : Color.TRANSPARENT);
        int w = dp(4);
        int h = dp(26);
        bar.setSize(w, h);
        bar.setBounds(0, 0, w, h);
        tab.setCompoundDrawablesRelative(bar, null, null, null);
        tab.setCompoundDrawablePadding(dp(10));
    }

    private void paintGenreTiles() {
        if (this.theme == null) return;
        for (int i = 0; i < this.genreTiles.size(); i++) {
            TextView tile = this.genreTiles.get(i);
            int[] colors = GENRE_GRADIENTS[i % GENRE_GRADIENTS.length];
            tile.setTextColor(Color.WHITE);
            tile.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
            tile.setBackground(gradientRound(colors, this.theme.accent, this.density * 16f, 3));
            Drawable icon = getDrawable(R.drawable.ic_note);
            if (icon == null) continue;
            icon = icon.mutate();
            icon.setTint(Color.WHITE);
            int size = dp(22);
            icon.setBounds(0, 0, size, size);
            tile.setCompoundDrawables(null, icon, null, null);
        }
    }

    void checkForUpdate(final boolean z) {
        long j = getSharedPreferences("welle", 0).getLong("update_checked", 0L);
        if (z || System.currentTimeMillis() - j >= 1800000) {
            this.io.execute(new Runnable() {
                @Override
                public final void run() {
                    MainActivity.this.fetchUpdate(z);
                }
            });
        }
    }

    public void fetchUpdate(final boolean z) {
        final UpdateChecker.Info fetch = UpdateChecker.fetch(this);
        getSharedPreferences("welle", 0).edit().putLong("update_checked", System.currentTimeMillis()).apply();
        final int installedCode = UpdateChecker.installedCode(this);
        this.ui.post(new Runnable() {
            @Override
            public final void run() {
                MainActivity.this.showUpdate(fetch, installedCode, z);
            }
        });
    }

    public void showUpdate(UpdateChecker.Info info, int i, boolean z) {
        if (isDestroyed()) return;
        if (info == null || info.versionCode <= i || info.url.isEmpty()) {
            LinearLayout linearLayout = this.updateBar;
            if (linearLayout != null) {
                if (this.television && linearLayout.hasFocus()) activeTab().requestFocus();
                linearLayout.setVisibility(View.GONE);
            }
            if (z) {
                Toast.makeText(this, "Du hast die neueste Version.", Toast.LENGTH_SHORT).show();
                return;
            }
            return;
        }
        this.updateUrl = info.url;
        String hint = Prefs.isTelevision(this) ? " — OK: Jetzt laden" : " — tippen: Jetzt laden";
        this.updateText.setText("Neue Version" + (info.versionName.isEmpty() ? "" : " " + info.versionName) + hint);
        this.updateBar.setVisibility(View.VISIBLE);
        this.updateBar.setFocusable(true);
        this.updateBar.setClickable(true);
        this.updateGo.setFocusable(true);
        this.updateGo.setClickable(true);
        this.updateBar.setFocusable(!this.television);
    }

    private int dp(int i) {
        return Math.round(i * this.density);
    }

    public void styleCover(ImageView imageView, boolean z) {
        if (imageView == null) {
            return;
        }
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) imageView.getLayoutParams();
        if (z) {
            layoutParams.width = dp(58);
            layoutParams.height = dp(40);
            imageView.setScaleType(ImageView.ScaleType.FIT_XY);
            Theme theme = this.theme;
            if (theme != null) {
                imageView.setBackground(theme.roundColor(theme.line, dp(5)));
            }
            roundClip(imageView, dp(5));
        } else {
            layoutParams.width = dp(52);
            layoutParams.height = dp(52);
            imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            imageView.setBackground(null);
            roundClip(imageView, this.density * 12.0f);
        }
        imageView.setLayoutParams(layoutParams);
    }


    private StateListDrawable focusableOval(int fill, int focusedStroke) {
        return focusableOval(fill, focusedStroke, brighten(fill, 0.2f));
    }

    private StateListDrawable focusableOval(int fill, int focusedStroke, int focusedFill) {
        GradientDrawable normal = new GradientDrawable();
        normal.setShape(GradientDrawable.OVAL);
        normal.setColor(fill);
        GradientDrawable focused = new GradientDrawable();
        focused.setShape(GradientDrawable.OVAL);
        focused.setColor(focusedFill);
        focused.setStroke(dp(4), focusedStroke);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{android.R.attr.state_pressed}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    private StateListDrawable gradientRound(int[] colors, int stroke, float radius, int strokeDp) {
        GradientDrawable normal = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        normal.setCornerRadius(radius);
        GradientDrawable focused = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        focused.setCornerRadius(radius);
        focused.setStroke(dp(strokeDp), stroke);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{android.R.attr.state_pressed}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    private int blend(int from, int to, float amount) {
        return Color.rgb(
                Math.round(Color.red(from) * (1 - amount) + Color.red(to) * amount),
                Math.round(Color.green(from) * (1 - amount) + Color.green(to) * amount),
                Math.round(Color.blue(from) * (1 - amount) + Color.blue(to) * amount));
    }

    private StateListDrawable heroBackground() {
        int[] colors = {blend(this.theme.surface, this.theme.accent, 0.30f), this.theme.surface};
        return gradientRound(colors, this.theme.accent, this.density * 22f, 3);
    }

    private StateListDrawable focusableRound(int fill, int focusedFill, int stroke, float radius, int strokeDp) {
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(fill);
        normal.setCornerRadius(radius);
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(focusedFill);
        focused.setCornerRadius(radius);
        focused.setStroke(dp(strokeDp), stroke);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{android.R.attr.state_pressed}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    private StateListDrawable rowFocusDrawable(boolean playing) {
        int accent = this.theme != null ? this.theme.accent : Color.parseColor("#E8C27A");
        int surface = this.theme != null ? this.theme.surface : Color.parseColor("#141418");
        GradientDrawable focusedPlaying = new GradientDrawable();
        focusedPlaying.setColor(brighten(surface, 0.28f));
        focusedPlaying.setCornerRadius(this.density * 10f);
        focusedPlaying.setStroke(dp(4), accent);
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(brighten(surface, 0.35f));
        focused.setCornerRadius(this.density * 10f);
        focused.setStroke(dp(4), accent);
        GradientDrawable selected = new GradientDrawable();
        selected.setColor(brighten(surface, 0.12f));
        selected.setCornerRadius(this.density * 10f);
        selected.setStroke(dp(2), accent);
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(Color.TRANSPARENT);
        normal.setCornerRadius(this.density * 10f);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_activated}, focusedPlaying);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{android.R.attr.state_pressed}, focused);
        states.addState(new int[]{android.R.attr.state_activated}, selected);
        states.addState(new int[]{}, normal);
        return states;
    }

    private int brighten(int color, float amount) {
        int target = this.theme == null ? Color.WHITE : this.theme.fg;
        float blend = Math.min(0.12f, amount);
        return Color.rgb(
                Math.round(Color.red(color) * (1 - blend) + Color.red(target) * blend),
                Math.round(Color.green(color) * (1 - blend) + Color.green(target) * blend),
                Math.round(Color.blue(color) * (1 - blend) + Color.blue(target) * blend));
    }

    private void roundClip(ImageView imageView) {
        roundClip(imageView, this.density * 12.0f);
    }

    private void roundClip(ImageView imageView, final float f) {
        if (imageView == null) {
            return;
        }
        imageView.setClipToOutline(true);
        imageView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
        public void getOutline(View view, Outline outline) {
                int width = view.getWidth();
                int height = view.getHeight();
                if (width <= 0 || height <= 0) {
                    outline.setRoundRect(0, 0, 1, 1, f);
                } else {
                    outline.setRoundRect(0, 0, width, height, f);
                }
            }
        });
        imageView.invalidateOutline();
    }

    public void refreshPlayer() {
        Station station = PlayerService.current;
        int i = android.R.drawable.ic_media_play;
        if (station == null) {
            // TV: der zuletzt gehörte Sender steht im Mini-Player, Play startet ihn.
            Station last = this.television ? Prefs.last(this) : null;
            this.nowTitle.setText(last != null ? last.name : "Kein Sender");
            this.nowMeta.setText(last != null ? "Zuletzt gehört · Play startet ihn" : "Wähle einen Sender zum Hören");
            this.play.setImageResource(android.R.drawable.ic_media_play);
            this.play.setContentDescription("Wiedergabe starten");
            ImageView imageView = this.nowArt;
            Theme theme = this.theme;
            if (theme == null) {
                theme = Theme.current(this);
            }
            if (last != null) ArtLoader.bind(imageView, last.favicon, last.name, theme);
            else ArtLoader.bind(imageView, "", "R", theme);
            roundClip(this.nowArt);
            this.nowMeta.setTextColor(mutedColor());
            updateDiscoverHeader();
            return;
        }
        this.nowTitle.setText(station.name);
        if (PlayerService.buffering) {
            this.nowMeta.setText("Verbindet…");
        } else {
            String track = TrackTitle.clean(PlayerService.trackTitle);
            if (!track.isEmpty()) {
                this.nowMeta.setText(track);
            } else {
                this.nowMeta.setText((station.country == null || station.country.isEmpty()) ? "Live" : station.country);
            }
        }
        ImageButton imageButton = this.play;
        if (PlayerService.playing) {
            i = android.R.drawable.ic_media_pause;
        }
        imageButton.setImageResource(i);
        imageButton.setContentDescription(PlayerService.playing ? "Wiedergabe pausieren" : "Wiedergabe starten");
        ImageView imageView2 = this.nowArt;
        String str = station.favicon;
        String str2 = station.name;
        Theme theme2 = this.theme;
        if (theme2 == null) {
            theme2 = Theme.current(this);
        }
        ArtLoader.bind(imageView2, str, str2, theme2);
        roundClip(this.nowArt);
        boolean trackShown = !PlayerService.buffering && !TrackTitle.clean(PlayerService.trackTitle).isEmpty();
        this.nowMeta.setTextColor(trackShown && this.theme != null ? this.theme.accent
                : (mutedColor()));
        updateDiscoverHeader();
    }

        class RowAdapter extends BaseAdapter {
        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public int getViewTypeCount() {
            return 3;
        }

        private RowAdapter() {
        }

        @Override
        public boolean areAllItemsEnabled() { return false; }

        @Override
        public boolean isEnabled(int position) {
            // TV: der Fokus liegt im Raster (tvCursor). Die Zeilen müssen trotzdem „auswählbar“ sein,
            // sonst ignoriert die ListView setSelectionFromTop() außerhalb des Touch-Modus (= am TV).
            return MainActivity.this.television || !(getItem(position) instanceof String);
        }

        @Override
        public int getCount() {
            if (MainActivity.this.television) {
                return MainActivity.this.grid == null ? 0 : MainActivity.this.grid.rowCount();
            }
            return MainActivity.this.rows.size();
        }

        @Override
        public Object getItem(int i) {
            if (MainActivity.this.television) return MainActivity.this.grid.row(i);
            return MainActivity.this.rows.get(i);
        }

        @Override
        public int getItemViewType(int i) {
            if (MainActivity.this.television) return MainActivity.this.grid.row(i).isHeader() ? 1 : 2;
            return MainActivity.this.rows.get(i) instanceof String ? 1 : 0;
        }

        @Override
        public View getView(int i, View view, ViewGroup viewGroup) {
            if (MainActivity.this.television) return MainActivity.this.tvRowView(i, view);
            String str;
            Object obj = MainActivity.this.rows.get(i);
            if (obj instanceof String) {
                TextView textView = view instanceof TextView ? (TextView) view : new TextView(MainActivity.this);
                textView.setText(((String) obj).toUpperCase(Locale.GERMANY));
                textView.setTextColor(MainActivity.this.theme == null ? MainActivity.this.getColor(R.color.muted) : MainActivity.this.theme.muted);
                textView.setTextSize(12f);
                textView.setLetterSpacing(0.08f);
                textView.setPadding(MainActivity.this.dp(16), MainActivity.this.dp(18), MainActivity.this.dp(16), MainActivity.this.dp(6));
                textView.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
                textView.setFocusable(false);
                textView.setClickable(false);
                textView.setEnabled(false);
                return textView;
            }
            boolean z = false;
            if (view == null || (view instanceof TextView)) {
                view = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_row, viewGroup, false);
            }
            TextView textView2 = (TextView) view.findViewById(R.id.title);
            TextView textView3 = (TextView) view.findViewById(R.id.meta);
            ImageView imageView = (ImageView) view.findViewById(R.id.cover);
            ImageButton imageButton = (ImageButton) view.findViewById(R.id.heart);
            Theme current = MainActivity.this.theme == null ? Theme.current(MainActivity.this) : MainActivity.this.theme;
            textView2.setTextColor(current.fg);
            textView3.setTextColor(current.muted);
            if (obj instanceof Station) {
                final Station station = (Station) obj;
                MainActivity.this.styleCover(imageView, false);
                textView2.setText(station.name);
                textView3.setText(station.meta());
                ArtLoader.bind(imageView, station.favicon, station.name, current);
                imageButton.setVisibility(View.VISIBLE);
                boolean has = MainActivity.this.favorites.has(station.id);
                imageButton.setImageResource(has ? R.drawable.ic_star : R.drawable.ic_star_outline);
                imageButton.setColorFilter(has ? current.accent : current.muted);
                imageButton.setFocusable(false);
                imageButton.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public final void onClick(View view2) {
                        MainActivity.RowAdapter.this.onFavoriteClick(station, view2);
                    }
                });
                view.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public final void onClick(View view2) {
                        MainActivity.RowAdapter.this.onStationClick(station, view2);
                    }
                });
                boolean playing = PlayerService.current != null
                        && station.id != null
                        && station.id.equals(PlayerService.current.id);
                view.setActivated(playing);
                view.setTag(station);
                view.setBackground(MainActivity.this.rowFocusDrawable(playing));
                ((ViewGroup) view).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                view.setFocusable(true);
                view.setFocusableInTouchMode(false);
                view.setClickable(true);
                view.setOnLongClickListener(v -> {
                    MainActivity.this.toggleFavorite(station);
                    return true;
                });
                MainActivity.this.attachFocusScale(view, 1.03f);
            } else if (obj instanceof NamedCount) {
                final NamedCount namedCount = (NamedCount) obj;
                if (MainActivity.this.categoryTab().equals("countries") && namedCount.code.length() == 2) {
                    z = true;
                }
                MainActivity.this.styleCover(imageView, z);
                textView2.setText(namedCount.name);
                textView3.setText(namedCount.count + " Sender");
                if (z) {
                    str = "https://flagcdn.com/80x60/" + namedCount.code.toLowerCase() + ".png";
                } else {
                    str = "";
                }
                ArtLoader.bind(imageView, str, namedCount.name, current);
                imageButton.setVisibility(View.GONE);
                view.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public final void onClick(View view2) {
                        MainActivity.RowAdapter.this.onCategoryClick(namedCount, view2);
                    }
                });
                view.setActivated(false);
                view.setTag(namedCount);
                view.setBackground(MainActivity.this.rowFocusDrawable(false));
                ((ViewGroup) view).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                view.setFocusable(true);
                view.setFocusableInTouchMode(false);
                view.setClickable(true);
                view.setOnLongClickListener(null);
                MainActivity.this.attachFocusScale(view, 1.03f);
            }
            if (MainActivity.this.television) {
                view.setFocusable(false);
                view.setOnClickListener(null);
                view.setOnLongClickListener(null);
                view.setClickable(false);
                view.setLongClickable(false);
                view.setOnKeyListener(null);
                imageButton.setFocusable(false);
                imageButton.setClickable(false);
            }
            return view;
        }

        public void onFavoriteClick(Station station, View view) {
            MainActivity.this.toggleFavorite(station);
        }

        public void onStationClick(Station station, View view) {
            MainActivity.this.playStation(station);
        }

        public void onCategoryClick(NamedCount namedCount, View view) {
            if (MainActivity.this.categoryTab().equals("languages")) {
                MainActivity.this.openLanguage(namedCount);
            } else if (MainActivity.this.categoryTab().equals("genres")) {
                MainActivity.this.openGenre(namedCount);
            } else {
                MainActivity.this.openCountry(namedCount);
            }
        }
    }
}
