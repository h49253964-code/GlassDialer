package com.glass.dialer;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** v14.0: Favoriten-Widget (4 feste Plaetze, kein Collection-Widget).
 *  Tipp auf einen Favoriten ruft direkt an (MainActivity-Deep-Link, anon-Regel gilt). */
public class FavWidget extends AppWidgetProvider {
  static final int[] ROWS = {R.id.wrow0, R.id.wrow1, R.id.wrow2, R.id.wrow3};
  static final int[] NAMES = {R.id.wname0, R.id.wname1, R.id.wname2, R.id.wname3};
  static final int[] NUMS = {R.id.wnum0, R.id.wnum1, R.id.wnum2, R.id.wnum3};

  @Override public void onUpdate(Context x, AppWidgetManager m, int[] ids) {
    try{
      java.util.Set<Integer> valid=new java.util.HashSet<>();
      for(int id:m.getAppWidgetIds(new android.content.ComponentName(x,FavWidget.class))) valid.add(id);
      RemoteViews v = build(x);
      for (int id : ids) if(valid.contains(id)) try{ m.updateAppWidget(id, v); }catch(Exception e){}
    }catch(Exception e){}
  }

  private static final Handler H = new Handler(Looper.getMainLooper());
  private static Runnable pending;
  static void updateAll(Context x) {
    final Context app = x.getApplicationContext();
    if (pending != null) H.removeCallbacks(pending);
    pending = () -> doUpdate(app);
    H.postDelayed(pending, 700);
  }
  static void doUpdate(Context x) {
    try {
      AppWidgetManager m = AppWidgetManager.getInstance(x);
      int[] ids = m.getAppWidgetIds(new ComponentName(x, FavWidget.class));
      if (ids.length == 0) return;
      RemoteViews v = build(x); for (int id : ids) m.updateAppWidget(id, v);
    } catch (Exception e) {}
  }

  static RemoteViews build(Context x) {
    RemoteViews v = new RemoteViews(x.getPackageName(), R.layout.widget_fav);
    v.setTextViewText(R.id.wtitle, Lang.t(x, "Favoriten", "Favorites", "Favoritos", "Favoris", "お気に入り", "Favoriler"));
    Intent open = new Intent(x, MainActivity.class).putExtra("tab", 0)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    v.setOnClickPendingIntent(R.id.wroot, PendingIntent.getActivity(x, 90, open,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    v.setOnClickPendingIntent(R.id.wempty, PendingIntent.getActivity(x, 90, open,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    v.setOnClickPendingIntent(R.id.wtitle, PendingIntent.getActivity(x, 90, open,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    List<String[]> favs = favorites(x);
    for (int i = 0; i < 4; i++) {
      if (i < favs.size()) {
        String[] f = favs.get(i);
        v.setViewVisibility(ROWS[i], View.VISIBLE);
        v.setTextViewText(NAMES[i], f[0]);
        v.setTextViewText(NUMS[i], f[1]);
        Intent call = new Intent(x, MainActivity.class).putExtra("callnum", f[1]).putExtra("tab", 0).putExtra("dlt", MainActivity.dlToken(x))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        v.setOnClickPendingIntent(ROWS[i], PendingIntent.getActivity(x, 100 + i, call,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
      } else {
        v.setViewVisibility(ROWS[i], View.GONE);
      }
    }
    v.setViewVisibility(R.id.wempty, favs.isEmpty() ? View.VISIBLE : View.GONE);
    if (favs.isEmpty()) v.setTextViewText(R.id.wempty,
        Lang.t(x, "Keine Favoriten", "No favorites yet", "Sin favoritos", "Aucun favori", "お気に入りはまだありません", "Henüz favori yok"));
    return v;
  }

  /** Starred Kontakte in der Reihenfolge der App (favOrder aus der Config). */
  static List<String[]> favorites(Context x) {
    List<String[]> out = new ArrayList<>();
    if (x.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return out;
    Map<String, String[]> byKey = new HashMap<>();
    List<String[]> all = new ArrayList<>();
    // Pro Kontakt nur eine Nummer (primaer/mobil bevorzugt), sonst belegt ein
    // Kontakt mit Mobil+Festnetz zwei Widget-Plaetze.
    Map<Long, String[]> byContact = new HashMap<>();
    Map<Long, Integer> score = new HashMap<>();
    String[] pr = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.STARRED,
        ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.TYPE,
        ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY};
    try (Cursor c = x.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        pr, ContactsContract.CommonDataKinds.Phone.STARRED + "=1", null, pr[0] + " COLLATE NOCASE")) {
      while (c != null && c.moveToNext()) {
        String name = c.getString(0), p = c.getString(1);
        if (p == null) continue;
        p = p.replaceAll("[^0-9+*#]", "");
        if (CallService.norm(p).isEmpty()) continue;
        long cid = c.getLong(3);
        int sc = (c.getInt(5) != 0 ? 2 : 0)
            + (c.getInt(4) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE ? 1 : 0);
        if (!byContact.containsKey(cid) || sc > score.getOrDefault(cid, -1)) {
          byContact.put(cid, new String[]{name == null || name.isEmpty() ? p : name, p});
          score.put(cid, sc);
        }
      }
    } catch (Exception e) {}
    for (String[] f : byContact.values()) {
      String k = CallService.norm(f[1]);
      if (byKey.containsKey(k)) continue;
      byKey.put(k, f); all.add(f);
    }
    all.sort((a, b) -> a[0].compareToIgnoreCase(b[0]));
    try {
      JSONArray order = CallService.cfg(x).optJSONArray("favOrder");
      if (order != null) for (int i = 0; i < order.length() && out.size() < 4; i++) {
        String[] f = byKey.get(CallService.norm(order.optString(i)));
        if (f != null && !out.contains(f)) out.add(f);
      }
    } catch (Exception e) {}
    for (String[] f : all) { if (out.size() >= 4) break; if (!out.contains(f)) out.add(f); }
    return out;
  }
}
