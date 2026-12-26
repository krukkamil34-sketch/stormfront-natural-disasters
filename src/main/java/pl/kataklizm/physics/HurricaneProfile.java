package pl.kataklizm.physics;

/** Kategorie 1-5 wg Saffira-Simpsona (skala gry zmniejszona). Indeks = kategoria - 1. */
public record HurricaneProfile(double wind, double rmax, int surge, double pressureDrop, float cloud, int arms) {
    private static final HurricaneProfile[] ALL = {
            new HurricaneProfile(38, 72, 1, 33, 0.55f, 2),
            new HurricaneProfile(46, 66, 2, 43, 0.65f, 3),
            new HurricaneProfile(54, 60, 3, 56, 0.75f, 3),
            new HurricaneProfile(64, 54, 5, 75, 0.86f, 4),
            new HurricaneProfile(78, 48, 6, 100, 0.95f, 4),
    };

    public static HurricaneProfile of(int category) { return ALL[Math.max(1, Math.min(5, category)) - 1]; }

    /** Promień oka, w którym panuje cisza. */
    public double eye() { return rmax * 0.4; }
}
