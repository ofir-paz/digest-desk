package com.ofirpaz.digestdesk;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** Receives Digest Desk links (e.g. from the digest emails) and opens them in the app. */
public class LinkActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Uri data = getIntent() != null ? getIntent().getData() : null;
        Intent open = new Intent(this, DeskActivity.class);
        if (data != null) open.putExtra(DeskActivity.EXTRA_URL, data.toString());
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(open);
        finish();
    }
}
