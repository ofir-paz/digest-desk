package com.ofirpaz.digestdesk;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.util.SparseArray;
import java.util.List;

/** Opens the Digest Desk in a browser tab that lives inside this app's own task. */
public class DeskActivity extends Activity {
    static final String DESK = "https://claude.ai/artifact/MDLJ8Dg48Aqg9LGU1E331S";
    static final String EXTRA_URL = "com.ofirpaz.digestdesk.URL";
    private static final String CT_SESSION = "android.support.customtabs.extra.SESSION";
    private static final String CT_TOOLBAR = "android.support.customtabs.extra.TOOLBAR_COLOR";
    private static final int LIGHT_BAR = 0xFFECEEF2;
    private static final int DARK_BAR = 0xFF16191F;

    private boolean launched;
    private boolean paused;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null && state.getBoolean("launched")) {
            // Recreated after the tab above us was closed: just leave.
            launched = true;
            paused = true;
            return;
        }
        openDesk(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasExtra(EXTRA_URL)) openDesk(intent);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("launched", launched);
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Back here after the tab closed: close the app instead of showing an empty screen.
        if (launched && paused) finish();
    }

    private void openDesk(Intent source) {
        Uri url = Uri.parse(DESK);
        String requested = source != null ? source.getStringExtra(EXTRA_URL) : null;
        if (requested != null && requested.startsWith(DESK)) url = Uri.parse(requested);

        Intent tab = new Intent(Intent.ACTION_VIEW, url);
        Bundle session = new Bundle();
        session.putBinder(CT_SESSION, null);
        tab.putExtras(session);
        tab.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
        tab.putExtra("androidx.browser.customtabs.extra.SHARE_STATE", 2);
        tab.putExtra("android.support.customtabs.extra.ENABLE_URLBAR_HIDING", true);
        tab.putExtra("androidx.browser.customtabs.extra.COLOR_SCHEME", 0);
        tab.putExtra(CT_TOOLBAR, LIGHT_BAR);
        SparseArray<Bundle> schemes = new SparseArray<>();
        Bundle light = new Bundle();
        light.putInt(CT_TOOLBAR, LIGHT_BAR);
        schemes.put(1, light);
        Bundle dark = new Bundle();
        dark.putInt(CT_TOOLBAR, DARK_BAR);
        schemes.put(2, dark);
        Bundle params = new Bundle();
        params.putSparseParcelableArray("androidx.browser.customtabs.extra.COLOR_SCHEME_PARAMS", schemes);
        tab.putExtras(params);

        String browser = customTabsBrowser();
        if (browser != null) tab.setPackage(browser);
        launched = true;
        paused = false;
        try {
            startActivity(tab);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, url));
            } catch (ActivityNotFoundException ignored) {
                // Nothing on the phone can open web pages.
            }
            finish();
        }
    }

    private String customTabsBrowser() {
        PackageManager pm = getPackageManager();
        String[] preferred = {
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev",
            "com.sec.android.app.sbrowser", "com.microsoft.emmx",
            "com.brave.browser", "org.mozilla.firefox"
        };
        Intent service = new Intent("android.support.customtabs.action.CustomTabsService");
        for (String p : preferred) {
            service.setPackage(p);
            if (pm.resolveService(service, 0) != null) return p;
        }
        List<ResolveInfo> any = pm.queryIntentServices(
            new Intent("android.support.customtabs.action.CustomTabsService"), 0);
        return any.isEmpty() ? null : any.get(0).serviceInfo.packageName;
    }
}
