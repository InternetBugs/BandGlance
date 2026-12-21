package io.github.internetbugs.bandglance;

import android.app.BroadcastOptions;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.PowerManager;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** A request and response between the two scoped apps. No exported component in BandGlance. */
final class GlanceChannel {
    static final String HEALTH = "com.mi.health";
    static final String MILINK = "com.milink.service";
    static final String READ = "io.github.internetbugs.bandglance.READ";
    static final String RESULT = "io.github.internetbugs.bandglance.RESULT";
    static final String REQUEST_ID = "request";
    static final String TAG = "BandGlance";

    static boolean unlocked(Context context) {
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        PowerManager power = context.getSystemService(PowerManager.class);
        return keyguard != null && !keyguard.isKeyguardLocked() && !keyguard.isDeviceLocked()
                && power != null && power.isInteractive();
    }

    static void send(Context context, String action, String destination, long id, Bundle payload) {
        Intent intent = new Intent(action).setPackage(destination)
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY | Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(REQUEST_ID, id);
        if (payload != null) intent.putExtras(payload);
        BroadcastOptions options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true);
        context.sendBroadcast(intent, null, options.toBundle());
    }

    static Runnable registerHealth(Context app) {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        AtomicBoolean busy = new AtomicBoolean();
        AtomicBoolean stopped = new AtomicBoolean();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (stopped.get() || !READ.equals(intent.getAction()) || !MILINK.equals(getSentFromPackage())
                        || !unlocked(app) || !busy.compareAndSet(false, true)) return;
                long request = intent.getLongExtra(REQUEST_ID, 0);
                PendingResult pending = goAsync();
                worker.execute(() -> {
                    try {
                        Stats stats = FitnessDatabase.read(app);
                        if (!stopped.get() && unlocked(app)) send(app, RESULT, MILINK, request, stats.pack());
                        Log.d(TAG, "Mi Fitness answered, fields=" + stats.size());
                    } catch (RuntimeException | LinkageError error) {
                        Log.w(TAG, "Read failed: " + error.getClass().getSimpleName());
                    } finally {
                        busy.set(false);
                        pending.finish();
                    }
                });
            }
        };
        app.registerReceiver(receiver, new IntentFilter(READ), Context.RECEIVER_EXPORTED);
        Log.i(TAG, "Mi Fitness receiver ready");
        return () -> {
            if (stopped.compareAndSet(false, true)) {
                app.unregisterReceiver(receiver);
                worker.shutdown();
            }
        };
    }
}
