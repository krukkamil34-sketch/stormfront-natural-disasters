package pl.kataklizm.sim;

/**
 * Stan jednej klęski, taki sam na serwerze i u gracza. Z niego liczy się wiatr, ciśnienie i obraz.
 * Jednostki: blok = metr, wiatr w m/s, ruch (vx, vz) w blokach na tick, czas w tickach.
 *
 * size: tornado - promień rdzenia, huragan - promień największego wiatru, pozostałe - promień obszaru.
 * power: 0..1, narastanie i zanik. dirX/dirZ: kierunek wiatru albo biegu fali.
 * a, b, c: zależnie od rodzaju (opis przy każdej klęsce), tint: kolor pyłu lub dymu.
 */
public record Storm(Kind kind, int id, int level, int seed, int age, int life, double x, double y, double z,
                    float vx, float vz, float size, float wind, float dirX, float dirZ, float power,
                    float a, float b, float c, int tint) {

    /** Położenie po podanej liczbie ticków (płynny ruch u gracza między pakietami). */
    public Storm ahead(float ticks) {
        return new Storm(kind, id, level, seed, age, life, x + vx * ticks, y, z + vz * ticks, vx, vz, size, wind, dirX, dirZ, power, a, b, c, tint);
    }

    public double distance(double px, double pz) { return Math.hypot(px - x, pz - z); }

    /** Klęski z własną chmurą burzową. */
    public boolean hasCloud() { return kind == Kind.TORNADO || kind == Kind.STORM || kind == Kind.HAIL; }

    /** Promień, w którym zjawisko w ogóle coś zmienia. */
    public float reach() {
        return switch (kind) {
            case TORNADO -> size * 9 + 40;
            case HURRICANE -> size * 7.5f;
            case STORM, HAIL -> size * 1.6f;
            case WILDFIRE -> size + 90;
            default -> size;
        };
    }

    /** Środek rdzenia opadów burzy: z boku prądu wstępującego. */
    public double coreX() { return x + rainX() * size * 0.95; }

    public double coreZ() { return z + rainZ() * size * 0.95; }

    /** Opady leżą na lewo od kierunku ruchu burzy (półkula północna). */
    public float rainX() { return dirX * 0.42f + dirZ * 0.907f; }

    public float rainZ() { return dirZ * 0.42f - dirX * 0.907f; }

    /** Dodaje wiatr tej klęski w punkcie świata do out = {x, y, z}. */
    public void addWind(double px, double py, double pz, double time, float[] out) {
        double rx = px - x, rz = pz - z;
        double r = Math.max(0.001, Math.sqrt(rx * rx + rz * rz));
        if (r > reach() || power <= 0) return;
        switch (kind) {
            case TORNADO -> tornado(px, py, pz, time, out);
            case HURRICANE -> {
                float nx = (float) (rx / r), nz = (float) (rz / r);
                float v = holland((float) r) * power;
                // Rotacja przeciwna do ruchu wskazówek zegara i napływ ok. 22 stopni.
                float s = 0.375f, c = 0.927f;
                float g = gust(time, px, pz, 0.24f);
                float ux = (nz * c - nx * s) * v, uz = (-nx * c - nz * s) * v;
                float speed = (float) Math.hypot(vx, vz);
                if (speed > 1e-5f) {
                    // Po prawej stronie toru ruch huraganu dodaje się do rotacji.
                    ux += vx / speed * v * 0.13f;
                    uz += vz / speed * v * 0.13f;
                }
                out[0] += ux * g;
                out[2] += uz * g;
            }
            case BLIZZARD -> {
                float edge = (float) Math.min(1, (size - r) / (size * 0.35));
                float v = wind * power * edge * gust(time, px, pz, 0.38f);
                out[0] += dirX * v;
                out[2] += dirZ * v;
            }
            case STORM, HAIL -> {
                // Prąd zstępujący: powietrze uderza w ziemię pod ulewą i rozpływa się na boki.
                double cx = px - coreX(), cz = pz - coreZ();
                double d = Math.max(0.5, Math.hypot(cx, cz));
                double q = d / (size * 0.55);
                float v = (float) (wind * power * q * Math.exp(0.5 * (1 - q * q))) * gust(time, px, pz, 0.42f);
                out[0] += (float) (cx / d) * v + vx * 20 * 0.6f;
                out[2] += (float) (cz / d) * v + vz * 20 * 0.6f;
            }
            case WILDFIRE -> {
                // Ogień zasysa powietrze z otoczenia; nad frontem ciąg w górę.
                double d = r / Math.max(6, size);
                float in = (float) (7 * power * d * Math.exp(1 - d)) * gust(time, px, pz, 0.3f);
                out[0] -= (float) (rx / r) * in;
                out[2] -= (float) (rz / r) * in;
                if (d < 1) out[1] += (float) (9 * power * (1 - d) * Math.max(0, 1 - Math.abs(py - y - 8) / 60));
            }
            default -> { }
        }
    }

    private void tornado(double px, double py, double pz, double time, float[] out) {
        float h = (float) (py - y);
        if (h > Funnel.BASE + 20) return;
        float[] bend = new float[4], ax = new float[2];
        Funnel.bend(seed, level, a, vx, vz, time * 0.05, bend);
        Funnel.axis(bend, h / Funnel.BASE, ax);
        double rx = px - x - ax[0], rz = pz - z - ax[1];
        float r = (float) Math.max(0.01, Math.sqrt(rx * rx + rz * rz));
        float nx = (float) rx / r, nz = (float) rz / r;
        float q = r / size;
        float vm = wind * power;
        float vt = vm * 2 * q / (1 + q * q);
        float low = (float) Math.exp(-Math.max(0, h) / 22);
        // Przy ziemi powietrze wpada do środka, wyżej jest lekko wyrzucane.
        float in = vt * (0.52f * low - 0.07f * (1 - low)) * Math.min(1, q);
        float ring = (q - 0.75f) / 0.75f;
        float up = vm * 0.62f * (float) Math.exp(-ring * ring) * Math.min(1, 0.25f + Math.max(0, h + 1) / 9) * (h > 90 ? Math.max(0, (Funnel.BASE + 20 - h) / 48) : 1);
        float g = gust(time * 1.7, px, pz, 0.20f);
        out[0] += (nz * vt - nx * in) * g + vx * 20 * 0.5f;
        out[1] += up;
        out[2] += (-nx * vt - nz * in) * g + vz * 20 * 0.5f;
    }

    /** Profil Hollanda (1980): cisza w oku, maksimum w ścianie oka, powolny spadek na zewnątrz. */
    public float holland(float r) {
        double b = 1.35 + 0.08 * level;
        double q = Math.pow(size / Math.max(r, 1), b);
        double v = wind * Math.sqrt(q * Math.exp(1 - q));
        double edge = Math.min(1, Math.max(0, (reach() - r) / (reach() * 0.25)));
        return (float) (v * edge);
    }

    /** Zmiana ciśnienia (hPa) względem otoczenia. */
    public float pressure(double px, double pz) {
        double r = distance(px, pz);
        return switch (kind) {
            case HURRICANE -> {
                double drop = (18 + level * 15) * power;
                yield (float) (-drop * (1 - Math.exp(-Math.pow(size / Math.max(r, 1), 1.35 + 0.08 * level))));
            }
            case TORNADO -> {
                double q = r / size;
                yield (float) (-1.15 * wind * wind * power / 100 / (1 + q * q) - 5 * power * Math.exp(-r / 120));
            }
            case STORM, HAIL -> (float) (-4 * power * Math.exp(-r / size));
            case BLIZZARD -> r < size ? -14 * power : 0;
            default -> 0;
        };
    }

    /** Zmiana temperatury (stopnie C) w punkcie. */
    public float warmth(double px, double pz) {
        double r = distance(px, pz);
        return switch (kind) {
            case BLIZZARD -> r < size ? (float) (-(9 + 3.5 * level) * power * Math.min(1, (size - r) / (size * 0.3))) : 0;
            case HEAT -> r < size ? (float) ((9 + 3.2 * level) * power * Math.min(1, (size - r) / (size * 0.3))) : 0;
            case HURRICANE -> r < reach() ? -3 * power : 0;
            case STORM, HAIL, TORNADO -> (float) (-6 * power * Math.exp(-r / 160));
            default -> 0;
        };
    }

    /** Natężenie opadu tej klęski 0..1. */
    public float rain(double px, double pz) {
        double r = distance(px, pz);
        return switch (kind) {
            case HURRICANE -> {
                double eye = c;
                if (r > reach()) yield 0;
                double in = smooth((r - eye * 0.95) / (eye * 0.4)), out = smooth((reach() - r) / (reach() * 0.4));
                yield (float) (power * in * out * (0.45 + 0.55 * band(px, pz)));
            }
            case STORM, HAIL, TORNADO -> {
                double s = kind == Kind.TORNADO ? 105 : size;
                double d = Math.hypot(px - x - rainX() * s * 0.95, pz - z - rainZ() * s * 0.95);
                double core = smooth((s * 1.05 - d) / (s * 0.75));
                double around = 0.35 * smooth((s * 1.7 - r) / s);
                if (kind == Kind.TORNADO) {
                    // Echo hakowe: kurtyna deszczu zawija się wokół tornada.
                    double turn = Math.atan2(rainZ(), rainX()) - Math.atan2(pz - z, px - x);
                    turn = (turn + Math.PI * 4) % (Math.PI * 2);
                    double q = (r - s * (0.90 - 0.095 * turn)) / (s * 0.13);
                    core = Math.max(core, 0.9 * Math.exp(-q * q) * smooth((5.2 - turn) / 1.8));
                    around *= smooth((r - s * 0.25) / (s * 0.5));
                }
                yield (float) (power * Math.max(core, around));
            }
            case BLIZZARD -> r < size ? (float) (power * smooth((size - r) / (size * 0.3))) : 0;
            case FLOOD -> r < size ? (float) (power * smooth((size - r) / (size * 0.3))) : 0;
            default -> 0;
        };
    }

    /** Pasma opadów huraganu: 1 w ramieniu spirali, 0 w przerwie. Zgodne z shaderem. */
    public float band(double px, double pz) {
        double rx = px - x, rz = pz - z, r = Math.max(8, Math.hypot(rx, rz));
        double arms = level < 4 ? 2 : 3;
        double phase = arms * Math.atan2(rz, rx) - 4.6 * Math.log(r / size) + age * 0.004;
        double lane = smooth((0.5 + 0.5 * Math.sin(phase) - 0.16) / 0.46);
        double solid = smooth((size * 3.4 - r) / (size * 1.8));
        return (float) (lane + (1 - lane) * solid);
    }

    /** Natężenie gradu 0..1 (tylko w rdzeniu burzy). */
    public float hail(double px, double pz) {
        if (kind != Kind.HAIL) return 0;
        double d = Math.hypot(px - coreX(), pz - coreZ());
        return (float) (power * smooth((size * 0.8 - d) / (size * 0.5)));
    }

    public static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** Porywy: 1 średnio, z szybkimi skokami, wędrujące z wiatrem. */
    public static float gust(double time, double px, double pz, float strength) {
        double t = time * 0.045 + (px + pz) * 0.018;
        float slow = Noise.fbm(t, (px - pz) * 0.012, 911) * 2 - 1;
        float fast = Noise.at(t * 5.3, 3.3, 417) * 2 - 1;
        return 1 + strength * (0.85f * slow + 0.45f * fast);
    }
}
