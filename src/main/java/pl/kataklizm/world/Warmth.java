package pl.kataklizm.world;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Czy obok jest źródło ciepła: ogień, ognisko, rozpalony piec, lawa. */
public final class Warmth {
    private Warmth() {}

    public static boolean near(Level level, BlockPos pos) {
        if (level.getBrightness(LightLayer.BLOCK, pos) < 7) return false;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-4, -2, -4), pos.offset(4, 2, 4))) {
            BlockState s = level.getBlockState(p);
            if (s.isAir()) continue;
            if (s.is(BlockTags.FIRE) || s.is(Blocks.LAVA)) return true;
            if ((s.is(BlockTags.CAMPFIRES) || s.is(Blocks.FURNACE) || s.is(Blocks.BLAST_FURNACE) || s.is(Blocks.SMOKER))
                    && s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT)) return true;
        }
        return false;
    }
}
