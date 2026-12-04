package app.urlsharer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A tiny, dependency-free activity that receives a URL (via VIEW or SEND),
 * lets the user edit it in a large text area, and then hands it off to any
 * installed browser through a row of quick-open icons.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_BROWSER_ROLE = 1;

    /** Strips newlines from any edit (typing, paste, shared text) since URLs never contain them. */
    private static final InputFilter NO_NEWLINES = (source, start, end, dest, dstart, dend) -> {
        StringBuilder filtered = new StringBuilder(end - start);
        for (int i = start; i < end; i++) {
            char c = source.charAt(i);
            if (c != '\n' && c != '\r') {
                filtered.append(c);
            }
        }
        return filtered.length() == end - start ? null : filtered.toString();
    };

    private EditText urlText;
    private View browserScroll;
    private LinearLayout browserButtons;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        urlText = findViewById(R.id.urlText);
        // Soft-wrap long URLs in the large editor without allowing multiline input.
        urlText.setHorizontallyScrolling(false);
        urlText.setMaxLines(Integer.MAX_VALUE);
        urlText.setFilters(new InputFilter[]{NO_NEWLINES});
        browserScroll = findViewById(R.id.browserScroll);
        browserScroll.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) {
                v.post(this::fitBrowserButtons);
            }
        });
        browserButtons = findViewById(R.id.browserButtons);
        findViewById(R.id.shareButton).setOnClickListener(v -> shareUrl());
        String version = getString(R.string.version, BuildConfig.VERSION_NAME);
        SpannableString title = new SpannableString(
                getString(R.string.title_with_version, getString(R.string.app_name), version));
        title.setSpan(new ForegroundColorSpan(Color.GRAY),
                title.length() - version.length(), title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        setTitle(title);

        handleIntent(getIntent());
        if (savedInstanceState == null) {
            urlText.post(this::promptForDefaultBrowser);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        populateBrowserButtons();
    }

    /** Offers a direct route to Android's default-browser prompt when needed. */
    private void promptForDefaultBrowser() {
        if (isDefaultBrowser()) {
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.default_browser_title)
                .setMessage(R.string.default_browser_message)
                .setNegativeButton(R.string.not_now, null)
                .setPositiveButton(R.string.set_as_default, (dialog, which) -> requestBrowserRole())
                .show();
    }

    private boolean isDefaultBrowser() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roles = getSystemService(RoleManager.class);
            return roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)
                    && roles.isRoleHeld(RoleManager.ROLE_BROWSER);
        }

        ResolveInfo current = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
                PackageManager.MATCH_DEFAULT_ONLY);
        return current != null && getPackageName().equals(current.activityInfo.packageName);
    }

    private void requestBrowserRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                try {
                    startActivityForResult(
                            roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER),
                            REQUEST_BROWSER_ROLE);
                } catch (RuntimeException ignored) {
                    openDefaultAppsSettings();
                }
                return;
            }
        }
        openDefaultAppsSettings();
    }

    private void openDefaultAppsSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        } catch (RuntimeException ignored) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (RuntimeException e) {
                Toast.makeText(this, R.string.error_default_settings, Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** Pulls a URL out of whatever intent launched us and puts it in the text area. */
    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }

        String extracted = null;
        String action = intent.getAction();

        if (Intent.ACTION_VIEW.equals(action)) {
            Uri data = intent.getData();
            if (data != null) {
                extracted = data.toString();
            }
        } else if (Intent.ACTION_SEND.equals(action)) {
            CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (shared != null) {
                extracted = shared.toString();
            }
        }

        if (!TextUtils.isEmpty(extracted)) {
            urlText.setText(extracted.trim());
            // Place the caret at the end so long URLs are easy to keep editing.
            urlText.setSelection(urlText.getText().length());
        }
    }

    /** Queries installed web handlers and builds one square icon button per app. */
    private void populateBrowserButtons() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> matches = new ArrayList<>();
        for (String url : new String[]{"https://example.com", "http://example.com"}) {
            Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE);
            matches.addAll(pm.queryIntentActivities(probe, PackageManager.MATCH_ALL));
        }
        matches.sort(new ResolveInfo.DisplayNameComparator(pm));
        browserButtons.removeAllViews();

        Set<String> seen = new LinkedHashSet<>();
        for (ResolveInfo info : matches) {
            String pkg = info.activityInfo.packageName;
            if (getPackageName().equals(pkg)
                    || MainActivity.class.getName().equals(info.activityInfo.name)
                    || !seen.add(pkg)) {
                continue;
            }

            if (browserButtons.getChildCount() > 0) {
                View divider = new View(this);
                divider.setBackgroundColor(Color.GRAY);
                LinearLayout.LayoutParams dividerParams =
                        new LinearLayout.LayoutParams(dp(1), 0);
                dividerParams.gravity = Gravity.CENTER_VERTICAL;
                dividerParams.setMarginStart(dp(4));
                dividerParams.setMarginEnd(dp(4));
                browserButtons.addView(divider, dividerParams);
            }

            ImageButton button = new ImageButton(this);
            button.setBackgroundColor(Color.TRANSPARENT);
            button.setImageDrawable(info.loadIcon(pm));
            button.setScaleType(ImageButton.ScaleType.CENTER_INSIDE);
            button.setContentDescription(getString(R.string.open_in, info.loadLabel(pm)));
            button.setOnClickListener(v -> openInBrowser(pkg));
            browserButtons.addView(button, new LinearLayout.LayoutParams(0, 0));
        }
        fitBrowserButtons();
    }

    /** Shrinks the icons (down to 48dp) so every browser fits beside the share button. */
    private void fitBrowserButtons() {
        int count = (browserButtons.getChildCount() + 1) / 2;
        int width = browserScroll.getWidth();
        int size = count == 0 || width == 0 ? dp(64)
                : Math.max(dp(48), Math.min(dp(64), (width - (count - 1) * dp(9)) / count));
        for (int i = 0; i < browserButtons.getChildCount(); i++) {
            View child = browserButtons.getChildAt(i);
            ViewGroup.LayoutParams params = child.getLayoutParams();
            if (child instanceof ImageButton) {
                params.width = size;
                params.height = size;
                child.setPadding(size / 8, size / 8, size / 8, size / 8);
            } else {
                params.height = size * 3 / 4;
            }
            child.setLayoutParams(params);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Uri getEditedUri() {
        String url = urlText.getText().toString().trim();
        if (TextUtils.isEmpty(url)) {
            Toast.makeText(this, R.string.error_empty, Toast.LENGTH_SHORT).show();
            return null;
        }

        Uri uri = Uri.parse(url);
        if (uri.getScheme() == null) {
            // Assume http(s) when the user typed a bare host like "example.com".
            uri = Uri.parse("https://" + url);
        }
        return uri;
    }

    private void openInBrowser(String pkg) {
        Uri uri = getEditedUri();
        if (uri == null) {
            return;
        }

        Intent target = new Intent(Intent.ACTION_VIEW, uri)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .setPackage(pkg);
        try {
            startActivity(target);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.error_no_app, Toast.LENGTH_LONG).show();
            populateBrowserButtons();
        }
    }

    private void shareUrl() {
        Uri uri = getEditedUri();
        if (uri == null) {
            return;
        }

        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, uri.toString());
        startActivity(Intent.createChooser(send, getString(R.string.share_with))
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS,
                        new ComponentName[]{new ComponentName(this, MainActivity.class)}));
    }
}
