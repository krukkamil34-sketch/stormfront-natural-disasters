package pl.kataklizm.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import pl.kataklizm.Config;
import pl.kataklizm.physics.Snapshot;

public final class WindEffects {
    private WindEffects() {}

    /** 1 = otwarta przestrzeń, blisko 0 = osłona za przeszkodą od strony nawietrznej. */
    public static double exposure(Entity e, double[] w) {
        double h = Math.hypot(w[0], w[2]);
        if (h < 1) return 1;
        Vec3 eye = e.getEyePosition();
        Vec3 upwind = eye.add(-w[0] / h * 6, 0, -w[2] / h * 6);
        boolean wall = e.level().clip(new ClipContext(eye, upwind, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e))
                .getType() != HitResult.Type.MISS;
        boolean roof = !e.level().canSeeSky(BlockPos.containing(eye));
        return wall ? (roof ? 0.05 : 0.3) : (roof ? 0.6 : 1);
    }

    public static void entities(ServerLevel level, Snapshot s, double reach) {
        AABB box = new AABB(s.x() - reach, s.y() - 40, s.z() - reach, s.x() + reach, s.y() + 140, s.z() + reach);
        long time = level.getGameTime();
        for (Entity e : level.getEntitiesOfClass(Entity.class, box)) {
            if (e.isSpectator()) continue;
            double[] w = s.wind(e.getX(), e.getY(), e.getZ(), time);
            double speed = Math.hypot(w[0], w[2]);
            if (speed < 17 && w[1] < 17) continue;
            double exp = exposure(e, w);
            // Graczy popycha klient (płynny ruch); serwer nalicza tylko obrażenia.
            if (!(e instanceof Player)) {
                double mass = e instanceof IronGolem ? 5 : e instanceof ItemEntity || e instanceof FallingBlockEntity ? 0.5 : 1;
                double k = 0.00003 * exp / mass;
                double lift = w[1] > 17 ? 0.00005 * w[1] * w[1] * exp / mass : 0;
                e.setDeltaMovement(e.getDeltaMovement().add(k * w[0] * speed, Math.min(lift, 0.25), k * w[2] * speed));
                e.hurtMarked = true;
            }
            // Latające szczątki ranią odsłonięte istoty.
            if (e instanceof LivingEntity living && speed * exp > 45 && level.random.nextInt(30) == 0) {
                living.hurt(level.damageSources().generic(), (float) ((speed * exp - 40) / 10));
            }
        }
    }

    /** Minimalna prędkość wiatru (m/s), która niszczy blok. Progi w przybliżeniu wg skali EF. */
    private static double threshold(ServerLevel level, BlockPos pos, BlockState st) {
        if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity()) return Double.MAX_VALUE;
        float hard = st.getDestroySpeed(level, pos);
        if (hard < 0 || hard > 4) return Double.MAX_VALUE;
        if (st.is(BlockTags.LEAVES)) return 32;
        if (st.is(Tags.Blocks.GLASS_BLOCKS) || st.is(Tags.Blocks.GLASS_PANES)) return 38;
        if (st.is(BlockTags.CROPS) || st.is(BlockTags.FLOWERS) || st.is(Blocks.SHORT_GRASS) || st.is(Blocks.TALL_GRASS)) return 35;
        if (st.is(BlockTags.WOOL) || st.is(BlockTags.WOODEN_FENCES) || st.is(BlockTags.WOODEN_DOORS) || st.is(Blocks.TORCH)) return 45;
        if (st.is(BlockTags.PLANKS) || st.is(BlockTags.WOODEN_SLABS) || st.is(BlockTags.WOODEN_STAIRS)) return 55;
        if (st.is(BlockTags.LOGS)) return 65;
        if (st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.BASE_STONE_OVERWORLD)) return Double.MAX_VALUE;
        return hard >= 1.5f ? 80 : 58;
    }

    /** Losowo próbkuje kolumny w kwadracie wokół środka zjawiska. */
    public static void blocks(ServerLevel level, DisasterData data, Snapshot s, double reach, int samples) {
        blocksAt(level, data, s, s.x(), s.z(), reach, samples);
    }

    /** Niszczy odsłonięte bloki wokół (cx, cz), którym wiatr zjawiska daje radę. */
    public static void blocksAt(ServerLevel level, DisasterData data, Snapshot s, double cx, double cz, double reach, int samples) {
        if (!Config.BLOCK_DAMAGE.get()) return;
        var random = level.random;
        for (int i = 0; i < samples && data.budget > 0; i++) {
            int x = (int) Math.floor(cx + (random.nextDouble() * 2 - 1) * reach);
            int z = (int) Math.floor(cz + (random.nextDouble() * 2 - 1) * reach);
            if (!level.hasChunkAt(new BlockPos(x, 64, z))) continue;
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            BlockPos pos = new BlockPos(x, top - (random.nextBoolean() ? 0 : random.nextInt(6)), z);
            BlockState st = level.getBlockState(pos);
            double need = threshold(level, pos, st);
            if (need == Double.MAX_VALUE) continue;
            double[] w = s.wind(x + 0.5, pos.getY(), z + 0.5, level.getGameTime());
            double speed = Math.hypot(w[0], w[2]);
            if (speed < need) continue;
            BlockPos upwind = pos.offset((int) -Math.round(w[0] / speed), 0, (int) -Math.round(w[2] / speed));
            if (!level.getBlockState(pos.above()).isAir() && !level.getBlockState(upwind).isAir()) continue;
            if (random.nextDouble() > (speed - need) / 25 + 0.15) continue;
            data.budget--;
            if (need <= 38) {
                level.destroyBlock(pos, false);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), x + 0.5, pos.getY() + 0.5, z + 0.5,
                        12, 0.5, 0.5, 0.5, 0.4);
            } else if (data.canSpawnDebris(level)) {
                FallingBlockEntity debris = FallingBlockEntity.fall(level, pos, st);
                debris.setHurtsEntities(2.0f, 20);
                debris.setDeltaMovement(w[0] / 45, 0.35 + w[1] / 90, w[2] / 45);
                debris.hurtMarked = true;
                data.debris.add(debris.getUUID());
            } else {
                level.destroyBlock(pos, true);
            }
        }
    }
}
