package io.github.internetbugs.bandglance;

import static io.github.internetbugs.bandglance.Stats.Field.*;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.time.LocalDate;

public final class MainActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);
        findViewById(R.id.page).setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        LinearLayout preview = findViewById(R.id.sample);
        MetricsView metrics = new MetricsView(this, true);
        metrics.show(example());
        int height = Math.round(112 * getResources().getDisplayMetrics().density);
        preview.addView(metrics, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height));
        findViewById(R.id.open_manager).setOnClickListener(view ->
                open("org.lsposed.manager", "请从 LSPosed 管理器的快捷方式进入模块页面"));
        findViewById(R.id.open_health).setOnClickListener(view ->
                open("com.mi.health", "请先安装小米运动健康"));
    }

    private void open(String pkg, String message) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent != null) {
            try {
                startActivity(intent);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // A hidden manager may only have a launcher shortcut.
            }
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private static Stats example() {
        Stats stats = new Stats(LocalDate.now());
        stats.put(CALORIES, 286);
        stats.put(CALORIE_GOAL, 500);
        stats.put(STEPS, 2629);
        stats.put(STEP_GOAL, 6000);
        stats.put(MINUTES, 14);
        stats.put(MINUTE_GOAL, 30);
        stats.put(COUNT, 4);
        stats.put(SLEEP, 452);
        return stats;
    }
}
