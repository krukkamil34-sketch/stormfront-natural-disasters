package pl.kataklizm.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.physics.Kind;

/** Zamieć: porywisty wiatr, nawiewane zaspy, zamarzająca woda, wychłodzenie organizmu. */
public class Blizzard extends Disaster {
    public Blizzard() { super(Kind.BLIZZARD); }

    @Override
    public boolean init(ServerLevel level, Vec3 target) {
        vmax = 14 + strength * 4;
        radius = 220;
        duration = 20 * (240 + strength * 60);
        double a = level.random.nextDouble() * Math.PI * 2;
        dx = Math.cos(a);
        dz = Math.sin(a);
        x = target.x - dx * 40;
        z = target.z - dz * 40;
        y = target.y;
        mx = dx * 0.02;
        mz = dz * 0.02;
        level.setWeatherParameters(0, duration, true, false);
        return true;
    }

    @Override
    public void tick(ServerLevel level, DisasterData data) {
        x += mx;
        z += mz;
        for (var p : level.players()) {
            if (Math.hypot(p.getX() - x, p.getZ() - z) > radius) continue;
            for (int i = 0; i < strength * 5; i++) {
                accumulate(level, p.getBlockX() + level.random.nextInt(97) - 48, p.getBlockZ() + level.random.nextInt(97) - 48);
            }
        }
        var snap = snapshot();
        WindEffects.entities(level, snap, radius);
        AABB box = new AABB(x - radius, y - 40, z - radius, x + radius, y + 100, z + radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (e.isSpectator() || !e.canFreeze() || Math.hypot(e.getX() - x, e.getZ() - z) > radius) continue;
            boolean outside = level.canSeeSky(e.blockPosition().above());
            if (!outside || e.getRandom().nextInt(5) >= strength || warm(level, e.blockPosition())) continue;
            // Gra sama odejmuje 2 na tick, więc +3 daje powolne zamarzanie.
            e.setTicksFrozen(Math.min(e.getTicksRequiredToFreeze() + 4, e.getTicksFrozen() + 3));
        }
    }

    private static boolean warm(ServerLevel level, BlockPos pos) {
        if (level.getBrightness(LightLayer.BLOCK, pos) >= 13) return true;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-3, -1, -3), pos.offset(3, 2, 3))) {
            BlockState st = level.getBlockState(p);
            if (st.is(BlockTags.FIRE) || st.is(Blocks.LAVA)) return true;
            if ((st.is(BlockTags.CAMPFIRES) || st.is(Blocks.FURNACE) || st.is(Blocks.BLAST_FURNACE) || st.is(Blocks.SMOKER))
                    && st.hasProperty(BlockStateProperties.LIT) && st.getValue(BlockStateProperties.LIT)) return true;
        }
        return false;
    }

    private void accumulate(ServerLevel level, int bx, int bz) {
        if (!level.hasChunkAt(new BlockPos(bx, 64, bz))) return;
        BlockPos pos = new BlockPos(bx, level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz), bz);
        BlockPos below = pos.below();
        if (level.getBlockState(below).is(Blocks.WATER) && level.getFluidState(below).isSource()) {
            level.setBlockAndUpdate(below, Blocks.ICE.defaultBlockState());
            return;
        }
        BlockState st = level.getBlockState(pos);
        // Zaspa: za przeszkodą (po stronie zawietrznej) śnieg zbiera się głębiej.
        Direction upwind = Direction.getNearest(-dx, 0, -dz);
        boolean drift = !level.getBlockState(pos.relative(upwind)).getCollisionShape(level, pos.relative(upwind)).isEmpty()
                || !level.getBlockState(pos.relative(upwind, 2)).getCollisionShape(level, pos.relative(upwind, 2)).isEmpty();
        int max = drift ? 8 : 1 + strength / 2;
        if (st.is(Blocks.SNOW)) {
            int layers = st.getValue(SnowLayerBlock.LAYERS);
            if (layers < max) level.setBlockAndUpdate(pos, st.setValue(SnowLayerBlock.LAYERS, layers + 1));
        } else if (st.isAir() && Blocks.SNOW.defaultBlockState().canSurvive(level, pos)) {
            level.setBlockAndUpdate(pos, Blocks.SNOW.defaultBlockState());
        }
    }
}
