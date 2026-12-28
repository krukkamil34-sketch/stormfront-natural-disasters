package pl.kataklizm.world;

import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.Kind;

/** Tsunami: trzęsienie dna, cofnięcie morza, seria fal liczonych równaniami płytkiej wody, cofka. */
public final class Tsunami extends Disaster {
    /** Wysokość fali na otwartym morzu; na brzegu spiętrza się jeszcze o kilkadziesiąt procent. */
    private static final float[] HEIGHT = {0, 3.2f, 5.2f, 7.8f, 11, 15.5f};
    private static final int QUAKE = 280;
    private double tx, tz;

    public Tsunami() { super(Kind.TSUNAMI); }

    @Override
    protected String start(Order o) {
        Coast coast = Coast.find(server, o.target().x, o.target().z, 170);
        if (coast == null) return "coast";
        if (world.flood != null) return "flood";
        dirX = -(float) Math.cos(coast.angle());
        dirZ = -(float) Math.sin(coast.angle());
        // Obszar symulacji obejmuje brzeg i kawałek lądu za celem.
        double shift = Math.min(60, coast.shore() * 0.5 + 34);
        tx = o.target().x - dirX * shift;
        tz = o.target().z - dirZ * shift;
        x = o.target().x - dirX * coast.shore();
        z = o.target().z - dirZ * coast.shore();
        y = server.getSeaLevel();
        size = 200;
        a = HEIGHT[level];
        life = QUAKE + 20 * 190;
        world.startFlood(FloodSim.tsunami(world, new Vec3(tx, y, tz), dirX, dirZ, HEIGHT[level], QUAKE / 20f));
        PacketDistributor.sendToPlayersInDimension(server, new Net.Shake(0.35f + 0.13f * level, QUAKE, true));
        return null;
    }

    @Override
    public float power() { return age < QUAKE ? 0.2f : 1; }

    @Override
    public boolean done() { return super.done() || age > QUAKE + 100 && world.flood == null; }

    @Override
    protected void tick() {
        if (age < QUAKE && age % 7 == 0) world.damage.rattle(world.focus(), level);
    }

    @Override
    protected void end() { if (world.flood != null) world.flood.recede(); }
}
