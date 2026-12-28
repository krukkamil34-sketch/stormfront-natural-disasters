package pl.kataklizm.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Prawdziwa woda usunięta na czas cofnięcia morza. Zawsze wraca na swoje miejsce,
 * także po awarii: lista jest zapisana razem ze światem.
 */
public final class Drained {
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private final Long2ObjectOpenHashMap<BlockState> map = new Long2ObjectOpenHashMap<>();
    private final ServerLevel level;

    Drained(ServerLevel level) { this.level = level; }

    boolean isEmpty() { return map.isEmpty(); }

    /** Usuwa wodę z bloku. Zwraca false, gdy jej tam nie ma. */
    boolean remove(BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getFluidState().isEmpty()) return false;
        BlockState dry = s.hasProperty(BlockStateProperties.WATERLOGGED) ? s.setValue(BlockStateProperties.WATERLOGGED, false) : Blocks.AIR.defaultBlockState();
        map.put(p.asLong(), s);
        level.setBlock(p, dry, QUIET);
        return true;
    }

    /** Oddaje wodę w tym bloku, o ile nic go nie zajęło. */
    boolean restore(BlockPos p) {
        BlockState was = map.remove(p.asLong());
        if (was == null) return false;
        BlockState now = level.getBlockState(p);
        if (now.isAir() || now.canBeReplaced() || now.getBlock() == was.getBlock()) level.setBlock(p, was, QUIET);
        return true;
    }

    /** Sprzątanie po przerwanej powodzi. */
    void tick() {
        if (map.isEmpty()) return;
        int n = 1500;
        List<BlockPos> ready = new ArrayList<>();
        for (long k : map.keySet()) {
            if (Terrain.chunk(level, BlockPos.getX(k), BlockPos.getZ(k)) == null) continue;
            ready.add(BlockPos.of(k));
            if (--n == 0) break;
        }
        for (BlockPos p : ready) restore(p);
    }

    void save(CompoundTag tag) {
        List<BlockState> palette = new ArrayList<>();
        long[] pos = new long[map.size()];
        int[] id = new int[map.size()];
        int i = 0;
        for (var e : map.long2ObjectEntrySet()) {
            int k = palette.indexOf(e.getValue());
            if (k < 0) {
                k = palette.size();
                palette.add(e.getValue());
            }
            pos[i] = e.getLongKey();
            id[i++] = k;
        }
        ListTag list = new ListTag();
        for (BlockState s : palette) list.add(NbtUtils.writeBlockState(s));
        tag.put("drainedPalette", list);
        tag.putLongArray("drainedPos", pos);
        tag.putIntArray("drainedState", id);
    }

    void load(CompoundTag tag) {
        ListTag list = tag.getList("drainedPalette", Tag.TAG_COMPOUND);
        long[] pos = tag.getLongArray("drainedPos");
        int[] id = tag.getIntArray("drainedState");
        for (int i = 0; i < Math.min(pos.length, id.length); i++) {
            if (id[i] < list.size()) map.put(pos[i], NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), list.getCompound(id[i])));
        }
    }
}
