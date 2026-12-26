package pl.kataklizm.physics;

/**
 * Stan zjawiska wspólny dla serwera i klienta. Czysta Java, bez klas Minecrafta.
 * Jednostki: 1 blok = 1 m, wiatr w m/s, ruch (mx, mz) w blokach na tick.
 *
 * radius: tornado - promień maks. wiatru; huragan - Rmax; zamieć i pożar - promień obszaru.
 * (dx, dz): jednostkowy kierunek wiatru tła (zamieć, pożar) lub biegu fali (tsunami).
 * envelope: 0..1, narastanie i zanik.
 */
public record Snapshot(Kind kind, int id, int level, double x, double y, double z, double mx, double mz,
                       double radius, double vmax, double dx, double dz, double envelope) {

    /** Wiatr {vx, vy, vz} w m/s w punkcie świata. */
    public double[] wind(double px, double py, double pz, long time) {
        double[] out = new double[3];
        double rx = px - x, rz = pz - z;
        double r = Math.max(0.001, Math.hypot(rx, rz));
        // Wektor styczny przeciwny do ruchu wskazówek zegara (półkula północna), +x = wschód, +z = południe.
        double tx = rz / r, tz = -rx / r;
        double nx = rx / r, nz = rz / r;
        double gust = gust(time, px, pz);

        switch (kind) {
            case TORNADO -> {
                if (r > radius * 8 || py > y + 120) return out;
                // Wir Rankine'a: sztywna rotacja w rdzeniu, zanik potęgowy na zewnątrz.
                double vt = r < radius ? vmax * r / radius : vmax * Math.pow(radius / r, 0.9);
                double inflow = -0.45 * vt * Math.min(1, r / radius);
                double ring = (r - 0.6 * radius) / radius;
                double up = 0.65 * vmax * Math.exp(-ring * ring) * Math.max(0, 1 - Math.max(0, py - y) / 90);
                double fade = envelope * gust;
                out[0] = (tx * vt + nx * inflow) * fade;
                out[1] = up * envelope;
                out[2] = (tz * vt + nz * inflow) * fade;
            }
            case HURRICANE -> {
                if (r > radius * 7) return out;
                double v = holland(r);
                // Napływ ku środkowi pod kątem ok. 20 stopni.
                double c = Math.cos(Math.toRadians(20)), s = Math.sin(Math.toRadians(20));
                double speed = Math.hypot(mx, mz);
                // Asymetria: po prawej stronie toru ruch burzy dodaje się do rotacji.
                double add = speed > 1e-6 ? 0.12 * v : 0;
                double ux = speed > 1e-6 ? mx / speed : 0, uz = speed > 1e-6 ? mz / speed : 0;
                double fade = envelope * gust;
                out[0] = ((tx * c - nx * s) * v + ux * add) * fade;
                out[2] = ((tz * c - nz * s) * v + uz * add) * fade;
            }
            case BLIZZARD -> {
                if (r > radius) return out;
                double edge = Math.min(1, (radius - r) / (radius * 0.3));
                double v = vmax * edge * envelope * gust;
                out[0] = dx * v;
                out[2] = dz * v;
            }
            case WILDFIRE -> {
                if (r > radius + 60) return out;
                double v = vmax * envelope * gust;
                out[0] = dx * v;
                out[2] = dz * v;
            }
            case TSUNAMI -> { }
        }
        return out;
    }

    /** Profil Hollanda (1980) z B = 1.6: cisza w oku, maksimum w ścianie oka. */
    public double holland(double r) {
        double a = Math.pow(radius / Math.max(r, 1), 1.6);
        double v = vmax * Math.sqrt(a * Math.exp(1 - a));
        return r < radius * 0.4 ? v * 0.3 : v;
    }

    /** Ciśnienie w hPa (tornado i huragan). */
    public double pressure(double px, double pz) {
        double r = Math.max(1, Math.hypot(px - x, pz - z));
        if (kind == Kind.HURRICANE) {
            double drop = HurricaneProfile.of(level).pressureDrop() * envelope;
            return 1013 - drop + drop * Math.exp(-Math.pow(radius / r, 1.6));
        }
        if (kind == Kind.TORNADO) {
            double drop = 1.15 * vmax * vmax / 100 * envelope;
            return 1013 - (r < radius ? drop * (1 - r * r / (2 * radius * radius)) : drop * radius * radius / (2 * r * r));
        }
        return 1013;
    }

    public static double gust(long time, double px, double pz) {
        double t = time + (px + pz) * 0.6;
        return 1 + 0.14 * Math.sin(t * 0.07) + 0.09 * Math.sin(t * 0.19) + 0.05 * Math.sin(t * 0.43);
    }

    /** Temperatura odczuwalna (wzór NWS / Environment Canada), T w °C, wiatr w m/s. */
    public static double windChill(double t, double wind) {
        double kmh = wind * 3.6;
        if (t > 10 || kmh < 4.8) return t;
        double p = Math.pow(kmh, 0.16);
        return 13.12 + 0.6215 * t - 11.37 * p + 0.3965 * t * p;
    }
}
