package local.lampanative;

/**
 * What a sync plugin extends: the rules by which this device's data, the file in the user's Drive and the last sync's copy are merged
 * into one (DriveRows.merge's own, the owner's call, 2027-01-02: a fault in the merge lost the owner's history, and mending it took a
 * release; now an update of this plugin mends it, and SyncGuard keeps any plugin from losing anything). A jar with a classes.dex,
 * compiled against this class and Plugin, as SkipPlugin's is. Texts in and text out: it gets no network, key, Context or preferences, and
 * only the app's own plugins are ever asked (PluginStore.syncer): what was watched is not for a plugin someone else wrote. Whatever it
 * throws, hangs on or answers that SyncGuard refuses counts as no answer, and the app's own code (DriveRows.merge) answers. Came with API 3.
 */
public abstract class SyncPlugin {
    /**
     * The file's JSON text as it is to be written, or the file as it is when nothing changes. base: this device's and the file's content at
     * the last sync ("" never synced); safe: the file as read before this device's last write ("" none); local: this device's data now;
     * remote: the file now ("" none); device: this device's name in the file's "seen" counts ("" none); now: the time of this write, in
     * milliseconds. Not on the UI thread, and not for longer than 10 seconds.
     */
    public abstract String merge(String base, String safe, String local, String remote, String device, long now) throws Exception;

    boolean ours; // one of the app's own: set by PluginStore before the plugin's first call
}
