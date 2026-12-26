package pl.kataklizm.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.Config;
import pl.kataklizm.SyncPayload;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Menedżer klęsk w świecie; zapisywany razem z nim. */
public class DisasterData extends SavedData {
    private final List<Disaster> active = new ArrayList<>();
    public final Flood flood = new Flood();
    public final Set<UUID> debris = new HashSet<>();
    public int budget;
    private int nextId = 1;

    public static DisasterData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(DisasterData::new, DisasterData::load), "kataklizm");
    }

    public List<Snapshot> snapshots() {
        return active.stream().map(Disaster::snapshot).toList();
    }

    public boolean canSpawnDebris(ServerLevel level) {
        return debris.size() < Config.MAX_DEBRIS.get();
    }

    public boolean start(ServerLevel level, Kind kind, int strength, ServerPlayer player) {
        if (active.size() >= 3) return false;
        Disaster d = Disaster.create(kind);
        d.id = nextId++;
        d.strength = strength;
        if (!d.init(level, player.position())) return false;
        active.add(d);
        setDirty();
        for (ServerPlayer p : level.players()) {
            if (Math.hypot(p.getX() - d.x, p.getZ() - d.z) < 600) {
                p.sendSystemMessage(Component.translatable("kataklizm.warning." + kind.id, strength));
                p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.WEATHER, 1f, 0.8f);
            }
        }
        return true;
    }

    public int stopAll(ServerLevel level) {
        int n = active.size();
        active.clear();
        flood.expireAll();
        level.setWeatherParameters(12000, 0, false, false);
        PacketDistributor.sendToPlayersInDimension(level, new SyncPayload(List.of()));
        setDirty();
        return n;
    }

    public void tick(ServerLevel level) {
        budget = Config.BLOCK_BUDGET.get();
        long time = level.getGameTime();
        if (time % 20 == 0) debris.removeIf(id -> level.getEntity(id) == null);
        boolean had = !active.isEmpty();
        for (Disaster d : active) {
            d.age++;
            d.tick(level, this);
        }
        active.removeIf(Disaster::finished);
        flood.tick(level);
        if (had || !flood.isEmpty()) setDirty();
        if (time % 5 == 0 && (had || time % 100 == 0)) {
            PacketDistributor.sendToPlayersInDimension(level, new SyncPayload(snapshots()));
        }
        if (time % 1200 == 0 && Config.NATURAL.get() && active.isEmpty()) natural(level);
    }

    /** Raz na minutę; dzień gry to 20 minut, stąd podział szansy przez 20. */
    private void natural(ServerLevel level) {
        if (level.players().isEmpty() || level.random.nextDouble() > Config.DAILY_CHANCE.get() / 20) return;
        ServerPlayer player = level.players().get(level.random.nextInt(level.players().size()));
        BlockPos pos = player.blockPosition();
        var biome = level.getBiome(pos);
        float temp = biome.value().getBaseTemperature();
        List<Kind> options = new ArrayList<>();
        if (temp <= 0.3f) options.add(Kind.BLIZZARD);
        if (temp >= 0.5f && temp < 1.5f) options.add(Kind.TORNADO);
        if (temp >= 0.7f && !level.isRaining()) options.add(Kind.WILDFIRE);
        boolean coast = biome.is(BiomeTags.IS_BEACH) || biome.is(BiomeTags.IS_OCEAN);
        if (coast && temp > 0.3f) options.add(Kind.HURRICANE);
        if (coast && level.random.nextInt(4) == 0) options.add(Kind.TSUNAMI);
        if (options.isEmpty()) return;
        // Słabe zjawiska są częstsze niż ekstremalne.
        Kind kind = options.get(level.random.nextInt(options.size()));
        int strength = kind == Kind.TORNADO
                ? Math.min(level.random.nextInt(6), level.random.nextInt(6))
                : 1 + Math.min(level.random.nextInt(5), level.random.nextInt(5));
        start(level, kind, strength, player);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        active.forEach(d -> list.add(d.save()));
        tag.put("active", list);
        tag.putInt("nextId", nextId);
        flood.save(tag);
        return tag;
    }

    private static DisasterData load(CompoundTag tag, HolderLookup.Provider registries) {
        DisasterData data = new DisasterData();
        for (Tag raw : tag.getList("active", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            Disaster d = Disaster.create(Kind.valueOf(t.getString("kind")));
            d.load(t);
            data.active.add(d);
        }
        data.nextId = Math.max(1, tag.getInt("nextId"));
        data.flood.load(tag);
        return data;
    }
}
