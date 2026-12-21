package io.github.internetbugs.bandglance;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

public final class BandGlanceModule extends XposedModule {
    private String process;
    private ClassLoader hostLoader;
    private volatile Application healthApp;
    private volatile WeakReference<ViewGroup> latestCard = new WeakReference<>(null);
    private volatile boolean retiring;
    private Runnable stopHealth;
    private static final String CARD = "com.miui.circulate.world.watch.WatchControlView";
    private static final String INTENT_HELPER = "com.mi.health.router.business.IntentHelper";
    private static final String HEALTH_UTIL = "com.xiaomi.fitness.util.HealthUtil";
    private static final String APP_UTIL = "com.xiaomi.fitness.common.utils.AppUtil";
    private static final String MH_STRENGTH = "com.xiaomi.fitness.health.mhintensity.MHStrengthFragment";

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        process = param.getProcessName();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!param.isFirstPackage()) return;
        if (!supportedProcess(process)) return;
        hostLoader = param.getClassLoader();
        install();
    }

    private static boolean supportedProcess(String name) {
        return (GlanceChannel.HEALTH + ":device").equals(name)
                || GlanceChannel.HEALTH.equals(name)
                || (GlanceChannel.MILINK + ":ui").equals(name);
    }

    private void install() {
        try {
            if ((GlanceChannel.HEALTH + ":device").equals(process)) {
                if (healthApp != null) {
                    startHealth(healthApp);
                    return;
                }
                Class<?> app = hostLoader.loadClass("com.xiaomi.fitness.FitnessApp");
                hook(app.getDeclaredMethod("onCreate"))
                        .setId("fitness-start")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            startHealth((Application) chain.getThisObject());
                            return result;
                        });
                Log.i(GlanceChannel.TAG, "Mi Fitness device hook ready");
            }
            if (GlanceChannel.HEALTH.equals(process)) {
                Class<?> helper = hostLoader.loadClass(INTENT_HELPER);
                hook(helper.getDeclaredMethod("getFitnessIntentByAction", String.class, Intent.class))
                        .setId("health-route")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (!retiring) {
                                Intent raw = (Intent) chain.getArg(1);
                                Intent routed = activeMinutesIntent(raw);
                                if (routed != null) return routed;
                            }
                            return chain.proceed();
                        });
                Log.i(GlanceChannel.TAG, "Mi Fitness route hook ready");
            }
            if ((GlanceChannel.MILINK + ":ui").equals(process)) {
                Class<?> card = hostLoader.loadClass(CARD);
                watch(card.getDeclaredMethod("onAttachedToWindow"));
                // Called again when the same panel is rebound to a different device.
                for (Method method : card.getDeclaredMethods()) {
                    Class<?>[] args = method.getParameterTypes();
                    if (args.length == 6 && args[0].getName().equals("com.miui.circulate.api.service.CirculateDeviceInfo")
                            && args[1] == String.class && args[3] == boolean.class) {
                        watch(method);
                    }
                }
                try {
                    hook(card.getDeclaredMethod("getPanelPortHeight"))
                            .setId("band-height")
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                int base = (Integer) chain.proceed();
                                if (retiring) return base;
                                return BandPanel.expandHeight((ViewGroup) chain.getThisObject(), base);
                            });
                } catch (NoSuchMethodException ignored) {
                }
                Log.i(GlanceChannel.TAG, "MiLink watch card hook ready");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            log(Log.WARN, GlanceChannel.TAG, "Unsupported " + process, error);
        }
    }

    private Intent activeMinutesIntent(Intent raw) {
        if (raw == null) return null;
        Uri data = raw.getData();
        String target = data == null ? null : data.getQueryParameter(BandPanel.QUERY_BANDGLANCE);
        if (!BandPanel.TARGET_ACTIVE_MINUTES.equals(target)) return null;
        try {
            Class<?> appUtil = hostLoader.loadClass(APP_UTIL);
            Context app = (Context) appUtil.getDeclaredMethod("getApp").invoke(null);
            Class<?> fragment = hostLoader.loadClass(MH_STRENGTH);
            Class<?> healthUtil = hostLoader.loadClass(HEALTH_UTIL);
            Method gotoPage = healthUtil.getDeclaredMethod("gotoPageIntent", Context.class, Class.class, Bundle.class);
            gotoPage.setAccessible(true);
            Object instance = null;
            try {
                instance = healthUtil.getDeclaredField("INSTANCE").get(null);
            } catch (NoSuchFieldException ignored) {
            }
            Object result = gotoPage.invoke(instance, app, fragment, new Bundle());
            if (result instanceof Intent intent) return intent;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            Log.w(GlanceChannel.TAG, "Active minutes route fallback to rainbow", error);
        }
        return null;
    }

    private void startHealth(Application app) {
        if (retiring || stopHealth != null) return;
        healthApp = app;
        stopHealth = GlanceChannel.registerHealth(app);
    }

    private void watch(Method method) {
        hook(method).setId("band-panel").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            ViewGroup card = (ViewGroup) chain.getThisObject();
            latestCard = new WeakReference<>(card);
            card.post(() -> {
                if (!retiring && card.isAttachedToWindow()) BandPanel.bind(card, hostLoader);
            });
            return result;
        });
    }

    @Override public boolean onHotReloading(HotReloadingParam param) {
        retiring = true;
        // Keep only host/boot classes across class loaders. Queue cleanup before the new UI binds.
        param.setSavedInstanceState(new Object[]{hostLoader, healthApp, latestCard.get()});
        new Handler(Looper.getMainLooper()).post(() -> {
            if (stopHealth != null) stopHealth.run();
            BandPanel.removeAll();
        });
        return true;
    }

    @Override public void onHotReloaded(HotReloadedParam param) {
        for (XposedInterface.HookHandle handle : param.getOldHookHandles()) handle.unhook();
        process = param.getProcessName();
        if (!(param.getSavedInstanceState() instanceof Object[] state) || state.length < 3) return;
        hostLoader = (ClassLoader) state[0];
        healthApp = (Application) state[1];
        ViewGroup card = (ViewGroup) state[2];
        if (hostLoader == null || !supportedProcess(process)) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            if (retiring) return;
            install();
            if (card != null && card.isAttachedToWindow()) {
                latestCard = new WeakReference<>(card);
                BandPanel.bind(card, hostLoader);
            }
            Log.i(GlanceChannel.TAG, "Hot reload complete in " + process);
        });
    }
}
