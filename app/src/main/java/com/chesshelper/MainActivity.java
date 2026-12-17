// MainActivity.java — API key giriş, overlay izni, servis başlatma
package com.chesshelper;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_OVERLAY = 1001;
    private EditText etApiKey;
    private Button btnStart, btnStop;
    private TextView tvStatus;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences("ragechess", MODE_PRIVATE);
        etApiKey = findViewById(R.id.et_api_key);
        btnStart = findViewById(R.id.btn_start);
        btnStop = findViewById(R.id.btn_stop);
        tvStatus = findViewById(R.id.tv_status);

        // Kayıtlı key varsa doldur
        String savedKey = prefs.getString("gemini_key", "");
        if (!savedKey.isEmpty()) {
            etApiKey.setText(savedKey);
        }

        btnStart.setOnClickListener(v -> startHelper());
        btnStop.setOnClickListener(v -> stopHelper());

        updateUI();
    }

    private void startHelper() {
        String key = etApiKey.getText().toString().trim();
        if (key.isEmpty()) {
            Toast.makeText(this, "Gemini API key gir", Toast.LENGTH_SHORT).show();
            return;
        }

        // Key kaydet
        prefs.edit().putString("gemini_key", key).apply();

        // Overlay izni kontrol
        if (!Settings.canDrawOverlays(this)) {
            tvStatus.setText("Overlay izni gerekiyor...");
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQ_OVERLAY);
            return;
        }

        launchPermissionActivity();
    }

    private void launchPermissionActivity() {
        // MediaProjection izni PermissionActivity'de alınacak
        Intent intent = new Intent(this, PermissionActivity.class);
        startActivity(intent);
        tvStatus.setText("Çalışıyor ✓");
        updateUI();
    }

    private void stopHelper() {
        Intent intent = new Intent(this, OverlayService.class);
        stopService(intent);
        tvStatus.setText("Durduruldu");
        updateUI();
    }

    private void updateUI() {
        boolean running = OverlayService.isRunning();
        btnStart.setEnabled(!running);
        btnStop.setEnabled(running);
        if (!running && tvStatus.getText().toString().equals("")) {
            tvStatus.setText("Hazır");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OVERLAY) {
            if (Settings.canDrawOverlays(this)) {
                launchPermissionActivity();
            } else {
                tvStatus.setText("İzin verilmedi");
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateUI();
    }
}
