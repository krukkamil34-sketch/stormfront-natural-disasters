package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.net.Net;

/** Stacja meteorologiczna: kliknięcie otwiera radar i odczyty. */
public class StationBlock extends ShapeBlock {
    public StationBlock(Properties p, double[]... boxes) { super(p, boxes); }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p) PacketDistributor.sendToPlayer(p, new Net.Open((byte) 1, false));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
