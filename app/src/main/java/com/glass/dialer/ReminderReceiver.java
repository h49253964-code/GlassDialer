package com.glass.dialer;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.telecom.TelecomManager;

/** Rueckruf-Erinnerungen: Alarm -> Benachrichtigung mit Anrufen-/Spaeter-Aktion. */
public class ReminderReceiver extends BroadcastReceiver {
  static final String ACT_CALL = "com.glass.dialer.REM_CALL";
  static final String ACT_SNOOZE = "com.glass.dialer.REM_SNOOZE";

  static int code(String num) {
    String n = CallService.norm(num == null ? "" : num);
    return 1000 + ((n.isEmpty() ? 0 : n.hashCode()) & 0x3FFFFF);
  }
  static int legacyCode(String num) {
    return 1000 + ((num == null ? 0 : num.hashCode()) & 0x3FFFFF);
  }

  static PendingIntent alarmIntent(Context x, String num, String name) {
    Intent i = new Intent(x, ReminderReceiver.class)
        .putExtra("num", num).putExtra("name", name);
    return PendingIntent.getBroadcast(x, code(num), i,
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }

  static void schedule(Context x, String num, String name, long when) {
    if (num == null || num.isEmpty() || when <= System.currentTimeMillis()) return;
    AlarmManager am = x.getSystemService(AlarmManager.class);
    if (am == null) return;
    PendingIntent pi = alarmIntent(x, num, name);
    try { am.cancel(PendingIntent.getBroadcast(x, legacyCode(num),
        new Intent(x, ReminderReceiver.class), PendingIntent.FLAG_IMMUTABLE)); } catch (Exception ignored) {}
    try {
      if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
      } else {
        // Ohne Exact-Alarm-Recht: 10-Minuten-Fenster, dafuer keine Zusatzberechtigung noetig.
        am.setWindow(AlarmManager.RTC_WAKEUP, when, 10 * 60 * 1000L, pi);
      }
    } catch (Exception e) {
      try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi); } catch (Exception ignored) {}
    }
  }

  static void cancel(Context x, String num) {
    AlarmManager am = x.getSystemService(AlarmManager.class);
    if (am != null) {
      am.cancel(alarmIntent(x, num, ""));
      try { am.cancel(PendingIntent.getBroadcast(x, legacyCode(num),
          new Intent(x, ReminderReceiver.class), PendingIntent.FLAG_IMMUTABLE)); } catch (Exception ignored) {}
    }
    NotificationManager nm = x.getSystemService(NotificationManager.class);
    if (nm != null) nm.cancel(code(num));
  }

  @Override public void onReceive(Context x, Intent i) {
    String num = i.getStringExtra("num");
    String name = i.getStringExtra("name");
    if (num == null || num.isEmpty()) return;
    String act = i.getAction();
    NotificationManager nm = x.getSystemService(NotificationManager.class);
    if (ACT_CALL.equals(act)) {
      boolean placed = x.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
          && CallService.placeCallAnon(x, num);
      if (!placed) return; // Erinnerung + Notification bleiben, wenn Waehlen fehlschlaegt
      if (nm != null) nm.cancel(code(num));
      try {
        android.content.SharedPreferences p = x.getSharedPreferences("g", 0);
        org.json.JSONObject cfg = new org.json.JSONObject(p.getString("cfg", "{}"));
        org.json.JSONObject rem = cfg.optJSONObject("rem");
        if (rem != null) {
          java.util.List<String> del = new java.util.ArrayList<>();
          java.util.Iterator<String> ks = rem.keys();
          while (ks.hasNext()) {
            String k = ks.next(); org.json.JSONObject r = rem.optJSONObject(k);
            if (r != null && CallService.norm(num).equals(CallService.norm(r.optString("p", "")))
                && r.optLong("t", 0) <= System.currentTimeMillis() + 120000) del.add(k);
          }
          for (String k : del) rem.remove(k);
          if (!del.isEmpty()) p.edit().putString("cfg", cfg.toString()).apply();
        }
      } catch (Exception ignored) {}
      return;
    }
    if (ACT_SNOOZE.equals(act)) {
      if (nm != null) nm.cancel(code(num));
      long when = System.currentTimeMillis() + 15 * 60 * 1000L;
      schedule(x, num, name == null ? "" : name, when);
      // Gespeicherte Erinnerung mitziehen, damit die App die neue Zeit zeigt.
      try {
        android.content.SharedPreferences p = x.getSharedPreferences("g", 0);
        org.json.JSONObject cfg = new org.json.JSONObject(p.getString("cfg", "{}"));
        org.json.JSONObject rem = cfg.optJSONObject("rem");
        if (rem != null) {
          java.util.Iterator<String> ks = rem.keys();
          while (ks.hasNext()) {
            org.json.JSONObject r = rem.optJSONObject(ks.next());
            if (r != null && CallService.norm(num).equals(CallService.norm(r.optString("p", "")))) r.put("t", when);
          }
          p.edit().putString("cfg", cfg.toString()).apply();
        }
      } catch (Exception ignored) {}
      return;
    }
    if (nm == null) return;
    // Geister-Alarm-Schutz: Erinnerung wurde geloescht/importiert ersetzt -> nicht feuern.
    // Bei kaputter cfg lieber zeigen als verschlucken.
    try {
      org.json.JSONObject cfg = new org.json.JSONObject(
          x.getSharedPreferences("g", 0).getString("cfg", "{}"));
      org.json.JSONObject rem = cfg.optJSONObject("rem");
      if (rem != null) {
        boolean known = false;
        java.util.Iterator<String> ks = rem.keys();
        while (ks.hasNext()) {
          org.json.JSONObject r = rem.optJSONObject(ks.next());
          if (r != null && CallService.norm(num).equals(CallService.norm(r.optString("p", "")))
              && r.optLong("t", 0) <= System.currentTimeMillis() + 120000) { known = true; break; }
        }
        if (!known) return;
      }
    } catch (Exception ignored) {}
    NotificationChannel ch = new NotificationChannel("reminders", Lang.t(x, "Rückruf-Erinnerungen", "Callback reminders", "Recordatorios de devolución", "Rappels de rappel", "折り返しリマインダー", "Geri arama hatırlatıcıları"),
        NotificationManager.IMPORTANCE_HIGH);
    ch.setDescription(Lang.t(x, "Erinnerungen, jemanden zurückzurufen", "Reminders to call someone back", "Recordatorios para devolver una llamada", "Rappels pour rappeler quelqu'un", "折り返しのリマインダー", "Birini geri arama hatırlatıcıları"));
    nm.createNotificationChannel(ch);
    Intent open = new Intent(x, MainActivity.class)
        .setData(Uri.fromParts("tel", num, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    PendingIntent content = PendingIntent.getActivity(x, code(num), open,
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent call = PendingIntent.getBroadcast(x, code(num) + 200000,
        new Intent(x, ReminderReceiver.class).setAction(ACT_CALL).putExtra("num", num).putExtra("name", name),
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent snooze = PendingIntent.getBroadcast(x, code(num) + 300000,
        new Intent(x, ReminderReceiver.class).setAction(ACT_SNOOZE).putExtra("num", num).putExtra("name", name),
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    String who = (name == null || name.isEmpty()) ? num : name;
    Notification n = new Notification.Builder(x, "reminders")
        .setSmallIcon(android.R.drawable.sym_action_call)
        .setContentTitle(Lang.t(x, "Rückruf: ", "Call back: ", "Devolver llamada: ", "Rappeler : ", "折り返し：", "Geri ara: ") + who)
        .setContentText(num)
        .setContentIntent(content)
        .setAutoCancel(true)
        .setCategory(Notification.CATEGORY_REMINDER)
        .addAction(new Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(x, android.R.drawable.sym_action_call),
            Lang.t(x, "Anrufen", "Call", "Llamar", "Appeler", "発信", "Ara"), call).build())
        .addAction(new Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(x, android.R.drawable.ic_lock_idle_alarm),
            Lang.t(x, "In 15 Min.", "In 15 min", "En 15 min", "Dans 15 min", "15分後", "15 dk içinde"), snooze).build())
        .build();
    nm.notify(code(num), n);
  }
}
