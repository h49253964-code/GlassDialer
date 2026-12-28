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
import java.util.Calendar;

/** Geburtstags-Erinnerungen (Opt-in): Alarm -> Benachrichtigung mit
 *  Anrufen-/Nachricht-Aktion. kind: "day" = am Geburtstag 9 Uhr,
 *  "eve" = am Vorabend 18 Uhr. Nach dem Feuern wird direkt das
 *  naechste Jahr gestellt, damit nichts verloren geht. */
public class BirthdayReceiver extends BroadcastReceiver {
  static final String ACT_CALL = "com.glass.dialer.BDAY_CALL";
  static final String ACT_SMS = "com.glass.dialer.BDAY_SMS";

  static int code(String num, String kind) {
    String n = CallService.norm(num == null ? "" : num) + "|" + (kind == null ? "" : kind);
    return 5000000 + (n.hashCode() & 0x3FFFFF);
  }

  static PendingIntent alarmIntent(Context x, String num, String name, String kind, long when) {
    Intent i = new Intent(x, BirthdayReceiver.class)
        .putExtra("num", num).putExtra("name", name)
        .putExtra("kind", kind).putExtra("when", when);
    return PendingIntent.getBroadcast(x, code(num, kind), i,
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }

  static void schedule(Context x, String num, String name, String kind, long when) {
    if (num == null || num.isEmpty() || when <= System.currentTimeMillis()) return;
    AlarmManager am = x.getSystemService(AlarmManager.class);
    if (am == null) return;
    PendingIntent pi = alarmIntent(x, num, name, kind, when);
    try {
      if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
      } else {
        am.setWindow(AlarmManager.RTC_WAKEUP, when, 10 * 60 * 1000L, pi);
      }
    } catch (Exception e) {
      try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi); } catch (Exception ignored) {}
    }
  }

  static void cancel(Context x, String num, String kind) {
    AlarmManager am = x.getSystemService(AlarmManager.class);
    if (am != null) am.cancel(alarmIntent(x, num, "", kind, 0));
    NotificationManager nm = x.getSystemService(NotificationManager.class);
    if (nm != null) nm.cancel(code(num, kind));
  }

  @Override public void onReceive(Context x, Intent i) {
    String num = i.getStringExtra("num");
    String name = i.getStringExtra("name");
    String kind = i.getStringExtra("kind");
    if (num == null || num.isEmpty()) return;
    if (kind == null) kind = "day";
    NotificationManager nm = x.getSystemService(NotificationManager.class);
    String act = i.getAction();
    if (ACT_CALL.equals(act)) {
      boolean placed = x.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
          && CallService.placeCallAnon(x, num);
      if (placed && nm != null) nm.cancel(code(num, kind));
      return;
    }
    if (ACT_SMS.equals(act)) {
      try {
        x.startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(num)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        if (nm != null) nm.cancel(code(num, kind));
      } catch (Exception ignored) {}
      return;
    }
    // Geister-Alarm-Schutz: nur feuern, wenn die Erinnerung noch in der
    // Config steht (Opt-in an). Bei kaputter Config lieber zeigen.
    long when = i.getLongExtra("when", 0);
    try {
      org.json.JSONObject cfg = new org.json.JSONObject(
          x.getSharedPreferences("g", 0).getString("cfg", "{}"));
      if (!cfg.optBoolean("bdayRem", false)) return;
      org.json.JSONArray arr = cfg.optJSONArray("bdayAlarms");
      if (arr != null) {
        boolean known = false;
        for (int k = 0; k < arr.length(); k++) {
          org.json.JSONObject r = arr.optJSONObject(k);
          if (r != null && CallService.norm(num).equals(CallService.norm(r.optString("p", "")))
              && kind.equals(r.optString("kind", ""))
              && r.optLong("t", 0) <= System.currentTimeMillis() + 120000) { known = true; break; }
        }
        if (!known) return;
      }
    } catch (Exception ignored) {}
    // Naechstes Jahr direkt wieder stellen + Config mitziehen.
    try {
      Calendar c = Calendar.getInstance();
      c.setTimeInMillis(when > 0 ? when : System.currentTimeMillis());
      c.add(Calendar.YEAR, 1);
      long next = c.getTimeInMillis();
      schedule(x, num, name == null ? "" : name, kind, next);
      android.content.SharedPreferences p = x.getSharedPreferences("g", 0);
      org.json.JSONObject cfg = new org.json.JSONObject(p.getString("cfg", "{}"));
      org.json.JSONArray arr = cfg.optJSONArray("bdayAlarms");
      if (arr != null) {
        for (int k = 0; k < arr.length(); k++) {
          org.json.JSONObject r = arr.optJSONObject(k);
          if (r != null && CallService.norm(num).equals(CallService.norm(r.optString("p", "")))
              && kind.equals(r.optString("kind", ""))) r.put("t", next);
        }
        p.edit().putString("cfg", cfg.toString()).apply();
      }
    } catch (Exception ignored) {}
    if (nm == null) return;
    NotificationChannel ch = new NotificationChannel("birthdays",
        Lang.t(x, "Geburtstags-Erinnerungen", "Birthday reminders", "Recordatorios de cumpleaños",
            "Rappels d'anniversaire", "誕生日リマインダー", "Doğum günü hatırlatıcıları"),
        NotificationManager.IMPORTANCE_HIGH);
    nm.createNotificationChannel(ch);
    Intent open = new Intent(x, MainActivity.class)
        .setData(Uri.fromParts("tel", num, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    PendingIntent content = PendingIntent.getActivity(x, code(num, kind), open,
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent call = PendingIntent.getBroadcast(x, code(num, kind) + 200000,
        new Intent(x, BirthdayReceiver.class).setAction(ACT_CALL)
            .putExtra("num", num).putExtra("name", name).putExtra("kind", kind),
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent sms = PendingIntent.getBroadcast(x, code(num, kind) + 300000,
        new Intent(x, BirthdayReceiver.class).setAction(ACT_SMS)
            .putExtra("num", num).putExtra("name", name).putExtra("kind", kind),
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    String who = (name == null || name.isEmpty()) ? num : name;
    boolean eve = "eve".equals(kind);
    Notification n = new Notification.Builder(x, "birthdays")
        .setSmallIcon(android.R.drawable.sym_action_call)
        .setContentTitle(Lang.t(x, "Geburtstag: ", "Birthday: ", "Cumpleaños: ",
            "Anniversaire : ", "誕生日：", "Doğum günü: ") + who)
        .setContentText(eve
            ? Lang.t(x, "Morgen Geburtstag", "Birthday tomorrow", "Cumpleaños mañana",
                "Anniversaire demain", "明日が誕生日", "Yarın doğum günü")
            : Lang.t(x, "Heute Geburtstag", "Birthday today", "Cumpleaños hoy",
                "Anniversaire aujourd'hui", "今日が誕生日", "Bugün doğum günü"))
        .setContentIntent(content)
        .setAutoCancel(true)
        .setCategory(Notification.CATEGORY_REMINDER)
        .addAction(new Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(x, android.R.drawable.sym_action_call),
            Lang.t(x, "Anrufen", "Call", "Llamar", "Appeler", "発信", "Ara"), call).build())
        .addAction(new Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(x, android.R.drawable.sym_action_email),
            Lang.t(x, "Nachricht", "Message", "Mensaje", "Message", "メッセージ", "Mesaj"), sms).build())
        .build();
    nm.notify(code(num, kind), n);
  }
}
