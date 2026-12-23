package [invalid URL];

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

public class MainActivity extends Activity {
    private static final int REQ_MEDIA_PROJECTION = 1001;
    private static final int REQ_NOTIF = 1002;
    private TextView statusText;
    private TextView urlText;
    private TextView controlText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission([invalid URL]_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{[invalid URL]_NOTIFICATIONS}, REQ_NOTIF);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0B192C"));
        root.setPadding(56, 80, 56, 56);
        root.setGravity([invalid URL]_HORIZONTAL);

        TextView title = new TextView(this);
        title.setText("AymanDeX");
        title.setTextColor(Color.WHITE);
        title.setTextSize(30);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity([invalid URL]);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("سطح مكتب لهاتفك على الكمبيوتر عبر USB أو Wi-Fi");
        sub.setTextColor(Color.parseColor("#94A3B8"));
        sub.setTextSize(14);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 12, 0, 48);
        root.addView(sub);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(40, 36, 40, 36);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#132A46"));
        cardBg.setCornerRadius(28);
        card.setBackground(cardBg);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#E2E8F0"));
        statusText.setTextSize(15);
        statusText.setGravity([invalid URL]);
        card.addView(statusText);

        urlText = new TextView(this);
        urlText.setTextColor(Color.parseColor("#38BDF8"));
        urlText.setTextSize(16);
        urlText.setTypeface(null, Typeface.BOLD);
        urlText.setGravity([invalid URL]);
        urlText.setPadding(0, 18, 0, 12);
        card.addView(urlText);

        controlText = new TextView(this);
        controlText.setTextColor(Color.parseColor("#FBBF24"));
        controlText.setTextSize(13);
        controlText.setGravity([invalid URL]);
        card.addView(controlText);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, 0, 0, 44);
        root.addView(card, cardParams);

        Button btnAccess = makeButton("1. تفعيل التحكم بالماوس (إمكانية الوصول)", "#1E3E62");
        btnAccess.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(btnAccess, btnParams());

        Button btnStart = makeButton("2. بدء بث AymanDeX على الكمبيوتر", "#0EA5E9");
        btnStart.setOnClickListener(v -> requestScreenCapture());
        root.addView(btnStart, btnParams());

        Button btnStop = makeButton("إيقاف البث", "#334155");
        btnStop.setOnClickListener(v -> {
            stopService(new Intent(this, DexStreamService.class));
            updateUi();
        });
        root.addView(btnStop, btnParams());

        TextView note = new TextView(this);
        note.setText("فعّل التقييد عبر USB (أو Wi-Fi مشترك) ثم افتح الرابط في Chrome على الكمبيوتر.");
        note.setTextColor(Color.parseColor("#64748B"));
        note.setTextSize(12);
        note.setGravity([invalid URL]);
        note.setPadding(0, 32, 0, 0);
        root.addView(note);

        setContentView(root);
        updateUi();
    }

    private Button makeButton(String text, String colorHex) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setPadding(24, 34, 24, 34);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(colorHex));
        bg.setCornerRadius(24);
        b.setBackground(bg);
        return b;
    }

    private LinearLayout.LayoutParams btnParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 24);
        return lp;
    }

    private void requestScreenCapture() {
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_MEDIA_PROJECTION && resultCode == RESULT_OK && data != null) {
            Intent svc = new Intent(this, DexStreamService.class);
            svc.putExtra("code", resultCode);
            svc.putExtra("data", data);
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(svc);
            } else {
                startService(svc);
            }
            Toast.makeText(this, "تم بدء خادم AymanDeX!", Toast.LENGTH_SHORT).show();
            updateUi();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateUi();
    }

    private void updateUi() {
        boolean running = DexStreamService.isRunning;
        statusText.setText(running ? "الحالة: البث شغال الآن ✓" : "الحالة: متوقف حالياً");
        urlText.setText(getServerUrls());
        boolean acc = DexAccessibilityService.instance != null;
        controlText.setText(acc ? "التحكم بالماوس: مفعّل ✓" : "التحكم بالماوس: غير مفعّل (اضغط الزر 1 لتفعيله)");
        controlText.setTextColor(Color.parseColor(acc ? "#4ADE80" : "#FBBF24"));
    }

    private String getServerUrls() {
        StringBuilder sb = new StringBuilder();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        if (sb.length() > 0) sb.append("\n");
                        sb.append("http://").append(addr.getHostAddress()).append(":8080");
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return sb.length() > 0 ? sb.toString() : "فعّل USB tethering أو Wi-Fi ليظهر الرابط";
    }
}
