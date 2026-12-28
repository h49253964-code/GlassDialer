package com.glass.dialer;

import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallScreeningService;

/** Blockt Spam-Anrufe, bevor es klingelt (nur im Modus "Blocken"). */
public class CallScreen extends CallScreeningService {
  @Override public void onScreenCall(Call.Details d){
    CallResponse.Builder r=new CallResponse.Builder();
    try{
      boolean in=Build.VERSION.SDK_INT<29||d.getCallDirection()==Call.Details.DIRECTION_INCOMING;
      if(in){
        Uri h=d.getHandle();
        String num=h!=null?Uri.decode(h.getSchemeSpecificPart()):"";
        int ver=Build.VERSION.SDK_INT>=30?d.getCallerNumberVerificationStatus():0;
        String why=CallService.risk(this,num,CallService.lookup(this,num),ver);
        if(!why.isEmpty()&&CallService.cfg(this).optInt("scam",1)==2){
          CallService.blog(this,num,why);
          r.setDisallowCall(true).setRejectCall(true).setSkipNotification(true);
        }
      }
    }catch(Exception e){}
    respondToCall(d,r.build());
  }
}
