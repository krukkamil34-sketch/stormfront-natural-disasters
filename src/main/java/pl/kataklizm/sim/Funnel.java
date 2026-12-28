package pl.kataklizm.sim;

/**
 * Geometria tornada. Wir Scully'ego: v(r) = vmax * 2x / (1 + x^2), x = r / promień rdzenia.
 * Lej to miejsce, w którym spadek ciśnienia skrapla parę, więc jego kształt wynika z siły wiatru:
 * EF0 zwisa z chmury, EF2 sięga ziemi, EF5 jest klinem. Ten sam wzór liczy shader.
 */
public final class Funnel {
    /** Skala EF0-EF5: największy wiatr w m/s i promień rdzenia w blokach. */
    public static final float[] WIND = {33, 44, 55, 68, 82, 98};
    public static final float[] CORE = {2.5f, 4, 6, 9, 13, 19};
    /** Wysokość podstawy chmury nad gruntem. */
    public static final float BASE = 118;

    private Funnel() {}

    public static float condensation(float wind) { return 2 * wind * wind / (9.81f * 500); }

    /** Promień widocznego leja na wysokości h (0 grunt, 1 chmura); ujemny, gdy lej tam nie sięga. */
    public static float radius(float core, float condensation, float h) {
        float x2 = condensation / Math.max(1 - h, 0.045f) - 1;
        return x2 <= 0 ? -1 : core * (float) Math.sqrt(x2);
    }

    /** Promień, na którym wiatr spada do podanej prędkości. */
    public static float reach(float core, float vmax, float speed) {
        if (vmax <= speed) return core;
        float k = vmax / speed;
        return core * (k + (float) Math.sqrt(k * k - 1));
    }

    /** Wygięcie osi: {przesunięcie x chmury, amplituda, przesunięcie z chmury, faza}. rope: 0..1, faza zaniku. */
    public static void bend(int seed, int level, float rope, float vx, float vz, double seconds, float[] out) {
        float speed = (float) Math.hypot(vx, vz);
        float ux = speed > 1e-4f ? vx / speed : 1, uz = speed > 1e-4f ? vz / speed : 0;
        // Dół leja ciągnie się za chmurą.
        float lean = 5 + (5 - level) * 2.6f + rope * 26;
        float turn = Noise.wave(seconds * 0.02, seed) * 0.8f;
        out[0] = (ux * (float) Math.cos(turn) - uz * (float) Math.sin(turn)) * lean;
        out[2] = (ux * (float) Math.sin(turn) + uz * (float) Math.cos(turn)) * lean;
        out[1] = 1.6f + (5 - level) * 1.5f + rope * 15;
        out[3] = (float) (seed % 628 * 0.01 + seconds * 0.06);
    }

    /** Przesunięcie osi leja na wysokości h względem punktu przy ziemi. */
    public static void axis(float[] bend, float h, float[] out) {
        h = Math.max(0, Math.min(1.25f, h));
        float s = h * h * (3 - 2 * Math.min(h, 1));
        float a = bend[1] * h * (1.15f - 0.55f * h);
        out[0] = bend[0] * s + a * (float) Math.sin(h * 5.1f + bend[3]);
        out[1] = bend[2] * s + a * (float) Math.cos(h * 3.7f + bend[3] * 1.31f);
    }
}
