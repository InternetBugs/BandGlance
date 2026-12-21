package io.github.internetbugs.bandglance;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.view.View;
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
    private LinearLayout host;
    private ImageView image;
    private KeyguardManager keyguard;

    @Before public void openPanel() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        keyguard = activity.getSystemService(KeyguardManager.class);
        shadowOf(keyguard).setKeyguardLocked(false);
        shadowOf(keyguard).setIsDeviceLocked(false);
        host = new LinearLayout(activity);
        host.setOrientation(LinearLayout.VERTICAL);
        image = new ImageView(activity);
        host.addView(image, new LinearLayout.LayoutParams(295, 180));
        activity.setContentView(host);
    }

    @After public void closePanel() {
        BandPanel.removeAll();
        activity.finish();
    }

    @Test public void hotReloadRestoresTheSameImageHeightAndOnePanel() {
        for (int i = 0; i < 3; i++) {
            new BandPanel(image, host);
            assertEquals(2, host.getChildCount());
            View metrics = host.getChildAt(1);
            assertEquals(View.VISIBLE, metrics.getVisibility());
            assertEquals(180, image.getLayoutParams().height + metrics.getLayoutParams().height);
            BandPanel.removeAll();
            assertEquals(1, host.getChildCount());
            assertEquals(180, image.getLayoutParams().height);
        }
    }

    @Test public void hideOnScreenOffAndWaitForUnlock() {
        BandPanel panel = new BandPanel(image, host);
        MetricsView metrics = (MetricsView) host.getChildAt(1);
        Stats values = new Stats(LocalDate.now());
        values.put(Stats.Field.SLEEP, 385);
        metrics.show(values);
        LinearLayout bottom = (LinearLayout) metrics.getChildAt(1);
        TextView sleep = (TextView) bottom.getChildAt(2);
        assertTrue(sleep.getText().toString().contains("6小时25分"));
        shadowOf(keyguard).setKeyguardLocked(true);
        panel.onReceive(activity, new Intent(Intent.ACTION_SCREEN_OFF));
        panel.onPreDraw();
        assertEquals(View.GONE, metrics.getVisibility());
        assertFalse(sleep.getText().toString().contains("6小时25分"));
        assertEquals(180, image.getLayoutParams().height);
        shadowOf(keyguard).setKeyguardLocked(false);
        panel.onReceive(activity, new Intent(Intent.ACTION_USER_PRESENT));
        assertEquals(View.VISIBLE, metrics.getVisibility());
        assertTrue(sleep.getText().toString().endsWith("—"));
    }

    @Test public void initiallyLockedPanelHasNoNumbers() {
        shadowOf(keyguard).setIsDeviceLocked(true);
        new BandPanel(image, host);
        assertEquals(View.GONE, host.getChildAt(1).getVisibility());
        assertEquals(180, image.getLayoutParams().height);
    }
}
