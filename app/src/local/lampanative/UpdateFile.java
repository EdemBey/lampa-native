package local.lampanative;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/**
 * The downloaded update for Android's own installer screen (Updater.screen), which reads it by a content: address. Not exported: the
 * installer alone gets the right to read, with the intent. One file, read only, whatever the address says.
 */
public final class UpdateFile extends ContentProvider {
    static final String TYPE = "application/vnd.android.package-archive";

    static Uri uri(Context c) {
        return Uri.parse("content://" + authority(c) + "/update.apk");
    }

    static String authority(Context c) {
        return c.getPackageName() + ".update";
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File file() throws FileNotFoundException {
        Context c = getContext();
        if (c == null) throw new FileNotFoundException("no context");
        return Updater.apk(c);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("read only");
        return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return TYPE;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        MatrixCursor out = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            out.addRow(new Object[] {"update.apk", file().length()});
        } catch (FileNotFoundException e) {
            // an empty answer
        }
        return out;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
