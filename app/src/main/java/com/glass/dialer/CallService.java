package com.glass.dialer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.ContactsContract;
import android.telecom.Call;
import android.telecom.Connection;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import android.telecom.VideoProfile;
import org.json.JSONArray;
import org.json.JSONObject;

public class CallService extends InCallService {
  public interface L { void onCall(String state,String name,String num); void onSecond(String kind,String name,String num); }
  static L listener; static Call current, second; static CallService inst;
  static String lname="", lnum="", lrisk="", sname="", snum="", skind=""; static long ownCallAt;
  Ringtone rt; boolean launched, spk, wasRinging, answered, own, silenced; int oldVol=-1; PowerManager.WakeLock wl;

  final Call.Callback cb=new Call.Callback(){ @Override public void onStateChanged(Call c,int s){ if(c==second) push2(); else if(c==current) upd(c); } };

  @Override public void onCallAdded(Call c){
    inst=this;
    if(current!=null){
      if(second!=null||current.getState()==Call.STATE_RINGING){ if(c.getState()==Call.STATE_RINGING) c.reject(false,null); else c.disconnect(); return; }
      c.registerCallback(cb);
      Uri h2=c.getDetails().getHandle(); String n2=h2!=null?Uri.decode(h2.getSchemeSpecificPart()):""; String nm2=lookup(n2);
      if(c.getState()==Call.STATE_RINGING){
        String r2=risk(this,n2,nm2,Build.VERSION.SDK_INT>=30?c.getDetails().getCallerNumberVerificationStatus():0);
        if(!r2.isEmpty()&&cfg(this).optInt("scam",1)==2){ blog(this,n2,r2); c.reject(false,null); return; }
        second=c; snum=n2; sname=nm2; skind="waiting"; waitBeep(); push2(); }
      else { second=current; snum=lnum; sname=lname; skind="held"; current=c; lnum=n2; lname=nm2; lrisk=""; own=true; answered=false; wasRinging=false; upd(c); push2(); }
      return;
    }
    current=c; launched=false; spk=false; wasRinging=c.getState()==Call.STATE_RINGING; answered=false; silenced=false; own=System.currentTimeMillis()-ownCallAt<8000&&c.getState()!=Call.STATE_RINGING; c.registerCallback(cb);
    Uri h=c.getDetails().getHandle();
    lnum=h!=null?Uri.decode(h.getSchemeSpecificPart()):"";
    lname=lookup(lnum);
    lrisk=c.getState()==Call.STATE_RINGING?risk(this,lnum,lname,Build.VERSION.SDK_INT>=30?c.getDetails().getCallerNumberVerificationStatus():0):"";
    if(!lrisk.isEmpty()&&cfg(this).optInt("scam",1)==2){ blog(this,lnum,lrisk); c.reject(false,null); return; }
    upd(c);
  }
  @Override public void onCallRemoved(Call c){
    if(c==second){ c.unregisterCallback(cb); android.telecom.DisconnectCause dc2=c.getDetails().getDisconnectCause(); if(skind.equals("waiting")&&dc2!=null&&dc2.getCode()==android.telecom.DisconnectCause.MISSED) missed(sname,snum); second=null; skind=""; push2(); return; }
    if(c!=current) return;
    c.unregisterCallback(cb); stopRing(); prox(false); voice(false); Rec.stop();
    android.telecom.DisconnectCause dc=c.getDetails().getDisconnectCause();
    if(wasRinging&&!answered&&dc!=null&&dc.getCode()==android.telecom.DisconnectCause.MISSED) missed();
    if(second!=null){
      Call p=second; boolean waiting=skind.equals("waiting");
      second=null; skind=""; current=p; lname=sname; lnum=snum; lrisk=""; sname=""; snum="";
      if(waiting){ wasRinging=true; answered=false; silenced=false; startRing(); upd(p); }
      else { try{ if(p.getState()==Call.STATE_HOLDING) p.unhold(); }catch(Exception e){} notif(0); push(); if(p.getState()==Call.STATE_ACTIVE) Rec.start(this,lname,lnum); }
      push2(); return;
    }
    getSystemService(NotificationManager.class).cancel(7);
    launched=false;
    if(listener!=null) listener.onCall("ended",lname,lnum);
    if(current==c) current=null;
  }

  void waitBeep(){ try{ final android.media.ToneGenerator tg=new android.media.ToneGenerator(AudioManager.STREAM_VOICE_CALL,70);
    tg.startTone(android.media.ToneGenerator.TONE_SUP_CALL_WAITING,800);
    new Handler(Looper.getMainLooper()).postDelayed(tg::release,1000); }catch(Exception e){} }

  void upd(Call c){
    int s=c.getState();
    if(s==Call.STATE_ACTIVE) answered=true;
    // v16.4: optionale Aufzeichnung (Opt-in, Standard aus, siehe Rec.java)
    if(s==Call.STATE_ACTIVE) Rec.start(this,lname,lnum);
    else if(s==Call.STATE_HOLDING) Rec.pause();
    else if(s==Call.STATE_DISCONNECTED||s==Call.STATE_DISCONNECTING) Rec.stop();
    if(s==Call.STATE_ACTIVE||s==Call.STATE_DIALING) prox(!spk);
    if(s==Call.STATE_RINGING){ startRing(); if(listener==null) notif(1); open(); }
    else { stopRing(); if(s!=Call.STATE_DISCONNECTED){ notif(!own&&(s==Call.STATE_DIALING||s==Call.STATE_CONNECTING)?2:0); open(); } }
    push();
  }
  Intent ui(){ return new Intent(this,InCallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP); }
  void open(){ if(launched) return; launched=true; if(listener!=null) return;
    try{ android.app.ActivityOptions o=android.app.ActivityOptions.makeCustomAnimation(this,android.R.anim.fade_in,android.R.anim.fade_out); startActivity(ui(),o.toBundle()); }catch(Exception e){} }

  /** mode 0: ruhige Dauer-Benachrichtigung, 1: eingehend (laut, Vollbild), 2: Anruf aus fremder App (Vollbild, damit die Oberflaeche erscheint) */
  void notif(int mode){
    NotificationManager nm=getSystemService(NotificationManager.class);
    boolean loud=mode!=0;
    NotificationChannel ch=new NotificationChannel("call",Lang.t(this,"Anrufe","Calls","Llamadas","Appels","通話","Aramalar"),NotificationManager.IMPORTANCE_HIGH);
    ch.setSound(null,null); ch.enableVibration(false); nm.createNotificationChannel(ch);
    NotificationChannel q=new NotificationChannel("ongoing",Lang.t(this,"Laufendes Gespräch","Ongoing call","Llamada en curso","Appel en cours","通話中","Devam eden arama"),NotificationManager.IMPORTANCE_LOW);
    q.setSound(null,null); q.enableVibration(false); nm.createNotificationChannel(q);
    PendingIntent pi=PendingIntent.getActivity(this,0,ui(),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    Notification.Builder b=new Notification.Builder(this,loud?"call":"ongoing").setSmallIcon(android.R.drawable.sym_action_call)
      .setContentTitle(lname.isEmpty()?lnum:lname).setContentText(mode==1?Lang.t(this,"Eingehender Anruf","Incoming call","Llamada entrante","Appel entrant","着信中","Gelen arama"):Lang.t(this,"Laufendes Gespräch","Ongoing call","Llamada en curso","Appel en cours","通話中","Devam eden arama"))
      .setContentIntent(pi).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_CALL);
    if(loud) b.setFullScreenIntent(pi,true);
    if(mode==1){ b.addAction(action(Lang.t(this,"Ablehnen","Decline","Rechazar","Refuser","拒否","Reddet"),2)); b.addAction(action(Lang.t(this,"Annehmen","Answer","Responder","Répondre","応答","Cevapla"),1)); } else b.addAction(action(Lang.t(this,"Auflegen","Hang up","Colgar","Raccrocher","切る","Kapat"),2));
    nm.notify(7,b.build());
  }

  Notification.Action action(String t,int a){
    PendingIntent p=PendingIntent.getBroadcast(this,a,new Intent(this,ActionReceiver.class).putExtra("a",a),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,android.R.drawable.sym_action_call),t,p).build();
  }

  /** Naeherungssensor: Display aus am Ohr (verhindert Wangen-Touches). */
  void prox(boolean on){
    try{
      PowerManager pm=getSystemService(PowerManager.class);
      if(wl==null){
        if(!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return;
        wl=pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,"glass:prox"); wl.setReferenceCounted(false);
      }
      if(on&&!wl.isHeld()) wl.acquire(4*60*60*1000L); else if(!on&&wl.isHeld()) wl.release();
    }catch(Exception e){}
  }

  /** Sprache+: Hoerer-Lautstaerke auf Maximum + Geraete-Rauschunterdrueckung (falls vom Hersteller unterstuetzt). */
  void voice(boolean on){
    AudioManager am=getSystemService(AudioManager.class);
    try{
      if(on){
        if(oldVol<0) oldVol=am.getStreamVolume(AudioManager.STREAM_VOICE_CALL);
        am.setStreamVolume(AudioManager.STREAM_VOICE_CALL,am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL),0);
        am.setParameters("noise_suppression=on");
      } else if(oldVol>=0){
        am.setStreamVolume(AudioManager.STREAM_VOICE_CALL,oldVol,0); oldVol=-1;
        am.setParameters("noise_suppression=off");
      }
    }catch(Exception e){}
  }

  Uri ringUri(){
    String s=getSharedPreferences("g",0).getString("rt","");
    if(s.equals("silent")) return null;
    return s.isEmpty()?RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE):Uri.parse(s);
  }

  static JSONObject cfg(Context x){
    try{ return new JSONObject(x.getSharedPreferences("g",0).getString("cfg","{}")); }catch(Exception e){ return new JSONObject(); }
  }
  static String norm(String s){
    if(s==null) return "";
    s=s.replaceAll("[^0-9+]","");
    s=s.replaceFirst("^00(49|43|41)0","00$1");
    s=s.replaceFirst("^\\+(49|43|41)0","+$1");
    if(s.startsWith("+49")) return "0"+s.substring(3);
    if(s.startsWith("0049")) return "0"+s.substring(4);
    if(s.startsWith("00")) return "+"+s.substring(2);
    return s;
  }
  /** Anruf mit Anon-Regel (#31# nur bei echten Nummern) fuer alle Einstiege. */
  static boolean placeCallAnon(android.content.Context x,String n0){
    if(current!=null) return false;
    if(n0==null||n0.trim().isEmpty()) return false;
    boolean anon=cfg(x).optBoolean("anon",false)
      &&n0.replaceAll("[^0-9]","").length()>=6&&!n0.startsWith("#")&&!n0.startsWith("*")
      &&!n0.matches("(112|110|911|999|115)");
    ownCallAt=System.currentTimeMillis();
    try{ x.getSystemService(android.telecom.TelecomManager.class)
      .placeCall(android.net.Uri.fromParts("tel",anon?"#31#"+n0:n0,null),new android.os.Bundle()); return true;
    }catch(Exception e){ return false; }
  }
  static final String[] PRE={"0900","0137","0190","+224","+225","+232","+233","+216"};
  /** Leer = unauffaellig, sonst Grund. */
  static String risk(Context x,String num,String name,int ver){
    JSONObject c=cfg(x);
    String n=norm(num);
    // Eigene Blockliste gilt immer, auch wenn der Spam-Schutz aus ist.
    JSONArray bl=c.optJSONArray("bl");
    if(bl!=null) for(int i=0;i<bl.length();i++){ String b=norm(bl.optString(i)); if(b.length()>=3&&(n.equals(b)||(b.length()>=4&&n.startsWith(b)))) return Lang.t(x,"Von dir blockiert","Blocked by you","Bloqueado por ti","Bloqué par vous","あなたがブロックしました","Senin tarafından engellendi"); }
    // Spoofing-Warnung schlaegt die Whitelist (gefaelschte Nummer darf nicht durch).
    if(Build.VERSION.SDK_INT>=30&&ver==Connection.VERIFICATION_STATUS_FAILED) return Lang.t(x,"Nummer wahrscheinlich gefälscht","Number likely spoofed","Número probablemente falsificado","Numéro probablement usurpé","番号が偽装されている可能性があります","Numara muhtemelen sahte");
    if(c.optInt("scam",1)==0) return "";
    // v14.0 Whitelist: exakte Nummern warnen/blocken nie (kein Praefix-Match).
    JSONArray wl=c.optJSONArray("wl");
    if(wl!=null) for(int i=0;i<wl.length();i++){ String b=norm(wl.optString(i)); if(b.length()>=3&&n.equals(b)) return ""; }
    if(!name.isEmpty()) return "";
    int q=c.optInt("qh",0);
    if(q>0){ int hr=java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); int a=q==1?22:(q==2?23:21), e=q==1?7:(q==2?6:8); if(hr>=a||hr<e) return Lang.t(x,"Ruhezeit","Quiet hours","Horas de silencio","Heures calmes","静音時間","Sessiz saatler"); }
    if(n.isEmpty()&&c.optBoolean("unk",false)) return Lang.t(x,"Unterdrückte Nummer","Withheld number","Número oculto","Numéro masqué","非通知番号","Gizli numara");
    if(c.optBoolean("pre",true)) for(String p:PRE) if(n.startsWith(p)) return Lang.t(x,"Verdächtige Vorwahl ","Suspicious area code ","Prefijo sospechoso ","Indicatif suspect ","不審な市外局番 ","Şüpheli alan kodu ")+p;
    return "";
  }
  static String lookup(Context x,String n){
    if(n.isEmpty()||x.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED) return "";
    Uri u=Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(n));
    try(Cursor c=x.getContentResolver().query(u,new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME},null,null,null)){
      if(c!=null&&c.moveToFirst()&&c.getString(0)!=null) return c.getString(0);
    }catch(Exception e){}
    return "";
  }
  static void blog(Context x,String num,String why){
    try{
      SharedPreferences p=x.getSharedPreferences("g",0);
      JSONArray old=new JSONArray(p.getString("blog","[]")), n=new JSONArray();
      n.put(new JSONObject().put("p",num.isEmpty()?Lang.t(x,"Unbekannt","Unknown","Desconocido","Inconnu","不明","Bilinmeyen"):num).put("t",System.currentTimeMillis()).put("w",why));
      for(int i=0;i<old.length()&&i<49;i++) n.put(old.get(i));
      p.edit().putString("blog",n.toString()).apply();
    }catch(Exception e){}
    NotificationManager nm=x.getSystemService(NotificationManager.class);
    NotificationChannel ch=new NotificationChannel("call",Lang.t(x,"Anrufe","Calls","Llamadas","Appels","通話","Aramalar"),NotificationManager.IMPORTANCE_HIGH); ch.setSound(null,null); ch.enableVibration(false);
    nm.createNotificationChannel(ch);
    nm.notify(8,new Notification.Builder(x,"call").setSmallIcon(android.R.drawable.ic_dialog_alert)
      .setContentTitle(Lang.t(x,"Spam-Anruf blockiert","Spam call blocked","Llamada spam bloqueada","Appel spam bloqué","迷惑電話をブロックしました","Spam arama engellendi")).setContentText((num.isEmpty()?"":num+" – ")+why).setAutoCancel(true).build());
  }
  static int dtmfGen;
  static void dtmf(char ch){
    try{ Call c=current; if(c==null||c.getState()!=Call.STATE_ACTIVE) return;
    c.playDtmfTone(ch); final int g=++dtmfGen;
    new Handler(Looper.getMainLooper()).postDelayed(()->{ try{ Call z=current; if(z!=null&&g==dtmfGen) z.stopDtmfTone(); }catch(Exception e){} },160);
    }catch(Exception e){}
  }

  void missed(){ missed(lname,lnum); }
  void missed(String name,String num){
    NotificationManager nm=getSystemService(NotificationManager.class);
    nm.createNotificationChannel(new NotificationChannel("missed",Lang.t(this,"Verpasste Anrufe","Missed calls","Llamadas perdidas","Appels manqués","不在着信","Kaçırılan aramalar"),NotificationManager.IMPORTANCE_DEFAULT));
    PendingIntent pi=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    Notification.Builder b=new Notification.Builder(this,"missed").setSmallIcon(android.R.drawable.sym_call_missed)
      .setContentTitle(Lang.t(this,"Verpasster Anruf","Missed call","Llamada perdida","Appel manqué","不在着信","Kaçırılan arama")).setContentText(name.isEmpty()?num:name).setContentIntent(pi).setAutoCancel(true);
    if(!num.isEmpty()){
      PendingIntent cb=PendingIntent.getBroadcast(this,42,
        new Intent(this,ReminderReceiver.class).setAction(ReminderReceiver.ACT_CALL).putExtra("num",num).putExtra("name",name),
        PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
      b.addAction(new Notification.Action.Builder(
        android.graphics.drawable.Icon.createWithResource(this,android.R.drawable.sym_action_call),
        Lang.t(this,"Zurückrufen","Call back","Devolver llamada","Rappeler","かけ直す","Geri ara"),cb).build());
    }
    nm.notify(9,b.build());
  }

  SensorManager sm; SensorEventListener sl; final Handler hd=new Handler(Looper.getMainLooper()); float rv;

  /** Umdrehen = Ruhe: Display nach unten legt den Klingelton stumm. */
  void startFlip(){
    try{
      if(sl!=null) return;
      sm=getSystemService(SensorManager.class); Sensor a=sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER); if(a==null) return;
      sl=new SensorEventListener(){
        @Override public void onSensorChanged(SensorEvent e){
          if(e.values[2]<-7.5f){ silenced=true; if(rt!=null){ rt.stop(); rt=null; } getSystemService(Vibrator.class).cancel(); stopFlip(); }
        }
        @Override public void onAccuracyChanged(Sensor s,int acc){}
      };
      sm.registerListener(sl,a,SensorManager.SENSOR_DELAY_NORMAL);
    }catch(Exception e){}
  }
  void stopFlip(){ try{ if(sm!=null&&sl!=null) sm.unregisterListener(sl); }catch(Exception e){} sl=null; }

  /** Ansteigender Klingelton. */
  void rise(){
    rv=.15f; try{ rt.setVolume(rv); }catch(Exception e){}
    hd.postDelayed(new Runnable(){ @Override public void run(){
      rv=Math.min(1f,rv+.12f); if(rt==null) return;
      try{ rt.setVolume(rv); }catch(Exception e){}
      if(rv<1f) hd.postDelayed(this,900);
    }},900);
  }

  void startRing(){
    AudioManager am=getSystemService(AudioManager.class);
    if(am.getRingerMode()==AudioManager.RINGER_MODE_SILENT||rt!=null||silenced) return;
    if(am.getRingerMode()==AudioManager.RINGER_MODE_NORMAL&&ringUri()!=null){
      try{ rt=RingtoneManager.getRingtone(this,ringUri()); if(rt!=null){ if(android.os.Build.VERSION.SDK_INT>=28) rt.setLooping(true); rt.play(); } }catch(Exception e){ rt=null; }
      if(rt==null){ try{ rt=RingtoneManager.getRingtone(this,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)); if(rt!=null){ if(android.os.Build.VERSION.SDK_INT>=28) rt.setLooping(true); rt.play(); } }catch(Exception e){ rt=null; } }
      if(rt!=null&&android.os.Build.VERSION.SDK_INT>=28&&cfg(this).optBoolean("rise",false)) rise();
    }
    getSystemService(Vibrator.class).vibrate(VibrationEffect.createWaveform(new long[]{0,700,700},0));
    if(cfg(this).optBoolean("flip",true)) startFlip();
  }
  void stopRing(){ hd.removeCallbacksAndMessages(null); stopFlip();
    if(rt!=null){ try{ rt.stop(); }catch(Exception e){} rt=null; }
    try{ getSystemService(Vibrator.class).cancel(); }catch(Exception e){}
  }

  String lookup(String n){ return lookup(this,n); }

  static void push2(){ if(listener!=null) listener.onSecond(second==null?"":skind,sname,snum); }
  static void swapRoles(){
    Rec.stop();
    Call t=current; current=second; second=t; String x=lname; lname=sname; sname=x; x=lnum; lnum=snum; snum=x;
    skind="held"; lrisk=""; push(); push2();
    if(inst!=null&&current!=null&&current.getState()==Call.STATE_ACTIVE) Rec.start(inst,lname,lnum);
  }

  static void push(){
    Call c=current; if(listener==null) return;
    if(c==null){ listener.onCall("gone","",""); return; }
    int s=c.getState();
    String st=s==Call.STATE_RINGING?"ringing":(s==Call.STATE_ACTIVE||s==Call.STATE_HOLDING)?"active":s==Call.STATE_DISCONNECTED?"ended":"dialing";
    listener.onCall(st,lname,lnum);
  }

  @SuppressWarnings("deprecation")
  static void act(int a,boolean b){
    try{
    Call c=current; if(c==null) return;
    if(a==1) c.answer(VideoProfile.STATE_AUDIO_ONLY);
    else if(a==2){ if(c.getState()==Call.STATE_RINGING) c.reject(false,null); else c.disconnect(); }
    else if(a==3){ if(b&&c.getState()==Call.STATE_ACTIVE) c.hold(); else if(!b&&c.getState()==Call.STATE_HOLDING) c.unhold(); }
    else if(inst!=null&&a==5) inst.setMuted(b);
    else if(inst!=null&&a==6){ inst.spk=b; inst.setAudioRoute(b?CallAudioState.ROUTE_SPEAKER:CallAudioState.ROUTE_WIRED_OR_EARPIECE); inst.prox(!b); }
    else if(inst!=null&&a==7) inst.voice(b);
    else if(a==10){ if(second!=null&&skind.equals("held")){ c.hold(); second.unhold(); swapRoles(); } }
    else if(a==11){ if(second!=null&&second.getState()==Call.STATE_RINGING){ Call w=second; c.hold(); w.answer(VideoProfile.STATE_AUDIO_ONLY); swapRoles(); } }
    else if(a==12){ if(second!=null&&second.getState()==Call.STATE_RINGING) second.reject(false,null); }
    }catch(Exception e){}
  }
}
