package com.glass.dialer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/** v16.4: Optionale Anrufaufzeichnung (Opt-in, Standard aus).
 *  Ehrliche Grenze: Android gibt Drittanbieter-Apps keinen Zugriff auf die
 *  Telefon-Audiospur (VOICE_CALL/CAPTURE_AUDIO_OUTPUT sind privilegiert,
 *  der Samsung-Dialer ist System-App). Wir versuchen die bestmoegliche
 *  nicht-privilegierte Quelle; je nach Geraet ist damit nur die eigene
 *  Stimme zu hoeren oder die Aufnahme bleibt stumm. Dateien bleiben lokal
 *  im App-Speicher, keine Cloud, kein Upload. */
final class Rec {
  private Rec() {}
  private static MediaRecorder mr;
  private static File curFile;
  private static long startedAt;
  private static String state = "off";
  private static MediaPlayer mp;
  private static String playing = "";

  static File dir(Context x) {
    File d = new File(x.getFilesDir(), "recordings");
    if (!d.exists()) d.mkdirs();
    return d;
  }

  static boolean enabled(Context x) {
    try {
      JSONObject c = CallService.cfg(x);
      return c.optBoolean("callRec", false);
    } catch (Exception e) { return false; }
  }

  static String state() { return mr != null ? "recording" : state; }

  private static String fileName(String num, String tag) {
    String n = num == null ? "" : num.replaceAll("[^0-9]", "");
    if (n.isEmpty()) n = "unknown";
    if (n.length() > 20) n = n.substring(0, 20);
    String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
    return "rec_" + ts + "_" + n + "_" + tag + ".m4a";
  }

  /** Start bei verbundenem Anruf. Fehler setzen nur den Status, der Anruf
   *  laeuft immer normal weiter. */
  static synchronized void start(Context x, String name, String num) {
    if (mr != null) { resume(); return; }
    if (!enabled(x)) { state = "off"; return; }
    if (x.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED) { state = "error"; return; }
    stopPlay();
    int[] sources = { MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                      MediaRecorder.AudioSource.VOICE_RECOGNITION,
                      MediaRecorder.AudioSource.MIC };
    String[] tags = { "vc", "vr", "mic" };
    for (int i = 0; i < sources.length; i++) {
      File f = new File(dir(x), fileName(num, tags[i]));
      int k = 1;
      while (f.exists()) {
        String base = fileName(num, tags[i]);
        f = new File(dir(x), base.substring(0, base.length() - 4) + "_" + (k++) + ".m4a");
      }
      MediaRecorder r = new MediaRecorder();
      try {
        r.setAudioSource(sources[i]);
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        r.setAudioSamplingRate(44100);
        r.setAudioEncodingBitRate(96000);
        r.setOutputFile(f.getAbsolutePath());
        r.prepare();
        r.start();
        mr = r; curFile = f; startedAt = System.currentTimeMillis();
        state = "recording";
        return;
      } catch (Exception e) {
        try { r.release(); } catch (Exception ignored) {}
        if (f.exists()) f.delete();
      }
    }
    state = "error";
  }

  static synchronized void pause() {
    if (mr != null) { try { mr.pause(); } catch (Exception ignored) {} }
  }

  static synchronized void resume() {
    if (mr != null) { try { mr.resume(); } catch (Exception ignored) {} }
  }

  static synchronized void stop() {
    if (mr == null) { if (!"error".equals(state)) state = "off"; return; }
    MediaRecorder r = mr; mr = null;
    File f = curFile; curFile = null;
    boolean ok = true;
    try { r.stop(); } catch (Exception e) { ok = false; }
    try { r.release(); } catch (Exception ignored) {}
    // Zu kurz / leer / kaputt: Datei verwerfen statt Muell zu behalten.
    if (!ok || f == null || !f.exists() || f.length() < 2048
        || System.currentTimeMillis() - startedAt < 1000) {
      if (f != null && f.exists()) f.delete();
    }
    state = "off";
  }

  static boolean validName(String name) {
    return name != null && name.matches(
      "rec_[0-9]{8}-[0-9]{6}_[0-9a-z]+_(vc|vr|mic)(_[0-9]+)?\\.m4a");
  }

  static File file(Context x, String name) {
    if (!validName(name)) return null;
    File f = new File(dir(x), name);
    try {
      if (!dir(x).getCanonicalPath().equals(f.getCanonicalFile().getParent())) return null;
    } catch (Exception e) { return null; }
    return f;
  }

  private static long durationSec(File f) {
    MediaMetadataRetriever m = new MediaMetadataRetriever();
    try {
      m.setDataSource(f.getAbsolutePath());
      String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
      return d == null ? 0 : Math.round(Long.parseLong(d) / 1000.0);
    } catch (Exception e) { return 0; }
    finally { try { m.release(); } catch (Exception ignored) {} }
  }

  static String list(Context x) {
    JSONArray a = new JSONArray();
    try {
      File[] fs = dir(x).listFiles((d, n) -> validName(n));
      if (fs != null) {
        Arrays.sort(fs, (p, q) -> Long.compare(q.lastModified(), p.lastModified()));
        for (File f : fs) {
          String[] parts = f.getName().split("_");
          String num = parts.length > 2 && !"unknown".equals(parts[2]) ? parts[2] : "";
          a.put(new JSONObject()
            .put("f", f.getName()).put("n", num)
            .put("t", f.lastModified()).put("s", f.length())
            .put("d", durationSec(f)));
          if (a.length() >= 200) break;
        }
      }
    } catch (Exception ignored) {}
    return a.toString();
  }

  static synchronized void stopPlay() {
    if (mp != null) {
      try { mp.stop(); } catch (Exception ignored) {}
      try { mp.release(); } catch (Exception ignored) {}
      mp = null;
    }
    playing = "";
  }

  static String playing() { return playing; }

  /** true = spielt jetzt, false = gestoppt oder Fehler. */
  static synchronized boolean play(Context x, String name) {
    if (name != null && name.equals(playing)) { stopPlay(); return false; }
    File f = file(x, name);
    if (f == null || !f.exists()) return false;
    stopPlay();
    try {
      mp = new MediaPlayer();
      mp.setDataSource(f.getAbsolutePath());
      mp.setOnCompletionListener(m -> stopPlay());
      mp.prepare();
      mp.start();
      playing = name;
      return true;
    } catch (Exception e) { stopPlay(); return false; }
  }

  static void share(Context x, String name) {
    File f = file(x, name);
    if (f == null || !f.exists()) return;
    try {
      Uri u = Uri.parse("content://com.glass.dialer.files/rec/" + name);
      Intent i = new Intent(Intent.ACTION_SEND).setType("audio/mp4")
        .putExtra(Intent.EXTRA_STREAM, u)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      x.startActivity(Intent.createChooser(i,
        Lang.t(x, "Aufnahme teilen", "Share recording", "Compartir grabación",
               "Partager l'enregistrement", "録音を共有", "Kaydı paylaş")));
    } catch (Exception ignored) {}
  }

  static synchronized boolean delete(Context x, String name) {
    File f = file(x, name);
    if (f == null || !f.exists()) return false;
    if (name.equals(playing)) stopPlay();
    return f.delete();
  }
}
