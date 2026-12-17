// PermissionActivity.java — Şeffaf activity, sadece MediaProjection izni alır
package com.chesshelper;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

public class PermissionActivity extends Activity {

    private static final int REQ_PROJECTION = 2001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        MediaProjectionManager mgr = (MediaProjectionManager)
                getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(mgr.createScreenCaptureIntent(), REQ_PROJECTION);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                // İzin verildi — servisi başlat, intent'i ilet
                Intent service = new Intent(this, OverlayService.class);
                service.putExtra("result_code", resultCode);
                service.putExtra("data", data);
                startForegroundService(service);
            }
            finish();
        }
    }
}
