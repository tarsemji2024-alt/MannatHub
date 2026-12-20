package com.mannatcommunication.hub;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Small floating entry point; does not alter the existing screen layouts. */
final class DiagnosticsShortcut {
    private static boolean permissionRequested = false;
    private DiagnosticsShortcut() {}
    static void attach(Activity a) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !permissionRequested && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            permissionRequested = true;
            try { a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 8301); } catch (Exception ignored) { }
        }
        try {
            FrameLayout decor = (FrameLayout) a.getWindow().getDecorView();
            TextView b = new TextView(a);
            b.setText("◉ रिपोर्ट"); b.setTextSize(12); b.setTextColor(Color.WHITE); b.setGravity(Gravity.CENTER);
            b.setPadding(dp(a,13),dp(a,9),dp(a,13),dp(a,9));
            GradientDrawable bg = new GradientDrawable(); bg.setColor(0xEE263B66); bg.setCornerRadius(dp(a,24));
            bg.setStroke(dp(a,1),0xFF9DB8F5); b.setBackground(bg); b.setElevation(dp(a,8));
            b.setOnClickListener(v -> a.startActivity(new Intent(a, SendDiagnosticsActivity.class)));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);
            lp.setMargins(dp(a,12),dp(a,12),dp(a,14),dp(a,22)); decor.addView(b,lp);
        } catch (Exception ignored) {}
    }
    private static int dp(Activity a,float v) { return (int)(v*a.getResources().getDisplayMetrics().density+.5f); }
}
