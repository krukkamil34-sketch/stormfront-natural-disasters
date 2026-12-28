package pl.kataklizm.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.Config;
import pl.kataklizm.content.ModEntities;
import pl.kataklizm.content.ModSounds;
import pl.kataklizm.net.Net;
import pl.kataklizm.world.Hurt;
import pl.kataklizm.world.Trees;
import pl.kataklizm.world.WorldWeather;

import java.util.ArrayList;
import java.util.List;

/**
 * Całe drzewo w ruchu. Łamane kładzie się jak wahadło odwrócone (przyspiesza w miarę pochylania),
 * a porwane przez tornado wiruje wokół leja, aż wiatr je wypuści.
 */
public class FallingTreeEntity extends Entity implements IEntityWithComplexSpawn {
    private List<Trees.Part> parts = List.of();
    private float heading, end = 1.5f, rate;
    private int height = 5;
    private boolean lift;
    /** Kąt pochylenia (radiany) teraz i tick wcześniej. */
    public float angle, before;

    public FallingTreeEntity(EntityType<? extends FallingTreeEntity> type, Level level) {
        super(type, level);
        noCulling = true;
        noPhysics = true;
    }

    public FallingTreeEntity(ServerLevel level, BlockPos root, List<Trees.Part> parts, float heading, boolean lift, float wind) {
        this(ModEntities.FALLING_TREE.get(), level);
        this.parts = parts;
        this.heading = heading;
        this.lift = lift;
        for (Trees.Part p : parts) if (p.state().is(BlockTags.LOGS)) height = Math.max(height, p.y() + 1);
        rate = 0.12f + Math.min(0.5f, wind * 0.006f);
        setPos(root.getX() + 0.5, root.getY(), root.getZ() + 0.5);
        end = lift ? 9 : landing(level);
        if (lift) setDeltaMovement(Math.cos(heading) * 0.35, 0.45, Math.sin(heading) * 0.35);
    }

    public List<Trees.Part> parts() { return parts; }

    public float heading() { return heading; }

    public boolean lifted() { return lift; }

    /** Kąt, przy którym pień oprze się o teren. */
    private float landing(ServerLevel level) {
        for (float a = 0.5f; a < 2.0f; a += 0.06f) {
            for (int i = 2; i <= height; i++) {
                BlockPos p = at(i, a);
                if (level.getBlockState(p).blocksMotion() && !level.getBlockState(p).is(BlockTags.LEAVES)) return Math.max(0.45f, a - 0.05f);
            }
        }
        return 2.0f;
    }

    private BlockPos at(double along, float a) {
        double r = Math.sin(a) * along;
        return BlockPos.containing(getX() + Math.cos(heading) * r, getY() + 0.4 + Math.cos(a) * along, getZ() + Math.sin(heading) * r);
    }

    @Override
    public void tick() {
        super.tick();
        before = angle;
        if (lift) {
            angle += 0.05f + 0.07f * (getId() % 7) / 7f;
            if (level() instanceof ServerLevel server) fly(server);
            else setPos(position().add(getDeltaMovement()));
            return;
        }
        // Pręt obracający się wokół podstawy: przyspieszenie kątowe 3g/(2L) * sin(kąta).
        rate += 1.5f * 13f / height * (float) Math.sin(Math.max(0.05f, angle)) * 0.05f;
        rate *= 0.994f;
        angle += rate * 0.05f;
        if (level() instanceof ServerLevel server) {
            if (rate > 0.7f) crush(server);
            if (angle >= end) land(server);
        } else if (angle > end) angle = end;
    }

    private void fly(ServerLevel server) {
        WorldWeather world = WorldWeather.get(server);
        float[] w = world.windAt(getX(), getY() + height * 0.4, getZ());
        Vec3 v = getDeltaMovement();
        double rx = w[0] - v.x * 20, ry = w[1] - v.y * 20, rz = w[2] - v.z * 20, r = Math.sqrt(rx * rx + ry * ry + rz * rz), k = 0.011 / 400;
        v = v.add(k * rx * r, Math.max(-0.05, k * 2.4 * ry * r) - 0.045, k * rz * r).scale(0.99);
        if (v.length() > 1.6) v = v.normalize().scale(1.6);
        setDeltaMovement(v);
        setPos(position().add(v));
        hasImpulse = true;
        BlockPos p = blockPosition();
        boolean hit = tickCount > 20 && v.y < 0 && server.getBlockState(p.below()).blocksMotion();
        if (hit || tickCount > 620 || getY() > server.getMaxBuildHeight() + 60) {
            if (hit) {
                angle = (float) Math.PI / 2;
                land(server);
            } else discard();
        }
    }

    private void crush(ServerLevel server) {
        double r = Math.sin(angle) * height;
        Vec3 tip = new Vec3(getX() + Math.cos(heading) * r, getY() + Math.cos(angle) * height, getZ() + Math.sin(heading) * r);
        for (LivingEntity e : server.getEntitiesOfClass(LivingEntity.class, new AABB(position(), tip).inflate(1.2))) {
            Vec3 d = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(position());
            Vec3 axis = tip.subtract(position()).normalize();
            double along = d.dot(axis);
            if (along < 0 || along > height || d.subtract(axis.scale(along)).length() > 1.4) continue;
            e.hurt(Hurt.of(server, "tree"), Math.min(18, 3 + rate * 4));
        }
    }

    private void land(ServerLevel server) {
        discard();
        BlockPos thud = at(height * 0.6, angle);
        server.playSound(null, thud, ModSounds.TREE_CRASH.get(), SoundSource.BLOCKS, 3.4f, 0.85f + random.nextFloat() * 0.3f);
        PacketDistributor.sendToPlayersNear(server, null, getX(), getY(), getZ(), 34, new Net.Shake(0.25f, 9, false));
        if (!Config.BLOCK_DAMAGE.get()) return;
        Direction.Axis axis = Math.abs(Math.cos(heading)) > Math.abs(Math.sin(heading)) ? Direction.Axis.X : Direction.Axis.Z;
        float a = Math.min(angle, 1.62f);
        double hx = Math.cos(heading), hz = Math.sin(heading);
        List<Trees.Part> logs = new ArrayList<>(), rest = new ArrayList<>();
        for (Trees.Part p : parts) (p.state().is(BlockTags.LOGS) ? logs : rest).add(p);
        int crush = 0;
        for (Trees.Part p : logs) {
            BlockPos q = place(p, a, hx, hz);
            // Pień łamie słabe konstrukcje, na które upada.
            for (int i = 0; i < 4 && !free(server, q); i++) {
                BlockState s = server.getBlockState(q);
                if (crush < 14 && s.blocksMotion() && !pl.kataklizm.world.Materials.isTerrain(s) && pl.kataklizm.world.Materials.wind(s) < 60 && !s.hasBlockEntity()) {
                    crush++;
                    WorldWeather.get(server).damage.tear(q, s, Net.Torn.COLLAPSE);
                } else q = q.above();
            }
            while (q.getY() > server.getMinBuildHeight() && free(server, q.below())) q = q.below();
            if (!free(server, q)) continue;
            BlockState s = p.state();
            if (s.hasProperty(RotatedPillarBlock.AXIS)) s = s.setValue(RotatedPillarBlock.AXIS, axis);
            server.setBlock(q, s, Block.UPDATE_ALL);
        }
        int shown = 0;
        var damage = WorldWeather.get(server).damage;
        for (Trees.Part p : rest) {
            BlockPos q = place(p, a, hx, hz);
            boolean near = server.getBlockState(q.below()).blocksMotion() || server.getBlockState(q.below(2)).blocksMotion();
            if (near && random.nextInt(3) == 0 && free(server, q)) server.setBlock(q, p.state(), Block.UPDATE_ALL);
            else if (shown++ < 24) damage.shards(q, p.state(), Net.Torn.COLLAPSE);
        }
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isAir() || s.canBeReplaced() || s.is(BlockTags.LEAVES);
    }

    /** Położenie części drzewa po obrocie o kąt a w stronę (hx, hz). */
    private BlockPos place(Trees.Part p, float a, double hx, double hz) {
        double along = p.x() * hx + p.z() * hz, side = -p.x() * hz + p.z() * hx, up = p.y() + 0.5;
        double r = along * Math.cos(a) + up * Math.sin(a), h = -along * Math.sin(a) + up * Math.cos(a);
        return BlockPos.containing(getX() + r * hx - side * hz, getY() + h, getZ() + r * hz + side * hx);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public boolean isAttackable() { return false; }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) { return distance < 240 * 240; }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf b) {
        b.writeFloat(heading);
        b.writeFloat(end);
        b.writeFloat(rate);
        b.writeFloat(angle);
        b.writeVarInt(height);
        b.writeBoolean(lift);
        b.writeVarInt(parts.size());
        for (Trees.Part p : parts) {
            b.writeByte(p.x());
            b.writeByte(p.y());
            b.writeByte(p.z());
            b.writeVarInt(Block.getId(p.state()));
        }
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf b) {
        heading = b.readFloat();
        end = b.readFloat();
        rate = b.readFloat();
        before = angle = b.readFloat();
        height = b.readVarInt();
        lift = b.readBoolean();
        int n = b.readVarInt();
        List<Trees.Part> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(new Trees.Part(b.readByte(), b.readByte(), b.readByte(), Block.stateById(b.readVarInt())));
        parts = list;
    }
}
