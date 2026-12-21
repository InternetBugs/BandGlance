package io.github.internetbugs.bandglance;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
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
    private static final String SYNERGY = "com.miui.circulate.world.sticker.ui.SynergyView";

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        process = param.getProcessName();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!param.isFirstPackage()) return;
        if (!(GlanceChannel.HEALTH + ":device").equals(process)
                && !(GlanceChannel.MILINK + ":ui").equals(process)) return;
        hostLoader = param.getClassLoader();
        install();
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
                try {
                    Class<?> synergy = hostLoader.loadClass(SYNERGY);
                    hook(synergy.getDeclaredMethod("k", int.class))
                            .setId("synergy-material")
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                View view = (View) chain.getThisObject();
                                int style = (Integer) chain.getArg(0);
                                if (!retiring && BandPanel.suppressSynergyIdle(view, style, hostLoader)) return null;
                                return chain.proceed();
                            });
                } catch (ReflectiveOperationException ignored) {
                }
                Log.i(GlanceChannel.TAG, "MiLink watch card hook ready");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            log(Log.WARN, GlanceChannel.TAG, "Unsupported " + process, error);
        }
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
        if (hostLoader == null || (!(GlanceChannel.HEALTH + ":device").equals(process)
                && !(GlanceChannel.MILINK + ":ui").equals(process))) return;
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
