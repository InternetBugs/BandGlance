package io.github.internetbugs.bandglance;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class BandPanelTest {
    private Activity activity;
    private LinearLayout root;
    private LinearLayout titleHost;
    private ImageView image;
    private LinearLayout ringing;
    private KeyguardManager keyguard;

    @Before public void openPanel() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        keyguard = activity.getSystemService(KeyguardManager.class);
        shadowOf(keyguard).setKeyguardLocked(false);
        shadowOf(keyguard).setIsDeviceLocked(false);

        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);

        titleHost = new LinearLayout(activity);
        titleHost.setOrientation(LinearLayout.VERTICAL);
        image = new ImageView(activity);
        titleHost.addView(image, new LinearLayout.LayoutParams(295, 180));
        root.addView(titleHost);

        ringing = new LinearLayout(activity);
        ringing.setOrientation(LinearLayout.VERTICAL);
        root.addView(ringing, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 68));

        activity.setContentView(root);
    }

    @After public void closePanel() {
        BandPanel.removeAll();
        activity.finish();
    }

    @Test public void hotReloadRestoresStandaloneImageHeightAndOnePanel() {
        for (int i = 0; i < 3; i++) {
            BandPanel panel = new BandPanel(image, titleHost);
            assertEquals(2, titleHost.getChildCount());
            assertEquals(View.VISIBLE, panel.metricsView().getVisibility());
            assertEquals(5, panel.metricsView().cardViews().length);
            assertTrue(image.getLayoutParams().height < 180);
            BandPanel.removeAll();
            assertEquals(1, titleHost.getChildCount());
            assertEquals(180, image.getLayoutParams().height);
        }
    }

    @Test public void mountsFiveStandaloneCardButtonsAboveFindBandAndHidesOnLock() {
        for (int i = 0; i < 2; i++) {
            BandPanel panel = new BandPanel(root, image, titleHost, ringing, null);
            MetricsView metrics = panel.metricsView();
            assertSame(root, metrics.getParent());
            assertSame(root, ringing.getParent());
            assertEquals(root.indexOfChild(ringing) - 1, root.indexOfChild(metrics));

            Stats values = new Stats(LocalDate.now());
            values.put(Stats.Field.CALORIES, 300);
            values.put(Stats.Field.CALORIE_GOAL, 500);
            values.put(Stats.Field.STEPS, 9000);
            values.put(Stats.Field.STEP_GOAL, 6000);
            values.put(Stats.Field.COUNT, 4);
            values.put(Stats.Field.SLEEP, 385);
            metrics.show(values);
            assertEquals("6小时25分", metrics.sleepText().toString());
            assertEquals("4 次", metrics.countText().toString());
            assertEquals(0.6f, metrics.progress(0), 0.001f);
            assertEquals(1.0f, metrics.progress(1), 0.001f);
            assertEquals(0.0f, metrics.progress(2), 0.001f);

            // Clicking each card launches the matching Mi Fitness detail route.
            metrics.cardViews()[0].performClick();
            Intent launched = shadowOf(activity).getNextStartedActivity();
            assertNotNull(launched);
            assertEquals(GlanceChannel.HEALTH, launched.getPackage());
            assertEquals("mi.fitness://localhost/d?action=CALORIES", launched.getDataString());

            // Locking hides cards without mutating parent mid-detach and leaves Find Band untouched.
            shadowOf(keyguard).setKeyguardLocked(true);
            panel.onReceive(activity, new Intent(Intent.ACTION_SCREEN_OFF));
            assertEquals(View.GONE, metrics.getVisibility());
            assertSame(root, ringing.getParent());
            assertEquals(180, image.getLayoutParams().height);
            assertEquals("—", metrics.sleepText().toString());

            // Unlocking shows cards cleanly without stale numbers.
            shadowOf(keyguard).setKeyguardLocked(false);
            panel.onReceive(activity, new Intent(Intent.ACTION_USER_PRESENT));
            assertEquals(View.VISIBLE, metrics.getVisibility());
            assertEquals("—", metrics.sleepText().toString());

            BandPanel.removeAll();
            assertNull(metrics.getParent());
            assertSame(root, ringing.getParent());
            assertEquals(180, image.getLayoutParams().height);
        }
    }

    @Test public void detailIntentsCoverAllFiveMetrics() {
        assertEquals("mi.fitness://localhost/d?action=CALORIES",
                BandPanel.detailIntent(MetricsView.Metric.CALORIES).getDataString());
        assertEquals("mi.fitness://localhost/d?action=STEPS",
                BandPanel.detailIntent(MetricsView.Metric.STEPS).getDataString());
        assertEquals("mi.fitness://localhost/d?action=rainbow&bandglance=active_minutes",
                BandPanel.detailIntent(MetricsView.Metric.ACTIVE_MINUTES).getDataString());
        assertEquals("mi.fitness://localhost/d?action=STAND_HOME",
                BandPanel.detailIntent(MetricsView.Metric.ACTIVE_COUNT).getDataString());
        assertEquals("mi.fitness://localhost/d?action=SLEEP_HOME",
                BandPanel.detailIntent(MetricsView.Metric.SLEEP).getDataString());
    }

    @Test public void detachingRootDoesNotCrashParentDispatch() {
        BandPanel panel = new BandPanel(root, image, titleHost, ringing, null);
        assertEquals(View.VISIBLE, panel.metricsView().getVisibility());
        activity.setContentView(new View(activity));
        assertEquals(View.GONE, panel.metricsView().getVisibility());
        assertEquals(180, image.getLayoutParams().height);
    }

    @Test public void initiallyLockedPanelHasNoCards() {
        shadowOf(keyguard).setIsDeviceLocked(true);
        BandPanel panel = new BandPanel(root, image, titleHost, ringing, null);
        assertNull(panel.metricsView().getParent());
        assertSame(root, ringing.getParent());
        assertEquals(180, image.getLayoutParams().height);
    }
}
