package pl.kataklizm.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import pl.kataklizm.Config;
import pl.kataklizm.sim.Funnel;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

/**
 * Tornado EF0-EF5. Lej schodzi z chmury w miarę wzmacniania wiru, na końcu zwęża się w linę i zanika.
 * a: zanik w linę 0..1, b: ilość porwanego pyłu 0..1, c: nieużywane.
 */
public final class Tornado extends Disaster {
    private static final int FORM = 460, ROPE = 520;

    public Tornado() { super(Kind.TORNADO); }

    @Override
    protected String start(Order o) {
        size = Funnel.CORE[level];
        wind = Funnel.WIND[level];
        life = 20 * (100 + level * 22);
        // Najczęściej idą z południowego zachodu na północny wschód.
        approach(o, 150, (float) (-Math.PI / 4 + (random.nextFloat() - 0.5) * 1.4), 0.150f + level * 0.007f, between(-8, 8) - size * 0.4f);
        b = 0.4f;
        return null;
    }

    @Override
    protected int fadeIn() { return FORM; }

    @Override
    protected int fadeOut() { return 300; }

    @Override
    protected void tick() {
        move(0.011f);
        a = (float) Storm.smooth((age - life + ROPE) / (double) ROPE);
        size = Funnel.CORE[level] * (1 - 0.62f * a);
        int ground = Terrain.above(server, (int) Math.floor(x), (int) Math.floor(z));
        if (ground != Terrain.NONE) y += (ground - y) * 0.06;
        if (age % 10 == 0) soil();

        Storm s = snapshot();
        if (s.power() < 0.25f) return;
        float vm = wind * s.power();
        world.damage.around(x, z, Math.min(110, Funnel.reach(size, vm, 27)), 50 + level * 55, true);
        // Rdzeń oczyszcza teren najdokładniej.
        world.damage.around(x, z, size * 1.6f, 14 + level * 14, true);
        if (level >= 4 && Config.BLOCK_DAMAGE.get()) scour();
        if (random.nextInt(130) == 0) world.lightning(s.coreX(), s.coreZ(), 90);
    }

    /** Kolor pyłu zależy od podłoża; nad wodą tornado staje się trąbą wodną. */
    private void soil() {
        int px = (int) Math.floor(x + random.nextGaussian() * size), pz = (int) Math.floor(z + random.nextGaussian() * size);
        LevelChunk c = Terrain.chunk(server, px, pz);
        if (c == null) return;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(px, c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px & 15, pz & 15), pz);
        BlockState s = c.getBlockState(p);
        boolean water = !s.getFluidState().isEmpty();
        int rgb = water ? 0xC9D6DD : s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM) ? 0x7D6750 : earthy(s.getMapColor(server, p).col);
        float k = 0.12f;
        int r = 0;
        for (int sh = 16; sh >= 0; sh -= 8) {
            int from = tint >> sh & 255, to = rgb >> sh & 255;
            r |= Math.round(from + (to - from) * k) << sh;
        }
        tint = r;
        float dust = (water ? 0.55f : Materials.isTerrain(s) ? 0.8f : 1f) * (0.45f + 0.11f * level);
        b += (Math.min(1, dust) - b) * 0.1f;
    }

    /** Pył nigdy nie ma nasyconego koloru bloku: miesza się z ziemią. */
    private static int earthy(int rgb) {
        int r = 0;
        float grey = ((rgb >> 16 & 255) * 0.3f + (rgb >> 8 & 255) * 0.59f + (rgb & 255) * 0.11f) * 0.55f;
        for (int sh = 16; sh >= 0; sh -= 8) r |= Math.min(255, Math.round((rgb >> sh & 255) * 0.25f + grey * 0.35f + (0x7D6750 >> sh & 255) * 0.45f)) << sh;
        return r;
    }

    /** EF4 i EF5 zdzierają darń i wierzchnią warstwę ziemi. */
    private void scour() {
        for (int i = 0; i < 6; i++) {
            int px = (int) Math.floor(x + random.nextGaussian() * size * 0.6), pz = (int) Math.floor(z + random.nextGaussian() * size * 0.6);
            LevelChunk c = Terrain.chunk(server, px, pz);
            if (c == null) continue;
            BlockPos p = new BlockPos(px, c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px & 15, pz & 15), pz);
            BlockState s = c.getBlockState(p);
            if (s.is(Blocks.GRASS_BLOCK)) {
                server.setBlock(p, (random.nextInt(3) == 0 ? Blocks.COARSE_DIRT : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
            } else if (level == 5 && random.nextInt(25) == 0 && (s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT))) {
                world.damage.tear(p, s, (byte) 0);
            }
        }
    }
}
