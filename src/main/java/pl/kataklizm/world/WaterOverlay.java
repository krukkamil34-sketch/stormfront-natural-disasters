package pl.kataklizm.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * Pokazuje grze wodę powodziową, której nie ma w blokach. Dzięki temu pływanie, tonięcie, łodzie,
 * gaszenie ognia i mgła pod wodą działają tak samo jak w zwykłej wodzie (patrz mixin.LevelMixin).
 */
public final class WaterOverlay {
    public interface Field {
        /** Wysokość lustra wody w świecie; NaN = sucho. */
        float surface(int x, int z);
    }

    private record Entry(Level level, Field field) {}

    private static volatile Entry[] entries = {};
    /** Szybki test dla najczęstszego przypadku: nigdzie nie ma powodzi. */
    public static volatile boolean active;
    private static final FluidState[] LEVELS = new FluidState[9];

    private WaterOverlay() {}

    public static synchronized void add(Level level, Field field) {
        Entry[] e = java.util.Arrays.copyOf(entries, entries.length + 1);
        e[e.length - 1] = new Entry(level, field);
        entries = e;
        active = true;
    }

    public static synchronized void remove(Field field) {
        entries = java.util.Arrays.stream(entries).filter(e -> e.field != field).toArray(Entry[]::new);
        active = entries.length > 0;
    }

    /** Zamknięcie świata: usuwa wszystko, co do niego należało. */
    public static synchronized void forget(Level level) {
        entries = java.util.Arrays.stream(entries).filter(e -> e.level != level).toArray(Entry[]::new);
        active = entries.length > 0;
    }

    public static float surface(Level level, int x, int z) {
        for (Entry e : entries) {
            if (e.level != level) continue;
            float s = e.field.surface(x, z);
            if (!Float.isNaN(s)) return s;
        }
        return Float.NaN;
    }

    /** Płyn widziany przez grę w tym bloku albo null, gdy powódź tu nie sięga. */
    public static FluidState at(Level level, BlockPos pos) {
        float s = surface(level, pos.getX(), pos.getZ());
        if (Float.isNaN(s)) return null;
        float h = s - pos.getY();
        if (h < 0.06f) return null;
        BlockState b = level.getBlockState(pos);
        if (!b.isAir() && b.isCollisionShapeFullBlock(level, pos)) return null;
        int amount = Math.max(1, Math.min(8, Math.round(h * 9)));
        FluidState f = LEVELS[amount];
        if (f == null) LEVELS[amount] = f = Fluids.WATER.getFlowing(amount, false);
        return f;
    }
}
