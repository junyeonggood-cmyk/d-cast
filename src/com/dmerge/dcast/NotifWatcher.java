package com.dmerge.dcast;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** 비서 앱 알림 = '답이 왔다'는 신호. 내용은 쓰지 않고, 그 앱을 열어 화면에서 읽는다. */
public class NotifWatcher extends NotificationListenerService {
  @Override public void onNotificationPosted(StatusBarNotification sbn) {
    RelayService s = RelayService.I;
    if (s != null && !sbn.isOngoing()) s.onAgentNotification(sbn.getPackageName());
  }
}
