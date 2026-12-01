package com.localreader.offline;

import android.app.Instrumentation;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class KindleNavigationTest {
    @Test public void bookTapOpensVoicePickerAndHomeReturnsToReader() throws Exception {
        Instrumentation tests = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor monitor = tests.addMonitor(KindleWebActivity.class.getName(), null, false);
        try (ActivityScenario<ReaderActivity> home = ActivityScenario.launch(ReaderActivity.class)) {
            home.onActivity(activity -> {
                ArrayList<View> matches = new ArrayList<>();
                activity.findViewById(android.R.id.content)
                        .findViewsWithText(matches, "Kindle library", View.FIND_VIEWS_WITH_TEXT);
                assertEquals(1, matches.size());
                assertTrue(matches.get(0).performClick());
            });
            KindleWebActivity kindle = (KindleWebActivity) monitor.waitForActivityWithTimeout(5000);
            assertNotNull(kindle);
            try {
                CountDownLatch loaded = new CountDownLatch(1);
                tests.runOnMainSync(() -> {
                    LinearLayout screen = screen(kindle);
                    LinearLayout toolbar = (LinearLayout) screen.getChildAt(0);
                    assertEquals(4, toolbar.getChildCount());
                    assertEquals("Home", ((Button) toolbar.getChildAt(0)).getText().toString());
                    WebView page = page(kindle);
                    String book = "https://read.amazon.com/?asin=B012345678";
                    page.setWebViewClient(new android.webkit.WebViewClient() {
                        @Override public void onPageFinished(WebView view, String url) {
                            if (book.equals(url)) loaded.countDown();
                        }
                    });
                    page.loadDataWithBaseURL(book, "<html><body>A Kindle page.</body></html>", "text/html", "UTF-8", book);
                });
                assertTrue(loaded.await(10, TimeUnit.SECONDS));
                tests.waitForIdleSync();
                tests.runOnMainSync(() -> tap(page(kindle), 0.05f));
                SystemClock.sleep(450);
                assertFalse(voicePickerVisible(tests));
                tests.runOnMainSync(() -> tap(page(kindle), 0.5f));
                long deadline = SystemClock.uptimeMillis() + 5000;
                while (!voicePickerVisible(tests) && SystemClock.uptimeMillis() < deadline) {
                    SystemClock.sleep(100);
                }
                assertTrue(voicePickerVisible(tests));
                tests.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                tests.waitForIdleSync();
                tests.runOnMainSync(() -> {
                    LinearLayout toolbar = (LinearLayout) screen(kindle).getChildAt(0);
                    assertTrue(toolbar.getChildAt(0).performClick());
                    assertTrue(kindle.isFinishing());
                });
                tests.waitForIdleSync();
                home.onActivity(activity -> assertTrue(activity.hasWindowFocus()));
            } finally {
                tests.runOnMainSync(kindle::finish);
            }
        } finally {
            tests.removeMonitor(monitor);
        }
    }

    private static LinearLayout screen(KindleWebActivity activity) {
        return (LinearLayout) ((android.view.ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
    }

    private static WebView page(KindleWebActivity activity) {
        LinearLayout screen = screen(activity);
        return (WebView) screen.getChildAt(screen.getChildCount() - 1);
    }

    private static void tap(WebView page, float horizontalFraction) {
        long now = SystemClock.uptimeMillis();
        float x = page.getWidth() * horizontalFraction;
        float y = page.getHeight() / 2f;
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(now, now, MotionEvent.ACTION_UP, x, y, 0);
        page.dispatchTouchEvent(down);
        page.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
    }

    private static boolean voicePickerVisible(Instrumentation tests) {
        AccessibilityNodeInfo root = tests.getUiAutomation().getRootInActiveWindow();
        return root != null && !root.findAccessibilityNodeInfosByText("Offline voice").isEmpty();
    }
}
