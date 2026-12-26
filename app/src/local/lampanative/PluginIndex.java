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
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A plugin repository's plugins.json: {"key", "signature", "index"}, the index being the text that was signed. The key met when the
 * repository is added is kept with it, and a later index signed by another is refused: whoever takes over the account can't
 * give the TV code of his own without the key. No android.* here.
 */
record PluginIndex(String key, String name, List<PluginIndex.Entry> plugins) {
    static final String BAD = "This isn't a plugin repository", FOREIGN = "The repository's signature has changed: it isn't trusted any more";
    static final long MAX = 20L << 20; // a plugin's file

    /** A plugin the repository offers, or one installed. url: its jar; cls: the class that extends Plugin. */
    record Entry(String id, String name, int version, int api, String cls, String url, long size, String sha256, String key) {
        String json() {
            try {
                return new JSONObject().put("id", id).put("name", name).put("version", version).put("api", api).put("class", cls)
                    .put("file", url).put("size", size).put("sha256", sha256).put("key", key).toString();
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
            List<Entry> out = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            JSONArray a = i.getJSONArray("plugins");
            for (int n = 0; n < a.length(); n++) {
                Entry e = a.optJSONObject(n) == null ? null : entry(a.getJSONObject(n), at, key);
                if (e != null && ids.add(e.id)) out.add(e);
            }
            return new PluginIndex(key, i.getString("name"), out);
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

    // One plugin's object, of an index or of what is installed (whose key is its own, whose address is whole); null: not whole.
    private static Entry entry(JSONObject o, String at, String key) {
        String url = resolve(at, o.optString("file"));
        Entry e = new Entry(o.optString("id"), o.optString("name").trim(), o.optInt("version"), o.optInt("api"), o.optString("class"), url,
            o.optLong("size"), o.optString("sha256"), key);
        return ID.matcher(e.id).matches() && !e.name.isEmpty() && e.name.length() <= 40 && !NAME.matcher(e.name).find() && e.version > 0 && e.api > 0
            && CLASS.matcher(e.cls).matches() && url != null && e.size > 0 && e.size <= MAX && SHA.matcher(e.sha256).matches() ? e : null;
    }

    // ---- what the app keeps ----

    static String save(List<Entry> installed) {
        JSONArray a = new JSONArray();
        for (Entry e : installed) a.put(e.json());
        return a.toString();
    }

    static List<Entry> installed(String kept) {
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

    // Why an entry can't be installed over what there is, null: it can. names: every source's but its own.
    static String refusal(Entry e, List<Entry> installed, List<String> names) {
        if (e.api > Plugin.API) return "This plugin needs a newer LampaX";
        if (e.api < Plugin.API) return "This plugin is for an older LampaX";
        for (Entry x : installed) if (x.id.equals(e.id) && !x.key.equals(e.key)) return "The same plugin from another repository is installed";
        return names.stream().anyMatch(e.name::equalsIgnoreCase) ? "There is a source with this name already" : null;
    }

    // A newer version of what is installed, from the same key.
    static boolean updates(Entry e, Entry installed) {
        return e.id.equals(installed.id) && e.key.equals(installed.key) && e.version > installed.version;
    }
}
