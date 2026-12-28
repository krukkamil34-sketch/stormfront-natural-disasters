package pl.kataklizm.world;

import net.minecraft.world.phys.Vec3;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

/** Superkomórka: ulewa, pioruny, szkwał z prądu zstępującego, a w odmianie gradowej lodowe kule. */
public final class Thunderstorm extends Disaster {
    public Thunderstorm(Kind kind) { super(kind); }

    @Override
    protected String start(Order o) {
        size = 92 + 8 * level;
        wind = kind == Kind.HAIL ? 12 + 3 * level : 15 + 5 * level;
        // Rdzeń opadów ma przejść nad celem, więc środek burzy mija go bokiem.
        approach(o, 230, (float) (-Math.PI / 4 + (random.nextFloat() - 0.5) * 2), 0.125f, 0);
        x -= rain(true) * size * 0.95;
        z -= rain(false) * size * 0.95;
        life = (int) ((o.distance() > 0 ? o.distance() : 230) * 2.1f / 0.125f) + 500;
        return null;
    }

    private float rain(boolean xs) { return xs ? dirX * 0.42f + dirZ * 0.907f : dirZ * 0.42f - dirX * 0.907f; }

    @Override
    protected void tick() {
        move(0.003f);
        Storm s = snapshot();
        for (Vec3 f : world.focus()) {
            if (s.distance(f.x, f.z) > s.reach() + 40) continue;
            if (random.nextInt(Math.max(12, 150 - level * 24)) == 0) world.lightning(s.coreX(), s.coreZ(), size * 0.9);
            if (random.nextInt(Math.max(20, 260 - level * 40)) == 0) world.lightning(f.x, f.z, 80);
            if (s.power() > 0.3f) {
                world.damage.around(f.x, f.z, 72, 6 + level * 8, false);
                if (kind == Kind.HAIL) world.damage.hail(s, f, level);
            }
        }
    }
}
