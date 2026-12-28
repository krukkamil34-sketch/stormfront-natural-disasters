package pl.kataklizm.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import pl.kataklizm.Config;
import pl.kataklizm.content.ModBlocks;
import pl.kataklizm.content.ModEntities;
import pl.kataklizm.net.Net;
import pl.kataklizm.world.Hurt;
import pl.kataklizm.world.Materials;
import pl.kataklizm.world.WorldWeather;

/** Kawał ściany, deska albo gruz: leci z wiatrem, spada, pływa, rani i zostaje tam, gdzie wyląduje. */
public class DebrisEntity extends Entity implements IEntityWithComplexSpawn {
    private BlockState state = Blocks.OAK_PLANKS.defaultBlockState();
    private byte cause;
    private int rest;
    private final float[] w = new float[3];

    public DebrisEntity(EntityType<? extends DebrisEntity> type, Level level) { super(type, level); }

    public DebrisEntity(ServerLevel level, BlockPos p, BlockState s, byte cause) {
        this(ModEntities.DEBRIS.get(), level);
        state = s.hasProperty(BlockStateProperties.WATERLOGGED) ? s.setValue(BlockStateProperties.WATERLOGGED, false) : s;
        this.cause = cause;
        setPos(p.getX() + 0.5, p.getY() + 0.02, p.getZ() + 0.5);
        xo = getX();
        yo = getY();
        zo = getZ();
    }

    public BlockState state() { return state; }

    /** Szybkość wirowania dla obrazu; zawalone elementy obracają się wolniej. */
    public float spin() { return cause == Net.Torn.COLLAPSE ? 3 : 17; }

    private boolean floats() { return state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOOL); }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement();
        if (level() instanceof ServerLevel server && WorldWeather.supports(server)) {
            WorldWeather world = WorldWeather.get(server);
            world.wind(getX(), getY() + 0.5, getZ(), w);
            float speed = (float) Math.hypot(w[0], w[2]);
            if (speed > 12 || w[1] > 8) {
                boolean light = Materials.wind(state) < 60;
                double k = (light ? 0.030 : 0.013) / 400;
                double rx = w[0] - v.x * 20, ry = w[1] - v.y * 20, rz = w[2] - v.z * 20, r = Math.sqrt(rx * rx + ry * ry + rz * rz);
                v = v.add(Math.max(-0.3, Math.min(0.3, k * rx * r)), Math.max(-0.05, Math.min(0.24, k * 2.6 * ry * r)), Math.max(-0.3, Math.min(0.3, k * rz * r)));
            }
            if (world.flood != null && isInWater()) {
                world.flood.flow(getX(), getZ(), w);
                v = new Vec3(v.x + (w[0] / 20 - v.x) * 0.14, v.y, v.z + (w[2] / 20 - v.z) * 0.14);
            }
            strike(server, v);
            settle(server);
        }
        if (isInWater()) v = floats() ? new Vec3(v.x, v.y + (getFluidHeight(FluidTags.WATER) > 0.6 ? 0.045 : -0.01), v.z).multiply(0.97, 0.86, 0.97) : v.add(0, -0.02, 0).multiply(0.9, 0.86, 0.9);
        else v = v.add(0, -0.04, 0);
        setDeltaMovement(v);
        move(MoverType.SELF, v);
        setDeltaMovement(getDeltaMovement().multiply(onGround() ? 0.62 : 0.985, 0.985, onGround() ? 0.62 : 0.985));
    }

    private void strike(ServerLevel server, Vec3 v) {
        double speed = v.length() * 20;
        if (speed < 7 || tickCount % 2 != 0) return;
        for (Entity e : server.getEntities(this, getBoundingBox().inflate(0.35).expandTowards(v))) {
            if (e instanceof LivingEntity l && l.invulnerableTime <= 0) {
                float heavy = Materials.wind(state) > 70 ? 0.42f : 0.26f;
                l.hurt(Hurt.debris(server), (float) Math.min(16, (speed - 5) * heavy));
                l.push(v.x * 0.5, 0.08, v.z * 0.5);
            }
        }
        // Szczątki wybijają szyby.
        if (speed > 13 && horizontalCollision && Config.BLOCK_DAMAGE.get()) {
            BlockPos p = BlockPos.containing(position().add(v.normalize().scale(0.9)));
            BlockState s = server.getBlockState(p);
            if (s.is(Tags.Blocks.GLASS_BLOCKS) || s.is(Tags.Blocks.GLASS_PANES)) server.destroyBlock(p, false, this);
        }
    }

    private void settle(ServerLevel server) {
        boolean still = (onGround() || isInWater()) && getDeltaMovement().horizontalDistanceSqr() < 0.0012;
        rest = still && onGround() ? rest + 1 : 0;
        if (tickCount > 1500 || getY() < server.getMinBuildHeight() - 20) {
            discard();
            return;
        }
        if (rest < 12) return;
        discard();
        BlockPos p = blockPosition();
        BlockState left = remains(state, random.nextInt(100));
        if (left != null && Config.BLOCK_DAMAGE.get() && server.getBlockState(p).canBeReplaced() && server.getFluidState(p).isEmpty() && left.canSurvive(server, p)
                && server.getBlockState(p.below()).isFaceSturdy(server, p.below(), net.minecraft.core.Direction.UP)) {
            server.setBlock(p, left, Block.UPDATE_ALL);
        } else {
            WorldWeather.get(server).damage.shards(p, state, Net.Torn.COLLAPSE);
            if (random.nextInt(4) == 0) spawnAtLocation(state.getBlock());
        }
    }

    /** Co zostaje z bloku po upadku: gruz, belka, złom albo nic. */
    private static BlockState remains(BlockState s, int roll) {
        float w = Materials.wind(s);
        if (s.is(Tags.Blocks.GLASS_BLOCKS) || s.is(Tags.Blocks.GLASS_PANES) || Materials.isLoose(s)) return null;
        if (w >= 60 && w < Materials.NEVER) return roll < 72 ? ModBlocks.RUBBLE.get().defaultBlockState() : null;
        if (s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS)) return roll < 60 ? s : null;
        return roll < 30 && s.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? s : null;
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
    public void writeSpawnData(RegistryFriendlyByteBuf b) {
        b.writeVarInt(Block.getId(state));
        b.writeByte(cause);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf b) {
        state = Block.stateById(b.readVarInt());
        cause = b.readByte();
    }
}
