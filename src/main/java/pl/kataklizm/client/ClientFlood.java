package pl.kataklizm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import pl.kataklizm.net.Net;
import pl.kataklizm.world.WaterOverlay;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Powódź u gracza: ostatni stan z serwera, piana niesiona prądem i dane dla siatki wody. */
public final class ClientFlood implements WaterOverlay.Field {
    /** Stan w narożnikach komórek gotowy do wysłania na kartę: 4 liczby na narożnik w każdej tablicy. */
    record Frame(float[] state, float[] info, boolean visible) {}

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Kataklizm woda");
        t.setDaemon(true);
        return t;
    });
    private static ClientFlood current;

    final int w, h, ox, oz;
    final float ref;
    private final int id;
    private volatile Net.Water last;
    private float[] foam;
    private CompletableFuture<Frame> pending;
    Frame older, newer;
    int interval = 2, age;
    /** Rośnie przy każdej nowej klatce: renderer wie, kiedy wysłać dane na kartę. */
    int version;

    private ClientFlood(Net.Water p) {
        id = p.id();
        w = p.w();
        h = p.h();
        ox = p.ox();
        oz = p.oz();
        ref = p.ref();
        foam = new float[w * h];
    }

    public static ClientFlood current() { return current; }

    static void receive(Net.Water p) {
        Level level = Minecraft.getInstance().level;
        if (p.w() == 0) {
            if (current != null && current.id == p.id()) clear();
            return;
        }
        if (level == null) return;
        if (current == null || current.id != p.id() || current.w != p.w() || current.ox != p.ox() || current.oz != p.oz()) {
            clear();
            current = new ClientFlood(p);
            WaterOverlay.add(level, current);
        }
        current.accept(p);
    }

    static void clear() {
        if (current != null) WaterOverlay.remove(current);
        current = null;
    }

    private void accept(Net.Water p) {
        last = p;
        interval = Math.max(1, p.interval());
        // Gdy procesor nie nadąża, pomija klatkę zamiast kolejkować.
        if (pending != null && !pending.isDone()) return;
        pending = CompletableFuture.supplyAsync(() -> build(p), WORKER);
    }

    void poll() {
        if (pending == null || !pending.isDone()) return;
        Frame f = pending.isCompletedExceptionally() ? null : pending.join();
        pending = null;
        if (f == null) return;
        older = newer == null ? f : newer;
        newer = f;
        age = 0;
        version++;
    }

    void tick() { age++; }

    @Override
    public float surface(int x, int z) {
        Net.Water p = last;
        x -= ox;
        z -= oz;
        if (p == null || x < 0 || z < 0 || x >= w || z >= h) return Float.NaN;
        short s = p.surf()[x + z * w];
        return s == Net.Water.DRY ? Float.NaN : ref + s / 64f;
    }

    public float flowX(int x, int z) { return flow(x, z, true); }

    public float flowZ(int x, int z) { return flow(x, z, false); }

    private float flow(int x, int z, boolean alongX) {
        Net.Water p = last;
        x -= ox;
        z -= oz;
        if (p == null || x < 0 || z < 0 || x >= w || z >= h) return 0;
        return (alongX ? p.vx() : p.vz())[x + z * w] / 5f;
    }

    // ------------------------------------------------------------------ w osobnym wątku

    private Frame build(Net.Water p) {
        int n = w * h;
        short[] surf = p.surf();
        float dt = p.interval() * 0.05f;
        float[] next = new float[n];
        float keep = (float) Math.exp(-dt / 6.5f);
        for (int z = 0, i = 0; z < h; z++) {
            for (int x = 0; x < w; x++, i++) {
                if (surf[i] == Net.Water.DRY) continue;
                float vx = p.vx()[i] / 5f, vz = p.vz()[i] / 5f, speed = (float) Math.hypot(vx, vz);
                float f = sample(foam, x - vx * dt, z - vz * dt) * keep;
                // Piana powstaje na stromym czole, tam gdzie woda się zbiega, i przy bardzo szybkim nurcie.
                float gx = slope(surf, i, x > 0 ? i - 1 : i, x < w - 1 ? i + 1 : i), gz = slope(surf, i, z > 0 ? i - w : i, z < h - 1 ? i + w : i);
                float converge = 0;
                if (x > 0 && x < w - 1) converge += p.vx()[i - 1] - p.vx()[i + 1];
                if (z > 0 && z < h - 1) converge += p.vz()[i - w] - p.vz()[i + w];
                float make = Math.max(0, (float) Math.hypot(gx, gz) - 0.30f) * 1.5f + Math.max(0, converge / 10f - 0.35f) * 0.8f + Math.max(0, speed - 7.5f) * 0.10f;
                next[i] = Math.min(1, f + make * dt * 6);
            }
        }
        foam = next;

        int cw = w + 1, ch = h + 1;
        float[] state = new float[cw * ch * 4], info = new float[cw * ch * 4];
        byte[] ring = new byte[cw * ch];
        boolean visible = false;
        for (int z = 0; z < ch; z++) {
            for (int x = 0; x < cw; x++) {
                float s = 0, vx = 0, vz = 0, fo = 0, mu = 0, act = 0;
                int count = 0;
                for (int k = 0; k < 4; k++) {
                    int cx = x - (k & 1), cz = z - (k >> 1);
                    if (cx < 0 || cz < 0 || cx >= w || cz >= h) continue;
                    int i = cx + cz * w;
                    if (surf[i] == Net.Water.DRY) continue;
                    count++;
                    s += surf[i] / 64f;
                    vx += p.vx()[i] / 5f;
                    vz += p.vz()[i] / 5f;
                    fo += next[i];
                    mu += (p.mud()[i] & 0x7f) / 100f;
                    if ((p.mud()[i] & 0x80) == 0) act++;
                }
                int o = (x + z * cw) * 4;
                if (count == 0) continue;
                ring[x + z * cw] = 1;
                state[o] = s / count;
                state[o + 1] = 0.5f * count;
                state[o + 2] = vx / count;
                state[o + 3] = vz / count;
                info[o] = fo / count;
                info[o + 1] = mu / count;
                info[o + 2] = act / count;
                visible |= act > 0;
            }
        }
        // Dwa pierścienie za brzegiem: tafla dochodzi do ścian i zboczy, zamiast urywać się przed nimi.
        for (byte pass = 1; pass <= 2; pass++) {
            for (int z = 0; z < ch; z++) {
                for (int x = 0; x < cw; x++) {
                    int i = x + z * cw;
                    if (ring[i] != 0) continue;
                    float s = 0, mu = 0, act = 0;
                    int c = 0;
                    for (int k = 0; k < 4; k++) {
                        int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0), nz = z + (k == 2 ? 1 : k == 3 ? -1 : 0);
                        if (nx < 0 || nz < 0 || nx >= cw || nz >= ch) continue;
                        int j = nx + nz * cw;
                        if (ring[j] == 0 || ring[j] > pass) continue;
                        c++;
                        s += state[j * 4];
                        mu += info[j * 4 + 1];
                        act += info[j * 4 + 2];
                    }
                    if (c == 0) continue;
                    ring[i] = (byte) (pass + 1);
                    state[i * 4] = s / c;
                    state[i * 4 + 1] = 0.06f;
                    info[i * 4 + 1] = mu / c;
                    info[i * 4 + 2] = act / c;
                }
            }
        }
        // Stromizna czoła fali: tam grzbiet wychyla się do przodu.
        for (int z = 1; z < ch - 1; z++) {
            for (int x = 1; x < cw - 1; x++) {
                int i = x + z * cw;
                if (ring[i] != 1 || ring[i - 1] != 1 || ring[i + 1] != 1 || ring[i - cw] != 1 || ring[i + cw] != 1) continue;
                float gx = (state[(i + 1) * 4] - state[(i - 1) * 4]) * 0.5f, gz = (state[(i + cw) * 4] - state[(i - cw) * 4]) * 0.5f;
                float g = (float) Math.hypot(gx, gz);
                // Wychyla się tylko grzbiet, nie stopa fali.
                float mean = 0.25f * (state[(i + 1) * 4] + state[(i - 1) * 4] + state[(i + cw) * 4] + state[(i - cw) * 4]);
                boolean crest = state[i * 4] >= mean - 0.05f;
                info[i * 4 + 3] = crest ? Math.max(0, Math.min(1, (g - 0.35f) / 1.1f)) : 0;
            }
        }
        return new Frame(state, info, visible);
    }

    private static float slope(short[] s, int i, int a, int b) {
        float va = s[a] == Net.Water.DRY ? s[i] : s[a], vb = s[b] == Net.Water.DRY ? s[i] : s[b];
        return (vb - va) / 128f;
    }

    private float sample(float[] a, float x, float z) {
        int i = (int) Math.floor(x), j = (int) Math.floor(z);
        float f = x - i, g = z - j;
        return (get(a, i, j) * (1 - f) + get(a, i + 1, j) * f) * (1 - g) + (get(a, i, j + 1) * (1 - f) + get(a, i + 1, j + 1) * f) * g;
    }

    private float get(float[] a, int x, int z) { return x < 0 || z < 0 || x >= w || z >= h ? 0 : a[x + z * w]; }

    /** Zapamiętana piana w komórce, do rozpryskiwania kropel. */
    float foamAt(int i) { return i >= 0 && i < foam.length ? foam[i] : 0; }

}
