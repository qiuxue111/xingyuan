package com.modaoqianren.client.renderer;

import java.lang.reflect.Method;

/**
 * Zero-hard-dependency reflection bridge to IrisApi (Iris 1.8.x+).
 * Lets Modao skip translucent/glow VFX during shadow passes and boost HDR amethyst
 * radiance cleanly when a shaderpack (e.g., ComplementaryReimagined) is active.
 */
public final class ModaoIrisCompat {
    private static boolean initialized = false;
    private static Object irisApiInstance = null;
    private static Method isShaderPackInUseMethod = null;
    private static Method isRenderingShadowPassMethod = null;

    private ModaoIrisCompat() {
    }

    private static void initIfNeeded() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Method getInstance = apiClass.getMethod("getInstance");
            irisApiInstance = getInstance.invoke(null);
            isShaderPackInUseMethod = apiClass.getMethod("isShaderPackInUse");
            isRenderingShadowPassMethod = apiClass.getMethod("isRenderingShadowPass");
        } catch (Throwable ignored) {
            irisApiInstance = null;
            isShaderPackInUseMethod = null;
            isRenderingShadowPassMethod = null;
        }
    }

    public static boolean isShaderPackInUse() {
        initIfNeeded();
        if (irisApiInstance == null || isShaderPackInUseMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(isShaderPackInUseMethod.invoke(irisApiInstance));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isRenderingShadowPass() {
        initIfNeeded();
        if (irisApiInstance == null || isRenderingShadowPassMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(isRenderingShadowPassMethod.invoke(irisApiInstance));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
