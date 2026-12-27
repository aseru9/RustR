package net.rustr.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.rustr.compat.CompatRegistry;

public final class IrisShadowBridge {
    private static final boolean PRESENT = CompatRegistry.isModLoaded("iris") || CompatRegistry.isModLoaded("oculus");
    private static final MethodHandle ACTIVE_GETTER = resolveActiveGetter();
    private static final Object API_INSTANCE = ACTIVE_GETTER == null ? resolveApiInstance() : null;
    private static final MethodHandle API_SHADOW_PASS = API_INSTANCE != null ? resolveApiShadowPass(API_INSTANCE) : null;

    private IrisShadowBridge() {
    }

    public static boolean isPresent() {
        return PRESENT;
    }

    public static boolean isInShadowPass() {
        if (!PRESENT) {
            return false;
        }
        try {
            if (ACTIVE_GETTER != null) {
                return (boolean)ACTIVE_GETTER.invokeExact();
            }
            if (API_SHADOW_PASS != null && API_INSTANCE != null) {
                return (boolean)API_SHADOW_PASS.invoke(API_INSTANCE);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static MethodHandle resolveActiveGetter() {
        if (!PRESENT) {
            return null;
        }
        String[] candidates = new String[]{
            "net.irisshaders.iris.shadows.ShadowRenderer",
            "net.coderbot.iris.shadows.ShadowRenderer"
        };
        for (String name : candidates) {
            try {
                Class<?> cls = Class.forName(name, false, IrisShadowBridge.class.getClassLoader());
                Field f = cls.getDeclaredField("ACTIVE");
                f.setAccessible(true);
                return MethodHandles.lookup().unreflectGetter(f);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Object resolveApiInstance() {
        if (!PRESENT) {
            return null;
        }
        String[] candidates = new String[]{
            "net.irisshaders.iris.api.v0.IrisApi",
            "net.coderbot.iris.api.v0.IrisApi"
        };
        for (String name : candidates) {
            try {
                Class<?> cls = Class.forName(name, false, IrisShadowBridge.class.getClassLoader());
                Method m = cls.getMethod("getInstance");
                return m.invoke(null);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static MethodHandle resolveApiShadowPass(Object instance) {
        try {
            Method m = instance.getClass().getMethod("isShadowPass");
            return MethodHandles.lookup().unreflect(m);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
