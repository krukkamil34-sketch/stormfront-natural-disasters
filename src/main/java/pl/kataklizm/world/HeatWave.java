package pl.kataklizm.world;

import pl.kataklizm.sim.Kind;

/** Fala upału: ponad 40 stopni, wysychające pola, przegrzanie, samozapłony suchej roślinności. */
public final class HeatWave extends Disaster {
    public HeatWave() { super(Kind.HEAT); }

    @Override
    protected String start(Order o) {
        x = o.target().x;
        y = o.target().y;
        z = o.target().z;
        size = 420;
        life = 20 * 60 * (4 + level);
        return null;
    }

    @Override
    protected int fadeIn() { return 1200; }

    @Override
    protected int fadeOut() { return 1200; }

    @Override
    protected void tick() {
        if (age % 4 != 0) return;
        for (var f : world.focus()) {
            if (snapshot().distance(f.x, f.z) < size) world.damage.scorch(f, level);
        }
    }
}
