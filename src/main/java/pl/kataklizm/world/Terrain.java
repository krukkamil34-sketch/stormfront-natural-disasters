package pl.kataklizm.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;

/** Szybki dostęp do terenu. Nigdy nie wczytuje ani nie generuje chunków. */
public final class Terrain {
    public static final int NONE = Integer.MIN_VALUE;

    private Terrain() {}

    public static LevelChunk chunk(ServerLevel level, int x, int z) { return level.getChunkSource().getChunkNow(x >> 4, z >> 4); }

    /** Y pierwszego wolnego bloku nad terenem, liczonym bez liści. NONE, gdy chunk nie jest wczytany. */
    public static int above(ServerLevel level, int x, int z) {
        LevelChunk c = chunk(level, x, z);
        return c == null ? NONE : c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
    }

    /** Jak above, ale z liśćmi. */
    public static int aboveAll(ServerLevel level, int x, int z) {
        LevelChunk c = chunk(level, x, z);
        return c == null ? NONE : c.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
    }

    /** Czy na powierzchni jest woda o głębokości co najmniej min bloków. */
    public static boolean isWater(ServerLevel level, int x, int z, int min) {
        LevelChunk c = chunk(level, x, z);
        if (c == null) return false;
        int y = c.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
        for (int i = 0; i < min; i++) {
            if (!c.getBlockState(p).getFluidState().is(Fluids.WATER)) return false;
            p.move(0, -1, 0);
        }
        return true;
    }

    /**
     * Y podłogi, po której płynie woda. Dach nie jest podłogą, jeśli pod nim da się przejść,
     * a ściana i zamknięte drzwi są przeszkodą sięgającą swojego szczytu.
     */
    public static float floor(LevelChunk c, int x, int z, BlockPos.MutableBlockPos p) {
        int top = c.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
        int bottom = Math.max(c.getMinBuildHeight(), top - 70);
        float floor = bottom;
        boolean inSolid = false, structure = false;
        int gap = 2;
        for (int y = top; y >= bottom; y--) {
            BlockState s = c.getBlockState(p.set(x, y, z));
            if (Materials.stopsWater(s)) {
                if (!inSolid) {
                    // Szczelina niższa niż dwa bloki nie jest przejściem.
                    if (gap >= 2) floor = y + (float) topOf(s, c, p);
                    inSolid = true;
                }
                structure = !Materials.isTerrain(s);
                if (!structure) return floor;
                gap = 0;
            } else {
                gap = inSolid ? 1 : gap + 1;
                inSolid = false;
            }
        }
        return floor;
    }

    private static double topOf(BlockState s, LevelChunk c, BlockPos p) {
        var shape = s.getCollisionShape(c, p);
        return shape.isEmpty() ? 1 : Math.min(1, shape.max(net.minecraft.core.Direction.Axis.Y));
    }
}
