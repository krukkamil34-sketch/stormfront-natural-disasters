package pl.kataklizm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.content.ModSounds;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

import java.util.ArrayList;
import java.util.List;

/** Wyładowania wewnątrz chmur: rozświetlają je od środka, a grzmot dochodzi z opóźnieniem zależnym od odległości. */
final class Flashes {
    private static final RandomSource RANDOM = RandomSource.create();
    private static double x, y, z;
    private static float light;
    private static int left, owner;
    private static final List<float[]> thunder = new ArrayList<>();

    private Flashes() {}

    static void tick(Minecraft mc) {
        light *= 0.62f;
        if (left > 0) {
            left--;
            // Kilka impulsów w jednym kanale, stąd migotanie.
            if (RANDOM.nextInt(3) == 0) light = 0.5f + RANDOM.nextFloat() * 0.9f;
        }
        thunder.removeIf(t -> {
            if (--t[0] > 0) return false;
            if (mc.player != null) {
                mc.level.playLocalSound(mc.player.getX() + t[1], mc.player.getY() + 10, mc.player.getZ() + t[2], ModSounds.THUNDER_FAR.get(), SoundSource.WEATHER, t[3], 0.75f + RANDOM.nextFloat() * 0.35f, false);
            }
            return true;
        });
        if (left > 0 || mc.player == null) return;
        Vec3 c = mc.gameRenderer.getMainCamera().getPosition();
        for (Storm s : ClientSky.storms()) {
            int every = switch (s.kind()) {
                case TORNADO, HAIL -> 46;
                case STORM -> 62 - 8 * s.level();
                case HURRICANE -> 110;
                default -> 0;
            };
            if (every == 0 || s.power() < 0.2f || RANDOM.nextInt(every) != 0) continue;
            double a = RANDOM.nextDouble() * Math.PI * 2, r = s.kind() == Kind.HURRICANE ? s.size() * (1 + RANDOM.nextDouble() * 2) : 60 + RANDOM.nextDouble() * 170;
            strike(s.id(), s.x() + Math.cos(a) * r, s.y() + 140 + RANDOM.nextDouble() * 45, s.z() + Math.sin(a) * r, c);
            return;
        }
        if (ClientSky.now.thunder > 0.5f && RANDOM.nextInt(150) == 0) {
            strike(-1, c.x + (RANDOM.nextDouble() - 0.5) * 700, 205, c.z + (RANDOM.nextDouble() - 0.5) * 700, c);
        }
    }

    private static void strike(int id, double px, double py, double pz, Vec3 c) {
        owner = id;
        x = px;
        y = py;
        z = pz;
        left = 4 + RANDOM.nextInt(7);
        light = 1.2f;
        double d = Math.sqrt(c.distanceToSqr(px, py, pz));
        // Dźwięk biegnie 17 bloków na tick.
        double n = Math.max(1, Math.hypot(px - c.x, pz - c.z));
        thunder.add(new float[]{(float) (d / 17), (float) ((px - c.x) / n * 12), (float) ((pz - c.z) / n * 12), (float) Math.max(0.25, 2.4 - d / 330)});
    }

    /** Położenie i jasność błysku; storm == null oznacza warstwę zwykłych chmur. */
    static void uniform(ShaderInstance s, Storm storm, Vec3 cam) {
        boolean mine = storm == null ? owner == -1 : owner == storm.id();
        Vec3 o = storm == null ? cam : new Vec3(storm.x(), storm.y(), storm.z());
        s.safeGetUniform("Flash").set((float) (x - o.x), (float) (y - o.y), (float) (z - o.z), mine ? light * 1.7f : 0f);
    }

    /** Chwilowe rozjaśnienie nieba. */
    static float glow() { return Math.min(1, light) * 0.35f; }
}
