package io.github.th2006464.coexist;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

public final class InstallApkProvider extends ContentProvider {
    static final String APK_FILE = "coexist.apk";

    static Uri uri(String packageName) {
        return new Uri.Builder().scheme("content").authority(packageName + ".install")
                .appendPath(APK_FILE).build();
    }

    @Override public boolean onCreate() {
        return true;
    }

    private File apk(Uri requested) {
        if (!uri(getContext().getPackageName()).equals(requested)) {
            throw new IllegalArgumentException("Unknown APK URI");
        }
        return new File(getContext().getFilesDir(), APK_FILE);
    }

    @Override public String getType(Uri requested) {
        apk(requested);
        return "application/vnd.android.package-archive";
    }

    @Override public ParcelFileDescriptor openFile(Uri requested, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only APK");
        return ParcelFileDescriptor.open(apk(requested), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri requested, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        File file = apk(requested);
        String[] columns = projection == null
                ? new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor rows = new MatrixCursor(columns, 1);
        if (file.isFile()) {
            MatrixCursor.RowBuilder row = rows.newRow();
            for (String column : columns) {
                if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add(APK_FILE);
                else if (OpenableColumns.SIZE.equals(column)) row.add(file.length());
                else row.add(null);
            }
        }
        return rows;
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
