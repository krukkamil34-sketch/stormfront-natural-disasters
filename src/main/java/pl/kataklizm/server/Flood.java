package pl.kataklizm.server;

import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import pl.kataklizm.content.Content;

/**
 * Tymczasowa woda i tymczasowo cofnięta woda. Wszystko jest zapisane w świecie,
 * więc po restarcie serwera nadal zostanie posprzątane. Bloki nie rozlewają się.
 */
public final class Flood {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final Long2LongLinkedOpenHashMap placed = new Long2LongLinkedOpenHashMap();
    private final Long2LongLinkedOpenHashMap drained = new Long2LongLinkedOpenHashMap();

    public static boolean canFill(ServerLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        return st.isAir() || (st.canBeReplaced() && st.getFluidState().isEmpty() && !st.hasBlockEntity());
    }

    public void place(ServerLevel level, BlockPos pos, long until) {
        long key = pos.asLong();
        if (placed.containsKey(key)) {
            placed.put(key, Math.max(placed.get(key), until));
        } else if (placed.size() < 120_000 && canFill(level, pos)) {
            level.setBlock(pos, Content.SURGE_WATER.get().defaultBlockState(), FLAGS);
            placed.put(key, until);
        }
    }

    public void drain(ServerLevel level, BlockPos pos, long until) {
        BlockState st = level.getBlockState(pos);
        if (st.is(Blocks.WATER) && st.getFluidState().isSource() && drained.size() < 60_000) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            drained.put(pos.asLong(), until);
        }
    }

    public boolean isEmpty() { return placed.isEmpty() && drained.isEmpty(); }

    public void tick(ServerLevel level) {
        restore(level, placed, false);
        restore(level, drained, true);
    }

    private void restore(ServerLevel level, Long2LongLinkedOpenHashMap map, boolean refill) {
        if (map.isEmpty()) return;
        long now = level.getGameTime();
        int done = 0;
        var it = map.long2LongEntrySet().fastIterator();
        while (it.hasNext() && done < 1500) {
            var entry = it.next();
            if (entry.getLongValue() > now) continue;
            BlockPos pos = BlockPos.of(entry.getLongKey());
            if (!level.hasChunkAt(pos)) continue;
            if (refill) {
                if (canFill(level, pos) || level.getBlockState(pos).is(Content.SURGE_WATER.get())) {
                    level.setBlock(pos, Blocks.WATER.defaultBlockState(), FLAGS);
                }
            } else if (level.getBlockState(pos).is(Content.SURGE_WATER.get())) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            }
            it.remove();
            done++;
        }
    }

    public void expireAll() {
        placed.replaceAll((k, v) -> 0L);
        drained.replaceAll((k, v) -> 0L);
    }

    public void save(CompoundTag t) {
        t.putLongArray("placed", placed.keySet().toLongArray());
        t.putLongArray("placedUntil", placed.values().toLongArray());
        t.putLongArray("drained", drained.keySet().toLongArray());
        t.putLongArray("drainedUntil", drained.values().toLongArray());
    }

    public void load(CompoundTag t) {
        long[] k = t.getLongArray("placed"), v = t.getLongArray("placedUntil");
        for (int i = 0; i < Math.min(k.length, v.length); i++) placed.put(k[i], v[i]);
        k = t.getLongArray("drained");
        v = t.getLongArray("drainedUntil");
        for (int i = 0; i < Math.min(k.length, v.length); i++) drained.put(k[i], v[i]);
    }
}
