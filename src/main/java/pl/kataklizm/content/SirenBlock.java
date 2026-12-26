package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import pl.kataklizm.server.DisasterData;

/** Syrena alarmowa: wyje, gdy klęska jest w promieniu 350 bloków albo gdy dostaje sygnał redstone. */
public class SirenBlock extends Block {
    public SirenBlock(Properties properties) { super(properties); }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide) level.scheduleTick(pos, this, 20);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean danger = level.hasNeighborSignal(pos) || DisasterData.get(level.getServer().overworld()).snapshots().stream()
                .anyMatch(s -> level.dimension() == Level.OVERWORLD && Math.hypot(s.x() - pos.getX(), s.z() - pos.getZ()) < 350);
        if (danger) level.playSound(null, pos, SoundEvents.RAID_HORN.value(), SoundSource.BLOCKS, 6f, 1.3f);
        level.scheduleTick(pos, this, danger ? 80 : 40);
    }
}
