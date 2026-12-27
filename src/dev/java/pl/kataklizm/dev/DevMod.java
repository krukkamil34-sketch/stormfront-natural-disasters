package pl.kataklizm.dev;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;

import java.util.function.Predicate;

/** Komendy pomocnicze dla automatycznych testów. */
@Mod("kataklizmdev")
public class DevMod {
    static final Logger LOG = LogUtils.getLogger();

    public DevMod(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(this::commands);
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("dev")
                .then(Commands.literal("biome").then(Commands.argument("id", StringArgumentType.greedyString())
                        .executes(c -> biome(c.getSource(), StringArgumentType.getString(c, "id"))))));
    }

    private static int biome(CommandSourceStack source, String id) {
        ServerLevel level = source.getLevel();
        ServerPlayer player = source.getPlayer();
        Predicate<Holder<Biome>> test;
        if (id.startsWith("#")) {
            TagKey<Biome> tag = TagKey.create(Registries.BIOME, ResourceLocation.parse(id.substring(1)));
            test = b -> b.is(tag);
        } else {
            ResourceLocation key = ResourceLocation.parse(id);
            test = b -> b.is(key);
        }
        BlockPos from = BlockPos.containing(source.getPosition());
        Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(test, from, 6400, 32, 64);
        if (found == null) {
            LOG.error("[TEST] nie znaleziono biomu {}", id);
            return 0;
        }
        BlockPos p = found.getFirst();
        level.getChunk(p.getX() >> 4, p.getZ() >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ());
        LOG.info("[TEST] biom {} przy {} {} {}", id, p.getX(), y, p.getZ());
        if (player != null) player.teleportTo(level, p.getX() + 0.5, y, p.getZ() + 0.5, player.getYRot(), player.getXRot());
        return 1;
    }
}
