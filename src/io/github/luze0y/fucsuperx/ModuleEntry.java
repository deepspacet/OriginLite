package io.github.luze0y.fucsuperx; // Origin Lite modified this FucSuperX file on 2026-12-23. GPL-3.0. See THIRD_PARTY_NOTICES.md.

import android.util.Log;

import java.lang.reflect.Constructor;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import dalvik.system.BaseDexClassLoader;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;
public class ModuleEntry extends XposedModule {
    private static final String TAG = "FucSuperX";
    private static final String SYSUI = "com.android.systemui";
    private static final String PLUGIN_APK = "SystemUIPlugin";
    private static final String PLUGIN_PKG = "com.vivo.systemuiplugin";
    private String processName = "";
    private volatile boolean systemServer;
    private volatile boolean dexLoaderHooked;
    private volatile ClassLoader systemUiLoader;

    private final Set<ClassLoader> hookedLoaders = Collections.newSetFromMap(new WeakHashMap<>());
    static {
        Log.i(TAG, "module class loaded");
    }

    public ModuleEntry() {
        Log.i(TAG, "module constructed");
    }

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.getProcessName();
        systemServer = param.isSystemServer()
                || "system".equals(processName)
                || "android".equals(processName)
                || "system_server".equals(processName);
        Log.i(TAG, "onModuleLoaded process=" + processName + " sys=" + systemServer + " api=" + safeApi());
        if (!SYSUI.equals(processName)) return;
        Conf.init(this, processName);
        installPluginDexHook();
    }
    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (systemServer || !param.isFirstPackage()) return;
        String pkg = param.getPackageName();
        if (SYSUI.equals(pkg) && SYSUI.equals(processName)) {
            systemUiLoader = param.getDefaultClassLoader();
            installPluginDexHook();
        }
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (systemServer) return;
        String pkg = param.getPackageName();

        if (SYSUI.equals(pkg) && SYSUI.equals(processName) && param.isFirstPackage()) {
            ClassLoader cl = param.getClassLoader();
            systemUiLoader = cl;
            installPluginDexHook(); // Retry if every constructor registration failed earlier.
            try {
                new NcLand(this).install(cl);
            } catch (Throwable t) {
                error("nc land install failed", t);
            }
            try {
                new NcSpacing(this).install(cl);
            } catch (Throwable t) {
                error("nc spacing install failed", t);
            }
            try {
                new NcBackground(this).install(cl);
            } catch (Throwable t) {
                error("nc background install failed", t);
            }
            try {
                new SbSignalStack(this).install(cl);
            } catch (Throwable t) {
                error("sb signal stack install failed", t);
            }
        }
    }
    private synchronized void installPluginDexHook() {
        if (dexLoaderHooked) return;
        int n = 0;
        for (Constructor<?> k : BaseDexClassLoader.class.getDeclaredConstructors()) {
            Class<?>[] ps = k.getParameterTypes();
            if (ps.length == 0 || ps[0] != String.class) continue;
            try {
                hook(k).setExceptionMode(ExceptionMode.DEFAULT).intercept(chain -> {
                    Object r = chain.proceed();
                    Object dex = chain.getArg(0);
                    if (dex instanceof String && isPluginDex((String) dex)) {
                        info("plugin loader created: " + dex);
                        onPluginLoader((ClassLoader) chain.getThisObject());
                    }
                    return r;
                });
                n++;
            } catch (Throwable t) {
                warn("hook " + k + " failed", t);
            }
        }
        dexLoaderHooked = n > 0;
        info("BaseDexClassLoader ctor hooks: " + n + " in " + processName);
    }

    private synchronized void onPluginLoader(ClassLoader cl) {
        if (cl == null) return;
        if (!hookedLoaders.add(cl)) return;
        if (SYSUI.equals(processName)) {
            try {
                new NcHeader(this, systemUiLoader).install(cl);
            } catch (Throwable t) {
                error("nc header install failed", t);
            }
        }
    }
    /** 内置版在 /system/priv-app/SystemUIPlugin/，更新版在 /data/app/…/com.vivo.systemuiplugin-…/。 */
    private static boolean isPluginDex(String dex) {
        return dex.contains(PLUGIN_APK) || dex.contains(PLUGIN_PKG + "-") || dex.contains("/" + PLUGIN_PKG + "/");
    }

    private String safeApi() {
        try { return String.valueOf(getApiVersion()); } catch (Throwable t) { return "?" + t; }
    }

    private void info(String s) {
        Log.i(TAG, s);
        try { log(Log.INFO, TAG, s); } catch (Throwable ignored) { }
    }

    private void warn(String s, Throwable t) {
        Log.w(TAG, s, t);
        try { log(Log.WARN, TAG, s, t); } catch (Throwable ignored) { }
    }

    private void error(String s, Throwable t) {
        Log.e(TAG, s, t);
        try { log(Log.ERROR, TAG, s, t); } catch (Throwable ignored) { }
    }
}
