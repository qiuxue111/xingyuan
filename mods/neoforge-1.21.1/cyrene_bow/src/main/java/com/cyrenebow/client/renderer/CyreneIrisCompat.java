package com.cyrenebow.client.renderer;

import java.lang.reflect.Method;

/**
 * Zero-hard-dependency reflection bridge to IrisApi (Iris 1.8.x+).
 * Lets Cyrene's Bow emit Pass-2 HDR additive bloom (via gbuffers_spidereyes) ONLY when an Iris
 * shaderpack is actively rendering a main pass (never during shadow passes, and never in vanilla/Sodium
 * LDR where Pass-1 RENDERTYPE_ENERGY_SWIRL_SHADER is already 100% unlit fullbright!).
 */
public final class CyreneIrisCompat {
    private static boolean initialized = false;
    private static Object irisApiInstance = null;
    private static Method isShaderPackInUseMethod = null;
    private static Method isRenderingShadowPassMethod = null;

    private CyreneIrisCompat() {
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

    /**
     * Returns true iff Iris is installed, a shaderpack is actively enabled, and we are NOT in a shadow pass.
     */
    public static boolean shouldEmitShaderBloom() {
        initIfNeeded();
        if (irisApiInstance == null || isShaderPackInUseMethod == null) {
            return false;
        }
        try {
            if (!Boolean.TRUE.equals(isShaderPackInUseMethod.invoke(irisApiInstance))) {
                return false;
            }
            if (isRenderingShadowPassMethod != null
                    && Boolean.TRUE.equals(isRenderingShadowPassMethod.invoke(irisApiInstance))) {
                return false;
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
