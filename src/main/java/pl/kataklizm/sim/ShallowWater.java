package pl.kataklizm.sim;

import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import java.util.stream.IntStream;

/**
 * Równania płytkiej wody na siatce przesuniętej (Stelling i Duinmeijer, 2003).
 * Woda sama zalewa teren, opływa budynki, spiętrza się w strome czoło fali i spływa z powrotem.
 * Jedna komórka to jeden blok, jednostki to metry i sekundy. Czysta Java, bez klas Minecrafta.
 */
public final class ShallowWater {
    public static final float G = 9.81f;
    /** Poniżej tej głębokości komórka jest sucha. */
    public static final float DRY = 0.01f;
    private static final float MAX_SPEED = 21f;

    public final int w, h;
    /** Wysokość dna lub gruntu, głębokość wody, zmętnienie 0..1 (błoto niesione z prądem). */
    public final float[] bed, depth, mud;
    /** Prędkość na ściankach: u[x + z*(w+1)] między komórką x-1 i x; v[x + z*w] między z-1 i z. */
    public final float[] u, v;
    /** Szorstkość podłoża (Manning). */
    public final float[] rough;

    private final float[] un, vn, fx, fz, scale, md;
    /** Zakres mokrych komórek w każdym wierszu, żeby nie liczyć suchego lądu. */
    private final int[] from, to;
    private final ForkJoinPool pool;
    private final int bands;
    private float fastest;

    public ShallowWater(int w, int h, ForkJoinPool pool, int threads) {
        this.w = w;
        this.h = h;
        this.pool = pool;
        this.bands = pool == null ? 1 : Math.max(1, threads);
        int n = w * h;
        bed = new float[n];
        depth = new float[n];
        mud = new float[n];
        rough = new float[n];
        scale = new float[n];
        md = new float[n];
        u = new float[(w + 1) * h];
        un = new float[(w + 1) * h];
        fx = new float[(w + 1) * h];
        v = new float[w * (h + 1)];
        vn = new float[w * (h + 1)];
        fz = new float[w * (h + 1)];
        from = new int[h];
        to = new int[h];
        Arrays.fill(rough, 0.028f);
    }

    public int index(int x, int z) { return x + z * w; }

    public float surface(int i) { return bed[i] + depth[i]; }

    /** Prędkość w środku komórki. */
    public float velX(int x, int z) { return 0.5f * (u[x + z * (w + 1)] + u[x + 1 + z * (w + 1)]); }

    public float velZ(int x, int z) { return 0.5f * (v[x + z * w] + v[x + (z + 1) * w]); }

    /** Zmienia wysokość podłoża (np. po zburzeniu ściany). Lustro wody zostaje, jeśli tylko się da. */
    public void setBed(int i, float value) {
        if (depth[i] > DRY && value < bed[i]) {
            bed[i] = value;
        } else {
            depth[i] = Math.max(0, bed[i] + depth[i] - value);
            bed[i] = value;
        }
    }

    /** Liczba kroków potrzebna, by schemat był stabilny w czasie dt. */
    public int substeps(float dt) {
        float c = Math.max(fastest, 4f);
        return Math.max(1, Math.min(6, (int) Math.ceil(c * dt / 0.62f)));
    }

    public void advance(float dt) {
        ranges();
        int n = substeps(dt);
        for (int k = 0; k < n; k++) step(dt / n);
    }

    private void parallel(java.util.function.IntConsumer row) {
        if (bands <= 1) {
            for (int z = 0; z < h; z++) row.accept(z);
            return;
        }
        int size = (h + bands - 1) / bands;
        pool.submit(() -> IntStream.range(0, bands).parallel().forEach(b -> {
            for (int z = b * size; z < Math.min(h, (b + 1) * size); z++) row.accept(z);
        })).join();
    }

    private void ranges() {
        float[] fast = new float[h];
        parallel(z -> {
            int a = w, b = -1;
            float best = 0;
            int row = z * w;
            for (int x = 0; x < w; x++) {
                float d = depth[row + x];
                if (d > DRY) {
                    if (x < a) a = x;
                    b = x;
                    float s = Math.max(Math.abs(u[x + z * (w + 1)]), Math.abs(v[row + x]));
                    float c = s + (float) Math.sqrt(G * d);
                    if (c > best) best = c;
                }
            }
            from[z] = a;
            to[z] = b;
            fast[z] = best;
        });
        // Fala może wejść na sąsiednie wiersze i kolumny w trakcie jednego wywołania.
        int[] a = from.clone(), b = to.clone();
        float best = 0;
        for (int z = 0; z < h; z++) {
            best = Math.max(best, fast[z]);
            int lo = w, hi = -1;
            for (int k = Math.max(0, z - 6); k <= Math.min(h - 1, z + 6); k++) {
                lo = Math.min(lo, a[k]);
                hi = Math.max(hi, b[k]);
            }
            from[z] = Math.max(0, lo - 6);
            to[z] = Math.min(w - 1, hi + 6);
        }
        fastest = best;
    }

    private void step(float dt) {
        final int s = w + 1;
        // 1. Pęd: ciśnienie słupa wody, adwekcja i tarcie o dno.
        parallel(z -> {
            int a = from[z], b = to[z];
            int row = z * w;
            for (int x = Math.max(1, a); x <= Math.min(w - 1, b + 1); x++) {
                un[x + z * s] = faceU(x, z, row + x - 1, row + x, dt);
            }
            if (z > 0) {
                int lo = Math.min(a, from[z - 1]), hi = Math.max(b, to[z - 1]);
                for (int x = Math.max(0, lo); x <= Math.min(w - 1, hi); x++) {
                    vn[row + x] = faceV(x, z, row - w + x, row + x, dt);
                }
            }
        });
        // 2. Przepływy; żadna komórka nie może oddać więcej wody, niż ma.
        parallel(z -> {
            int a = from[z], b = to[z];
            int row = z * w;
            for (int x = Math.max(1, a); x <= Math.min(w - 1, b + 1); x++) {
                int f = x + z * s, l = row + x - 1, r = row + x;
                float q = un[f];
                u[f] = q;
                float sill = Math.max(bed[l], bed[r]);
                fx[f] = q * Math.max(0, (q > 0 ? bed[l] + depth[l] : bed[r] + depth[r]) - sill);
            }
            if (z > 0) {
                int lo = Math.min(a, from[z - 1]), hi = Math.max(b, to[z - 1]);
                for (int x = Math.max(0, lo); x <= Math.min(w - 1, hi); x++) {
                    int f = row + x, l = f - w;
                    float q = vn[f];
                    v[f] = q;
                    float sill = Math.max(bed[l], bed[f]);
                    fz[f] = q * Math.max(0, (q > 0 ? bed[l] + depth[l] : bed[f] + depth[f]) - sill);
                }
            }
        });
        parallel(z -> {
            int row = z * w;
            for (int x = from[z]; x <= to[z]; x++) {
                int i = row + x;
                float out = Math.max(0, -fx[x + z * s]) + Math.max(0, fx[x + 1 + z * s]) + Math.max(0, -fz[i]) + Math.max(0, fz[i + w]);
                float need = out * dt;
                scale[i] = need > depth[i] ? depth[i] / need : 1f;
            }
        });
        // 3. Bilans masy i błoto przenoszone razem z wodą.
        parallel(z -> {
            int row = z * w;
            for (int x = from[z]; x <= to[z]; x++) {
                int i = row + x;
                float west = limited(fx[x + z * s], x > 0 ? i - 1 : i, i);
                float east = limited(fx[x + 1 + z * s], i, x < w - 1 ? i + 1 : i);
                float north = limited(fz[i], z > 0 ? i - w : i, i);
                float south = limited(fz[i + w], i, z < h - 1 ? i + w : i);
                float d = depth[i] + dt * (west - east + north - south);
                float m = depth[i] * mud[i];
                m += dt * (west * (west > 0 && x > 0 ? mud[i - 1] : mud[i]) - east * (east > 0 || x == w - 1 ? mud[i] : mud[i + 1])
                        + north * (north > 0 && z > 0 ? mud[i - w] : mud[i]) - south * (south > 0 || z == h - 1 ? mud[i] : mud[i + w]));
                un[i] = d < 0 ? 0 : d;
                md[i] = d > DRY ? Math.min(1f, Math.max(0f, m / d)) : 0;
            }
        });
        parallel(z -> {
            int row = z * w;
            int a = from[z], len = to[z] - a + 1;
            if (len > 0) {
                System.arraycopy(un, row + a, depth, row + a, len);
                System.arraycopy(md, row + a, mud, row + a, len);
            }
        });
    }

    private float limited(float q, int a, int b) { return q > 0 ? q * scale[a] : q * scale[b]; }

    private float faceU(int x, int z, int l, int r, float dt) {
        float hl = depth[l], hr = depth[r];
        if (hl < DRY && hr < DRY) return 0;
        float sill = Math.max(bed[l], bed[r]);
        float el = Math.max(bed[l] + hl, sill), er = Math.max(bed[r] + hr, sill);
        if (el - sill < DRY && er - sill < DRY) return 0;
        final int s = w + 1;
        int f = x + z * s;
        float c = u[f];
        float mean = Math.max(0.5f * (hl + hr), 0.05f);
        float qw = 0.5f * (fx[f - 1] + fx[f]), qe = 0.5f * (fx[f] + fx[f + 1]);
        float adv = qe * (qe > 0 ? c : u[f + 1]) - qw * (qw > 0 ? u[f - 1] : c) - c * (qe - qw);
        float qs = 0.5f * (fz[l + w] + fz[r + w]), qn = 0.5f * (fz[l] + fz[r]);
        float us = z < h - 1 ? u[f + s] : c, ub = z > 0 ? u[f - s] : c;
        adv += qs * (qs > 0 ? c : us) - qn * (qn > 0 ? ub : c) - c * (qs - qn);
        float vv = 0.25f * (v[l] + v[r] + v[l + w] + v[r + w]);
        return finish(c - dt * (adv / mean + G * (er - el)), vv, mean, 0.5f * (rough[l] + rough[r]), dt);
    }

    private float faceV(int x, int z, int l, int r, float dt) {
        float hl = depth[l], hr = depth[r];
        if (hl < DRY && hr < DRY) return 0;
        float sill = Math.max(bed[l], bed[r]);
        float el = Math.max(bed[l] + hl, sill), er = Math.max(bed[r] + hr, sill);
        if (el - sill < DRY && er - sill < DRY) return 0;
        final int s = w + 1;
        int f = x + z * w;
        float c = v[f];
        float mean = Math.max(0.5f * (hl + hr), 0.05f);
        float qn = 0.5f * (fz[f - w] + fz[f]), qs = 0.5f * (fz[f] + fz[f + w]);
        float adv = qs * (qs > 0 ? c : v[f + w]) - qn * (qn > 0 ? v[f - w] : c) - c * (qs - qn);
        int ul = x + (z - 1) * s, ur = x + z * s;
        float qe = 0.5f * (fx[ul + 1] + fx[ur + 1]), qw = 0.5f * (fx[ul] + fx[ur]);
        float ve = x < w - 1 ? v[f + 1] : c, vw = x > 0 ? v[f - 1] : c;
        adv += qe * (qe > 0 ? c : ve) - qw * (qw > 0 ? vw : c) - c * (qe - qw);
        float uu = 0.25f * (u[ul] + u[ul + 1] + u[ur] + u[ur + 1]);
        return finish(c - dt * (adv / mean + G * (er - el)), uu, mean, 0.5f * (rough[l] + rough[r]), dt);
    }

    private static float finish(float c, float cross, float mean, float n, float dt) {
        float speed = (float) Math.sqrt(c * c + cross * cross);
        float drag = G * n * n * speed / (mean * (float) Math.cbrt(mean));
        c /= 1 + dt * drag;
        return c > MAX_SPEED ? MAX_SPEED : c < -MAX_SPEED ? -MAX_SPEED : c;
    }

    /** Zbliża komórkę do zadanego stanu morza (strefa, przez którą fala wchodzi i wychodzi bez odbić). */
    public void relax(int x, int z, float level, float vx, float vz, float alpha) {
        int i = x + z * w;
        depth[i] += alpha * (Math.max(0, level - bed[i]) - depth[i]);
        int f = x + z * (w + 1);
        u[f] += alpha * (vx - u[f]);
        u[f + 1] += alpha * (vx - u[f + 1]);
        v[i] += alpha * (vz - v[i]);
        v[i + w] += alpha * (vz - v[i + w]);
    }

    public double volume() {
        double sum = 0;
        for (float d : depth) sum += d;
        return sum;
    }
}
