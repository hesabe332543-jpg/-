package com.rafiki.githubmanager;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

public class OAuthCallbackActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent back = new Intent(this, SettingsActivity.class);
        back.setData(getIntent().getData());
        back.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(back);
        finish();
    }
}