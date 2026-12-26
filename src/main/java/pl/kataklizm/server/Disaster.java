package pl.kataklizm.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;

public abstract class Disaster {
    public final Kind kind;
    public int id, strength, age, duration;
    public double x, y, z, mx, mz, radius, vmax, dx = 1, dz = 0;

    protected Disaster(Kind kind) { this.kind = kind; }

    public static Disaster create(Kind kind) {
        return switch (kind) {
            case TORNADO -> new Tornado();
            case HURRICANE -> new Hurricane();
            case BLIZZARD -> new Blizzard();
            case WILDFIRE -> new Wildfire();
            case TSUNAMI -> new Tsunami();
        };
    }

    /** Ustawia parametry nowego zjawiska w pobliżu celu. Zwraca false, gdy warunki na to nie pozwalają. */
    public abstract boolean init(ServerLevel level, Vec3 target);

    public abstract void tick(ServerLevel level, DisasterData data);

    public boolean finished() { return age >= duration; }

    /** Narastanie przez 20 s, zanik przez ostatnie 30 s. */
    public double envelope() {
        return Math.max(0, Math.min(1, Math.min((age + 40) / 440.0, (duration - age) / 600.0)));
    }

    public Snapshot snapshot() {
        return new Snapshot(kind, id, strength, x, y, z, mx, mz, radius, vmax, dx, dz, envelope());
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("kind", kind.name());
        t.putInt("id", id);
        t.putInt("strength", strength);
        t.putInt("age", age);
        t.putInt("duration", duration);
        String[] keys = {"x", "y", "z", "mx", "mz", "radius", "vmax", "dx", "dz"};
        double[] values = {x, y, z, mx, mz, radius, vmax, dx, dz};
        for (int i = 0; i < keys.length; i++) t.putDouble(keys[i], values[i]);
        return t;
    }

    public void load(CompoundTag t) {
        id = t.getInt("id");
        strength = t.getInt("strength");
        age = t.getInt("age");
        duration = t.getInt("duration");
        x = t.getDouble("x"); y = t.getDouble("y"); z = t.getDouble("z");
        mx = t.getDouble("mx"); mz = t.getDouble("mz");
        radius = t.getDouble("radius"); vmax = t.getDouble("vmax");
        dx = t.getDouble("dx"); dz = t.getDouble("dz");
    }
}
