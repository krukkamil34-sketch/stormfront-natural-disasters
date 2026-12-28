package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import pl.kataklizm.city.PowerGrid;

/** Latarnia uliczna: świeci po zmroku, o ile w okolicy jest prąd. */
public class LampBlock extends ShapeBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public LampBlock(Properties p, double[]... boxes) {
        super(p, boxes);
        registerDefaultState(defaultBlockState().setValue(LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(LIT);
    }

    @Override
    protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) { if (!old.is(this)) level.scheduleTick(pos, this, 40); }

    @Override
    protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) { check(s, level, pos); }

    @Override
    protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) { check(s, level, pos); }

    private static void check(BlockState s, ServerLevel level, BlockPos pos) {
        long t = level.getDayTime() % 24000;
        boolean dark = t > 12200 && t < 23600 || level.isThundering();
        boolean on = dark && PowerGrid.powered(level, pos);
        if (on != s.getValue(LIT)) level.setBlock(pos, s.setValue(LIT, on), Block.UPDATE_CLIENTS);
    }
}
