package pl.kataklizm.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Ustawienia obrazu i dźwięku (config/kataklizm-client.toml). */
public final class ClientConfig {
    /** Podział rozdzielczości i liczba kroków promienia dla chmur, lejów i dymu. */
    public enum Quality {
        NISKA(4, 34, 0.35f), SREDNIA(3, 52, 0.7f), WYSOKA(2, 72, 1f), ULTRA(1, 96, 1.4f);

        public final int divide, steps;
        public final float particles;

        Quality(int divide, int steps, float particles) {
            this.divide = divide;
            this.steps = steps;
            this.particles = particles;
        }
    }

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.EnumValue<Quality> QUALITY = B.comment("Jakość chmur, lejów, dymu i ilość cząsteczek. Na słabszym komputerze ustaw NISKA").defineEnum("quality", Quality.SREDNIA);
    public static final ModConfigSpec.BooleanValue CLOUDS = B.comment("Przestrzenne chmury zamiast zwykłych").define("volumetricClouds", true);
    public static final ModConfigSpec.DoubleValue SHAKE = B.comment("Siła drżenia kamery").defineInRange("cameraShake", 1.0, 0.0, 2.0);
    public static final ModConfigSpec.BooleanValue HUD = B.comment("Ostrzeżenia i odczyty na ekranie").define("hud", true);
    public static final ModConfigSpec SPEC = B.build();

    private ClientConfig() {}
}
