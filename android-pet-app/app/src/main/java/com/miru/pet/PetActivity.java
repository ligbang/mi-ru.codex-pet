package com.miru.pet;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class PetActivity extends Activity {
    private boolean showingControlPage = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);

        if (canDrawOverlay()) {
            showControlPage();
            startOverlay();
        } else {
            showingControlPage = false;
            setContentView(new PetView(this));
            requestOverlayPermission();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (canDrawOverlay()) {
            startOverlay();
            if (!showingControlPage) {
                showControlPage();
            }
        }
    }

    private void requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivity(intent);
        }
    }

    private void showControlPage() {
        showingControlPage = true;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(dp(28), dp(28), dp(28), dp(28));
        layout.setBackgroundColor(Color.rgb(17, 19, 24));

        TextView title = new TextView(this);
        title.setText("Miru Pet");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        layout.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        TextView status = new TextView(this);
        status.setText("桌面宠物已运行");
        status.setTextColor(Color.rgb(210, 214, 224));
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statusParams.setMargins(0, dp(12), 0, dp(28));
        layout.addView(status, statusParams);

        Button restartOverlay = new Button(this);
        restartOverlay.setText("重新显示桌面宠物");
        restartOverlay.setOnClickListener(view -> startOverlay());
        layout.addView(restartOverlay, buttonParams());

        Button fullscreen = new Button(this);
        fullscreen.setText("进入全屏触摸控制");
        fullscreen.setOnClickListener(view -> {
            stopService(new Intent(this, PetOverlayService.class));
            showingControlPage = false;
            setContentView(new PetView(this));
        });
        layout.addView(fullscreen, buttonParams());

        Button closeOverlay = new Button(this);
        closeOverlay.setText("关闭桌面宠物");
        closeOverlay.setOnClickListener(view -> stopService(new Intent(this, PetOverlayService.class)));
        layout.addView(closeOverlay, buttonParams());

        setContentView(layout);
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
        );
        params.setMargins(0, dp(8), 0, 0);
        return params;
    }

    private void startOverlay() {
        startService(new Intent(this, PetOverlayService.class));
    }

    private boolean canDrawOverlay() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
