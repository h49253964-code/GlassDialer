package com.glass.dialer;

import android.os.Bundle;

/** Wird nur genutzt, wenn die Haupt-App nicht im Vordergrund ist (eingehender Anruf, Sperrbildschirm, Anruf aus fremder App). */
public class InCallActivity extends MainActivity {
  @Override String hash(){ return "#incall"; }
  @Override void startup(){}
  @Override void onReady(){
    if(CallService.current==null) finish(); else CallService.push();
  }
  @Override protected void onCreate(Bundle b){
    super.onCreate(b);
    overridePendingTransition(android.R.anim.fade_in,android.R.anim.fade_out);
  }
  @Override public void onBackPressed(){
    // Im Gespräch: Zurück minimiert nur (Anruf läuft weiter), statt die versteckte Haupt-UI zu zeigen.
    if(CallService.current!=null) moveTaskToBack(true); else finish();
  }
  @Override public void finish(){
    super.finish();
    overridePendingTransition(android.R.anim.fade_in,android.R.anim.fade_out);
  }
}
