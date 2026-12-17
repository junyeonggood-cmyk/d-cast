package com.dmerge.dcast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 재부팅되면 중계를 다시 켠다. */
public class BootReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) RelayService.start(c);
  }
}
