package pl.kataklizm.world;

import net.minecraft.server.level.ServerLevel;

/** Szuka morza lub dużego jeziora wokół punktu. angle: kierunek (radiany) od punktu ku wodzie. */
public record Coast(float angle, float shore, int water) {
    private static final int RAYS = 32, STEP = 6;

    public static Coast find(ServerLevel level, double x, double z, int range) {
        float[] wet = new float[RAYS];
        float[] first = new float[RAYS];
        for (int i = 0; i < RAYS; i++) {
            double a = i * Math.PI * 2 / RAYS;
            int run = 0;
            first[i] = range;
            for (int d = 4; d < range; d += STEP) {
                int px = (int) Math.floor(x + Math.cos(a) * d), pz = (int) Math.floor(z + Math.sin(a) * d);
                if (Terrain.isWater(level, px, pz, 2)) {
                    run++;
                    if (run == 2 && first[i] == range) first[i] = d - STEP;
                    if (run > 1) wet[i] += STEP;
                } else run = 0;
            }
        }
        int best = -1;
        float score = 0;
        for (int i = 0; i < RAYS; i++) {
            // Szeroki sektor wody, nie pojedyncza rzeka.
            float s = 0;
            for (int k = -4; k <= 4; k++) s += wet[Math.floorMod(i + k, RAYS)] * (5 - Math.abs(k));
            if (s > score) {
                score = s;
                best = i;
            }
        }
        int mean = (int) (score / 25);
        return best < 0 || mean < 24 ? null : new Coast((float) (best * Math.PI * 2 / RAYS), first[best], mean);
    }
}
