package pl.kataklizm.physics;

/**
 * Kształty EF0-EF5. Skala EF opisuje zniszczenia, nie wygląd, więc to typowe formy:
 * EF0 cienka lina, EF1 wąski lejek, EF2 stożek, EF3 "komin", EF4 potężny stożek, EF5 klin.
 * Promienie i wysokość w blokach.
 */
public record TornadoShape(float bottom, float top, float height, float curve, float wobble,
                           float shade, float alpha, int subVortices) {
    public static final double[] WIND = {33, 44, 56, 68, 82, 98};
    public static final double[] CORE = {4, 6, 9, 13, 18, 26};

    private static final TornadoShape[] ALL = {
            new TornadoShape(0.6f, 3.5f, 45, 2.0f, 4.0f, 0.78f, 0.55f, 0),
            new TornadoShape(1.5f, 9, 55, 2.4f, 3.0f, 0.68f, 0.70f, 0),
            new TornadoShape(3.5f, 18, 62, 1.6f, 2.0f, 0.55f, 0.80f, 0),
            new TornadoShape(9, 16, 68, 2.0f, 1.2f, 0.44f, 0.88f, 0),
            new TornadoShape(11, 32, 68, 1.4f, 1.0f, 0.34f, 0.92f, 3),
            new TornadoShape(27, 44, 60, 1.0f, 0.7f, 0.25f, 0.95f, 5),
    };

    public static TornadoShape of(int ef) { return ALL[Math.max(0, Math.min(5, ef))]; }

    /** Promień leja na wysokości h (0 = ziemia, 1 = podstawa chmury). */
    public float radius(float h) { return bottom + (top - bottom) * (float) Math.pow(h, curve); }
}
