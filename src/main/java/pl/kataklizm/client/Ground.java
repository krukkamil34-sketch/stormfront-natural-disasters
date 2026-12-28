package pl.kataklizm.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Arrays;

/** Mapa wysokości wokół kamery: tani sposób, by deszcz, śnieg i pył nie przechodziły przez dachy. */
final class Ground {
    private static final int SIZE = 96;
    private static final int[] TOP = new int[SIZE * SIZE];
    private static int ox, oz, row;
    private static ClientLevel owner;

    private Ground() {}

    static void tick(ClientLevel level, BlockPos center) {
        int nx = center.getX() - SIZE / 2, nz = center.getZ() - SIZE / 2;
        if (level != owner || Math.abs(nx - ox) > 10 || Math.abs(nz - oz) > 10) {
            owner = level;
            ox = nx;
            oz = nz;
            for (int z = 0; z < SIZE; z++) scan(level, z);
            return;
        }
        for (int i = 0; i < 8; i++) scan(level, row = (row + 1) % SIZE);
    }

    private static void scan(ClientLevel level, int z) {
        for (int x = 0; x < SIZE; x++) TOP[x + z * SIZE] = level.getHeight(Heightmap.Types.MOTION_BLOCKING, ox + x, oz + z);
    }

    /** Y pierwszego wolnego bloku; poza mapą bardzo nisko. */
    static int top(double x, double z) {
        int i = (int) Math.floor(x) - ox, j = (int) Math.floor(z) - oz;
        return i < 0 || j < 0 || i >= SIZE || j >= SIZE ? -512 : TOP[i + j * SIZE];
    }

    static void forget() {
        owner = null;
        Arrays.fill(TOP, -512);
    }
}
