package com.glass.dialer;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.role.RoleManager;
import android.content.ContentUris;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.database.Cursor;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.text.format.DateUtils;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.ValueCallback;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity implements CallService.L {
  WebView w; int top, bot; boolean loaded; int pendingTab=-1;
  ValueCallback<Uri[]> fileCb;
  SensorManager sm; SensorEventListener tiltL; float gx, gy; boolean tiltInit; long lastTilt; long lastShortcuts;
  /** Deep-Link-Token: MainActivity ist exported (Launcher/DIAL), fremde Apps duerfen per Extra keinen Anruf ausloesen. Nur Widget/Shortcuts kennen das Token. */
  static synchronized String dlToken(android.content.Context x){ android.content.SharedPreferences sp=x.getSharedPreferences("g",0); String t=sp.getString("dlt",""); if(t==null||t.length()<16){ t=java.util.UUID.randomUUID().toString()+java.util.UUID.randomUUID().toString(); sp.edit().putString("dlt",t).commit(); } return t; }

  String hash(){ return ""; }
  void startup(){ perms(); }
  void onReady(){ CallService.push(); CallService.push2();
    Uri d=getIntent().getData();
    if(d!=null&&"tel".equals(d.getScheme())) js("prefill('"+d.getSchemeSpecificPart().replaceAll("[^0-9+*#]","")+"')");
    // v14.0 Deep-Links (Widget/Shortcuts): Tab oeffnen und/oder direkt anrufen.
    int tab=getIntent().getIntExtra("tab",-1);
    getIntent().removeExtra("tab");
    if(tab>=0&&tab<=3){ if(loaded) js("go("+tab+")"); else pendingTab=tab; }
    else if(pendingTab>=0&&loaded){ js("go("+pendingTab+")"); pendingTab=-1; }
    String cn=getIntent().getStringExtra("callnum");
    String dlt=getIntent().getStringExtra("dlt");
    getIntent().removeExtra("callnum"); getIntent().removeExtra("dlt");
    if(cn!=null&&!cn.isEmpty()&&dlToken(this).equals(dlt)){
      final String num=cn.replaceAll("[^0-9+*#]","");
      // Kurz warten, bis die UI steht, dann wie ein normaler Anruf (anon-Regel gilt).
      w.postDelayed(()->{ if(isFinishing()||isDestroyed()) return; if(!new B().call(num)) js("prefill('"+num+"')"); },450);
    } else if(cn!=null&&!cn.isEmpty()){
      // Ungueltiges/fehlendes Token: nicht anrufen, nur Nummer vorbefuellen.
      js("prefill('"+cn.replaceAll("[^0-9+*#]","")+"')");
    }
  }
  /** v14.0: Dynamische Shortcuts (langer Druck aufs Icon): Top-Favoriten + Tastatur/Zuletzt, in App-Sprache. */
  void updateShortcuts(){
    long now=System.currentTimeMillis(); if(now-lastShortcuts<60000) return; lastShortcuts=now;
    try{
      ShortcutManager sm=getSystemService(ShortcutManager.class);
      if(sm==null) return;
      List<ShortcutInfo> list=new ArrayList<>();
      List<String[]> favs=FavWidget.favorites(this);
      int max=Math.max(1,sm.getMaxShortcutCountPerActivity());
      for(int i=0;i<favs.size()&&list.size()<Math.min(2,max);i++){
        String[] f=favs.get(i);
        Intent in=new Intent(this,MainActivity.class).setAction(Intent.ACTION_VIEW)
          .putExtra("callnum",f[1]).putExtra("tab",0).putExtra("dlt",dlToken(this));
        list.add(new ShortcutInfo.Builder(this,"fav"+Integer.toHexString(CallService.norm(f[1]).hashCode()))
          .setRank(i).setShortLabel(f[0]).setLongLabel(f[0])
          .setIcon(Icon.createWithBitmap(initialIcon(f[0])))
          .setIntent(in).build());
      }
      if(list.size()<max){
        Intent in=new Intent(this,MainActivity.class).setAction(Intent.ACTION_VIEW).putExtra("tab",3);
        list.add(new ShortcutInfo.Builder(this,"keypad")
          .setShortLabel(Lang.t(this,"Tastatur","Keypad","Teclado","Clavier","キーパッド","Tuş takımı"))
          .setIcon(Icon.createWithResource(this,R.mipmap.ic_launcher)).setIntent(in).build());
      }
      if(list.size()<max){
        Intent in=new Intent(this,MainActivity.class).setAction(Intent.ACTION_VIEW).putExtra("tab",1);
        list.add(new ShortcutInfo.Builder(this,"recents")
          .setShortLabel(Lang.t(this,"Zuletzt","Recents","Recientes","Récents","履歴","Son aramalar"))
          .setIcon(Icon.createWithResource(this,R.mipmap.ic_launcher)).setIntent(in).build());
      }
      sm.setDynamicShortcuts(list);
    }catch(Exception e){}
  }
  Bitmap initialIcon(String name){
    int sz=192; Bitmap b=Bitmap.createBitmap(sz,sz,Bitmap.Config.ARGB_8888);
    Canvas cv=new Canvas(b); Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    int h=0; for(char ch:(name==null?"?":name).toCharArray()) h=(h*31+ch)%360;
    p.setColor(android.graphics.Color.HSVToColor(new float[]{h,.35f,.45f}));
    cv.drawCircle(sz/2f,sz/2f,sz/2f,p);
    p.setColor(0xFFFFFFFF); p.setTextSize(sz*.44f); p.setTextAlign(Paint.Align.CENTER);
    String ini=(name==null||name.isEmpty())?"?":name.substring(0,1).toUpperCase(Locale.ROOT);
    cv.drawText(ini,sz/2f,sz/2f-(p.descent()+p.ascent())/2f,p);
    return b;
  }
  void js(String s){ if(loaded) w.evaluateJavascript(s,null); }
  boolean ok(String p){ return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED; }
  boolean isDef(){ return getPackageName().equals(getSystemService(TelecomManager.class).getDefaultDialerPackage()); }

  @SuppressLint({"SetJavaScriptEnabled","JavascriptInterface"})
  @Override protected void onCreate(Bundle s){
    super.onCreate(s);
    View dv=getWindow().getDecorView();
    dv.setSystemUiVisibility(dv.getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    w=new WebView(this); setContentView(w);
    w.setBackgroundColor(0);
    w.setOverScrollMode(View.OVER_SCROLL_NEVER);
    WebSettings st=w.getSettings(); st.setJavaScriptEnabled(true); st.setDomStorageEnabled(true); st.setMediaPlaybackRequiresUserGesture(false);
    st.setAllowFileAccess(false); st.setAllowContentAccess(true);
    w.addJavascriptInterface(new B(),"Android");
    w.setOnApplyWindowInsetsListener((v,i)->{
      float d=getResources().getDisplayMetrics().density;
      top=Math.round(i.getSystemWindowInsetTop()/d); bot=Math.round(i.getSystemWindowInsetBottom()/d);
      js("window.insets&&insets("+top+","+bot+")"); return i; });
    // v15.0: Datei-/Foto-Auswahl fuer <input type=file> (eigenes Hintergrundfoto).
    w.setWebChromeClient(new WebChromeClient(){
      @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams params){
        if(fileCb!=null) fileCb.onReceiveValue(null);
        fileCb=cb;
        try{ startActivityForResult(params.createIntent(),7); return true; }
        catch(Exception e){ fileCb=null; return false; }
      }
    });
    w.setWebViewClient(new WebViewClient(){
      @Override public boolean shouldOverrideUrlLoading(WebView v,android.webkit.WebResourceRequest r){
        return !r.getUrl().toString().startsWith("file:///android_asset/"); }
      @Override public void onPageFinished(WebView v,String u){
      loaded=true; js("window.insets&&insets("+top+","+bot+")"); onReady(); }});
    w.loadUrl("file:///android_asset/index.html"+hash());
    startup();
  }
  /* Neigung nativ messen und an die UI geben: deviceorientation kommt in der
     WebView auf vielen Handys nicht an, der 3D-Hintergrund wirkte dadurch tot.
     Mapping wie das alte JS: gamma/25 und (beta-45)/25, aus der Schwerkraft. */
  void startTilt(){
    if(tiltL!=null||!"".equals(hash())) return;
    boolean saver=false; try{ org.json.JSONObject cfg=CallService.cfg(this); if(cfg.optInt("anim",1)==0) return; saver=cfg.optBoolean("saver",false); }catch(Exception e){}
    final long tiltGap=saver?120:33; final int tiltDelay=saver?SensorManager.SENSOR_DELAY_UI:SensorManager.SENSOR_DELAY_GAME;
    sm=getSystemService(SensorManager.class); if(sm==null) return;
    Sensor a=sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER); if(a==null) return;
    tiltInit=false;
    tiltL=new SensorEventListener(){
      @Override public void onSensorChanged(SensorEvent e){
        if(!tiltInit){ gx=e.values[0]; gy=e.values[1]; tiltInit=true; }
        gx+=(e.values[0]-gx)*.35f; gy+=(e.values[1]-gy)*.35f;
        long now=System.currentTimeMillis(); if(now-lastTilt<tiltGap) return; lastTilt=now;
        double tx=Math.max(-1,Math.min(1,-gx/4.2));
        double beta=Math.toDegrees(Math.asin(Math.max(-1,Math.min(1,gy/9.81))));
        double ty=Math.max(-1,Math.min(1,(beta-45)/25));
        js(String.format(Locale.US,"window.tilt&&tilt(%.3f,%.3f)",tx,ty));
      }
      @Override public void onAccuracyChanged(Sensor s,int acc){}
    };
    sm.registerListener(tiltL,a,tiltDelay);
  }
  void stopTilt(){ if(sm!=null&&tiltL!=null) sm.unregisterListener(tiltL); tiltL=null; }
  @Override protected void onPause(){ stopTilt(); if(CallService.listener==this) CallService.listener=null;
    try{ if(CallService.inst!=null&&CallService.current!=null&&CallService.current.getState()==android.telecom.Call.STATE_RINGING) CallService.inst.notif(1); }catch(Exception e){}
    super.onPause(); }
  @Override protected void onDestroy(){
    if(CallService.listener==this) CallService.listener=null;
    if(w!=null){ w.removeJavascriptInterface("Android"); w.stopLoading(); w.destroy(); w=null; }
    super.onDestroy();
  }
  @Override public void onCall(String st,String n,String p){
    runOnUiThread(()->js("nativeCall("+JSONObject.quote(st)+","+JSONObject.quote(n)+","+JSONObject.quote(p)+","+JSONObject.quote(CallService.lrisk)+")"));
  }
  @Override public void onSecond(String k,String n,String p){
    runOnUiThread(()->js("window.secondCall&&secondCall("+JSONObject.quote(k)+","+JSONObject.quote(n)+","+JSONObject.quote(p)+")"));
  }
  @Override protected void onNewIntent(Intent i){
    super.onNewIntent(i); setIntent(i); onReady();
    if(i.getBooleanExtra("mini",false)) w.postDelayed(()->js("minCall()"),600);
  }
  @Override protected void onResume(){ super.onResume(); startTilt(); updateShortcuts(); FavWidget.updateAll(this); CallService.listener=this; CallService.push(); CallService.push2(); js("loadNative();if(cur===0)favs();if(cur===1)recents();if(cur===2)contacts();window.defRefresh&&defRefresh()"); }
  @Override protected void onActivityResult(int r,int c,Intent d){
    super.onActivityResult(r,c,d);
    if(r==7){
      Uri[] res=(c==RESULT_OK)?WebChromeClient.FileChooserParams.parseResult(c,d):null;
      if(fileCb!=null){ fileCb.onReceiveValue(res); fileCb=null; }
      return;
    }
    if(r==3){
      if(c==RESULT_OK&&d!=null){ Uri u=d.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        getSharedPreferences("g",0).edit().putString("rt",u==null?"silent":u.toString()).apply(); }
      return;
    }
    perms();
  }
  @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){
    // Kein WebView-Reload (würde Eingaben/Scrollposition löschen): nur Daten + aktuelle Seite neu rendern.
    js("loadNative();if(cur===0)favs();else if(cur===1)recents();else if(cur===2)contacts();else if(cur===4)settings();window.defRefresh&&defRefresh()");
  }

  @Override public void onBackPressed(){
    if(!loaded){ super.onBackPressed(); return; }
    w.evaluateJavascript("(window.onBack&&onBack())?'1':'0'",v->{ if(!"\"1\"".equals(v)) super.onBackPressed(); });
  }

  void perms(){
    List<String> n=new ArrayList<>();
    for(String p:new String[]{Manifest.permission.CALL_PHONE,Manifest.permission.READ_CONTACTS,Manifest.permission.WRITE_CONTACTS,Manifest.permission.READ_CALL_LOG,Manifest.permission.READ_PHONE_STATE})
      if(!ok(p)) n.add(p);
    if(Build.VERSION.SDK_INT>=33&&!ok(Manifest.permission.POST_NOTIFICATIONS)) n.add(Manifest.permission.POST_NOTIFICATIONS);
    if(!n.isEmpty()) requestPermissions(n.toArray(new String[0]),1);
  }
  void askRole(){
    Intent i;
    if(Build.VERSION.SDK_INT>=29) i=getSystemService(RoleManager.class).createRequestRoleIntent(RoleManager.ROLE_DIALER);
    else i=new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,getPackageName());
    startActivityForResult(i,2);
  }
  String label(long d){
    if(DateUtils.isToday(d)) return Lang.t(this,"Heute","Today","Hoy","Aujourd'hui","今日","Bugün");
    if(DateUtils.isToday(d+86400000L)) return Lang.t(this,"Gestern","Yesterday","Ayer","Hier","昨日","Dün");
    return new SimpleDateFormat("dd.MM.",Locale.forLanguageTag(Lang.code(this))).format(new Date(d));
  }

  class B {
    @JavascriptInterface public String contacts(){
      if(!ok(Manifest.permission.READ_CONTACTS)) return "[]";
      String[] pr={ContactsContract.CommonDataKinds.Phone.CONTACT_ID,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER,ContactsContract.CommonDataKinds.Phone.STARRED,ContactsContract.CommonDataKinds.Phone.TYPE,ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY};
      Map<JSONObject,Integer> bpScore=new IdentityHashMap<>();
      Map<Long,JSONObject> byId=new HashMap<>(); Map<String,JSONObject> bySig=new HashMap<>();
      Map<JSONObject,Set<String>> seen=new IdentityHashMap<>(); List<JSONObject> out=new ArrayList<>();
      try(Cursor c=getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,pr,null,null,pr[1]+" COLLATE NOCASE")){
        while(c!=null&&c.moveToNext()){
          long id=c.getLong(0); String name=c.getString(1), p=c.getString(2);
          if(p==null) continue;
          p=p.replaceAll("[^0-9+*#]",""); String k=CallService.norm(p); if(k.isEmpty()) continue;
          JSONObject o=byId.get(id);
          if(o==null){
            String sg=(name==null?"":name.trim().toLowerCase(Locale.GERMANY))+"|"+k;
            o=bySig.get(sg);
            if(o==null){ o=new JSONObject().put("id",id).put("n",name==null?p:name).put("s",false).put("ps",new JSONArray());
              bySig.put(sg,o); out.add(o); seen.put(o,new HashSet<String>()); }
            byId.put(id,o);
          }
          if(seen.get(o).add(k)) o.getJSONArray("ps").put(p);
          int sc=(c.getInt(5)==1?2:0)+(c.getInt(4)==ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE?1:0);
          if(sc>bpScore.getOrDefault(o,-1)){ bpScore.put(o,sc); o.put("bp",p); }
          if(c.getInt(3)==1) o.put("s",true);
        }
      }catch(Exception e){}
      JSONArray a=new JSONArray();
      for(JSONObject o:out){ if(a.length()>=1500) break; a.put(o); }
      return a.toString();
    }
    @JavascriptInterface public void sms(String n){ runOnUiThread(()->{ try{ startActivity(new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+Uri.encode(n)))); }catch(Exception e){} }); }
    @JavascriptInterface public void editContact(long id){ runOnUiThread(()->{ try{ startActivity(new Intent(Intent.ACTION_EDIT,ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI,id))); }catch(Exception e){} }); }
    @JavascriptInterface public void newContact(String n){ runOnUiThread(()->{ try{
      Intent i=new Intent(Intent.ACTION_INSERT,ContactsContract.Contacts.CONTENT_URI); if(n!=null&&!n.isEmpty()) i.putExtra(ContactsContract.Intents.Insert.PHONE,n); startActivity(i); }catch(Exception e){} }); }
    @JavascriptInterface public boolean star(long id,boolean on){
      if(!ok(Manifest.permission.WRITE_CONTACTS)) return false;
      try{ ContentValues v=new ContentValues(); v.put(ContactsContract.Contacts.STARRED,on?1:0);
        boolean done=getContentResolver().update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI,id),v,null,null)>0; FavWidget.updateAll(MainActivity.this); return done; }catch(Exception e){ return false; }
    }
    @JavascriptInterface public void askPerms(){ runOnUiThread(()->perms()); }
    @JavascriptInterface public String recents(){
      JSONArray a=new JSONArray();
      if(!ok(Manifest.permission.READ_CALL_LOG)) return "[]";
      String[] pr={CallLog.Calls.NUMBER,CallLog.Calls.CACHED_NAME,CallLog.Calls.TYPE,CallLog.Calls.DATE,CallLog.Calls.DURATION};
      try(Cursor c=getContentResolver().query(CallLog.Calls.CONTENT_URI,pr,null,null,"date DESC")){
        while(c!=null&&c.moveToNext()&&a.length()<300){
          int ty=c.getInt(2);
          String t=ty==CallLog.Calls.OUTGOING_TYPE?"out":ty==CallLog.Calls.INCOMING_TYPE||ty==CallLog.Calls.VOICEMAIL_TYPE?"in":ty==CallLog.Calls.REJECTED_TYPE||ty==CallLog.Calls.BLOCKED_TYPE?"rej":"miss";
          a.put(new JSONObject().put("p",c.getString(0)).put("n",c.getString(1)==null?"":c.getString(1)).put("t",t).put("w",label(c.getLong(3))).put("d",c.getLong(3)).put("du",c.getLong(4)));
        }
      }catch(Exception e){}
      return a.toString();
    }
    @SuppressLint("MissingPermission")
    @JavascriptInterface public boolean call(String n0){
      if(n0==null||n0.trim().isEmpty()) return false;
      // Anonym (#31#) nur bei echten Rufnummern, nie bei Notruf/Kurznummern/Codes.
      if(!ok(Manifest.permission.CALL_PHONE)){ runOnUiThread(()->perms()); return false; }
      return CallService.placeCallAnon(MainActivity.this,n0);
    }
    @JavascriptInterface public boolean busy(){ return CallService.current!=null; }
    @JavascriptInterface public boolean canWriteContacts(){
      if(ok(Manifest.permission.WRITE_CONTACTS)) return true;
      runOnUiThread(()->perms()); return false;
    }
    @JavascriptInterface public String photo(String num){
      if(num==null||num.isEmpty()||!ok(Manifest.permission.READ_CONTACTS)) return "";
      Uri u=Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(num));
      try(Cursor c=getContentResolver().query(u,new String[]{ContactsContract.PhoneLookup.PHOTO_URI},null,null,null)){
        if(c!=null&&c.moveToFirst()&&c.getString(0)!=null){
          Uri pu=Uri.parse(c.getString(0));
          android.graphics.BitmapFactory.Options o1=new android.graphics.BitmapFactory.Options(); o1.inJustDecodeBounds=true;
          try(java.io.InputStream in=getContentResolver().openInputStream(pu)){ android.graphics.BitmapFactory.decodeStream(in,null,o1); }
          int sample=1; while(Math.max(o1.outWidth,o1.outHeight)/sample>512) sample*=2;
          android.graphics.BitmapFactory.Options o2=new android.graphics.BitmapFactory.Options(); o2.inSampleSize=sample;
          try(java.io.InputStream in=getContentResolver().openInputStream(pu)){
            android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeStream(in,null,o2); if(b==null) return "";
            int m=Math.max(b.getWidth(),b.getHeight());
            android.graphics.Bitmap src=b;
            if(m>256){ float f=256f/m; b=android.graphics.Bitmap.createScaledBitmap(b,Math.round(b.getWidth()*f),Math.round(b.getHeight()*f),true); }
            java.io.ByteArrayOutputStream o=new java.io.ByteArrayOutputStream();
            b.compress(android.graphics.Bitmap.CompressFormat.JPEG,84,o);
            if(b!=src) src.recycle(); b.recycle();
            return "data:image/jpeg;base64,"+android.util.Base64.encodeToString(o.toByteArray(),android.util.Base64.NO_WRAP);
          }
        }
      }catch(Exception e){}
      return "";
    }
    @JavascriptInterface public void smsText(String n,String body){ runOnUiThread(()->{ try{
      Intent i=new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+Uri.encode(n))); i.putExtra("sms_body",body); startActivity(i); }catch(Exception e){} }); }
    @JavascriptInterface public void ussd(String code){ runOnUiThread(()->{
      if(CallService.current!=null) return;
      if(!ok(Manifest.permission.CALL_PHONE)){ perms(); return; }
      CallService.ownCallAt=System.currentTimeMillis(); try{ getSystemService(TelecomManager.class).placeCall(Uri.fromParts("tel",code,null),new Bundle()); }catch(Exception e){} }); }
    @JavascriptInterface public void voicemail(){ runOnUiThread(()->{
      if(CallService.current!=null) return;
      if(!ok(Manifest.permission.CALL_PHONE)){ perms(); return; }
      CallService.ownCallAt=System.currentTimeMillis();
      try{ getSystemService(TelecomManager.class).placeCall(Uri.parse("voicemail:"),new Bundle()); }catch(Exception e){} }); }
    @JavascriptInterface public String clip(){
      try{ ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE); ClipData d=cm.getPrimaryClip();
        if(d!=null&&d.getItemCount()>0){ CharSequence t=d.getItemAt(0).coerceToText(MainActivity.this); return t==null?"":t.toString(); } }catch(Exception e){}
      return "";
    }
    @JavascriptInterface public void swap(){ runOnUiThread(()->CallService.act(10,false)); }
    @JavascriptInterface public void answerWaiting(){ runOnUiThread(()->CallService.act(11,false)); }
    @JavascriptInterface public void rejectWaiting(){ runOnUiThread(()->CallService.act(12,false)); }
    @JavascriptInterface public void openMain(){ runOnUiThread(()->{
      startActivity(new Intent(MainActivity.this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("mini",true)); finish(); }); }
    @JavascriptInterface public String cfg(){ return getSharedPreferences("g",0).getString("cfg","{}"); }
    @JavascriptInterface public void save(String s){ getSharedPreferences("g",0).edit().putString("cfg",s).apply(); FavWidget.updateAll(MainActivity.this); }
    /** v14.0: Geburtstage aus den Kontakten [{id,d:"1990-05-01"|"--05-01"}]. */
    @JavascriptInterface public String birthdays(){
      JSONArray a=new JSONArray();
      if(!ok(Manifest.permission.READ_CONTACTS)) return "[]";
      try(Cursor c=getContentResolver().query(ContactsContract.Data.CONTENT_URI,
          new String[]{ContactsContract.Data.CONTACT_ID,ContactsContract.CommonDataKinds.Event.START_DATE},
          ContactsContract.Data.MIMETYPE+"=? AND "+ContactsContract.CommonDataKinds.Event.TYPE+"=?",
          new String[]{ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
            String.valueOf(ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY)},null)){
        while(c!=null&&c.moveToNext()){
          String d=c.getString(1); if(d==null||d.isEmpty()) continue;
          a.put(new JSONObject().put("id",c.getLong(0)).put("d",d));
        }
      }catch(Exception e){}
      return a.toString();
    }
    /** v14.0: Kontakt direkt anlegen (vCard-Import). false = keine Berechtigung/Fehler. */
    @JavascriptInterface public boolean addContact(String name,String number){
      if(name==null||name.trim().isEmpty()||number==null||number.trim().isEmpty()) return false;
      if(!ok(Manifest.permission.WRITE_CONTACTS)){ runOnUiThread(()->perms()); return false; }
      try{
        ArrayList<android.content.ContentProviderOperation> ops=new ArrayList<>();
        ops.add(android.content.ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
          .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE,null)
          .withValue(ContactsContract.RawContacts.ACCOUNT_NAME,null).build());
        ops.add(android.content.ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
          .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID,0)
          .withValue(ContactsContract.Data.MIMETYPE,ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
          .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,name.trim()).build());
        ops.add(android.content.ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
          .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID,0)
          .withValue(ContactsContract.Data.MIMETYPE,ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
          .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER,number.trim())
          .withValue(ContactsContract.CommonDataKinds.Phone.TYPE,ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build());
        getContentResolver().applyBatch(ContactsContract.AUTHORITY,ops);
        return true;
      }catch(Exception e){ return false; }
    }
    /** v14.0: vCard-Import mit mehreren Nummern als EIN Kontakt. */
    @JavascriptInterface public boolean addContactMulti(String name,String numbersJson){
      if(name==null||name.trim().isEmpty()||numbersJson==null) return false;
      if(!ok(Manifest.permission.WRITE_CONTACTS)){ runOnUiThread(()->perms()); return false; }
      try{
        org.json.JSONArray nums=new org.json.JSONArray(numbersJson);
        if(nums.length()==0) return false;
        ArrayList<android.content.ContentProviderOperation> ops=new ArrayList<>();
        ops.add(android.content.ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
          .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE,null)
          .withValue(ContactsContract.RawContacts.ACCOUNT_NAME,null).build());
        ops.add(android.content.ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
          .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID,0)
          .withValue(ContactsContract.Data.MIMETYPE,ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
          .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,name.trim()).build());
        for(int i=0;i<Math.min(nums.length(),8);i++){
          String number=nums.optString(i,"").trim(); if(number.isEmpty()) continue;
          ops.add(android.content.ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID,0)
            .withValue(ContactsContract.Data.MIMETYPE,ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER,number)
            .withValue(ContactsContract.CommonDataKinds.Phone.TYPE,ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build());
        }
        if(ops.size()<=2) return false;
        getContentResolver().applyBatch(ContactsContract.AUTHORITY,ops);
        return true;
      }catch(Exception e){ return false; }
    }
    @JavascriptInterface public String blocked(){ return getSharedPreferences("g",0).getString("blog","[]"); }
    @JavascriptInterface public void dtmf(String d){ if(d!=null&&d.length()>0){ final char ch=d.charAt(0); runOnUiThread(()->CallService.dtmf(ch)); } }
    @JavascriptInterface public boolean isDefault(){ return isDef(); }
    @JavascriptInterface public void setDefault(){ runOnUiThread(()->askRole()); }
    /** Öffnet die App-Info, wo man per ⋮-Menü die eingeschränkten Einstellungen zulassen kann. */
    @JavascriptInterface public void openAppSettings(){ runOnUiThread(()->{ try{
      startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
    }catch(Exception e){} }); }
    @JavascriptInterface public boolean permsOk(){
      return ok(Manifest.permission.CALL_PHONE)&&ok(Manifest.permission.READ_CONTACTS)&&ok(Manifest.permission.READ_CALL_LOG);
    }
    @JavascriptInterface public void share(String t){ shareText(Lang.t(MainActivity.this,"Einstellungen teilen","Share settings","Compartir ajustes","Partager les réglages","設定を共有","Ayarları paylaş"),t); }
    @JavascriptInterface public void shareText(String title,String t){ runOnUiThread(()->{ try{
      Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,t==null?"":t);
      startActivity(Intent.createChooser(i,title==null||title.isEmpty()?Lang.t(MainActivity.this,"Teilen","Share","Compartir","Partager","共有","Paylaş"):title));
    }catch(Exception e){} }); }
    /** Verlauf leeren. Rueckgabe: geloeschte Eintraege, -1 = Berechtigung fehlt (wird angefragt), -2 = Fehler. */
    @JavascriptInterface public int clearCallLog(){
      if(!ok(Manifest.permission.WRITE_CALL_LOG)){ runOnUiThread(()->requestPermissions(new String[]{Manifest.permission.WRITE_CALL_LOG},4)); return -1; }
      try{ return getContentResolver().delete(CallLog.Calls.CONTENT_URI,null,null); }catch(Exception e){ return -2; }
    }
    @JavascriptInterface public void copy(String t){ runOnUiThread(()->{ try{
      ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
      cm.setPrimaryClip(ClipData.newPlainText(Lang.t(MainActivity.this,"Nummer","Number","Número","Numéro","番号","Numara"),t==null?"":t));
    }catch(Exception e){} }); }
    @JavascriptInterface public void remind(String num,String name,long when){
      runOnUiThread(()->ReminderReceiver.schedule(MainActivity.this,num,name,when)); }
    @JavascriptInterface public void cancelRemind(String num){
      runOnUiThread(()->ReminderReceiver.cancel(MainActivity.this,num)); }
    @JavascriptInterface public void bdayRemind(String num,String name,long when,String kind){
      runOnUiThread(()->BirthdayReceiver.schedule(MainActivity.this,num,name,kind,when)); }
    @JavascriptInterface public void bdayCancel(String num,String kind){
      runOnUiThread(()->BirthdayReceiver.cancel(MainActivity.this,num,kind)); }
    /** QR-Bild (data-URL PNG) ueber das Teilen-Menue schicken. */
    @JavascriptInterface public void shareImage(String dataUrl,String title){ runOnUiThread(()->{ try{
      byte[] png=android.util.Base64.decode(dataUrl.substring(dataUrl.indexOf(',')+1),android.util.Base64.DEFAULT);
      java.io.File f=new java.io.File(getCacheDir(),"qr.png");
      try(java.io.FileOutputStream out=new java.io.FileOutputStream(f)){ out.write(png); }
      Uri u=Uri.parse("content://com.glass.dialer.files/qr.png");
      Intent i=new Intent(Intent.ACTION_SEND).setType("image/png")
        .putExtra(Intent.EXTRA_STREAM,u)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      startActivity(Intent.createChooser(i,title==null||title.isEmpty()
        ?Lang.t(MainActivity.this,"Teilen","Share","Compartir","Partager","共有","Paylaş"):title));
    }catch(Exception e){} }); }
    /** QR-Bild in die Galerie speichern (Pictures/GlassDialer). */
    @JavascriptInterface public boolean saveImage(String dataUrl,String name){
      try{
        byte[] png=android.util.Base64.decode(dataUrl.substring(dataUrl.indexOf(',')+1),android.util.Base64.DEFAULT);
        String fn=(name==null||name.isEmpty()?"GlassDialer-QR":name)+"-"+System.currentTimeMillis()+".png";
        if(Build.VERSION.SDK_INT>=29){
          ContentValues v=new ContentValues();
          v.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME,fn);
          v.put(android.provider.MediaStore.Images.Media.MIME_TYPE,"image/png");
          v.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,"Pictures/GlassDialer");
          Uri u=getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
          if(u==null) return false;
          try(java.io.OutputStream out=getContentResolver().openOutputStream(u)){ out.write(png); }
          return true;
        }
        java.io.File dir=new java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES),"GlassDialer");
        if(!dir.exists()&&!dir.mkdirs()) return false;
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(dir,fn))){ out.write(png); }
        return true;
      }catch(Exception e){ return false; }
    }
    @JavascriptInterface public String version(){
      try{ return getPackageManager().getPackageInfo(getPackageName(),0).versionName; }catch(Exception e){ return ""; }
    }
    @JavascriptInterface public int versionCode(){
      try{ return (int)getPackageManager().getPackageInfo(getPackageName(),0).getLongVersionCode(); }catch(Exception e){ return 0; }
    }
    @JavascriptInterface public void pickRingtone(){ runOnUiThread(()->{
      Intent i=new Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_RINGTONE);
      startActivityForResult(i,3); }); }
    /** v16.4: Anrufaufzeichnung (Opt-in). Berechtigung nur auf Wunsch anfragen. */
    @JavascriptInterface public boolean recPerm(){ return ok(Manifest.permission.RECORD_AUDIO); }
    @JavascriptInterface public void askRecPerm(){ runOnUiThread(()->requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},5)); }
    @JavascriptInterface public String recState(){ return Rec.state(); }
    @JavascriptInterface public void recStop(){ Rec.stop(); }
    @JavascriptInterface public String recList(){ return Rec.list(MainActivity.this); }
    @JavascriptInterface public boolean recPlay(String name){ return Rec.play(MainActivity.this,name); }
    @JavascriptInterface public String recPlaying(){ return Rec.playing(); }
    @JavascriptInterface public void recShare(String name){ runOnUiThread(()->Rec.share(MainActivity.this,name)); }
    @JavascriptInterface public boolean recDelete(String name){ return Rec.delete(MainActivity.this,name); }
    @JavascriptInterface public void answer(){ runOnUiThread(()->CallService.act(1,false)); }
    @JavascriptInterface public void hangup(){ runOnUiThread(()->CallService.act(2,false)); }
    @JavascriptInterface public void hold(boolean b){ runOnUiThread(()->CallService.act(3,b)); }
    @JavascriptInterface public void mute(boolean b){ runOnUiThread(()->CallService.act(5,b)); }
    @JavascriptInterface public void voice(boolean b){ runOnUiThread(()->CallService.act(7,b)); }
    @JavascriptInterface public void speaker(boolean b){ runOnUiThread(()->CallService.act(6,b)); }
    @JavascriptInterface public void closeUi(){ runOnUiThread(()->finish()); }
  }
}
