package com.glass.dialer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import org.json.JSONObject;
import java.util.Iterator;

/** Stellt Rueckruf-Erinnerungen nach einem Neustart wieder her. */
public class BootReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context x, Intent i) {
    String a=i.getAction();
    if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
    try {
      JSONObject cfg = CallService.cfg(x);
      // Geburtstags-Erinnerungen (nur wenn Opt-in an)
      if (cfg.optBoolean("bdayRem", false)) {
        org.json.JSONArray arr = cfg.optJSONArray("bdayAlarms");
        if (arr != null) {
          long nowB = System.currentTimeMillis();
          for (int k = 0; k < arr.length(); k++) {
            JSONObject r = arr.optJSONObject(k);
            if (r == null) continue;
            long t = r.optLong("t", 0);
            String num = r.optString("p", ""), nm2 = r.optString("n", ""), kind = r.optString("kind", "day");
            if (t > nowB) BirthdayReceiver.schedule(x, num, nm2, kind, t);
            else if (Intent.ACTION_BOOT_COMPLETED.equals(a) && t > nowB - 12L * 3600 * 1000 && !num.isEmpty()) {
              new BirthdayReceiver().onReceive(x, new Intent()
                  .putExtra("num", num).putExtra("name", nm2)
                  .putExtra("kind", kind).putExtra("when", t));
            }
          }
        }
      }
      JSONObject rem = cfg.optJSONObject("rem");
      if (rem == null) return;
      long now = System.currentTimeMillis();
      Iterator<String> keys = rem.keys();
      while (keys.hasNext()) {
        JSONObject r = rem.optJSONObject(keys.next());
        if (r == null) continue;
        long t = r.optLong("t", 0);
        String num = r.optString("p", ""), nm2 = r.optString("n", "");
        if (t > now) ReminderReceiver.schedule(x, num, nm2, t);
        else if (Intent.ACTION_BOOT_COMPLETED.equals(a) && t > now - 12L * 3600 * 1000 && !num.isEmpty()) {
          // Waehrend Neustart/Update verpasst: einmal zeigen statt still verwerfen.
          new ReminderReceiver().onReceive(x,
              new Intent().putExtra("num", num).putExtra("name", nm2));
        }
      }
    } catch (Exception ignored) {}
  }
}
