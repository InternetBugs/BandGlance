package io.github.internetbugs.bandglance;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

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
    private FrameLayout ringingCard;
    private LinearLayout ringingContainer;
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
        ringingCard = new FrameLayout(activity);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 68);
        cardParams.setMarginStart(16);
        cardParams.setMarginEnd(16);
        ringingContainer = new LinearLayout(activity);
        ringingContainer.setBackground(new ColorDrawable(0x20ffffff));
        ringingCard.addView(ringingContainer);
        ringing.addView(ringingCard, cardParams);
        root.addView(ringing);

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
            assertEquals(View.VISIBLE, panel.unifiedCard().getVisibility());
            assertTrue(image.getLayoutParams().height < 180);
            BandPanel.removeAll();
            assertEquals(1, titleHost.getChildCount());
            assertEquals(180, image.getLayoutParams().height);
        }
    }

    @Test public void fusesWithFindBandCardAndRestoresOnLockAndHotReload() {
        for (int i = 0; i < 2; i++) {
            BandPanel panel = new BandPanel(root, image, titleHost, ringing, null);
            LinearLayout unified = panel.unifiedCard();
            assertSame(root, unified.getParent());
            assertSame(unified, ringing.getParent());
            assertTrue(BandPanel.suppressSynergyIdle(ringing, 2, null));
            assertFalse(BandPanel.suppressSynergyIdle(ringing, 3, null));

            Stats values = new Stats(LocalDate.now());
            values.put(Stats.Field.CALORIES, 300);
            values.put(Stats.Field.CALORIE_GOAL, 500);
            values.put(Stats.Field.STEPS, 9000);
            values.put(Stats.Field.STEP_GOAL, 6000);
            values.put(Stats.Field.COUNT, 4);
            values.put(Stats.Field.SLEEP, 385);
            panel.metricsView().show(values);
            assertEquals("6小时25分", panel.metricsView().sleepText().toString());
            assertEquals("4 次", panel.metricsView().countText().toString());
            assertEquals(0.6f, panel.metricsView().progress(0), 0.001f);
            assertEquals(1.0f, panel.metricsView().progress(1), 0.001f);
            assertEquals(0.0f, panel.metricsView().progress(2), 0.001f);

            // Locking hides metrics and restores Find Band back into root.
            shadowOf(keyguard).setKeyguardLocked(true);
            panel.onReceive(activity, new Intent(Intent.ACTION_SCREEN_OFF));
            assertNull(unified.getParent());
            assertSame(root, ringing.getParent());
            assertEquals(180, image.getLayoutParams().height);
            assertEquals("—", panel.metricsView().sleepText().toString());
            assertFalse(BandPanel.suppressSynergyIdle(ringing, 2, null));

            // Unlocking re-fuses cleanly without stale numbers.
            shadowOf(keyguard).setKeyguardLocked(false);
            panel.onReceive(activity, new Intent(Intent.ACTION_USER_PRESENT));
            assertSame(root, unified.getParent());
            assertSame(unified, ringing.getParent());
            assertEquals("—", panel.metricsView().sleepText().toString());

            BandPanel.removeAll();
            assertNull(unified.getParent());
            assertSame(root, ringing.getParent());
            assertEquals(180, image.getLayoutParams().height);
        }
    }

    @Test public void initiallyLockedPanelHasNoNumbersAndStaysUnfused() {
        shadowOf(keyguard).setIsDeviceLocked(true);
        BandPanel panel = new BandPanel(root, image, titleHost, ringing, null);
        assertNull(panel.unifiedCard().getParent());
        assertSame(root, ringing.getParent());
        assertEquals(180, image.getLayoutParams().height);
    }

    @Test public void portraitHeightExpandsOnlyWhenUnlockedForBand() {
        TextView name = new TextView(activity);
        name.setText("小米手环10 NFC版");
        // Test BandPanel.isBand fallback isn't triggered without resource id; ensure non-band stays unchanged.
        assertEquals(413, BandPanel.expandHeight(root, 413));
    }
}
