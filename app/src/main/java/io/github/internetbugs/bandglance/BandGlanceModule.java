package io.github.internetbugs.bandglance;

import android.app.Application;
import android.util.Log;
import android.view.ViewGroup;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

public final class BandGlanceModule extends XposedModule {
    private String process;
    private static final String CARD = "com.miui.circulate.world.watch.WatchControlView";

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        process = param.getProcessName();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!param.isFirstPackage()) return;
        try {
            if (GlanceChannel.HEALTH.equals(param.getPackageName())
                    && (GlanceChannel.HEALTH + ":device").equals(process)) {
                Class<?> app = param.getClassLoader().loadClass("com.xiaomi.fitness.FitnessApp");
                hook(app.getDeclaredMethod("onCreate"))
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            GlanceChannel.registerHealth((Application) chain.getThisObject());
                            return result;
                        });
                Log.i(GlanceChannel.TAG, "Mi Fitness device hook ready");
            }
            if (GlanceChannel.MILINK.equals(param.getPackageName())
                    && (GlanceChannel.MILINK + ":ui").equals(process)) {
                Class<?> card = param.getClassLoader().loadClass(CARD);
                watch(card.getDeclaredMethod("onAttachedToWindow"));
                // Called again when the same panel is rebound to a different device.
                for (Method method : card.getDeclaredMethods()) {
                    Class<?>[] args = method.getParameterTypes();
                    if (args.length == 6 && args[0].getName().equals("com.miui.circulate.api.service.CirculateDeviceInfo")
                            && args[1] == String.class && args[3] == boolean.class) {
                        watch(method);
                    }
                }
                Log.i(GlanceChannel.TAG, "MiLink watch card hook ready");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            log(Log.WARN, GlanceChannel.TAG, "Unsupported " + process, error);
        }
    }

    private void watch(Method method) {
        hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            ViewGroup card = (ViewGroup) chain.getThisObject();
            card.post(() -> {
                if (card.isAttachedToWindow()) BandPanel.bind(card);
            });
            return result;
        });
    }
}
