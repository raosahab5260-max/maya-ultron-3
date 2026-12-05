package com.mayaultron.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

public class FloatingCoreService extends Service {
    private WindowManager windowManager;
    private View floatingOrb;

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundNotif();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        GradientDrawable orbBg = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { Color.parseColor("#00E5FF"), Color.parseColor("#1D4ED8"), Color.parseColor("#020B24") }
        );
        orbBg.setShape(GradientDrawable.OVAL);
        orbBg.setStroke(5, Color.parseColor("#7DD3FC"));

        floatingOrb = new View(this);
        floatingOrb.setBackground(orbBg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            floatingOrb.setElevation(18f);
        }

        int layoutFlag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

        int sizePx = (int) (58 * getResources().getDisplayMetrics().density);
        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            sizePx, sizePx, layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 24;
        params.y = 420;

        floatingOrb.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;
            private long downTime;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x; initialY = params.y;
                        initialTouchX = event.getRawX(); initialTouchY = event.getRawY();
                        downTime = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = initialX + (int) (event.getRawX() - initialTouchX);
                        params.y = initialY + (int) (event.getRawY() - initialTouchY);
                        windowManager.updateViewLayout(floatingOrb, params);
                        return true;
                    case MotionEvent.ACTION_UP:
                        float dx = Math.abs(event.getRawX() - initialTouchX);
                        float dy = Math.abs(event.getRawY() - initialTouchY);
                        if (dx < 14 && dy < 14 && (System.currentTimeMillis() - downTime) < 400) {
                            Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
                            if (launch != null) {
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(launch);
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        windowManager.addView(floatingOrb, params);
    }

    private void startForegroundNotif() {
        String channelId = "maya_ultron_overlay";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(channelId, "Maya & Ultron Core", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
            Notification n = new Notification.Builder(this, channelId)
                .setContentTitle("Maya & Ultron Core Active")
                .setContentText("Tap floating blue core anytime")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build();
            startForeground(101, n);
        } else {
            Notification n = new Notification.Builder(this)
                .setContentTitle("Maya & Ultron Core Active")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build();
            startForeground(101, n);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (floatingOrb != null && windowManager != null) {
            try { windowManager.removeView(floatingOrb); } catch (Exception ignored) {}
        }
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
