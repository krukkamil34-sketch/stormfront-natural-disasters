package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import pl.kataklizm.city.PowerGrid;

/** Sygnalizator: 0 zielone, 1 żółte, 2 czerwone, 3 wyłączony. Kierunki prostopadłe zmieniają się na przemian. */
public class TrafficLightBlock extends ShapeBlock {
    public static final IntegerProperty PHASE = IntegerProperty.create("phase", 0, 3);

    public TrafficLightBlock(Properties p, double[]... boxes) {
        super(p, boxes);
        registerDefaultState(defaultBlockState().setValue(PHASE, 2));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(PHASE);
    }

    /** Światło dla danego kierunku jazdy w chwili time. Z tego samego wzoru korzystają kierowcy. */
    public static int phase(long time, boolean alongX) {
        long t = Math.floorMod(time + (alongX ? 0 : 280), 560);
        return t < 220 ? 0 : t < 270 ? 1 : 2;
    }

    @Override
    protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) { if (!old.is(this)) level.scheduleTick(pos, this, 20); }

    @Override
    protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
        int want = PowerGrid.powered(level, pos) ? phase(level.getGameTime(), s.getValue(FACING).getAxis() == Direction.Axis.X) : 3;
        if (want != s.getValue(PHASE)) level.setBlock(pos, s.setValue(PHASE, want), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, 20);
    }

    @Override
    protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1);
    }
}
