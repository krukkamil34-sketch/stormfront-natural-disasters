package pl.kataklizm.world;

import pl.kataklizm.sim.Kind;

/** Powódź: długa ulewa, wezbrane rzeki wychodzą z koryt i zalewają niziny. */
public final class Deluge extends Disaster {
    public Deluge() { super(Kind.FLOOD); }

    @Override
    protected String start(Order o) {
        if (world.flood != null) return "flood";
        x = o.target().x;
        y = o.target().y;
        z = o.target().z;
        size = 280;
        wind = 6;
        life = 20 * (200 + level * 30);
        world.startFlood(FloodSim.river(world, o.target(), level, life / 20f));
        return null;
    }

    @Override
    protected void tick() { if (random.nextInt(500) == 0) world.lightning(x, z, 120); }

    @Override
    protected void end() { if (world.flood != null) world.flood.recede(); }
}
