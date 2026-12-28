package pl.kataklizm.world;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.Config;
import pl.kataklizm.content.ModBlocks;
import pl.kataklizm.content.ModSounds;
import pl.kataklizm.entity.DebrisEntity;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.Storm;

import java.util.List;

/** Niszczenie budowli i roślin: wiatr, grad, upał, wstrząsy oraz zawalanie się części bez podparcia. */
public final class Damage {
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final WorldWeather world;
    private final ServerLevel level;
    private final LongArrayList[] tornPos = new LongArrayList[4];
    private final IntArrayList[] tornState = new IntArrayList[4];
    private final LongLinkedOpenHashSet unstable = new LongLinkedOpenHashSet();
    private final float[] w = new float[3];
    /** Ile bloków wolno jeszcze zniszczyć w tym ticku. */
    public int budget;
    /** Liczniki istot tworzonych przez zniszczenia; odświeżane co sekundę. */
    int debris, trees;

    Damage(WorldWeather world) {
        this.world = world;
        this.level = world.level;
        for (int i = 0; i < 4; i++) {
            tornPos[i] = new LongArrayList();
            tornState[i] = new IntArrayList();
        }
    }

    // ------------------------------------------------------------------ wiatr

    /** Losuje kolumny wokół punktu i niszczy to, czemu nie daje rady wiatr. dense: częściej bliżej środka. */
    public void around(double cx, double cz, double reach, int samples, boolean dense) {
        if (!Config.BLOCK_DAMAGE.get()) return;
        for (int i = 0; i < samples && budget > 0; i++) {
            double a = world.random.nextDouble() * Math.PI * 2, q = world.random.nextDouble();
            double r = reach * (dense ? q : Math.sqrt(q));
            column((int) Math.floor(cx + Math.cos(a) * r), (int) Math.floor(cz + Math.sin(a) * r));
        }
    }

    private void column(int x, int z) {
        LevelChunk c = Terrain.chunk(level, x, z);
        if (c == null) return;
        int top = c.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
        world.wind(x + 0.5, top + 1.5, z + 0.5, w);
        float speed = (float) Math.hypot(w[0], w[2]) + 0.4f * w[1];
        if (speed < 26) return;
        var random = world.random;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top + 1 - (random.nextInt(4) == 0 ? random.nextInt(18) : random.nextInt(4)), z);
        BlockState s = c.getBlockState(p);
        for (int i = 0; i < 4 && s.isAir(); i++) s = c.getBlockState(p.move(0, -1, 0));
        if (s.isAir()) return;
        boolean wood = s.is(BlockTags.LOGS);
        if (speed > 41 && (wood || s.is(BlockTags.LEAVES)) && trees < Config.MAX_TREES.get()) {
            // Zdrowe drzewa łamią się lub wywracają od ok. 43 m/s, przy 65 m/s nie stoi już żadne.
            if (random.nextFloat() < (speed - 38) / 60 && Trees.fell(world, p.immutable(), w, w[1] > 26 && speed > 58)) return;
        }
        float limit = Materials.wind(s);
        float ratio = speed / limit;
        if (ratio < 0.92f || random.nextFloat() > (ratio - 0.90f) * 2.6f) return;
        if (wood && naturalTree(p)) return;
        if (!exposed(c, p)) return;
        tear(p.immutable(), s, Net.Torn.WIND);
    }

    private boolean naturalTree(BlockPos p) {
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, 0, -2), p.offset(2, 5, 2))) {
            BlockState s = level.getBlockState(q);
            if (s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT)) return true;
        }
        return false;
    }

    /** Blok musi być odsłonięty od góry albo od strony nawietrznej. */
    private boolean exposed(LevelChunk c, BlockPos p) {
        if (!level.getBlockState(p.above()).blocksMotion()) return true;
        Direction up = Direction.getNearest(-w[0], 0, -w[2]);
        return !level.getBlockState(p.relative(up)).blocksMotion();
    }

    /** Wyrywa blok i zapisuje go do pokazania graczom jako lecący szczątek. */
    public void tear(BlockPos p, BlockState s, byte cause) {
        budget--;
        level.setBlock(p, s.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
        tornPos[cause].add(p.asLong());
        tornState[cause].add(Block.getId(s));
        if (s.blocksMotion() && !s.is(BlockTags.LEAVES)) {
            if (cause != Net.Torn.FIRE && debris < Config.MAX_DEBRIS.get() && world.random.nextInt(cause == Net.Torn.WIND ? 7 : 4) == 0) {
                debris++;
                DebrisEntity e = new DebrisEntity(level, p, s, cause);
                world.wind(p.getX(), p.getY() + 1, p.getZ(), w);
                e.setDeltaMovement(w[0] * 0.012, 0.12 + Math.max(0, w[1]) * 0.012, w[2] * 0.012);
                level.addFreshEntity(e);
            }
            shaken(p);
        }
        if (world.flood != null) world.flood.touched(p);
    }

    /** Pokazuje graczom rozpad bloku, który już zniknął ze świata. */
    public void shards(BlockPos p, BlockState s, byte cause) {
        if (tornPos[cause].size() > 400) return;
        tornPos[cause].add(p.asLong());
        tornState[cause].add(Block.getId(s));
    }

    // ------------------------------------------------------------------ zawalanie

    /** Zgłasza, że w tym miejscu coś zniknęło: sąsiedzi mogli stracić podparcie. */
    public void shaken(BlockPos p) {
        if (!Config.COLLAPSE.get() || unstable.size() > 4000) return;
        unstable.add(p.above().asLong());
        for (Direction d : Direction.Plane.HORIZONTAL) unstable.add(p.relative(d).asLong());
    }

    private static boolean carries(BlockState s) { return s.blocksMotion() && !s.is(BlockTags.LEAVES); }

    /** Szuka drogi do gruntu: w dół bez ograniczeń, w bok najwyżej tyle, ile utrzyma materiał. */
    private boolean supported(BlockPos start, BlockState state) {
        int span = Materials.span(state);
        LongArrayList[] ring = new LongArrayList[span + 1];
        for (int i = 0; i <= span; i++) ring[i] = new LongArrayList();
        Long2ByteOpenHashMap best = new Long2ByteOpenHashMap();
        best.defaultReturnValue((byte) 127);
        ring[0].add(start.asLong());
        best.put(start.asLong(), (byte) 0);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int seen = 0;
        for (int cost = 0; cost <= span; cost++) {
            while (!ring[cost].isEmpty()) {
                long key = ring[cost].removeLong(ring[cost].size() - 1);
                if (best.get(key) < cost) continue;
                if (++seen > 900) return true;
                int x = BlockPos.getX(key), y = BlockPos.getY(key), z = BlockPos.getZ(key);
                if (start.getY() - y > 40) return true;
                BlockState below = level.getBlockState(q.set(x, y - 1, z));
                if (carries(below)) {
                    if (Materials.isTerrain(below)) return true;
                    long k = q.asLong();
                    if (best.get(k) > cost) {
                        best.put(k, (byte) cost);
                        ring[cost].add(k);
                    }
                }
                if (cost == span) continue;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    q.set(x + d.getStepX(), y, z + d.getStepZ());
                    long k = q.asLong();
                    if (best.get(k) <= cost + 1) continue;
                    BlockState side = level.getBlockState(q);
                    if (!carries(side)) continue;
                    if (Materials.isTerrain(side)) return true;
                    best.put(k, (byte) (cost + 1));
                    ring[cost + 1].add(k);
                }
            }
        }
        return false;
    }

    private void settle() {
        int checks = 14;
        while (checks-- > 0 && !unstable.isEmpty()) {
            BlockPos p = BlockPos.of(unstable.removeFirstLong());
            if (Terrain.chunk(level, p.getX(), p.getZ()) == null) continue;
            BlockState s = level.getBlockState(p);
            if (!carries(s) || Materials.isTerrain(s) || s.getDestroySpeed(level, p) < 0 || s.hasBlockEntity() && !Config.CONTAINERS.get()) continue;
            if (s.is(BlockTags.LOGS) && naturalTree(p)) continue;
            if (supported(p, s)) continue;
            level.setBlock(p, s.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
            shaken(p);
            if (debris < Config.MAX_DEBRIS.get() * 2) {
                debris++;
                level.addFreshEntity(new DebrisEntity(level, p, s, Net.Torn.COLLAPSE));
            } else {
                tornPos[Net.Torn.COLLAPSE].add(p.asLong());
                tornState[Net.Torn.COLLAPSE].add(Block.getId(s));
            }
            if (world.random.nextInt(9) == 0) level.playSound(null, p, ModSounds.COLLAPSE.get(), SoundSource.BLOCKS, 2.2f, 0.8f + world.random.nextFloat() * 0.4f);
            if (world.flood != null) world.flood.touched(p);
        }
    }

    void tick() {
        settle();
        if (level.getGameTime() % 20 == 0) {
            debris = trees = 0;
            for (var e : level.getAllEntities()) {
                if (e instanceof DebrisEntity) debris++;
                else if (e instanceof pl.kataklizm.entity.FallingTreeEntity) trees++;
            }
        }
        for (byte i = 0; i < 4; i++) {
            if (tornPos[i].isEmpty()) continue;
            Net.Torn packet = new Net.Torn(i, tornPos[i].toLongArray(), tornState[i].toIntArray());
            BlockPos at = BlockPos.of(tornPos[i].getLong(0));
            PacketDistributor.sendToPlayersNear(level, null, at.getX(), at.getY(), at.getZ(), 220, packet);
            tornPos[i].clear();
            tornState[i].clear();
        }
    }

    // ------------------------------------------------------------------ grad, upał, wstrząsy

    void hail(Storm s, Vec3 f, int power) {
        var random = world.random;
        for (int i = 0; i < 8 + power * 7; i++) {
            int x = (int) Math.floor(f.x + (random.nextDouble() - 0.5) * 110), z = (int) Math.floor(f.z + (random.nextDouble() - 0.5) * 110);
            if (random.nextFloat() > s.hail(x, z)) continue;
            LevelChunk c = Terrain.chunk(level, x, z);
            if (c == null) continue;
            BlockPos p = new BlockPos(x, c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15), z);
            BlockState b = c.getBlockState(p);
            if (Config.BLOCK_DAMAGE.get()) {
                if (b.getBlock() instanceof CropBlock || Materials.isLoose(b)) {
                    if (random.nextInt(7 - power) == 0) tear(p, b, Net.Torn.WIND);
                    continue;
                }
                if (b.is(BlockTags.LEAVES) && random.nextInt(60 / power) == 0) {
                    tear(p, b, Net.Torn.WIND);
                    continue;
                }
                if (power >= 3 && (b.is(Tags.Blocks.GLASS_BLOCKS) || b.is(Tags.Blocks.GLASS_PANES)) && random.nextInt(9 - power) == 0) {
                    tear(p, b, Net.Torn.WIND);
                    continue;
                }
            }
            BlockState ice = ModBlocks.HAIL.get().defaultBlockState();
            if (b.isFaceSturdy(level, p, Direction.UP) && level.getBlockState(p.above()).isAir() && ice.canSurvive(level, p.above())) {
                level.setBlock(p.above(), ice, QUIET);
            }
        }
        if (level.getGameTime() % 10 != 0) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(f, f).inflate(60, 40, 60))) {
            if (random.nextFloat() > s.hail(e.getX(), e.getZ()) * 0.35f || !level.canSeeSky(BlockPos.containing(e.getEyePosition().add(0, 0.5, 0)))) continue;
            boolean helmet = !e.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            e.hurt(Hurt.of(level, "hail"), (0.4f + power * 0.45f) * (helmet ? 0.25f : 1));
        }
    }

    void scorch(Vec3 f, int power) {
        var random = world.random;
        for (int i = 0; i < 3 + power; i++) {
            int x = (int) Math.floor(f.x + (random.nextDouble() - 0.5) * 96), z = (int) Math.floor(f.z + (random.nextDouble() - 0.5) * 96);
            LevelChunk c = Terrain.chunk(level, x, z);
            if (c == null) continue;
            BlockPos p = new BlockPos(x, c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15), z);
            BlockState s = c.getBlockState(p), below = c.getBlockState(p.below());
            if (below.is(Blocks.FARMLAND)) {
                if (below.getValue(FarmBlock.MOISTURE) > 0) level.setBlock(p.below(), below.setValue(FarmBlock.MOISTURE, 0), Block.UPDATE_CLIENTS);
                else if (power >= 3 && random.nextInt(4) == 0) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            } else if (s.is(Blocks.SHORT_GRASS) || s.is(Blocks.FERN)) {
                if (random.nextInt(3) == 0) level.setBlock(p, Blocks.DEAD_BUSH.defaultBlockState(), Block.UPDATE_ALL);
            } else if (power >= 3 && level.isDay() && random.nextInt(2600 / power) == 0 && Config.BLOCK_DAMAGE.get()) {
                world.fire.kindle(p, 2, 1);
            }
        }
    }

    /** Drobne szkody od wstrząsów: pękające szyby i mury. */
    void rattle(List<Vec3> focus, int power) {
        if (!Config.BLOCK_DAMAGE.get()) return;
        for (Vec3 f : focus) {
            for (int i = 0; i < 40; i++) {
                BlockPos p = BlockPos.containing(f.x + (world.random.nextDouble() - 0.5) * 48, f.y + (world.random.nextDouble() - 0.4) * 20, f.z + (world.random.nextDouble() - 0.5) * 48);
                if (Terrain.chunk(level, p.getX(), p.getZ()) == null) continue;
                BlockState s = level.getBlockState(p);
                if (s.is(Blocks.STONE_BRICKS)) level.setBlock(p, Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
                else if (s.is(ModBlocks.ASPHALT.get())) level.setBlock(p, ModBlocks.CRACKED_ASPHALT.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                else if ((s.is(Tags.Blocks.GLASS_PANES) || s.is(Tags.Blocks.GLASS_BLOCKS)) && world.random.nextInt(14 - power * 2) == 0) tear(p, s, Net.Torn.COLLAPSE);
            }
        }
    }
}
