package local.lampanative;

import static local.lampanative.Net.*;

import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class SearchScreen extends Main.Part {
    SearchScreen(Main m) {
        super(m);
    }

    final LinearLayout screen = new LinearLayout(m) {
        @Override
        public View focusSearch(View focused, int direction) {
            View next = super.focusSearch(focused, direction);
            // Down from the last results row stays there (it jumped to the key "0" under them)
            if (direction == FOCUS_DOWN && Ui.inside(focused, SearchScreen.this.results) && next != null
                && !Ui.inside(next, SearchScreen.this.results)) return focused;
            return next;
        }
    }, keys = new LinearLayout(m), results = new LinearLayout(m);
    final TextView query = m.ux.text("", 26, Color.WHITE);
    final List<ImageView> pics = new ArrayList<>();
    final Runnable soon = this::find; // 0.3 s after the last key
    String q = "", shownFor; // the query typed; the one the results are for (null: none yet)
    String inFlight; // the query asked and not answered yet: "dark" → "dark " meanwhile asks nothing more
    boolean ru = m.settings().getBoolean("search_ru", false);
    // The device's own keyboard (Fire TV's, Gboard) instead of the keys here: its field stands in the query's place
    boolean ime = m.settings().getBoolean("search_ime", false);
    final EditText input = new EditText(m);
    LinearLayout actions;
    TextView switchKey;

    void show() {
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(0, m.hero.headH(), 0, 0); // under the head bar
        screen.setBackground(m.hero.ground());
        m.hero.head(screen, "Search");
        LinearLayout body = new LinearLayout(m);
        body.setPadding(m.dp(40), m.dp(16), 0, 0);
        screen.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout left = new LinearLayout(m);
        left.setOrientation(LinearLayout.VERTICAL);
        query.setPadding(m.dp(22), 0, m.dp(22), 0); // the reference's field is bare text, no box
        query.setGravity(Gravity.CENTER_VERTICAL);
        query.setSingleLine();
        query.setEllipsize(TextUtils.TruncateAt.START); // a long query keeps its end in view
        left.addView(query, m.dp(336), m.dp(56)); // the keyboard's width: the results don't move as it grows
        input.setSingleLine();
        input.setTextSize(22);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xff9a9a9a);
        input.setHint(Lang.t("Enter text…"));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(Search.MAX)});
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                if (ime && !e.toString().equals(q)) set(e.toString());
            }
        });
        input.setOnEditorActionListener((v, action, ev) -> { // Search on the device's keyboard: on to the results
            hideIme();
            if (!results.requestFocus()) switchKey.requestFocus();
            return true;
        });
        input.setOnClickListener(v -> showIme()); // OK on the field brings the keyboard back
        left.addView(input, m.dp(336), m.dp(56));
        keys.setOrientation(LinearLayout.VERTICAL);
        left.addView(keys);
        layout();
        actions = new LinearLayout(m);
        actions.addView(m.ux.key("Space", 2, v -> set(Search.type(q, " "))));
        String cyr = Lang.en() ? "RU" : Lang.code.toUpperCase(java.util.Locale.ROOT); // the Cyrillic keys' language
        actions.addView(m.ux.key("⌫", 1, v -> set(Search.erase(q))));
        actions.addView(m.ux.key(ru ? "EN" : cyr, 1, v -> {
            ru = !ru;
            m.settings().edit().putBoolean("search_ru", ru).apply();
            ((TextView) v).setText(ru ? "EN" : cyr);
            layout();
        }));
        actions.addView(m.ux.key("Clear", 2, v -> set("")));
        left.addView(actions);
        switchKey = m.ux.key("", 6, v -> {
            ime = !ime;
            m.settings().edit().putBoolean("search_ime", ime).apply();
            mode(true);
        });
        left.addView(switchKey);
        body.addView(left);
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setPadding(m.gap, 0, m.dp(40), m.dp(36)); // 3 cards (with their gaps): 498 of 508 dp
        sv.addView(results);
        body.addView(sv, new LinearLayout.LayoutParams(0, -1, 1));
        m.pushLevel(screen, "", pics, false);
        set("");
        mode(false);
    }

    // The keys here, or the device's keyboard over its field; focus on the first key, or the field with the keyboard up
    // (switched: at once; opening the search: once the screen is laid out).
    void mode(boolean now) {
        int keysShown = ime ? View.GONE : View.VISIBLE;
        query.setVisibility(keysShown);
        keys.setVisibility(keysShown);
        actions.setVisibility(keysShown);
        input.setVisibility(ime ? View.VISIBLE : View.GONE);
        switchKey.setText(Lang.t(ime ? "On-screen keyboard" : "Device keyboard"));
        if (ime) input.setText(q);
        else hideIme();
        Runnable focus = () -> {
            if (!ime) {
                ((LinearLayout) keys.getChildAt(0)).getChildAt(0).requestFocus();
                return;
            }
            input.requestFocus();
            input.setSelection(input.length());
            showIme();
        };
        if (now) focus.run();
        else keys.post(focus);
    }

    void showIme() {
        ((InputMethodManager) m.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
    }

    void hideIme() {
        ((InputMethodManager) m.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    // The chosen language's keys as a computer keyboard has them (QWERTY, ЙЦУКЕН), each row centred; the keys share
    // the width of the 6 standard keys under them, narrower the longer the longest row.
    void layout() {
        keys.removeAllViews();
        List<String> rows = ru ? Search.cyrillic() : Search.QWERTY;
        int most = 0;
        for (String r : rows) most = Math.max(most, r.length());
        int width = m.dp(336), space = m.dp(4), w = width / most - space;
        for (String r : rows) {
            LinearLayout row = new LinearLayout(m);
            row.setGravity(Gravity.CENTER_HORIZONTAL);
            keys.addView(row, new LinearLayout.LayoutParams(width, -2));
            for (int i = 0; i < r.length(); i++) {
                String k = r.substring(i, i + 1);
                TextView key = m.ux.key(k, 1, v -> set(Search.type(q, k))); // lower case, as typed
                key.getLayoutParams().width = w;
                row.addView(key);
            }
        }
    }

    // The query changed: shown at once, searched 0.3 s after the last key (at once when cleared).
    void set(String typed) {
        q = typed;
        query.setText(q.isEmpty() ? Lang.t("Enter text…") : q + "▏");
        query.setTextColor(q.isEmpty() ? 0xff9a9a9a : Color.WHITE);
        input.setHint(Lang.t("Enter text…"));
        m.ui.removeCallbacks(soon);
        m.ui.postDelayed(soon, q.isEmpty() ? 0 : 300);
    }

    void find() {
        String asked = q.trim();
        // not on top (left, or a film or Settings over it) when the pause ended; or the same search ("dark" →
        // "dark "): the results stay
        // ponytail: ≡ in the 0.3 s pause leaves the older results until the next key; ask again on Back if seen
        if (m.pageTop != screen || !Search.asks(asked, shownFor, inFlight)) return;
        if (asked.isEmpty()) {
            show(asked, null);
            return;
        }
        inFlight = asked;
        m.async(() -> {
            List<Home.Card> found;
            try {
                String url = Search.url(asked);
                found = Search.parse(new String(read(url), StandardCharsets.UTF_8));
            } catch (Exception e) {
                Log.w(Main.TAG, "search", e);
                found = null;
            }
            List<Home.Card> f = found;
            m.ui.post(() -> {
                if (asked.equals(inFlight)) inFlight = null;
                if (m.pageTop != screen || !asked.equals(q.trim())) return; // not on top, or typed on meanwhile
                if (f != null) {
                    show(asked, f);
                } else {
                    clear();
                    results.addView(m.ux.text("Can't search now. Try again.", 18, 0xff9a9a9a));
                }
            });
        });
    }

    // The old results go; their posters still queued are skipped (shown).
    void clear() {
        results.removeAllViews();
        pics.clear(); // garbage now, collected below
        m.shown++;
        shownFor = null;
        m.pix.collectSoon();
    }

    // The results for `asked` (rows of cards, addRow); null: nothing typed, the last searches. Focus that was on the old
    // ones goes to the first new one (or the keyboard).
    void show(String asked, List<Home.Card> found) {
        boolean focused = results.findFocus() != null;
        clear();
        shownFor = asked;
        if (found == null) {
            List<String> recent = Search.recent(m.settings().getString("searches", ""));
            if (!recent.isEmpty()) results.addView(m.ux.heading("Recent searches", 0));
            for (String r : recent) results.addView(m.ux.row(r, null, v -> set(r)));
            results.addView(m.ux.heading("Genres", recent.isEmpty() ? 0 : m.dp(24)));
            LinearLayout line = null;
            for (int i = 0; i < Search.GENRES.size(); i++) { // 3 a row: 3 keys 3 wide fill the 508 dp
                if (i % 3 == 0) results.addView(line = new LinearLayout(m));
                String g = Search.GENRES.get(i);
                line.addView(m.ux.key(g, 3, v -> m.filmPage.showGenre(g)));
            }
        } else if (found != null && found.isEmpty()) {
            results.addView(m.ux.text("Nothing found", 18, 0xff9a9a9a));
        }
        // The reference's rows: "Movies", then "Series", each a strip of Home's cards.
        if (found != null) {
            addRow("Movies", found, "movie", asked);
            addRow("Series", found, "tv", asked);
        }
        if (focused && !results.requestFocus()) keys.requestFocus(); // the first card; none: the first key
    }

    // A titled strip of the cards of one type (null: all), the way Home draws a row; nothing when it has none.
    void addRow(String title, List<Home.Card> found, String type, String asked) {
        LinearLayout line = null;
        for (Home.Card c : found) {
            if (type != null && !c.type().equals(type)) continue;
            if (line == null) line = m.ux.strip(results, m.ux.text(title, 22, Theme.text()), m.cardW + m.gap);
            ImageView poster = m.pix.picture(Main.POSTER + c.poster(), pics, 10 * m.dp);
            if (!TmdbGuard.has(c.poster())) poster.setTag(null); // no path: no request for ".../w300null"
            View card = m.cardView(c, poster, null);
            card.setOnFocusChangeListener((v, on) -> m.prefetch(c, on)); // OK shows it all at once
            card.setOnClickListener(v -> {
                m.ui.removeCallbacks(soon); // a search still pending would rebuild these under the film
                m.settings().edit().putString("searches",
                    Search.remember(m.settings().getString("searches", ""), asked)).apply(); // what was found
                m.filmPage.showFilm(c, null);
            });
            line.addView(card);
        }
    }
}
