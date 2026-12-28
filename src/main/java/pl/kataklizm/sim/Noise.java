package pl.kataklizm.sim;

/** Gładki szum 0..1: porywy wiatru, nieregularne tory burz, kształt terenu miast. */
public final class Noise {
    private Noise() {}

    public static float hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffffff) / (float) 0xffffff;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    private static float smooth(float t) { return t * t * (3 - 2 * t); }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }

    public static float at(double x, double y, int seed) {
        int i = floor(x), j = floor(y);
        float f = smooth((float) (x - i)), g = smooth((float) (y - j));
        return mix(mix(hash(i, j, seed), hash(i + 1, j, seed), f), mix(hash(i, j + 1, seed), hash(i + 1, j + 1, seed), f), g);
    }

    /** Suma trzech oktaw, 0..1. */
    public static float fbm(double x, double y, int seed) {
        return 0.57f * at(x, y, seed) + 0.29f * at(x * 2.03 + 17.1, y * 2.03 + 5.3, seed) + 0.14f * at(x * 4.1 + 3.7, y * 4.1 + 29.9, seed);
    }

    /** Szum wzdłuż jednej osi, -1..1. */
    public static float wave(double t, int seed) { return fbm(t, seed * 0.713, seed) * 2 - 1; }
}
