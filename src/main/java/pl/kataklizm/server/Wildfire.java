package pl.kataklizm.server;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.Config;
import pl.kataklizm.content.Content;
import pl.kataklizm.physics.Kind;

/**
 * Pożar lasu: automat komórkowy. Szybkość frontu zależy od paliwa, wiatru, nachylenia terenu
 * i deszczu. Silny wiatr przerzuca żar przed front. Spalone miejsce nie płonie drugi raz.
 */
public class Wildfire extends Disaster {
    private static final int MAX_CELLS = 1200, FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final Long2IntLinkedOpenHashMap cells = new Long2IntLinkedOpenHashMap();

    public Wildfire() { super(Kind.WILDFIRE); }

    private record Fuel(float catchChance, int burnTicks) {}

    private static Fuel fuel(BlockState st) {
        if (!st.getFluidState().isEmpty() || st.hasBlockEntity()) return null;
        if (st.is(BlockTags.LEAVES)) return new Fuel(0.30f, 60);
        if (st.is(Blocks.SHORT_GRASS) || st.is(Blocks.TALL_GRASS) || st.is(Blocks.FERN) || st.is(Blocks.LARGE_FERN)
                || st.is(Blocks.DEAD_BUSH) || st.is(BlockTags.FLOWERS) || st.is(BlockTags.CROPS)) return new Fuel(0.45f, 30);
        if (st.is(Blocks.GRASS_BLOCK)) return new Fuel(0.22f, 50);
        if (st.is(BlockTags.LOGS_THAT_BURN)) return new Fuel(0.08f, 400);
        if (st.is(BlockTags.PLANKS) || st.is(BlockTags.WOODEN_STAIRS) || st.is(BlockTags.WOODEN_SLABS)
                || st.is(BlockTags.WOODEN_FENCES)) return new Fuel(0.12f, 200);
        if (st.is(BlockTags.WOOL)) return new Fuel(0.25f, 80);
        return null;
    }

    @Override
    public boolean init(ServerLevel level, Vec3 target) {
        double a = level.random.nextDouble() * Math.PI * 2;
        dx = Math.cos(a);
        dz = Math.sin(a);
        vmax = 3 + strength * 3;
        radius = 16;
        duration = 20 * (300 + strength * 60);
        // Zapłon po stronie nawietrznej, żeby front szedł w stronę celu.
        BlockPos center = BlockPos.containing(target.x - dx * 30, target.y, target.z - dz * 30);
        for (BlockPos p : BlockPos.withinManhattan(center, 12, 8, 12)) {
            if (level.hasChunkAt(p) && fuel(level.getBlockState(p)) != null && exposed(level, p)) {
                ignite(level, p.immutable());
                if (cells.size() >= 6) break;
            }
        }
        x = center.getX();
        y = center.getY();
        z = center.getZ();
        return !cells.isEmpty();
    }

    private static boolean exposed(ServerLevel level, BlockPos p) {
        for (Direction d : Direction.values()) {
            BlockState n = level.getBlockState(p.relative(d));
            if (n.isAir() || n.is(BlockTags.FIRE)) return true;
        }
        return false;
    }

    private void ignite(ServerLevel level, BlockPos pos) {
        Fuel f = fuel(level.getBlockState(pos));
        if (f == null || cells.size() >= MAX_CELLS || cells.containsKey(pos.asLong())) return;
        cells.put(pos.asLong(), f.burnTicks());
        flame(level, pos.above());
    }

    private static void flame(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).isAir()) return;
        BlockState fire = BaseFireBlock.getState(level, pos);
        if (fire.canSurvive(level, pos)) level.setBlock(pos, fire, FLAGS);
    }

    @Override
    public void tick(ServerLevel level, DisasterData data) {
        if (age % 400 == 0 && age > 0) {
            double turn = (level.random.nextDouble() - 0.5) * 0.5;
            double ndx = dx * Math.cos(turn) - dz * Math.sin(turn);
            dz = dx * Math.sin(turn) + dz * Math.cos(turn);
            dx = ndx;
        }
        if (age % 10 != 0) return;
        double sx = 0, sy = 0, sz = 0;
        var burning = cells.keySet().toLongArray();
        for (long key : burning) {
            BlockPos pos = BlockPos.of(key);
            if (!level.hasChunkAt(pos)) continue;
            sx += pos.getX();
            sy += pos.getY();
            sz += pos.getZ();
            boolean rain = level.isRainingAt(pos.above());
            if (!rain) spread(level, pos);
            flame(level, pos.above());
            if (level.random.nextInt(8) == 0) {
                level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, pos.getX() + 0.5, pos.getY() + 2, pos.getZ() + 0.5,
                        0, dx * 0.6, 1, dz * 0.6, 0.08);
            }
            int left = cells.get(key) - (rain ? 40 : 10);
            if (left > 0) cells.put(key, left);
            else {
                cells.remove(key);
                burnOut(level, pos, rain);
            }
        }
        if (burning.length > 0) {
            x = sx / burning.length;
            y = sy / burning.length;
            z = sz / burning.length;
            double far = 0;
            for (long key : cells.keySet()) {
                BlockPos p = BlockPos.of(key);
                far = Math.max(far, Math.hypot(p.getX() - x, p.getZ() - z));
            }
            radius = Math.max(16, far);
        }
    }

    private void spread(ServerLevel level, BlockPos pos) {
        var random = level.random;
        for (int i = 0; i < 4; i++) {
            int ox = random.nextInt(3) - 1, oy = random.nextInt(4) - 1, oz = random.nextInt(3) - 1;
            BlockPos next = pos.offset(ox, oy, oz);
            if (next.equals(pos) || !level.hasChunkAt(next)) continue;
            Fuel f = fuel(level.getBlockState(next));
            if (f == null || !exposed(level, next)) continue;
            double h = Math.hypot(ox, oz);
            double along = h > 0 ? (ox * dx + oz * dz) / h : 0;
            double wind = Math.exp(0.11 * vmax * (along - 0.35));
            double slope = oy > 0 ? 1.8 : oy < 0 ? 0.5 : 1;
            if (random.nextDouble() < f.catchChance() * wind * slope) ignite(level, next);
        }
        // Przerzuty żaru.
        if (vmax > 7 && random.nextFloat() < 0.002f * strength) {
            int dist = 6 + random.nextInt((int) vmax * 2);
            BlockPos ember = pos.offset((int) (dx * dist) + random.nextInt(5) - 2, 0, (int) (dz * dist) + random.nextInt(5) - 2);
            if (!level.hasChunkAt(ember)) return;
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, ember.getX(), ember.getZ());
            BlockPos land = new BlockPos(ember.getX(), top - 1, ember.getZ());
            if (!level.isRainingAt(land.above())) ignite(level, land);
        }
    }

    private void burnOut(ServerLevel level, BlockPos pos, boolean rain) {
        BlockState fire = level.getBlockState(pos.above());
        if (fire.is(BlockTags.FIRE)) level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), 3);
        if (rain || !Config.BLOCK_DAMAGE.get()) return;
        BlockState st = level.getBlockState(pos);
        if (st.is(Blocks.GRASS_BLOCK)) level.setBlock(pos, Content.SCORCHED_EARTH.get().defaultBlockState(), 3);
        else if (st.is(BlockTags.LOGS_THAT_BURN)) {
            BlockState burnt = Content.CHARRED_LOG.get().defaultBlockState();
            if (st.hasProperty(RotatedPillarBlock.AXIS)) burnt = burnt.setValue(RotatedPillarBlock.AXIS, st.getValue(RotatedPillarBlock.AXIS));
            level.setBlock(pos, burnt, 3);
        } else if (fuel(st) != null) level.removeBlock(pos, false);
    }

    @Override
    public boolean finished() { return age >= duration || (age > 20 && cells.isEmpty()); }

    @Override
    public double envelope() { return 1; }

    @Override
    public CompoundTag save() {
        CompoundTag t = super.save();
        t.putLongArray("cells", cells.keySet().toLongArray());
        t.putIntArray("fuel", cells.values().toIntArray());
        return t;
    }

    @Override
    public void load(CompoundTag t) {
        super.load(t);
        long[] k = t.getLongArray("cells");
        int[] v = t.getIntArray("fuel");
        for (int i = 0; i < Math.min(k.length, v.length); i++) cells.put(k[i], v[i]);
    }
}
