package pl.kataklizm.server;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.Config;
import pl.kataklizm.physics.Kind;

/**
 * Tsunami: wstrząs, cofnięcie morza, trzy fale (druga najwyższa), spiętrzenie na płyciźnie
 * (prawo Greena), tarcie na lądzie i zatrzymywanie na wysokich przeszkodach.
 * (x, z) to punkt startu fali w morzu, (dx, dz) kierunek biegu ku lądowi.
 */
public class Tsunami extends Disaster {
    private static final int HALF = 48, REACH = 200, QUAKE = 300, DRAWBACK = 300, WAVE_GAP = 500;
    private static final double SPEED = 0.6;
    private static final double[] WAVE_SCALE = {0.65, 1.0, 0.5};
    private final double[] energy = new double[HALF * 2 + 1];
    private int wave = -1, step;

    public Tsunami() { super(Kind.TSUNAMI); }

    @Override
    public boolean init(ServerLevel level, Vec3 target) {
        int sea = level.getSeaLevel() - 1;
        int best = 0, bx = 0, bz = 0;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int score = 0;
            for (int r = 8; r <= 128; r += 8) {
                for (int side = -24; side <= 24; side += 12) {
                    BlockPos p = BlockPos.containing(target.x + d[0] * r + d[1] * side, sea, target.z + d[1] * r + d[0] * side);
                    if (level.hasChunkAt(p) && !level.getFluidState(p).isEmpty()) score++;
                }
            }
            if (score > best) { best = score; bx = d[0]; bz = d[1]; }
        }
        if (best < 12) return false;
        x = target.x + bx * 96;
        z = target.z + bz * 96;
        y = sea;
        dx = -bx;
        dz = -bz;
        vmax = 2 + strength * 2;
        radius = HALF;
        duration = QUAKE + DRAWBACK + WAVE_GAP * WAVE_SCALE.length + 600;
        return true;
    }

    @Override
    public void tick(ServerLevel level, DisasterData data) {
        if (age == 1) alert(level, "kataklizm.quake");
        if (age == QUAKE) alert(level, "kataklizm.drawback");
        if (age >= QUAKE && age < QUAKE + DRAWBACK) drawback(level, data, age - QUAKE);
        int t = age - QUAKE - DRAWBACK;
        if (t >= 0 && t % WAVE_GAP == 0 && t / WAVE_GAP < WAVE_SCALE.length) {
            wave = t / WAVE_GAP;
            step = 0;
            java.util.Arrays.fill(energy, vmax * WAVE_SCALE[wave]);
        }
        if (wave >= 0 && step < REACH) {
            int target = (int) Math.min(REACH, ((t % WAVE_GAP) + 1) * SPEED);
            for (; step < target; step++) front(level, data, step);
            push(level);
        } else if (wave >= 0 && step >= REACH && t % WAVE_GAP < 460) {
            backwash(level);
        }
    }

    private BlockPos column(int s, int lane, int height) {
        return BlockPos.containing(x + dx * s - dz * lane, height, z + dz * s + dx * lane);
    }

    /** Cofnięcie morza: płytkie kolumny przy brzegu tracą górne warstwy wody aż do nadejścia fali. */
    private void drawback(ServerLevel level, DisasterData data, int t) {
        int sea = level.getSeaLevel() - 1;
        int s = 100 - t / 4;
        if (t % 4 != 0 || s < 30) return;
        for (int lane = -HALF; lane <= HALF; lane++) {
            BlockPos top = column(s, lane, sea);
            if (!level.hasChunkAt(top)) continue;
            long back = level.getGameTime() + (DRAWBACK - t) + (long) (s / SPEED);
            for (int depth = 0; depth < 3; depth++) data.flood.drain(level, top.below(depth), back);
        }
    }

    private void front(ServerLevel level, DisasterData data, int s) {
        int sea = level.getSeaLevel() - 1;
        for (int lane = -HALF; lane <= HALF; lane++) {
            int i = lane + HALF;
            double h = energy[i];
            BlockPos base = column(s, lane, sea);
            if (h < 0.5 || !level.hasChunkAt(base)) continue;
            int gy = level.getHeight(Heightmap.Types.OCEAN_FLOOR, base.getX(), base.getZ()) - 1;
            // Drzewa nie są gruntem.
            while (gy > level.getMinBuildHeight()) {
                BlockState st = level.getBlockState(new BlockPos(base.getX(), gy, base.getZ()));
                if (!st.isAir() && !st.is(BlockTags.LEAVES) && !st.is(BlockTags.LOGS)) break;
                gy--;
            }
            double depth = sea - gy;
            int crest;
            if (depth >= 1) {
                double shoaled = h * Math.min(1.8, Math.pow(12 / Math.max(depth, 1), 0.25));
                crest = sea + (int) Math.round(Math.min(shoaled, vmax * 1.3));
            } else {
                if (gy >= sea + h + 1) { energy[i] = 0; continue; }
                crest = Math.min((int) Math.round(sea + h), gy + (int) Math.ceil(h));
                energy[i] = h - 0.045;
            }
            int bottom = Math.max(gy + 1, sea + 1 - (depth >= 1 ? 3 : 0));
            long life = depth >= 1 ? 25 : 300;
            for (int py = bottom; py <= crest; py++) {
                BlockPos pos = new BlockPos(base.getX(), py, base.getZ());
                if (Config.BLOCK_DAMAGE.get() && data.budget > 0 && smash(level, data, pos, h)) data.budget--;
                data.flood.place(level, pos, level.getGameTime() + life + (crest - py) * 40L);
            }
        }
    }

    private boolean smash(ServerLevel level, DisasterData data, BlockPos pos, double h) {
        BlockState st = level.getBlockState(pos);
        if (st.isAir() || st.hasBlockEntity() || !st.getFluidState().isEmpty()) return false;
        boolean weak = st.is(BlockTags.LEAVES) || st.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES)
                || st.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS) || st.is(BlockTags.WOODEN_DOORS)
                || st.is(BlockTags.WOODEN_FENCES);
        boolean wood = st.is(BlockTags.PLANKS) || st.is(BlockTags.WOODEN_STAIRS) || st.is(BlockTags.WOODEN_SLABS);
        if ((weak && h > 2 || wood && h > 5) && level.random.nextFloat() < 0.5f) {
            if (wood && data.canSpawnDebris(level)) {
                // Deski porwane przez wodę.
                var debris = net.minecraft.world.entity.item.FallingBlockEntity.fall(level, pos, st);
                debris.setHurtsEntities(2.0f, 12);
                debris.setDeltaMovement(dx * 0.7, 0.3, dz * 0.7);
                debris.hurtMarked = true;
                data.debris.add(debris.getUUID());
            } else {
                level.destroyBlock(pos, true);
            }
            return true;
        }
        return false;
    }

    private void push(ServerLevel level) {
        BlockPos c = column(Math.max(0, step - 6), 0, (int) y);
        double wx = Math.abs(dz) * HALF + Math.abs(dx) * 8, wz = Math.abs(dx) * HALF + Math.abs(dz) * 8;
        AABB box = new AABB(c.getX() - wx, y - 8, c.getZ() - wz, c.getX() + wx, y + 24, c.getZ() + wz);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box)) {
            // Gracza popycha klient, inaczej ruch by szarpał.
            if (e.isSpectator() || !e.isInWater()) continue;
            if (!(e instanceof net.minecraft.world.entity.player.Player)) {
                e.setDeltaMovement(e.getDeltaMovement().add(dx * 0.12, 0.03, dz * 0.12));
                e.hurtMarked = true;
            }
            if (age % 15 == 0 && e instanceof net.minecraft.world.entity.LivingEntity l) {
                l.hurt(level.damageSources().generic(), strength);
            }
        }
        if (age % 30 == 0) level.playSound(null, c, SoundEvents.GENERIC_SPLASH, SoundSource.WEATHER, 10f, 0.5f);
    }

    /** Cofająca się woda ciągnie wszystko z powrotem do morza. */
    private void backwash(ServerLevel level) {
        BlockPos a = column(20, -HALF, (int) y - 8), b = column(REACH, HALF, (int) y + 24);
        AABB box = new AABB(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()), b.getY(), Math.max(a.getZ(), b.getZ()));
        for (Entity e : level.getEntitiesOfClass(Entity.class, box)) {
            if (e instanceof net.minecraft.world.entity.player.Player || !e.isInWater()) continue;
            e.setDeltaMovement(e.getDeltaMovement().add(-dx * 0.04, 0, -dz * 0.04));
            e.hurtMarked = true;
        }
    }

    @Override
    public pl.kataklizm.physics.Snapshot snapshot() {
        double front = wave >= 0 && step < REACH ? step : age > QUAKE + DRAWBACK ? -2 : -1;
        return new pl.kataklizm.physics.Snapshot(kind, id, strength, x, y, z, front, 0, radius, vmax, dx, dz, 1);
    }

    private void alert(ServerLevel level, String key) {
        for (var p : level.players()) {
            if (Math.hypot(p.getX() - x, p.getZ() - z) < 400) {
                p.sendSystemMessage(Component.translatable(key));
                p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.WEATHER, 1f, 1f);
            }
        }
    }

    @Override
    public double envelope() { return 1; }

    @Override
    public CompoundTag save() {
        CompoundTag t = super.save();
        t.putInt("wave", wave);
        t.putInt("step", step);
        t.putLongArray("energy", java.util.Arrays.stream(energy).mapToLong(Double::doubleToLongBits).toArray());
        return t;
    }

    @Override
    public void load(CompoundTag t) {
        super.load(t);
        wave = t.getInt("wave");
        step = t.getInt("step");
        long[] e = t.getLongArray("energy");
        for (int i = 0; i < Math.min(e.length, energy.length); i++) energy[i] = Double.longBitsToDouble(e[i]);
    }
}
