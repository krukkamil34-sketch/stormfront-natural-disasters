package pl.kataklizm.city;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/** Awarie sieci: zerwany słup gasi światła w promieniu kilkudziesięciu bloków, dopóki ktoś go nie odbuduje. */
public final class PowerGrid extends SavedData {
    private static final String NAME = "kataklizm_prad";
    private static final int RANGE = 56, MAX = 400;
    private final List<BlockPos> outages = new ArrayList<>();

    private static PowerGrid of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(PowerGrid::new, PowerGrid::load), NAME);
    }

    public static boolean powered(ServerLevel level, BlockPos pos) {
        for (BlockPos p : of(level).outages) if (Math.abs(p.getX() - pos.getX()) < RANGE && Math.abs(p.getZ() - pos.getZ()) < RANGE) return false;
        return true;
    }

    public static void broken(ServerLevel level, BlockPos pos) {
        PowerGrid g = of(level);
        if (g.outages.size() >= MAX) g.outages.removeFirst();
        g.outages.add(pos.immutable());
        g.setDirty();
    }

    /** Nowy słup w pobliżu zerwanego przywraca zasilanie. */
    public static void repaired(ServerLevel level, BlockPos pos) {
        PowerGrid g = of(level);
        if (g.outages.removeIf(p -> p.distSqr(pos) < 8 * 8)) g.setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("outages", outages.stream().mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    private static PowerGrid load(CompoundTag tag, HolderLookup.Provider registries) {
        PowerGrid g = new PowerGrid();
        for (long l : tag.getLongArray("outages")) g.outages.add(BlockPos.of(l));
        return g;
    }
}
