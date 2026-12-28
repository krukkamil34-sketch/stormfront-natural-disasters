package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Pogorzelisko. Powoli zarasta trawą, czasem wyrasta na nim młode drzewo. */
public class ScorchedEarthBlock extends Block {
    public ScorchedEarthBlock(Properties p) { super(p); }

    @Override
    protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(9) != 0 || level.getMaxLocalRawBrightness(pos.above()) < 9 || !level.getBlockState(pos.above()).isAir()) return;
        level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
        if (random.nextInt(40) == 0) level.setBlockAndUpdate(pos.above(), (random.nextBoolean() ? Blocks.BIRCH_SAPLING : Blocks.OAK_SAPLING).defaultBlockState());
        else if (random.nextInt(5) == 0) level.setBlockAndUpdate(pos.above(), Blocks.SHORT_GRASS.defaultBlockState());
    }
}
