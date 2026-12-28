package pl.kataklizm.sim;

/** Wzory meteorologiczne. */
public final class Climate {
    private Climate() {}

    /** Średnia temperatura (stopnie C) z temperatury biomu używanej przez grę. */
    public static float biome(float base) { return base <= 1 ? -12 + 34 * base : 22 + (base - 1) * 12; }

    /** Dobowy przebieg: najcieplej ok. 15:00, najzimniej przed świtem. dayTime: 0 = 6:00. */
    public static float daily(long dayTime, float amplitude) {
        double h = (dayTime % 24000) / 24000.0;
        return (float) (amplitude * Math.cos((h - 0.375) * Math.PI * 2));
    }

    /** Pora roku 0..1 (0 wiosna, 0.25 lato, 0.5 jesień, 0.75 zima). */
    public static float season(long dayTime, int yearDays) {
        return yearDays <= 0 ? 0.125f : (float) ((dayTime / 24000.0 + yearDays * 0.125) % yearDays / yearDays);
    }

    public static float seasonal(float season, float amplitude) { return (float) (amplitude * Math.sin(season * Math.PI * 2)); }

    /** Temperatura odczuwalna: wychłodzenie przez wiatr (NWS) albo wskaźnik upału (Steadman, uproszczony). */
    public static float feels(float t, float windMs, float humidity) {
        float kmh = windMs * 3.6f;
        if (t <= 10 && kmh > 4.8f) {
            double p = Math.pow(kmh, 0.16);
            return (float) (13.12 + 0.6215 * t - 11.37 * p + 0.3965 * t * p);
        }
        if (t >= 26) {
            double e = humidity * 6.105 * Math.exp(17.27 * t / (237.7 + t));
            return (float) (t + 0.33 * e - 0.70 * Math.min(windMs, 6) - 4.0);
        }
        return t;
    }

    /** Skala Beauforta. */
    public static int beaufort(float ms) { return Math.min(12, (int) Math.round(Math.pow(ms / 0.836, 2.0 / 3))); }

    /** Kolor echa radaru (ARGB) dla natężenia opadu 0..1, skala dBZ jak na mapach pogodowych. */
    public static int radar(float rain) {
        float dbz = rain * 70;
        if (dbz < 8) return 0;
        int[] at = {8, 20, 30, 38, 45, 52, 58, 64};
        int[] rgb = {0x2F7FBF, 0x1FA35B, 0x0C7A2B, 0xF2E13A, 0xF0A21E, 0xE23A25, 0xB01020, 0xC23BD6};
        int i = 0;
        while (i < at.length - 1 && dbz >= at[i + 1]) i++;
        return 0xFF000000 | rgb[i];
    }
}
