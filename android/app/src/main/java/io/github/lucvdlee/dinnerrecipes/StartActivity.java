package io.github.lucvdlee.dinnerrecipes;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.androidbrowserhelper.trusted.LauncherActivity;
import com.google.androidbrowserhelper.trusted.TwaProviderPicker;

/**
 * The app's launcher. It hands the website to Chrome like the standard Trusted Web Activity
 * launcher, but it is visible while it does so: if Chrome hasn't taken over after a few seconds,
 * or something goes wrong, it says so on screen and offers to open the site in Chrome directly.
 */
public class StartActivity extends LauncherActivity {
    private static final String TAG = "DinnerRecipes";
    private static final long STUCK_AFTER_MS = 5000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status;
    private final StringBuilder log = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        buildScreen();
        SharedPreferences prefs = getSharedPreferences(App.PREFS, MODE_PRIVATE);
        String lastCrash = prefs.getString(App.LAST_CRASH, null);
        if (lastCrash != null) {
            prefs.edit().remove(App.LAST_CRASH).apply();
            note("The app crashed last time:\n" + lastCrash);
        }
        note(describeDevice());
        try {
            super.onCreate(savedInstanceState);
        } catch (Throwable e) {
            fail("Starting failed", e);
            return;
        }
        if (!isFinishing()) handler.postDelayed(this::showStuck, STUCK_AFTER_MS);
    }

    @Override
    protected void launchTwa() {
        try {
            super.launchTwa();
        } catch (Throwable e) {
            fail("Opening Chrome failed", e);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void buildScreen() {
        int pad = dp(24);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(pad, dp(64), pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTextColor(getColor(R.color.brand));
        title.setGravity(Gravity.CENTER);
        column.addView(title);

        status = new TextView(this);
        status.setText("Opening…");
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        status.setTextColor(getColor(R.color.ink));
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(16), 0, dp(16));
        column.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.paper));
        scroll.addView(column);
        setContentView(scroll, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showStuck() {
        if (isFinishing()) return;
        note("Chrome did not take over within " + (STUCK_AFTER_MS / 1000) + " seconds.");
        showHelp("It's taking longer than it should.");
    }

    private void fail(String what, Throwable e) {
        Log.e(TAG, what, e);
        note(what + ": " + e);
        for (StackTraceElement el : e.getStackTrace()) note("  at " + el);
        showHelp(what + ".");
    }

    private void showHelp(String headline) {
        handler.removeCallbacksAndMessages(null);
        status.setText(headline + " Tap below to open the site in Chrome, and please send a "
                + "screenshot of this screen.\n\n" + log);
        LinearLayout column = (LinearLayout) status.getParent();
        if (column.getChildCount() > 2) return;
        Button open = new Button(this);
        open.setText("Open in Chrome");
        open.setOnClickListener(v -> openDirectly());
        column.addView(open, 1);
    }

    private void openDirectly() {
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.launch_url)));
        view.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            startActivity(view);
            finish();
        } catch (ActivityNotFoundException e) {
            note("No browser could open the site: " + e);
            status.setText(log);
        }
    }

    private String describeDevice() {
        StringBuilder s = new StringBuilder();
        s.append("App ").append(versionOf(getPackageName()))
                .append(", Android ").append(Build.VERSION.RELEASE)
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append("), ")
                .append(Build.MANUFACTURER).append(' ').append(Build.MODEL);
        try {
            TwaProviderPicker.Action action = TwaProviderPicker.pickProvider(getPackageManager());
            String[] modes = {"trusted web activity", "custom tab", "browser"};
            s.append("\nBrowser: ").append(action.provider).append(' ')
                    .append(versionOf(action.provider))
                    .append(", mode: ").append(modes[action.launchMode]);
        } catch (Throwable e) {
            s.append("\nBrowser check failed: ").append(e);
        }
        return s.toString();
    }

    private String versionOf(String pkg) {
        if (pkg == null) return "";
        try {
            PackageInfo info = getPackageManager().getPackageInfo(pkg, 0);
            return info.versionName;
        } catch (Exception e) {
            return "(not visible)";
        }
    }

    private void note(String line) {
        Log.i(TAG, line);
        log.append(line).append('\n');
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
