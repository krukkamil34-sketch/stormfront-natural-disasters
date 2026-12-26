package pl.kataklizm.server;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.Config;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.TornadoShape;

/** Tornado: skala EF0-EF5, wir Rankine'a, błądzący tor, ssanie, odłamki, zdzieranie darni. */
public class Tornado extends Disaster {
    public Tornado() { super(Kind.TORNADO); }

    @Override
    public boolean init(net.minecraft.server.level.ServerLevel level, Vec3 target) {
        vmax = TornadoShape.WIND[strength];
        radius = TornadoShape.CORE[strength];
        duration = 20 * (120 + strength * 30);
        double a = level.random.nextDouble() * Math.PI * 2;
        x = target.x + Math.cos(a) * 90;
        z = target.z + Math.sin(a) * 90;
        y = target.y;
        mx = -Math.cos(a) * 0.14;
        mz = -Math.sin(a) * 0.14;
        level.setWeatherParameters(0, duration, true, true);
        return true;
    }

    @Override
    public void tick(net.minecraft.server.level.ServerLevel level, DisasterData data) {
        double turn = (level.random.nextDouble() - 0.5) * 0.06;
        double c = Math.cos(turn), s = Math.sin(turn), nmx = mx * c - mz * s;
        mz = mx * s + mz * c;
        mx = nmx;
        x += mx;
        z += mz;
        if (level.hasChunkAt(BlockPos.containing(x, y, z))) {
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            y += (ground - y) * 0.05;
        }
        var snap = snapshot();
        WindEffects.entities(level, snap, radius * 5);
        WindEffects.blocks(level, data, snap, radius * 2.5, 30 + strength * 40);
        // EF4+ zdziera darń.
        if (strength >= 4 && Config.BLOCK_DAMAGE.get() && age % 2 == 0) {
            int px = (int) Math.floor(x + level.random.nextGaussian() * radius * 0.4);
            int pz = (int) Math.floor(z + level.random.nextGaussian() * radius * 0.4);
            if (level.hasChunkAt(new BlockPos(px, 64, pz))) {
                BlockPos p = new BlockPos(px, level.getHeight(Heightmap.Types.WORLD_SURFACE, px, pz) - 1, pz);
                if (level.getBlockState(p).is(Blocks.GRASS_BLOCK)) level.setBlock(p, Blocks.COARSE_DIRT.defaultBlockState(), 3);
            }
        }
        if (age % 100 == 0) {
            level.playSound(null, BlockPos.containing(x, y, z), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 8f, 0.5f);
        }
    }
}
