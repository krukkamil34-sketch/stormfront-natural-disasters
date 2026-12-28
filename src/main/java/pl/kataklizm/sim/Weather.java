package pl.kataklizm.sim;

/** Stan pogody w całym wymiarze. Zmienia się płynnie, a klęski dokładają do niego swoje lokalne wpływy. */
public final class Weather {
    /** Odchylenie temperatury od klimatu (st. C), wilgotność 0..1, ciśnienie hPa. */
    public float temp, humidity = 0.5f, pressure = 1016;
    /** Zachmurzenie 0..1, ciemność chmur 0..1, opad 0..1, mgła 0..1, aktywność elektryczna 0..1. */
    public float cloud = 0.3f, dark, rain, fog, thunder;
    /** Wiatr w m/s. */
    public float windX = 3, windZ;

    public static final int SIZE = 10;

    public float[] pack() { return new float[]{temp, humidity, pressure, cloud, dark, rain, fog, thunder, windX, windZ}; }

    public void unpack(float[] v) {
        temp = v[0]; humidity = v[1]; pressure = v[2]; cloud = v[3]; dark = v[4];
        rain = v[5]; fog = v[6]; thunder = v[7]; windX = v[8]; windZ = v[9];
    }

    public void approach(Weather t, float k) {
        float[] a = pack(), b = t.pack();
        for (int i = 0; i < SIZE; i++) a[i] += (b[i] - a[i]) * k;
        unpack(a);
    }

    public float speed() { return (float) Math.hypot(windX, windZ); }

    /** Typ pogody i jego typowe wartości; kolejny typ losuje się z wag przejść. */
    public enum Regime {
        //            chmury ciemn. opad  mgła  burza wilg. ciśn. wiatr temp
        CLEAR("pogodnie", 0.12f, 0, 0, 0, 0, 0.42f, 1024, 2.5f, 2),
        FAIR("umiarkowanie", 0.42f, 0.05f, 0, 0, 0, 0.52f, 1018, 4, 1),
        CLOUDY("pochmurno", 0.78f, 0.35f, 0, 0.05f, 0, 0.66f, 1011, 6, -1),
        RAIN("deszcz", 1, 0.62f, 0.55f, 0.18f, 0, 0.92f, 1003, 8, -4),
        STORM("burzowo", 1, 0.95f, 0.95f, 0.15f, 1, 0.95f, 995, 14, -3),
        FOG("mgla", 0.70f, 0.1f, 0, 0.95f, 0, 0.99f, 1019, 0.8f, -2);

        public final String id;
        final float cloud, dark, rain, fog, thunder, humidity, pressure, wind, temp;

        Regime(String id, float cloud, float dark, float rain, float fog, float thunder, float humidity, float pressure, float wind, float temp) {
            this.id = id;
            this.cloud = cloud;
            this.dark = dark;
            this.rain = rain;
            this.fog = fog;
            this.thunder = thunder;
            this.humidity = humidity;
            this.pressure = pressure;
            this.wind = wind;
            this.temp = temp;
        }

        /** Wagi przejścia do: CLEAR, FAIR, CLOUDY, RAIN, STORM, FOG. */
        private static final int[][] NEXT = {
                {3, 5, 1, 0, 0, 1}, {4, 2, 4, 1, 1, 0}, {1, 3, 1, 4, 2, 1}, {0, 2, 4, 1, 2, 1}, {1, 2, 3, 3, 0, 0}, {3, 3, 2, 0, 0, 0},
        };

        /** r: losowa liczba 0..1. warm: upalne powietrze sprzyja burzom, morning: rano powstaje mgła. */
        public Regime next(float r, boolean warm, boolean morning) {
            int[] w = NEXT[ordinal()].clone();
            if (warm) w[4] *= 2;
            w[5] *= morning ? 3 : 0;
            int sum = 0;
            for (int v : w) sum += v;
            float pick = r * sum;
            for (int i = 0; i < w.length; i++) {
                pick -= w[i];
                if (pick < 0) return values()[i];
            }
            return FAIR;
        }

        public void target(Weather out, float angle, float variation) {
            float v = 0.8f + 0.4f * variation;
            out.cloud = Math.min(1, cloud * v);
            out.dark = dark * v;
            out.rain = Math.min(1, rain * v);
            out.fog = Math.min(1, fog * v);
            out.thunder = thunder;
            out.humidity = Math.min(1, humidity * (0.92f + 0.16f * variation));
            out.pressure = pressure + (variation - 0.5f) * 5;
            out.temp = temp + (variation - 0.5f) * 5;
            out.windX = (float) Math.cos(angle) * wind * v;
            out.windZ = (float) Math.sin(angle) * wind * v;
        }
    }
}
