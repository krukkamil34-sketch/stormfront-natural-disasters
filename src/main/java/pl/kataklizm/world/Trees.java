package pl.kataklizm.world;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import pl.kataklizm.Config;
import pl.kataklizm.content.ModSounds;
import pl.kataklizm.entity.FallingTreeEntity;

import java.util.ArrayList;
import java.util.List;

/** Zbiera całe naturalne drzewo i zamienia je w przewracający się (lub porwany) obiekt. */
public final class Trees {
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    public record Part(byte x, byte y, byte z, BlockState state) {}

    private Trees() {}

    private static boolean natural(BlockState s) {
        return s.is(BlockTags.LEAVES) && (!s.hasProperty(LeavesBlock.PERSISTENT) || !s.getValue(LeavesBlock.PERSISTENT));
    }

    /** hit: dowolny pień lub liść drzewa. lift: wiatr unosi drzewo zamiast je kłaść. */
    public static boolean fell(WorldWeather world, BlockPos hit, float[] wind, boolean lift) {
        ServerLevel level = world.level;
        BlockPos trunk = null;
        if (level.getBlockState(hit).is(BlockTags.LOGS)) trunk = hit;
        else {
            double near = 99;
            for (BlockPos p : BlockPos.betweenClosed(hit.offset(-3, -4, -3), hit.offset(3, 1, 3))) {
                if (level.getBlockState(p).is(BlockTags.LOGS) && p.distSqr(hit) < near) {
                    near = p.distSqr(hit);
                    trunk = p.immutable();
                }
            }
        }
        if (trunk == null) return false;
        BlockPos.MutableBlockPos base = trunk.mutable();
        for (int i = 0; i < 40; i++) {
            if (level.getBlockState(base.below()).is(BlockTags.LOGS)) {
                base.move(Direction.DOWN);
                continue;
            }
            // Gałąź: zejście po skosie w stronę pnia.
            BlockPos next = null;
            for (BlockPos p : BlockPos.betweenClosed(base.offset(-1, -1, -1), base.offset(1, -1, 1))) {
                if (level.getBlockState(p).is(BlockTags.LOGS)) next = p.immutable();
            }
            if (next == null) break;
            base.set(next);
        }
        BlockState soil = level.getBlockState(base.below());
        if (!soil.is(BlockTags.DIRT) && !soil.is(BlockTags.SAND) && !soil.is(Blocks.MUD) && !soil.is(Blocks.MUDDY_MANGROVE_ROOTS)) return false;

        // Kłody połączone z pniem, potem liście w zasięgu trzech bloków od nich.
        LongLinkedOpenHashSet logs = new LongLinkedOpenHashSet(), all = new LongLinkedOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        BlockPos root = base.immutable();
        queue.enqueue(root.asLong());
        logs.add(root.asLong());
        while (!queue.isEmpty()) {
            BlockPos p = BlockPos.of(queue.dequeueLong());
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 1, 1))) {
                if (Math.abs(q.getX() - root.getX()) > 7 || Math.abs(q.getZ() - root.getZ()) > 7 || q.getY() - root.getY() > 34) continue;
                if (logs.contains(q.asLong()) || !level.getBlockState(q).is(BlockTags.LOGS)) continue;
                logs.add(q.asLong());
                if (logs.size() > 150) return false;
                queue.enqueue(q.asLong());
            }
        }
        if (logs.size() < 3) return false;
        int leaves = 0;
        for (long key : logs) {
            BlockPos p = BlockPos.of(key);
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -1, -3), p.offset(3, 2, 3))) {
                if (all.contains(q.asLong()) || Math.abs(q.getX() - p.getX()) + Math.abs(q.getZ() - p.getZ()) + Math.abs(q.getY() - p.getY()) > 5) continue;
                if (!natural(level.getBlockState(q))) continue;
                all.add(q.asLong());
                leaves++;
            }
            if (leaves > 420) break;
        }
        if (leaves < 5) return false;

        List<Trees.Part> parts = new ArrayList<>(logs.size() + all.size());
        boolean stump = !lift && world.random.nextInt(3) != 0;
        for (long key : logs) {
            if (stump && key == root.asLong()) continue;
            take(level, BlockPos.of(key), root, parts);
        }
        for (long key : all) take(level, BlockPos.of(key), root, parts);
        world.damage.budget -= parts.size() / 6;
        world.damage.trees++;

        // Przy wywrocie z korzeniami zostaje wyrwana ziemia.
        if (!stump && level.getBlockState(root.below()).is(Blocks.GRASS_BLOCK)) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos p = root.below().relative(d);
                if (level.getBlockState(p).is(Blocks.GRASS_BLOCK) && level.getBlockState(p.above()).canBeReplaced()) level.setBlock(p, Blocks.COARSE_DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            level.setBlock(root.below(), Blocks.ROOTED_DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        FallingTreeEntity e = new FallingTreeEntity(level, root, parts, (float) Math.atan2(wind[2], wind[0]), lift, (float) Math.hypot(wind[0], wind[2]));
        level.addFreshEntity(e);
        level.playSound(null, root, ModSounds.TREE_CRACK.get(), SoundSource.BLOCKS, 3.2f, 0.8f + world.random.nextFloat() * 0.35f);
        if (world.flood != null) world.flood.touched(root);
        return true;
    }

    private static void take(ServerLevel level, BlockPos p, BlockPos root, List<Part> parts) {
        BlockState s = level.getBlockState(p);
        parts.add(new Part((byte) (p.getX() - root.getX()), (byte) (p.getY() - root.getY()), (byte) (p.getZ() - root.getZ()), s));
        level.setBlock(p, Blocks.AIR.defaultBlockState(), QUIET);
        // To, co rosło lub leżało na drzewie, spada razem z nim.
        for (Direction d : Direction.values()) {
            BlockPos q = p.relative(d);
            BlockState t = level.getBlockState(q);
            if (t.is(Blocks.SNOW) || t.is(Blocks.VINE) || t.is(Blocks.COCOA) || t.is(Blocks.MOSS_CARPET) || t.is(Blocks.BEE_NEST) || t.is(Blocks.MANGROVE_PROPAGULE)) {
                level.setBlock(q, Blocks.AIR.defaultBlockState(), QUIET);
            }
        }
    }
}
