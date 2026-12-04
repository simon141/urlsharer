package app.urlsharer;

import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowPackageManager;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Renders the real MainActivity to PNGs on the JVM (Robolectric native graphics, no device)
 * so UI changes can be eyeballed without installing the app: {@code ./gradlew screenshots}.
 * Edit the mock data below to render different states.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w412dp-h915dp-xxhdpi")
public class UiScreenshotTest {

    private static final String URL =
            "https://www.theguardian.com/technology/2025/nov/12/android-sideloading-changes-developer-verification";

    /** package, label, icon colour. Order is irrelevant — the app sorts by label. */
    private static final String[][] BROWSERS = {
            {"com.brave.browser", "Brave", "#FB542B"},
            {"com.android.chrome", "Chrome", "#4285F4"},
            {"com.duckduckgo.mobile.android", "DuckDuckGo", "#DE5833"},
            {"org.mozilla.firefox", "Firefox", "#FF7139"},
            {"com.sec.android.app.sbrowser", "Samsung Internet", "#1428A0"},
    };

    private File outDir;

    @Before
    public void setUp() {
        outDir = new File(System.getProperty("app.screenshot.dir", "screenshots"));
        outDir.mkdirs();

        ShadowPackageManager pm = shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
        for (String url : new String[]{"https://example.com", "http://example.com"}) {
            Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE);
            for (String[] browser : BROWSERS) {
                pm.addResolveInfoForIntent(probe, resolveInfo(browser[0], browser[1]));
            }
        }
    }

    @Test
    public void rendersSharedUrlAndDefaultBrowserPrompt() throws Exception {
        Intent shared = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, URL);
        Activity activity = launch(shared);
        ((EditText) activity.findViewById(R.id.urlText)).setSelection(0);

        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        Bitmap withDialog = dialog == null ? null : composite(
                render(activity.getWindow(), screenWidth(activity), screenHeight(activity)),
                dialog.getWindow());

        if (dialog != null) {
            dialog.dismiss();
            shadowOf(Looper.getMainLooper()).idle();
        }
        write(render(activity.getWindow(), screenWidth(activity), screenHeight(activity)),
                "01-shared-url.png");
        if (withDialog != null) {
            write(withDialog, "02-default-browser-prompt.png");
        }
    }

    @Test
    public void rendersEmptyLauncherState() throws Exception {
        Activity activity = launch(new Intent(Intent.ACTION_MAIN));
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        if (dialog != null) {
            dialog.dismiss();
            shadowOf(Looper.getMainLooper()).idle();
        }
        write(render(activity.getWindow(), screenWidth(activity), screenHeight(activity)),
                "03-empty-launcher.png");
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    public void rendersNarrowScreen() throws Exception {
        Activity activity = launch(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, URL));
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        if (dialog != null) {
            dialog.dismiss();
            shadowOf(Looper.getMainLooper()).idle();
        }
        write(render(activity.getWindow(), screenWidth(activity), screenHeight(activity)),
                "04-narrow-screen.png");
    }

    private Activity launch(Intent intent) {
        ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class, intent).setup();
        shadowOf(Looper.getMainLooper()).idle();
        Activity activity = controller.get();
        applyMockIcons(activity);
        return activity;
    }

    private void applyMockIcons(Activity activity) {
        LinearLayout row = activity.findViewById(R.id.browserButtons);
        int index = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child instanceof ImageButton && index < BROWSERS.length) {
                ((ImageButton) child).setImageDrawable(
                        new IconDrawable(BROWSERS[index][1], Color.parseColor(BROWSERS[index][2])));
                index++;
            }
        }
    }

    private ResolveInfo resolveInfo(String pkg, String label) {
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = pkg;
        info.activityInfo.name = pkg + ".BrowserActivity";
        info.activityInfo.applicationInfo = new ApplicationInfo();
        info.activityInfo.applicationInfo.packageName = pkg;
        info.activityInfo.nonLocalizedLabel = label;
        info.nonLocalizedLabel = label;
        info.resolvePackageName = pkg;
        return info;
    }

    private int screenWidth(Activity activity) {
        return activity.getResources().getDisplayMetrics().widthPixels;
    }

    private int screenHeight(Activity activity) {
        return activity.getResources().getDisplayMetrics().heightPixels;
    }

    private Bitmap render(Window window, int width, int height) {
        View decor = window.getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, width, height);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        decor.draw(canvas);
        return bitmap;
    }

    /** Draws a dialog window, measured at its own size, dimmed over the main screen. */
    private Bitmap composite(Bitmap background, Window dialogWindow) {
        Bitmap result = background.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(result);
        canvas.drawColor(Color.argb(150, 0, 0, 0));

        View decor = dialogWindow.getDecorView();
        WindowManager.LayoutParams params = dialogWindow.getAttributes();
        int widthSpec = params.width == ViewGroup.LayoutParams.MATCH_PARENT
                ? View.MeasureSpec.makeMeasureSpec(result.getWidth(), View.MeasureSpec.EXACTLY)
                : View.MeasureSpec.makeMeasureSpec(result.getWidth(), View.MeasureSpec.AT_MOST);
        decor.measure(widthSpec,
                View.MeasureSpec.makeMeasureSpec(result.getHeight(), View.MeasureSpec.AT_MOST));
        int w = decor.getMeasuredWidth();
        int h = decor.getMeasuredHeight();
        decor.layout(0, 0, w, h);

        canvas.save();
        canvas.translate((result.getWidth() - w) / 2f, (result.getHeight() - h) / 2f);
        decor.draw(canvas);
        canvas.restore();
        return result;
    }

    private void write(Bitmap bitmap, String name) throws Exception {
        File file = new File(outDir, name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        System.out.println("SCREENSHOT " + file.getAbsolutePath() + " " + bitmap.getWidth() + "x" + bitmap.getHeight());
    }

    /** Stand-in for a real browser launcher icon: rounded tile with the app's initial. */
    private static class IconDrawable extends Drawable {
        private final String letter;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconDrawable(String label, int color) {
            letter = label.substring(0, 1);
            fill.setColor(color);
            text.setColor(Color.WHITE);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float radius = b.width() * 0.24f;
            canvas.drawRoundRect(new RectF(b), radius, radius, fill);
            text.setTextSize(b.height() * 0.55f);
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText(letter, b.exactCenterX(),
                    b.exactCenterY() - (fm.ascent + fm.descent) / 2f, text);
        }

        @Override
        public int getIntrinsicWidth() {
            return 144;
        }

        @Override
        public int getIntrinsicHeight() {
            return 144;
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
