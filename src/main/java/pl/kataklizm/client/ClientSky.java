package pl.kataklizm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.Climate;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;
import pl.kataklizm.sim.Weather;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pogoda i klęski u gracza: wygładza dane z serwera i liczy warunki w miejscu kamery. */
public final class ClientSky {
    private static final Weather goal = new Weather();
    public static final Weather now = new Weather();
    private static final Map<Integer, Storm> targets = new HashMap<>(), shown = new HashMap<>();
    private static List<Storm> list = List.of();
    private static boolean known;
    private static int yearDays;
    public static long ticks;
    /** Droga chmur niesionych wiatrem. */
    public static double driftX, driftZ, oldDriftX, oldDriftZ;

    /** Warunki przy kamerze, wygładzone w czasie. */
    public static float rain, snow, hail, fog, dark, green, smoke, temperature = 15, pressure = 1013, white, eye;
    public static final float[] wind = new float[3];

    private ClientSky() {}

    public static boolean active() { return known; }

    public static List<Storm> storms() { return list; }

    static void receive(Net.Sky p) {
        goal.unpack(p.weather());
        if (!known) now.unpack(p.weather());
        known = true;
        yearDays = p.yearDays();
        targets.keySet().retainAll(p.storms().stream().map(Storm::id).toList());
        for (Storm s : p.storms()) {
            targets.put(s.id(), s);
            shown.putIfAbsent(s.id(), s);
        }
        shown.keySet().retainAll(targets.keySet());
    }

    static void reset() {
        known = false;
        targets.clear();
        shown.clear();
        list = List.of();
        rain = snow = hail = fog = dark = green = smoke = white = eye = 0;
    }

    private static Storm blend(Storm a, Storm t) {
        float k = 0.12f;
        // Położenie idzie własnym ruchem i tylko powoli dochodzi do serwera, więc nie skacze.
        double x = a.x() + t.vx() + (t.x() - a.x()) * 0.07, z = a.z() + t.vz() + (t.z() - a.z()) * 0.07, y = a.y() + (t.y() - a.y()) * 0.05;
        if (Math.hypot(t.x() - a.x(), t.z() - a.z()) > 60) {
            x = t.x();
            z = t.z();
        }
        return new Storm(t.kind(), t.id(), t.level(), t.seed(), t.age(), t.life(), x, y, z, t.vx(), t.vz(),
                Mth.lerp(k, a.size(), t.size()), Mth.lerp(k, a.wind(), t.wind()), Mth.lerp(k, a.dirX(), t.dirX()), Mth.lerp(k, a.dirZ(), t.dirZ()),
                Mth.lerp(k, a.power(), t.power()), Mth.lerp(k, a.a(), t.a()), Mth.lerp(k, a.b(), t.b()), Mth.lerp(k, a.c(), t.c()), t.tint());
    }

    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            reset();
            return;
        }
        ticks++;
        if (!known) return;
        now.approach(goal, 0.04f);
        List<Storm> out = new ArrayList<>(targets.size());
        for (Storm t : targets.values()) {
            // Między pakietami cel też się przesuwa.
            Storm moved = new Storm(t.kind(), t.id(), t.level(), t.seed(), t.age() + 1, t.life(), t.x() + t.vx(), t.y(), t.z() + t.vz(), t.vx(), t.vz(),
                    t.size(), t.wind(), t.dirX(), t.dirZ(), t.power(), t.a(), t.b(), t.c(), t.tint());
            targets.put(t.id(), moved);
            Storm s = blend(shown.getOrDefault(t.id(), moved), moved);
            shown.put(t.id(), s);
            out.add(s);
        }
        list = out;
        oldDriftX = driftX;
        oldDriftZ = driftZ;
        driftX += now.windX * 0.055 + 0.03;
        driftZ += now.windZ * 0.055;
        local(level, mc.gameRenderer.getMainCamera().getPosition());
    }

    private static void local(ClientLevel level, Vec3 c) {
        float r = rainAt(c.x, c.z), g = 0, d = now.dark, f = now.fog * 0.8f, gr = 0, sm = 0, wh = 0, ey = 0;
        for (Storm s : list) {
            double dist = s.distance(c.x, c.z);
            switch (s.kind()) {
                case TORNADO, STORM, HAIL -> {
                    float near = (float) Storm.smooth((620 - dist) / 460) * Math.min(1, s.power() * 1.6f + 0.25f);
                    d = Math.max(d, near * (0.72f + 0.05f * s.level()));
                    gr = Math.max(gr, near * (s.kind() == Kind.STORM ? 0.3f : 0.75f));
                    g = Math.max(g, s.hail(c.x, c.z));
                }
                case HURRICANE -> {
                    float in = (float) Storm.smooth((s.reach() - dist) / (s.reach() * 0.45)) * s.power();
                    ey = (float) Storm.smooth((s.c() * 1.02 - dist) / (s.c() * 0.3)) * s.power();
                    d = Math.max(d * (1 - in), in * (1 - ey) * 0.88f);
                    f = Math.max(f, in * (1 - ey) * (0.42f + 0.05f * s.level()));
                }
                case BLIZZARD -> {
                    float in = (float) Storm.smooth((s.size() - dist) / (s.size() * 0.3)) * s.power();
                    wh = Math.max(wh, in * (0.55f + 0.09f * s.level()));
                    d = Math.max(d, in * 0.45f);
                }
                case WILDFIRE -> {
                    double rx = c.x - s.x(), rz = c.z - s.z(), along = rx * s.dirX() + rz * s.dirZ(), side = Math.abs(-rx * s.dirZ() + rz * s.dirX());
                    double down = along > -s.size() ? Storm.smooth((s.size() + 26 + along * 0.35 - side) / 40) * Storm.smooth((260 - along) / 200) : 0;
                    sm = Math.max(sm, (float) (Math.max(down, Storm.smooth((s.size() + 14 - dist) / 24)) * s.c() * s.power()));
                }
                case FLOOD -> d = Math.max(d, (float) Storm.smooth((s.size() - dist) / 80) * s.power() * 0.6f);
                default -> { }
            }
        }
        float t = temperature(level, c.x, c.y, c.z);
        temperature += (t - temperature) * 0.05f;
        boolean cold = t < 1;
        if (wh > 0) r = Math.max(r, wh);
        // Pod wodą i pod ziemią zjawiska cichną łagodnie, bez przeskoku.
        rain += ((cold ? 0 : r) - rain) * 0.05f;
        snow += ((cold ? r : 0) - snow) * 0.05f;
        hail += (g - hail) * 0.05f;
        dark += (d - dark) * 0.04f;
        fog += (Math.max(f, r * 0.30f) - fog) * 0.04f;
        green += (gr - green) * 0.03f;
        smoke += (sm - smoke) * 0.04f;
        white += (wh - white) * 0.05f;
        eye += (ey - eye) * 0.05f;
        float p = now.pressure;
        for (Storm s : list) p += s.pressure(c.x, c.z);
        pressure += (p - pressure) * 0.1f;
        float[] w = new float[3];
        wind(c.x, c.y, c.z, w);
        for (int i = 0; i < 3; i++) wind[i] += (w[i] - wind[i]) * 0.2f;
    }

    public static void wind(double x, double y, double z, float[] out) {
        float g = Storm.gust(ticks, x, z, 0.32f);
        out[0] = now.windX * g;
        out[1] = 0;
        out[2] = now.windZ * g;
        for (Storm s : list) s.addWind(x, y, z, ticks, out);
    }

    public static float rainAt(double x, double z) {
        float r = now.rain;
        for (Storm s : list) {
            if (s.kind() == Kind.HURRICANE && s.distance(x, z) < s.c()) return 0;
            if (s.kind() == Kind.HEAT && s.distance(x, z) < s.size()) r *= 1 - s.power();
            r = Math.max(r, s.rain(x, z));
        }
        return r;
    }

    public static float temperature(ClientLevel level, double x, double y, double z) {
        float base = level.getBiome(BlockPos.containing(x, y, z)).value().getBaseTemperature();
        long day = level.getDayTime();
        float t = Climate.biome(base) + Climate.seasonal(Climate.season(day, yearDays), 8) + now.temp;
        t += Climate.daily(day, (base > 1 ? 9 : 5) * (1 - 0.6f * now.cloud));
        t -= Math.max(0, (float) y - level.getSeaLevel()) * 0.055f;
        for (Storm s : list) t += s.warmth(x, z);
        return t;
    }

    /** Natężenie burzy, które widzi gra: od niego zależy ciemność nieba, plusk deszczu i widoczność słońca. */
    public static float rainLevel(float vanilla) { return known ? Math.max(rain, Math.max(snow * 0.8f, dark * 0.9f)) * (1 - eye) : vanilla; }

    public static float thunderLevel(float vanilla) { return known ? Math.max(0, dark - 0.35f) * 1.4f * (1 - eye) : vanilla; }

    /** 0 noc, 1 dzień. */
    public static float day(ClientLevel level, float partial) {
        return Mth.clamp(Mth.cos(level.getTimeOfDay(partial) * Mth.TWO_PI) * 2 + 0.45f, 0, 1);
    }
}
