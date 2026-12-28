package pl.kataklizm.world;

import net.minecraft.core.BlockPos;
import pl.kataklizm.sim.Kind;

/**
 * Pożar lasu. Ogień liczy FireSim, a ta klasa pilnuje zapłonu i opisuje kształt frontu dla dymu.
 * dirX/dirZ: kierunek wiatru, a: połowa długości wzdłuż wiatru, b: połowa szerokości, c: żar 0..1.
 */
public final class Wildfire extends Disaster {
    public Wildfire() { super(Kind.WILDFIRE); }

    @Override
    protected String start(Order o) {
        float[] w = world.windAt(o.target().x, o.target().y, o.target().z);
        float h = Float.isNaN(o.heading()) ? (float) Math.atan2(w[2], w[0]) : o.heading();
        dirX = (float) Math.cos(h);
        dirZ = (float) Math.sin(h);
        float d = o.distance() > 0 ? o.distance() : 34;
        BlockPos center = BlockPos.containing(o.target().x - dirX * d, o.target().y, o.target().z - dirZ * d);
        int lit = world.fire.kindle(center, 14, 4 + level * 3);
        if (lit == 0) lit = world.fire.kindle(BlockPos.containing(o.target()), 24, 4 + level * 3);
        if (lit == 0) return "fuel";
        x = center.getX();
        y = center.getY();
        z = center.getZ();
        size = 8;
        a = b = 6;
        wind = 4 + 2 * level;
        life = 20 * (260 + level * 90);
        // Suchy wiatr, który napędza pożar.
        world.fire.push(dirX * wind, dirZ * wind, 0.55f + 0.16f * level, life);
        return null;
    }

    @Override
    public float power() { return Math.min(1, (age + 60) / 260f) * Math.min(1, world.fire.count() / 40f); }

    @Override
    public boolean done() { return super.done() || age > 100 && world.fire.count() == 0; }

    @Override
    protected void tick() {
        if (age % 10 != 0) return;
        float[] w = world.windAt(x, y + 6, z);
        float speed = (float) Math.hypot(w[0], w[2]);
        if (speed > 1) {
            dirX += (w[0] / speed - dirX) * 0.05f;
            dirZ += (w[2] / speed - dirZ) * 0.05f;
            float n = (float) Math.hypot(dirX, dirZ);
            dirX /= n;
            dirZ /= n;
        }
        FireSim.Front f = world.fire.front(dirX, dirZ);
        if (f != null) {
            x += (f.x() - x) * 0.15;
            y += (f.y() - y) * 0.15;
            z += (f.z() - z) * 0.15;
            a += (f.along() - a) * 0.12f;
            b += (f.across() - b) * 0.12f;
            size = Math.max(a, b);
            c = Math.min(1, f.count() / 260f);
        }
    }

    @Override
    protected void end() { world.fire.calm(); }
}
