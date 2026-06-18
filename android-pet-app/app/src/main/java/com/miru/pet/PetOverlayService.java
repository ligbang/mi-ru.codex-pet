package com.miru.pet;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;

public class PetOverlayService extends Service implements OverlayPetView.MoveHost {
    private static final String CHANNEL_ID = "miru_pet_overlay";
    private WindowManager windowManager;
    private WindowManager.LayoutParams params;
    private OverlayPetView petView;

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(1, createNotification());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        petView = new OverlayPetView(this, this);

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        params = new WindowManager.LayoutParams(
                petView.getDesiredWidth(),
                petView.getDesiredHeight(),
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 80;
        params.y = 240;

        windowManager.addView(petView, params);
    }

    @Override
    public int[] getOverlayPosition() {
        return new int[]{params.x, params.y};
    }

    @Override
    public void moveOverlayTo(int x, int y) {
        if (windowManager == null || petView == null || params == null) {
            return;
        }
        params.x = x;
        params.y = y;
        windowManager.updateViewLayout(petView, params);
    }

    @Override
    public void onDestroy() {
        if (windowManager != null && petView != null) {
            windowManager.removeView(petView);
        }
        petView = null;
        windowManager = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification createNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Miru Pet Overlay",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return builder
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Miru Pet")
                .setContentText("Desktop pet is running")
                .setOngoing(true)
                .build();
    }
}
