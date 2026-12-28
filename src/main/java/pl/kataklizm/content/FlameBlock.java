package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import pl.kataklizm.world.WorldWeather;

/** Widoczny płomień pożaru. Życiem ognia steruje FireSim; osierocony płomień gaśnie sam. */
public class FlameBlock extends Block {
    /** Światło daje co trzeci płomień: wygląda tak samo, a silnik światła ma trzy razy mniej pracy. */
    public static final BooleanProperty BRIGHT = BooleanProperty.create("bright");
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    public FlameBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(BRIGHT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(BRIGHT); }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SHAPE; }

    @Override
    protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) { level.scheduleTick(pos, this, 200); }

    @Override
    protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
        if (WorldWeather.get(level).fire.nearest(pos.getX(), pos.getY(), pos.getZ(), 2.5) == null) level.removeBlock(pos, false);
        else level.scheduleTick(pos, this, 200);
    }

    @Override
    protected void entityInside(BlockState s, Level level, BlockPos pos, Entity e) {
        if (!e.fireImmune()) {
            e.setRemainingFireTicks(e.getRemainingFireTicks() + 1);
            if (e.getRemainingFireTicks() == 0) e.igniteForSeconds(6);
        }
        e.hurt(level.damageSources().inFire(), 1);
        super.entityInside(s, level, pos, e);
    }

    @Override
    public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(16) == 0) level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 1 + random.nextFloat(), random.nextFloat() * 0.7f + 0.3f, false);
        if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.LARGE_SMOKE, pos.getX() + random.nextDouble(), pos.getY() + 0.8, pos.getZ() + random.nextDouble(), 0, 0.03, 0);
    }
}
