package com.glass.dialer;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;

/** Gibt genau eine Datei aus dem App-Cache fuer das Teilen-Menue frei
 *  (QR-Code-Bild). Kein Zugriff auf andere Dateien moeglich. */
public class FileShareProvider extends ContentProvider {
  @Override public boolean onCreate() { return true; }

  @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    String name = uri.getLastPathSegment();
    // v16.4: Aufnahmen nur ueber rec/<validierter Dateiname> aus dem App-Speicher.
    if ("rec".equals(uri.getPathSegments().size() > 0 ? uri.getPathSegments().get(0) : "")) {
      File rf = Rec.file(getContext(), name);
      if (rf == null || !rf.exists()) throw new FileNotFoundException();
      return ParcelFileDescriptor.open(rf, ParcelFileDescriptor.MODE_READ_ONLY);
    }
    if (name == null || !name.equals("qr.png")) throw new FileNotFoundException();
    File f = new File(getContext().getCacheDir(), "qr.png");
    if (!f.exists()) throw new FileNotFoundException();
    return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
  }

  @Override public String getType(Uri uri) { return uri.getPath() != null && uri.getPath().startsWith("/rec/") ? "audio/mp4" : "image/png"; }
  @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
  @Override public Uri insert(Uri u, ContentValues v) { return null; }
  @Override public int delete(Uri u, String s, String[] a) { return 0; }
  @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
