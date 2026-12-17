package com.dmerge.dcast;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/** 화면을 켜고 (밀어서 여는) 잠금을 풀기만 하고 바로 닫힌다. */
public class WakeActivity extends Activity {
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    setShowWhenLocked(true);
    setTurnScreenOn(true);
    getSystemService(KeyguardManager.class).requestDismissKeyguard(this, null);
    new Handler(Looper.getMainLooper()).postDelayed(this::finish, 1500);
  }
}
