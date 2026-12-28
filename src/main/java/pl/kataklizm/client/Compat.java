package pl.kataklizm.client;

import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/** Współpraca z modem Iris: gdy działa paczka shaderów, efekty rysują się na gotowym obrazie. */
final class Compat {
    private static Object api;
    private static Method inUse;

    static {
        if (ModList.get().isLoaded("iris")) {
            try {
                Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                api = c.getMethod("getInstance").invoke(null);
                inUse = c.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException e) {
                api = null;
            }
        }
    }

    private Compat() {}

    static boolean shaderPack() {
        if (api == null) return false;
        try {
            return (boolean) inUse.invoke(api);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
