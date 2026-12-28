package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** Pamięta, do których słupów biegną przewody. */
public class PowerPoleEntity extends BlockEntity {
    private final List<BlockPos> wires = new ArrayList<>();

    public PowerPoleEntity(BlockPos pos, BlockState s) { super(ModBlocks.POWER_POLE_ENTITY.get(), pos, s); }

    public List<BlockPos> wires() { return wires; }

    public void connect(BlockPos other) {
        if (wires.contains(other) || other.equals(worldPosition) || wires.size() >= 4) return;
        wires.add(other.immutable());
        changed();
    }

    public void cut(BlockPos other) { if (wires.remove(other)) changed(); }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLongArray("wires", wires.stream().mapToLong(BlockPos::asLong).toArray());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        wires.clear();
        for (long l : tag.getLongArray("wires")) wires.add(BlockPos.of(l));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveCustomOnly(registries); }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
