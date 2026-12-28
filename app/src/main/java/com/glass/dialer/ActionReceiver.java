package com.glass.dialer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ActionReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i){ CallService.act(i.getIntExtra("a",2),false); }
}
