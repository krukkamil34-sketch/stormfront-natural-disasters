package pl.kataklizm.world;

import net.minecraft.world.phys.Vec3;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

/**
 * Huragan kategorii 1-5: ściana oka, spokojne oko, pasma ulew, fala sztormowa i powódź opadowa.
 * size: promień największego wiatru, c: promień oka.
 */
public final class Hurricane extends Disaster {
    private static final float[] WIND = {0, 38, 46, 54, 64, 78};
    private boolean flooded, spawned;

    public Hurricane() { super(Kind.HURRICANE); }

    @Override
    protected String start(Order o) {
        c = 84 - 5 * level;
        size = c * 1.35f;
        wind = WIND[level];
        Coast coast = Coast.find(server, o.target().x, o.target().z, 150);
        // Z reguły nadciąga od morza.
        float heading = coast != null ? coast.angle() + (float) Math.PI : random.nextFloat() * 6.2832f;
        approach(o, size * 3.3f, heading, 0.115f, between(-12, 12));
        y = server.getSeaLevel();
        life = (int) ((Math.hypot(o.target().x - x, o.target().z - z) + size * 4) / 0.115f) + 700;
        return null;
    }

    @Override
    protected int fadeIn() { return 700; }

    @Override
    protected int fadeOut() { return 800; }

    @Override
    protected void tick() {
        move(0.0012f);
        Storm s = snapshot();
        boolean land = !Terrain.isWater(server, (int) x, (int) z, 2);
        // Bez ciepłego morza pod sobą huragan powoli słabnie.
        if (land) wind = Math.max(24, wind * 0.99997f);
        for (Vec3 f : world.focus()) {
            double r = s.distance(f.x, f.z);
            if (r > s.reach()) continue;
            world.damage.around(f.x, f.z, 80, 26 + level * 14, false);
            if (r > c && random.nextInt(170) == 0) world.lightning(f.x, f.z, 90);
            if (!flooded && age > 300 && r < size * 3.6 && world.flood == null) {
                flooded = world.startFlood(FloodSim.surge(world, f, level, (life - age) / 20f));
            }
            // W zewnętrznych pasmach po prawej stronie toru zdarzają się słabe tornada.
            if (!spawned && level >= 3 && r > size * 1.6 && r < size * 3 && random.nextInt(2600) == 0) {
                spawned = true;
                world.start(new Order(Kind.TORNADO, random.nextInt(2), f, 110, (float) Math.atan2(dirZ, dirX) - 1.2f));
            }
        }
    }
}
