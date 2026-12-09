package local.lampanative;

import static local.lampanative.Net.*;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.text.PrecomputedText;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The full preset's billboard (theme.js): the backdrop of the focused card, crossfaded, and over it the chip, title,
 * year/genres, ratings and overview, bottom-aligned above the rows. One for Home (Hero) and one for each section page
 * (Section), so both behave the same: focus a card, and after a rest the billboard follows.
 */
final class Billboard extends Main.Part {
    // Fast scroll waits STOP_MS before loading/swapping the billboard (theme.js focusWait).
    private static final long FAST_MS = 350, CALM_MS = 60, STOP_MS = 200, DETAIL_MS = 600; // DETAIL_MS: the rest before the full card is read

    // The backdrop: Posters and Main tell it from the posters by its class (never recycled by the window, drawn by its owner).
    static final class Back extends FixedImage {
        final Billboard owner;

        Back(Main m, Billboard owner) {
            super(m);
            this.owner = owner;
        }
    }

    ImageView picture; // full-screen backdrop: registered in the screen's picture list so the window loads/drops it
    private final ImageView under; // the backdrop going out: stays whole under `picture` until the new one is decoded
    LinearLayout box;
    private TextView chip, name, meta, rate, text;
    private Home.Card card, waiting;
    private Bitmap spare;
    private long focusedAt;
    private int cap = 3; // most overview lines the box has room for under the head bar
    // Big cards (Settings → Cards in a row) start the rows so high that only the name and the ratings fit under the
    // head bar: no chip, no year and genres, no overview
    private boolean bare;

    private final Runnable settle = () -> show(waiting);
    private final Runnable fetch = () -> { // the card still shown has rested: its overview, genres and extra ratings
        if (card != null) detail(card);
    };

    // The backdrop pictures go into host (under the rows) and into pics (the screen's picture window).
    Billboard(Main m, FrameLayout host, List<ImageView> pics) {
        super(m);
        picture = new Back(m, this);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setImageDrawable(m.empty);
        pics.add(picture);
        under = new FixedImage(m);
        under.setScaleType(ImageView.ScaleType.CENTER_CROP);
        host.addView(under, -1, -1);
        host.addView(picture, -1, -1);
    }

    // Billboard text block (pointer-events: none): bottom-aligned just above rowsTop, left-aligned with row titles.
    void addBox(FrameLayout host, int w, int rowsTop) {
        box = new LinearLayout(m);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.BOTTOM | Gravity.START);
        box.setPadding(m.dp(24), 0, 0, m.dp(18));
        box.setVisibility(View.INVISIBLE);

        chip = m.ux.text("", 10, Color.WHITE);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setLetterSpacing(0.14f);
        chip.setBackground(m.ux.shape(m.dp(4), 0x29ffffff, 0));
        chip.setPadding(m.dp(8), m.dp(3), m.dp(8), m.dp(3));
        box.addView(chip, Ui.wrap());

        name = m.ux.text("", 32, Color.WHITE);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setShadowLayer(m.dp(8), 0, m.dp(2), 0x8c000000);
        box.addView(name, below(m.dp(6)));

        meta = m.ux.text("", 14, 0x9effffff);
        meta.setTypeface(m.medium);
        meta.setSingleLine();
        meta.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(meta, below(m.dp(4)));

        rate = m.ux.text("", 14, 0xe6ffffff);
        rate.setSingleLine();
        box.addView(rate, below(m.dp(3)));

        text = m.ux.text("", 15, 0xd9ffffff);
        text.setLineSpacing(0, 1.32f);
        text.setMaxLines(3);
        text.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(text, below(m.dp(6)));

        host.addView(box, new FrameLayout.LayoutParams(w * 64 / 100, rowsTop));
        bare = rowsTop - m.hero.headH() - m.dp(42) < m.dp(120);
        if (bare) chip.setVisibility(View.GONE);

        box.addOnLayoutChangeListener((v, l, t, r, b, wl, wt, wr, wb) -> {
            int want = Math.min(cap, name.getLineCount() > 1 ? 2 : 3);
            boolean high = chip.getTop() < m.hero.headH() + m.dp(24);
            // the block grows upward: when the chip would reach the head bar's band, the overview gives a line up, all
            // of them under big cards (Cards in a row: the rows start higher), then the name its second line
            if (text.getVisibility() == View.VISIBLE && text.getMaxLines() == want && want > 0 && high) want--;
            else if (high && text.getVisibility() != View.VISIBLE && name.getMaxLines() > 1) name.setMaxLines(1);
            cap = want;
            if (want == 0) text.setVisibility(View.GONE);
            else if (text.getMaxLines() != want) text.setMaxLines(want);
        });
    }

    // The screen leaves the window (a film page covers it): the full-screen backdrops (8 MB of GPU each) go now; they
    // load again from the disk cache when it is back.
    void detached() {
        picture.animate().cancel();
        var was = picture.getDrawable();
        var old = under.getDrawable();
        picture.setImageDrawable(m.empty);
        picture.setAlpha(1f);
        under.setImageDrawable(null);
        gone(was);
        gone(old);
        m.pix.collectSoon();
    }

    // Before any card has focus: the first card of the first row, once.
    void showFirst(Home.Card c) {
        if (card == null) show(c);
    }

    boolean showing(Home.Card c) {
        return same(c, card) || same(c, waiting);
    }

    private static LinearLayout.LayoutParams below(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = top;
        return lp;
    }

    void focused(Home.Card c) {
        if (!Theme.billboard()) return;
        long now = System.currentTimeMillis();
        boolean fast = now - focusedAt < FAST_MS;
        focusedAt = now;
        m.ui.removeCallbacks(settle);
        waiting = c;
        m.ui.postDelayed(settle, fast ? STOP_MS : CALM_MS);
    }

    void show(Home.Card c) {
        if (!Theme.billboard() || c == null || same(c, card)) return;
        card = c;
        box.setVisibility(View.VISIBLE);
        chip.setText(Home.heroChip(c));
        String known = m.seasons.name(c); // TMDB's in the interface language when the badge was asked
        name.setText(known != null ? known : c.name());
        text.setMaxLines(3);
        cap = 3;
        name.setMaxLines(2);
        meta.setText(c.year());
        meta.setVisibility(c.year().isEmpty() || bare ? View.GONE : View.VISIBLE);
        paintRates(Home.heroRates(c.score(), m.extra.known(c.type(), c.id())));
        text.setText("");
        text.setVisibility(View.GONE);
        // A card saved before TMDB had its backdrop (a new title in your rows: score 0, no year) keeps none; the one
        // learnt since is drawn at once, and an unknown one is asked now, not after the rest
        String learnt = c.backdrop().isEmpty() ? LEARNT.get(Timeline.card(c)) : null;
        backdrop(learnt != null ? learnt : c.backdrop());
        m.ui.removeCallbacks(fetch);
        m.ui.postDelayed(fetch, c.backdrop().isEmpty() && learnt == null ? 0 : DETAIL_MS); // a card passed in under this rest costs no request
    }

    private void paintRates(List<Home.Rate> rates) {
        if (rates.isEmpty()) {
            rate.setText("");
            rate.setVisibility(View.GONE);
            return;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = 0; i < rates.size(); i++) {
            if (i > 0) sb.append("   ");
            Home.Rate r = rates.get(i);
            int s = sb.length();
            sb.append(r.label());
            sb.setSpan(new ForegroundColorSpan(r.color()), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(' ');
            int v = sb.length();
            sb.append(r.value());
            sb.setSpan(new StyleSpan(Typeface.BOLD), v, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        rate.setText(sb);
        rate.setVisibility(View.VISIBLE);
    }

    // The last backdrop's bitmap, not shown any more: the next one is drawn into it (software mode, 4 MB each).
    Bitmap takeSpare() {
        Bitmap b = spare;
        spare = null;
        return b;
    }

    // GPU drawing: a backdrop no view shows any more goes now (its texture too). Software keeps one as the next's `spare`.
    private void gone(android.graphics.drawable.Drawable d) {
        if (!m.soft && d != m.empty) Posters.free(d);
    }

    private void backdrop(String path) {
        if (!m.backdrops()) path = ""; // Settings → Background off: the ground, as for a film without one
        String url = path.isEmpty() ? null : Main.BACKDROP + path;
        if (url == null ? picture.getTag() == null : url.equals(picture.getTag())) return;
        picture.animate().cancel();
        // The one on screen stays until the next is decoded (never black between two). Mid-fade: what shows is mostly
        // `under` below half way, mostly `picture` above it.
        var out = picture.getDrawable(); // the backdrops that stop being shown are recycled here, not left to a GC
        var older = under.getDrawable();
        if (url != null && out != m.empty && (picture.getAlpha() >= 0.5f || older == null)) {
            under.setImageDrawable(out);
            gone(older);
        } else {
            if (url == null) {
                under.setImageDrawable(null);
                gone(older);
            }
            gone(out); // mid-fade the other one stays under
        }
        picture.setAlpha(1f);
        picture.setImageDrawable(m.empty);
        picture.setTag(url);
        m.pix.updateWindow();
        m.pix.collectSoon();
    }

    // Posters.loadPicture set the new backdrop: GPU drawing fades it in over the old one (the reference's 0.5 s
    // opacity transition, app.css:2370, halved at the owner's ask), software drawing swaps (a fade would redraw 2 full screens per frame).
    void backdropReady() {
        if (m.soft || m.stopped) {
            release();
            return;
        }
        picture.setAlpha(0f);
        picture.animate().alpha(1f).setDuration(250).withEndAction(() -> {
            if (picture.getAlpha() >= 1f) release(); // a cancel ends it half way: the old one is still needed
        });
    }

    private void release() {
        if (under.getDrawable() instanceof BitmapDrawable d && m.soft && d.getBitmap().isMutable() && !d.getBitmap().isRecycled()) {
            spare = d.getBitmap(); // software: the next one is drawn into it
        }
        var old = under.getDrawable();
        under.setImageDrawable(null);
        gone(old);
        m.pix.collectSoon();
    }

    // The backdrops learnt for cards saved without one, by Timeline.card: a few short strings, for this process
    private static final java.util.Map<String, String> LEARNT = new java.util.HashMap<>();

    private record Detail(Film film, PrecomputedText overview, String backdrop) {}

    private void detail(Home.Card c) {
        // The overview's glyphs are measured here, off the UI thread: setText of it then costs a line break, not 8+ ms on the box.
        PrecomputedText.Params params = Build.VERSION.SDK_INT >= 28 ? text.getTextMetricsParams() : null; // below Android 9: plain text
        m.lookupLoad(null, "hero " + c.id(), () -> {
            String json = new String(read(Film.url(c)), StandardCharsets.UTF_8);
            Film parsed = Film.parse(json);
            String backdrop = new org.json.JSONObject(json).optString("backdrop");
            if (c.backdrop().isEmpty()) Workerless.backdrop(c, backdrop); // your lists keep it from now on
            return new Detail(parsed, Build.VERSION.SDK_INT >= 28 ? PrecomputedText.create(parsed.overview(), params) : null, backdrop);
        },
            d -> {
                Film f = d.film();
                if (!same(c, card)) return;
                // A card saved without its backdrop (your rows: Одесса's came so): TMDB's, once the details are in
                if (c.backdrop().isEmpty() && !d.backdrop().isEmpty()) {
                    LEARNT.put(Timeline.card(c), d.backdrop());
                    backdrop(d.backdrop());
                }
                if (!f.name().isEmpty()) name.setText(f.name()); // the list's may be in another language (CUB's are Russian)
                String mLine = Home.heroMeta(c.year(), f.line());
                if (!mLine.isEmpty() && !bare) {
                    meta.setText(mLine);
                    meta.setVisibility(View.VISIBLE);
                }
                paintRates(Home.heroRates(c.score(), Shikimori.merge(f.scores(), m.extra.known(c.type(), c.id()))));
                // asked only here, for the title still shown once its details are in: never for one focus passed
                m.extra.want(c.type(), c.id(), f.name(), f.original(), Shikimori.yearOf(c.year()), f.imdb(), Boolean.TRUE.equals(c.anime()),
                    more -> {
                        if (same(c, card)) paintRates(Home.heroRates(c.score(), Shikimori.merge(f.scores(), more)));
                    });
                text.setText(d.overview() == null ? f.overview() : d.overview());
                text.setVisibility(f.overview().isEmpty() || cap == 0 || bare ? View.GONE : View.VISIBLE);
            }, () -> {});
    }

    // The title a focused tile stands for: its own, or for History's and the year's tile (no title) the row's first one.
    static Home.Card cardOf(View v) {
        if (v.getTag() == Ui.MORE) return null; // the More tile: the billboard stays on the last film
        if (v.getTag() instanceof Home.Card c) return c;
        if (v.getParent() instanceof LinearLayout line) {
            for (int i = 0; i < line.getChildCount(); i++) {
                if (line.getChildAt(i).getTag() instanceof Home.Card c) return c;
            }
        }
        return null;
    }

    static boolean same(Home.Card a, Home.Card b) {
        return a != null && b != null && a.id() == b.id() && a.type().equals(b.type());
    }
}
