package local.lampanative;

import android.annotation.TargetApi;
import android.content.BroadcastReceiver;
import android.content.ContentProviderOperation;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The Android TV launcher's channels and its Watch Next row, as LAMPA's Android app fills them (lampa-app/LAMPA:
 * ChannelManager.kt, ChannelHelper.kt, WatchNext.kt, HomeWatch.kt). LAMPA does it every 15 minutes; here it is done when
 * the app leaves the screen (Main.onStop), as the app has no timers (the owner's call, 2026-12-25).
 */
@TargetApi(26) // update() and Removed check it: the legacy APK runs on Android 6 too
final class Channels {
    private Channels() {}

    static final String FILM = "film"; // the intent's extra: the card as LocalMine.array's JSON
    private static final String KEYS = "keys_", HIDDEN = "hidden_"; // written()'s: the titles written, those taken off
    private static final int RECS_FROM = 5; // the newest titles watched that TMDB is asked about

    static volatile boolean off; // DDD plays: a write under way stops at the next channel
    private static final AtomicBoolean WAITING = new AtomicBoolean();

    static void update(Context c) {
        if (Build.VERSION.SDK_INT < 26 || !c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return;
        if (!WAITING.compareAndSet(false, true)) return; // one is about to start: it reads the lists as they are then
        Context app = c.getApplicationContext();
        Main.thread("channels", () -> write(app)); // not Main's pools: closing the app shuts those
    }

    private static synchronized void write(Context c) {
        WAITING.set(false);
        if (off) return;
        Map<String, Long> ids = channels(c);
        if (ids.isEmpty()) written(c).edit().clear().apply(); // a first write, or the launcher's data was cleared
        Set<String> next = watchNext(c);
        LocalMine mine = Workerless.lists();
        if (mine == null) return; // CUB didn't answer: the channels stay as they are
        try { // first: the user is on the launcher by now and may change it
            watchNext(c, next, Workerless.named(ChannelRows.cards(mine, "wath")));
        } catch (Exception e) {
            Log.w(Main.TAG, "watch next", e);
        }
        for (String[] ch : ChannelRows.ALL) {
            if (off) return;
            try {
                List<Home.Card> cards = ch[0].equals("recs") ? recs(mine) : Workerless.named(ChannelRows.cards(mine, ch[0]));
                if (cards != null) channel(c, ch[0], Lang.t(ch[1]), ids.get(ch[0]), cards);
            } catch (Exception e) {
                Log.w(Main.TAG, "channel " + ch[0], e); // the others are still written
            }
        }
    }

    // null: TMDB didn't answer, the channel stays. Shuffled by the day, so leaving the app twice writes nothing twice.
    private static List<Home.Card> recs(LocalMine mine) {
        List<Home.Card> history = mine.lists().get("history");
        Set<String> seen = new HashSet<>(MenuLists.keysOf(mine.marks(), "viewed", Integer.MAX_VALUE));
        for (Home.Card h : history) seen.add(Timeline.card(h));
        List<JSONObject> answers = new ArrayList<>();
        for (Home.Card h : history.subList(0, Math.min(RECS_FROM, history.size()))) {
            try {
                answers.add(Workerless.tmdb(h.type() + "/" + h.id() + "/recommendations", ""));
            } catch (IOException | JSONException e) {
                Log.w(Main.TAG, "recommendations of " + h.id(), e);
            }
        }
        if (answers.isEmpty() && !history.isEmpty()) return null;
        LocalDate today = LocalDate.now();
        return ChannelRows.recs(answers, seen, today.getYear(), new Random(today.toEpochDay()));
    }

    // Our channels: kind → id (the provider shows an app only its own).
    private static Map<String, Long> channels(Context c) {
        Map<String, Long> ids = new HashMap<>();
        try (Cursor q = c.getContentResolver().query(TvContract.Channels.CONTENT_URI, new String[] {TvContract.Channels._ID,
            TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID}, null, null, null)) {
            if (q == null) throw new IllegalStateException("no TV provider"); // not "no channels": those are made anew
            while (q.moveToNext()) if (!q.isNull(1)) ids.put(q.getString(1), q.getLong(0));
        }
        return ids;
    }

    // Watch Next's titles of ours. One the user added there on the launcher (ours, but not written by us) goes to
    // Later, as HomeWatch.kt does it: Google's launcher tells nobody.
    private static Set<String> watchNext(Context c) {
        Set<String> there = new HashSet<>(), wrote = written(c).getStringSet(KEYS + "wath", null);
        List<Home.Card> added = new ArrayList<>();
        try (Cursor q = c.getContentResolver().query(TvContract.WatchNextPrograms.CONTENT_URI, new String[] {
            TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID, TvContract.WatchNextPrograms.COLUMN_BROWSABLE,
            TvContract.WatchNextPrograms.COLUMN_INTENT_URI}, null, null, null)) {
            while (q != null && q.moveToNext()) {
                if (q.getInt(1) == 0 || q.isNull(0)) continue;
                there.add(q.getString(0));
                Home.Card card = film(q.getString(2));
                if (wrote != null && !wrote.contains(q.getString(0)) && card != null) added.add(card);
            }
        }
        for (Home.Card card : added) {
            Workerless.list("wath", card); // the device keeps it whatever CUB says
            wrote(c, "wath", card, true); // once: taken out of Later in the app, it mustn't come back
        }
        return there;
    }

    private static Set<String> programs(Context c, long channel) {
        Set<String> there = new HashSet<>();
        try (Cursor q = c.getContentResolver().query(TvContract.buildPreviewProgramsUriForChannel(channel), new String[] {
            TvContract.PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID, TvContract.PreviewPrograms.COLUMN_BROWSABLE}, null, null, null)) {
            while (q != null && q.moveToNext()) if (q.getInt(1) != 0) there.add(q.getString(0));
        }
        return there;
    }

    // The cards but for those taken off this channel on the launcher; remembers them.
    private static List<Home.Card> shown(Context c, String kind, Set<String> there, List<Home.Card> cards) {
        SharedPreferences p = written(c);
        Set<String> hidden = ChannelRows.hidden(p.getStringSet(KEYS + kind, Set.of()), there, p.getStringSet(HIDDEN + kind, Set.of()), cards);
        p.edit().putStringSet(HIDDEN + kind, hidden).apply();
        List<Home.Card> out = new ArrayList<>(cards);
        out.removeIf(x -> hidden.contains(Timeline.card(x)));
        return out;
    }

    private static void channel(Context c, String kind, String name, Long id, List<Home.Card> list) throws Exception {
        List<Home.Card> cards = shown(c, kind, id == null ? Set.of() : programs(c, id), list);
        List<ContentValues> programs = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            ContentValues v = program(c, cards.get(i), kind.equals("recs"));
            v.put(TvContract.PreviewPrograms.COLUMN_WEIGHT, cards.size() - i);
            programs.add(v);
        }
        String now = name + programs;
        if (id != null && same(c, kind, now)) return;
        ContentValues v = new ContentValues();
        v.put(TvContract.Channels.COLUMN_TYPE, TvContract.Channels.TYPE_PREVIEW);
        v.put(TvContract.Channels.COLUMN_DISPLAY_NAME, name);
        v.put(TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID, kind);
        v.put(TvContract.Channels.COLUMN_APP_LINK_INTENT_URI, 
            // the icon's own intent: any other would start a second Main
            c.getPackageManager().getLeanbackLaunchIntentForPackage(c.getPackageName()).toUri(Intent.URI_INTENT_SCHEME));
        if (id == null) {
            Uri made = c.getContentResolver().insert(TvContract.Channels.CONTENT_URI, v);
            if (made == null) throw new IOException("the launcher took no channel");
            id = ContentUris.parseId(made);
            logo(c, id);
            TvContract.requestChannelBrowsable(c, id);
        } else {
            c.getContentResolver().update(TvContract.buildChannelUri(id), v, null, null);
        }
        for (ContentValues p : programs) p.put(TvContract.PreviewPrograms.COLUMN_CHANNEL_ID, id);
        replace(c, TvContract.buildPreviewProgramsUriForChannel(id), TvContract.PreviewPrograms.CONTENT_URI, programs);
        keep(c, kind, now, cards);
    }

    // Later, as WatchNext.updateWatchNext puts it into the launcher's own row
    private static void watchNext(Context c, Set<String> there, List<Home.Card> list) throws Exception {
        List<Home.Card> cards = shown(c, "wath", there, list);
        List<ContentValues> programs = new ArrayList<>();
        for (Home.Card card : cards) {
            ContentValues v = program(c, card, false);
            v.put(TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_WATCHLIST);
            programs.add(v);
        }
        String now = programs.toString();
        if (same(c, "wath", now)) return;
        long t = System.currentTimeMillis(); // the row's order: the newest first
        for (ContentValues v : programs) v.put(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, t--);
        if (!watchNext(c).equals(there)) return; // changed on the launcher meanwhile: at the next exit, from what it has then
        replace(c, TvContract.WatchNextPrograms.CONTENT_URI, TvContract.WatchNextPrograms.CONTENT_URI, programs);
        keep(c, "wath", now, cards);
    }

    // createPreviewProgram, createWatchNextProgram: the columns both tables have. A recommendation is a 16:9 picture.
    private static ContentValues program(Context c, Home.Card card, boolean wide) {
        ContentValues v = new ContentValues();
        v.put(TvContract.PreviewPrograms.COLUMN_TYPE, card.type().equals("tv") ? TvContract.PreviewPrograms.TYPE_TV_SERIES
            : TvContract.PreviewPrograms.TYPE_MOVIE);
        v.put(TvContract.PreviewPrograms.COLUMN_TITLE, card.name());
        v.put("genre", // androidx TvContractCompat's COLUMN_GENRE: the platform class doesn't name it
            ChannelRows.info(card, Lang.t("TV Series")));
        v.put(TvContract.PreviewPrograms.COLUMN_AVAILABILITY, TvContract.PreviewPrograms.AVAILABILITY_AVAILABLE);
        v.put(TvContract.PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID, Timeline.card(card));
        if (!card.year().isEmpty()) v.put(TvContract.PreviewPrograms.COLUMN_RELEASE_DATE, card.year());
        if (card.score() > 0) v.put(TvContract.PreviewPrograms.COLUMN_REVIEW_RATING, String.valueOf(card.score() / 20.0));
        boolean back = wide && TmdbGuard.has(card.backdrop());
        // the launcher loads it itself: through Lampa's mirror where TMDB is blocked
        if (back || TmdbGuard.has(card.poster())) {
            v.put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI,
                TmdbProxy.url(back ? Main.TILE + card.backdrop() : Main.POSTER + card.poster()));
        }
        v.put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO, back ? TvContract.PreviewPrograms.ASPECT_RATIO_16_9
            : TvContract.PreviewPrograms.ASPECT_RATIO_2_3);
        Intent open = new Intent(c, Main.class).setAction(Timeline.card(card)).putExtra(FILM, LocalMine.array(card).toString())
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        v.put(TvContract.PreviewPrograms.COLUMN_INTENT_URI, open.toUri(Intent.URI_INTENT_SCHEME));
        return v;
    }

    // One transaction (replacePluginChannel): the launcher never shows a half-written row.
    private static void replace(Context c, Uri old, Uri table, List<ContentValues> programs) throws Exception {
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        ops.add(ContentProviderOperation.newDelete(old).build());
        for (ContentValues v : programs) ops.add(ContentProviderOperation.newInsert(table).withValues(v).build());
        c.getContentResolver().applyBatch(TvContract.AUTHORITY, ops);
    }

    private static void logo(Context c, long id) {
        try (InputStream in = c.getResources().openRawResource(c.getApplicationInfo().icon);
             OutputStream out = c.getContentResolver().openOutputStream(TvContract.buildChannelLogoUri(id))) {
            byte[] buf = new byte[8192];
            for (int n; out != null && (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } catch (IOException e) {
            Log.w(Main.TAG, "channel logo", e); // a channel without one still shows
        }
    }

    // What each channel was last written with: leaving the app with nothing changed writes nothing.
    private static SharedPreferences written(Context c) {
        return c.getSharedPreferences("channels", Context.MODE_PRIVATE);
    }

    private static boolean same(Context c, String kind, String now) {
        return written(c).getInt(kind, 0) == now.hashCode();
    }

    private static void keep(Context c, String kind, String now, List<Home.Card> cards) {
        Set<String> keys = new HashSet<>();
        for (Home.Card x : cards) keys.add(Timeline.card(x));
        written(c).edit().putInt(kind, now.hashCode()).putStringSet(KEYS + kind, keys).apply();
    }

    // One title into or out of what a channel is known to have been written with.
    private static void wrote(Context c, String kind, Home.Card card, boolean in) {
        Set<String> was = written(c).getStringSet(KEYS + kind, null);
        if (was == null) return;
        Set<String> keys = new HashSet<>(was);
        if (in) keys.add(Timeline.card(card));
        else keys.remove(Timeline.card(card));
        written(c).edit().putStringSet(KEYS + kind, keys).apply();
    }

    private static Home.Card film(String intent) {
        try {
            return intent == null ? null : film(Intent.parseUri(intent, Intent.URI_INTENT_SCHEME));
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    // The card of a program's intent; null: none (a plain start of the app, or not ours).
    static Home.Card film(Intent i) {
        String json = i == null ? null : i.getStringExtra(FILM);
        if (json == null) return null;
        try {
            Home.Card c = Home.card(new JSONArray(json));
            return c.id() > 0 && c.type().matches("movie|tv") ? c : null;
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * HomeWatch.kt: a title the user took off a channel or Watch Next on the launcher leaves that list here too, and one
     * they added to Watch Next goes to Later, on the launchers that say so (Google's own doesn't: write()). Exported, as the launcher is another app: what is done comes from the
     * provider's own row (only ours are visible to us), not from the sender.
     */
    public static class Removed extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent data) {
            if (Build.VERSION.SDK_INT < 26 || data.getAction() == null) return;
            boolean added = data.getAction().equals(TvContract.ACTION_PREVIEW_PROGRAM_ADDED_TO_WATCH_NEXT);
            boolean preview = data.getAction().equals(TvContract.ACTION_PREVIEW_PROGRAM_BROWSABLE_DISABLED);
            long id = data.getLongExtra(preview ? TvContract.EXTRA_PREVIEW_PROGRAM_ID : TvContract.EXTRA_WATCH_NEXT_PROGRAM_ID, -1);
            if (id < 0) return;
            Main.server(context);
            PendingResult done = goAsync();
            Main.thread("channel title", () -> {
                try {
                    change(context, id, added, preview);
                } finally {
                    done.finish();
                }
            });
        }

        private static void change(Context c, long id, boolean added, boolean preview) {
            String intent, kind = "wath";
            try (Cursor q = c.getContentResolver().query(preview ? TvContract.buildPreviewProgramUri(id)
                : TvContract.buildWatchNextProgramUri(id), null, null, null, null)) {
                if (q == null || !q.moveToFirst()) return;
                boolean shown = q.getInt(q.getColumnIndexOrThrow(TvContract.PreviewPrograms.COLUMN_BROWSABLE)) != 0;
                if (shown != added) return;
                intent = q.getString(q.getColumnIndexOrThrow(TvContract.PreviewPrograms.COLUMN_INTENT_URI));
                if (preview) {
                    long channel = q.getLong(q.getColumnIndexOrThrow(TvContract.PreviewPrograms.COLUMN_CHANNEL_ID));
                    kind = "recs";
                    for (Map.Entry<String, Long> e : channels(c).entrySet()) if (e.getValue() == channel) kind = e.getKey();
                }
            }
            Home.Card card = film(intent);
            String list = added ? "wath" : ChannelRows.removal(kind);
            if (card == null || list.isEmpty()) return;
            if (list.equals("none") && !Workerless.marked(card, kind)) return; // another mark by now, or CUB's: it only stays hidden
            int code = Workerless.list(list, card);
            written(c).edit().remove(kind).apply(); // its row changed: written again at the next exit
            // CUB refused: a title added is tried again at the next exit, one taken off stays hidden; so does a mark's, as
            // CUB may have it too
            if (code == 204 && !list.equals("none")) wrote(c, kind, card, added);
        }
    }
}
