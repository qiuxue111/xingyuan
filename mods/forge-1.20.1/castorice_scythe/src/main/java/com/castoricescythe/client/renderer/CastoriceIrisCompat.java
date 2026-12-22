package com.castoricescythe.client.renderer;

import java.lang.reflect.Method;

/**
 * Zero-hard-dependency reflection bridge to IrisApi (Iris 1.8.x+).
 * Emits Pass-2 HDR additive bloom (gbuffers_spidereyes) ONLY when an Iris shaderpack
 * is actively rendering a main pass (never in shadow passes or vanilla/Sodium LDR).
 */
public final class CastoriceIrisCompat {
    private static boolean initialized = false;
    private static Object irisApiInstance = null;
    private static Method isShaderPackInUseMethod = null;
    private static Method isRenderingShadowPassMethod = null;

    private CastoriceIrisCompat() {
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
