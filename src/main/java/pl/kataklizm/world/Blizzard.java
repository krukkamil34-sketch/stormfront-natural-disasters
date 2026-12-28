package pl.kataklizm.world;

import pl.kataklizm.sim.Kind;

/** Zamieć: porywy, zaspy po zawietrznej stronie przeszkód, zamarzająca woda, wychłodzenie. */
public final class Blizzard extends Disaster {
    public Blizzard() { super(Kind.BLIZZARD); }

    @Override
    protected String start(Order o) {
        size = 240;
        wind = 13 + 4.2f * level;
        life = 20 * (190 + level * 45);
        approach(o, 50, random.nextFloat() * 6.2832f, 0.018f, 0);
        return null;
    }

    @Override
    protected int fadeIn() { return 600; }

    @Override
    protected void tick() {
        move(0.0006f);
        if (level >= 4) for (var f : world.focus()) if (snapshot().distance(f.x, f.z) < size) world.damage.around(f.x, f.z, 70, 8 * (level - 3), false);
    }
}
