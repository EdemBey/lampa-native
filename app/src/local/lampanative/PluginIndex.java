package local.lampanative;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A plugin repository's plugins.json: {"key", "signature", "index"}, the index being the text that was signed. The key met when the
 * repository is added is kept with it, and a later index signed by another is refused: whoever takes over the account can't
 * give the TV code of his own without the key. No android.* here.
 */
record PluginIndex(String key, String name, List<PluginIndex.Entry> plugins, List<PluginIndex.Entry> versions) {
    static final String BAD = "This isn't a plugin repository", FOREIGN = "The repository's signature has changed: it isn't trusted any more";
    static final long MAX = 20L << 20; // a plugin's file
    // The app's own repository, always there: its plugins come inside the APK too (assets/plugins, tools/plugins.sh)
    static final String OUR_URL = "https://raw.githubusercontent.com/EdemBey/lampax-plugins/HEAD/plugins.json";
    static final String OUR_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEJ6NUv8Q3WYmkBneCzUzjzaIXrJEbZF6uXQtSlyqD4wkSKuvsF7usrETHCTW/+u8Owvnaei095vnOlUXtjsbQww==";

    static final String SOURCE = "source", INTERFACE = "interface";

    /**
     * A plugin the repository offers, or one installed. url: its jar; cls: the class that extends Plugin; date, about: of this version,
     * "" none. kind: SOURCE or INTERFACE; part: which part of the interface it is (ratings, lists, or one of Rules), "" for a source; data: the JSON of a
     * plugin that is data and has no class, file, size or sha256 (plan-interface.md §3.1), "" none.
     */
    record Entry(String id, String name, int version, int api, String cls, String url, long size, String sha256, String key, String date, String about,
                 String kind, String part, String data) {
        Entry(String id, String name, int version, int api, String cls, String url, long size, String sha256, String key) {
            this(id, name, version, api, cls, url, size, sha256, key, "", "");
        }

        Entry(String id, String name, int version, int api, String cls, String url, long size, String sha256, String key, String date, String about) {
            this(id, name, version, api, cls, url, size, sha256, key, date, about, SOURCE, "", "");
        }

        // Data has no jar to download or load.
        boolean code() {
            return data.isEmpty();
        }

        boolean ours() {
            return key.equals(OUR_KEY);
        }

        String json() {
            try {
                return new JSONObject().put("id", id).put("name", name).put("version", version).put("api", api).put("class", cls)
                    .put("file", url).put("size", size).put("sha256", sha256).put("key", key).put("date", date).put("about", about)
                    .put("kind", kind).put("part", part).put("data", data).toString();
            } catch (JSONException e) {
                throw new IllegalStateException(e); // strings and numbers only
            }
        }

        // The file it is kept in on the TV.
        String file() {
            return id + "-" + version + ".jar";
        }
    }

    record Repo(String url, String key, String name) {}

    private static final Pattern SHORT = Pattern.compile("[A-Za-z0-9-]+/[A-Za-z0-9._-]+");
    private static final Pattern NAME = Pattern.compile("[,:\\p{Cntrl}]"); // what a list of names or a row's key is split by
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,40}"), CLASS = Pattern.compile("\\w+(\\.\\w+)*"), SHA = Pattern.compile("[0-9a-f]{64}");

    // What the user typed as the index's address: "owner/repo" on GitHub, the repository's page, or the https address of
    // the file itself; null: none of them.
    static String address(String typed) {
        String t = typed.trim().replaceFirst("^(https?://)?(www\\.)?github\\.com/", "").replaceFirst("(\\.git)?/?$", "");
        if (SHORT.matcher(t).matches()) return "https://raw.githubusercontent.com/" + t + "/HEAD/plugins.json";
        return t.startsWith("https://") && t.endsWith(".json") && resolve(t, "") != null ? t : null;
    }

    // Where a plugin's file is: beside the index, or an address of its own. https only; null: not an address.
    private static String resolve(String base, String file) {
        try {
            String u = URI.create(base).resolve(file).toString();
            return u.startsWith("https://") ? u : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // text: the file; at: its address; pinned: the key kept with the repository, null when it is being added. An entry that is
    // not whole is left out; the message of what is thrown is for the user.
    static PluginIndex read(String text, String at, String pinned) throws IOException {
        try {
            JSONObject o = new JSONObject(text);
            String key = o.getString("key"), index = o.getString("index");
            if (pinned != null && !pinned.equals(key) || !signed(key, o.getString("signature"), index)) throw new IOException(pinned == null ? BAD : FOREIGN);
            JSONObject i = new JSONObject(index);
            // "plugins" is what LampaX 1.8 reads: one of each, for API 1. "versions": every version there is, of any API
            JSONArray first = i.getJSONArray("plugins"), a = i.optJSONArray("versions");
            List<Entry> all = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int n = 0; n < (a == null ? first : a).length(); n++) {
                JSONObject v = (a == null ? first : a).optJSONObject(n);
                Entry e = v == null ? null : entry(v, at, key);
                if (e != null && seen.add(a == null ? e.id : e.file())) all.add(e);
            }
            all.sort((x, y) -> y.version - x.version); // stable: the plugins stay in the repository's order
            Map<String, Entry> newest = new LinkedHashMap<>();
            for (Entry e : all) newest.merge(e.id, e, (x, y) -> x.api > Plugin.API && y.api <= Plugin.API ? y : x); // one it can run, else what says "a newer LampaX"
            return new PluginIndex(key, i.getString("name"), List.copyOf(newest.values()), all);
        } catch (JSONException | GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException(BAD, e);
        }
    }

    private static boolean signed(String key, String signature, String index) throws GeneralSecurityException {
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initVerify(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(key))));
        s.update(index.getBytes(StandardCharsets.UTF_8));
        return s.verify(Base64.getDecoder().decode(signature));
    }

    // A source's name: it goes into a saved list and into rows' keys.
    static boolean name(String n) {
        return n != null && !n.isEmpty() && n.length() <= 40 && n.equals(n.trim()) && !NAME.matcher(n).find();
    }

    // The parts of the interface this app knows. Another is left out, as a kind it doesn't know: it is for a LampaX to come.
    private static final Set<String> PARTS = Set.of("lists", "ratings", "skips", "sync"), CODE_PARTS = Set.of("ratings", "skips", "sync");
    static final int MAX_DATA = 16_000; // the whole index is read into memory; a later version of a plugin may say more than today's

    // One plugin's object, of an index or of what is installed (whose key is its own, whose address is whole); null: not whole.
    private static Entry entry(JSONObject o, String at, String key) {
        String kind = o.optString("kind", SOURCE), part = o.optString("part");
        boolean source = kind.equals(SOURCE);
        if (!source && !(kind.equals(INTERFACE) && (PARTS.contains(part) || Rules.of(part) != null))) return null; // made for a LampaX to come
        Object d = o.opt("data");
        String data = d instanceof JSONObject j ? j.toString() : d instanceof String t ? t : "";
        String id = o.optString("id"), name = o.optString("name").trim(), date = cut(o.optString("date"), 10), about = cut(o.optString("about"), 200);
        int version = o.optInt("version"), api = o.optInt("api");
        if (!data.isEmpty()) { // a plugin that is data: nothing to download, nothing to run
            boolean code = !o.optString("class").isEmpty() || !o.optString("file").isEmpty() || o.optLong("size") != 0 || !o.optString("sha256").isEmpty();
            if (source || code || data.length() > MAX_DATA || !ID.matcher(id).matches() || !name(name) || version <= 0 || api <= 0) return null;
            Entry e = new Entry(id, name, version, api, "", "", 0, "", key, date, about, kind, part, data);
            return part.equals("lists") && ListSource.of(id, name, data) != null || Rules.of(part) != null && Rules.of(part).takes(key, data) ? e : null;
        }
        if (!source && !CODE_PARTS.contains(part)) return null; // the other parts are data
        String url = resolve(at, o.optString("file"));
        Entry e = new Entry(id, name, version, api, o.optString("class"), url, o.optLong("size"), o.optString("sha256"), key, date, about, kind, source ? "" : part, "");
        return ID.matcher(e.id).matches() && name(e.name) && e.version > 0 && e.api > 0
            && CLASS.matcher(e.cls).matches() && url != null && e.size > 0 && e.size <= MAX && SHA.matcher(e.sha256).matches() ? e : null;
    }

    private static String cut(String s, int max) {
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    // The versions of a plugin the user may put in place of the one he has, the newest first, that one among them: the
    // repository's, and the APK's own, which the repository may not have yet.
    static List<Entry> choice(Entry have, List<PluginIndex> from) {
        List<Entry> out = new ArrayList<>(List.of(have));
        for (PluginIndex i : from) for (Entry e : i.versions) {
            if (e.id.equals(have.id) && e.key.equals(have.key) && e.api <= Plugin.API && out.stream().noneMatch(x -> x.version == e.version)) out.add(e);
        }
        out.sort((x, y) -> y.version - x.version);
        return out;
    }

    // Which of the plugins inside the APK go in place at start: one there is none of (the user turns ours off, he doesn't delete
    // them), a newer one than he has unless he keeps his version, and one in place of a version that closed the app.
    static List<Entry> bundled(List<Entry> inside, List<Entry> installed, Predicate<Entry> auto, Set<String> fell) {
        List<Entry> out = new ArrayList<>();
        for (Entry b : inside) {
            Entry have = installed.stream().filter(x -> x.id.equals(b.id)).findFirst().orElse(null);
            if (have == null) out.add(b);
            else if (!have.key.equals(b.key)) out.add(b); // someone else's of that id, from before it was one of ours: the source would be gone
            else if (!fell.contains(b.file()) && (fell.contains(have.file()) || updates(b, have) && auto.test(have))) out.add(b);
        }
        return out;
    }

    // ---- what the app keeps ----

    static String save(List<Entry> installed) {
        JSONArray a = new JSONArray();
        for (Entry e : installed) a.put(e.json());
        return a.toString();
    }

    // The text last read and what it held: the app asks for the installed plugins at every turn, and reading them checks all their data
    private record Read(String kept, List<Entry> all) {}

    private static volatile Read last = new Read("[]", List.of());

    static List<Entry> installed(String kept) {
        Read r = last;
        if (!r.kept.equals(kept)) last = r = new Read(kept, parsed(kept));
        return new ArrayList<>(r.all); // the caller's own: they are sorted and cut
    }

    private static List<Entry> parsed(String kept) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(kept);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = new JSONObject(a.getString(i));
                Entry e = entry(o, "https://x/", o.optString("key"));
                if (e != null) out.add(e);
            }
        } catch (JSONException e) {
            // nothing kept that can be read: nothing installed
        }
        return out;
    }

    static String saveRepos(List<Repo> repos) {
        JSONArray a = new JSONArray();
        for (Repo r : repos) a.put(new JSONArray(List.of(r.url, r.key, r.name)));
        return a.toString();
    }

    static List<Repo> repos(String kept) {
        List<Repo> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(kept);
            for (int i = 0; i < a.length(); i++) out.add(new Repo(a.getJSONArray(i).getString(0), a.getJSONArray(i).getString(1), a.getJSONArray(i).getString(2)));
        } catch (JSONException e) {
            // as above
        }
        return out;
    }

    // Why an entry can't be installed over what there is, null: it can. names: every one of its kind's but its own.
    static String refusal(Entry e, List<Entry> installed, List<String> names) {
        if (e.api > Plugin.API) return "This plugin needs a newer LampaX";
        for (Entry x : installed) if (x.id.equals(e.id) && !x.key.equals(e.key)) return "The same plugin from another repository is installed";
        boolean source = e.kind.equals(SOURCE); // a name is compared with the others of its kind
        if (names.stream().anyMatch(e.name::equalsIgnoreCase) || source && !allowed(e.name, e.key)) return source ? "There is a source with this name already" : "There is a plugin with this name already";
        return null;
    }

    // The app's own sources keep their names, one that isn't there (yet) too: the user's picks and resume points go by them.
    static boolean allowed(String name, String key) {
        return key.equals(OUR_KEY) || Online.ORDER.stream().noneMatch(name::equalsIgnoreCase);
    }

    // A newer version of what is installed, from the same key.
    static boolean updates(Entry e, Entry installed) {
        return e.id.equals(installed.id) && e.key.equals(installed.key) && e.version > installed.version;
    }
}
