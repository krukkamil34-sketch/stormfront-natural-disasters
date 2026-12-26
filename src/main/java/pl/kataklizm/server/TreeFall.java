package pl.kataklizm.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import pl.kataklizm.Config;

/** Wiatrołom: pień kładzie się z wiatrem. Budowle z kłód (bez naturalnych liści) są pomijane. */
final class TreeFall {
    private TreeFall() {}

    static void tryFell(ServerLevel level, DisasterData data, int x, int z, double wx, double wz) {
        if (!Config.BLOCK_DAMAGE.get() || data.budget <= 0 || !level.hasChunkAt(new BlockPos(x, 64, z))) return;
        BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        if (!level.getBlockState(pos).is(BlockTags.LOGS)) return;
        BlockPos base = pos;
        while (level.getBlockState(base.below()).is(BlockTags.LOGS) && pos.getY() - base.getY() < 24) base = base.below();
        if (!level.getBlockState(base.below()).is(BlockTags.DIRT)) return;
        int height = pos.getY() - base.getY() + 1;
        if (height < 3 || !naturalLeaves(level, pos)) return;

        Direction dir = Direction.getNearest(wx, 0, wz);
        BlockState log = level.getBlockState(base);
        // Pniak (najniższy blok) zostaje.
        for (int i = 1; i < height; i++) {
            BlockPos from = base.above(i);
            BlockPos to = base.relative(dir, i);
            level.removeBlock(from, false);
            for (int up = 0; up < 3 && !Flood.canFill(level, to); up++) to = to.above();
            if (Flood.canFill(level, to)) {
                BlockState lying = log.hasProperty(RotatedPillarBlock.AXIS)
                        ? log.setValue(RotatedPillarBlock.AXIS, dir.getAxis()) : log;
                level.setBlockAndUpdate(to, lying);
            } else {
                net.minecraft.world.level.block.Block.popResource(level, from, new net.minecraft.world.item.ItemStack(log.getBlock()));
            }
        }
        data.budget -= height;
        level.playSound(null, base, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 1.5f, 0.6f);
    }

    private static boolean naturalLeaves(ServerLevel level, BlockPos top) {
        for (BlockPos p : BlockPos.betweenClosed(top.offset(-2, -1, -2), top.offset(2, 2, 2))) {
            BlockState st = level.getBlockState(p);
            if (st.is(BlockTags.LEAVES) && st.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
                    && !st.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) return true;
        }
        return false;
    }
}
