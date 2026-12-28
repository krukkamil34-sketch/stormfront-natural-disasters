package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import pl.kataklizm.sim.Storm;
import pl.kataklizm.world.WorldWeather;

/** Syrena alarmowa. Sama wyje, gdy nadciąga zagrożenie, a sygnał redstone włącza ją ręcznie. */
public class SirenBlock extends Block {
    public static final BooleanProperty ACTIVE = BlockStateProperties.LIT;
    /** Długość jednego cyklu dźwięku w tickach. */
    private static final int CYCLE = 200;

    public SirenBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(ACTIVE); }

    @Override
    protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) { if (!old.is(this)) level.scheduleTick(pos, this, 20); }

    @Override
    protected void neighborChanged(BlockState s, Level level, BlockPos pos, Block block, BlockPos from, boolean moved) {
        if (!level.isClientSide && level.hasNeighborSignal(pos) && !s.getValue(ACTIVE)) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
        Storm threat = WorldWeather.supports(level) ? WorldWeather.get(level).threat(pos.getX(), pos.getZ()) : null;
        boolean on = level.hasNeighborSignal(pos) || threat != null && threat.life() - threat.age() > 300;
        if (on != s.getValue(ACTIVE)) level.setBlockAndUpdate(pos, s.setValue(ACTIVE, on));
        if (on) level.playSound(null, pos, ModSounds.SIREN.get(), SoundSource.BLOCKS, 9, 1);
        level.scheduleTick(pos, this, on ? CYCLE : 60);
    }

    /** Po wczytaniu chunka zaplanowany tick mógł zniknąć (np. w wygenerowanym mieście). */
    @Override
    protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1);
    }
}
