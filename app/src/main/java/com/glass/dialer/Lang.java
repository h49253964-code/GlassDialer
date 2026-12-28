package com.glass.dialer;

import android.content.Context;
import org.json.JSONObject;

/** v12.3: Sprache fuer native Texte (Benachrichtigungen, Warnungen).
 *  Standard bei Neuinstallation (keine gespeicherte Config) ist Englisch;
 *  bestehende Nutzer ohne Sprach-Einstellung behalten Deutsch. */
final class Lang {
  private Lang() {}

  static String code(Context x) {
    try {
      String raw = x.getSharedPreferences("g", 0).getString("cfg", "{}");
      JSONObject c = new JSONObject(raw == null ? "{}" : raw);
      String l = c.optString("lang", "");
      if (l.equals("en") || l.equals("de") || l.equals("es")
          || l.equals("fr") || l.equals("ja") || l.equals("tr")) return l;
      return c.length() > 0 ? "de" : "en";
    } catch (Exception e) {
      return "en";
    }
  }

  /** de, en, es, fr, ja, tr */
  static String t(Context x, String de, String en, String es, String fr, String ja, String tr) {
    switch (code(x)) {
      case "de": return de;
      case "es": return es;
      case "fr": return fr;
      case "ja": return ja;
      case "tr": return tr;
      default: return en;
    }
  }
}
