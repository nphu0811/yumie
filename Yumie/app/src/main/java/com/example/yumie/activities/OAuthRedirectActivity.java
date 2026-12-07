package com.example.yumie.activities;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Activity trung gian nhận Deep Link OAuth (com.example.yumie://auth/callback),
 * chuyển lại SplashActivity với FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_SINGLE_TOP
 * để tự động đóng Chrome Custom Tab khỏi ngăn xếp tác vụ.
 */
public class OAuthRedirectActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        forwardCallbackToSplash(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        forwardCallbackToSplash(intent);
    }

    private void forwardCallbackToSplash(Intent incoming) {
        Uri data = incoming != null ? incoming.getData() : null;
        Intent splashIntent = new Intent(this, SplashActivity.class);
        splashIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (data != null) {
            splashIntent.putExtra(SplashActivity.EXTRA_OAUTH_CALLBACK_URI, data.toString());
        }
        startActivity(splashIntent);
        finish();
    }
}
