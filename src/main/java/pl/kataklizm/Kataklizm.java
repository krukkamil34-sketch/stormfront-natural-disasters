package pl.kataklizm;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import pl.kataklizm.content.Content;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.server.DisasterData;

@Mod(Kataklizm.MODID)
public class Kataklizm {
    public static final String MODID = "kataklizm";

    public Kataklizm(IEventBus modBus, ModContainer container) {
        Content.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        modBus.addListener(this::registerPayloads);
        NeoForge.EVENT_BUS.addListener(this::onLevelTick);
        NeoForge.EVENT_BUS.addListener(this::onCommands);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(SyncPayload.TYPE, SyncPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> pl.kataklizm.client.ClientState.accept(payload)));
    }

    private void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            DisasterData.get(level).tick(level);
        }
    }

    private void onCommands(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("kataklizm").requires(s -> s.hasPermission(2));
        LiteralArgumentBuilder<CommandSourceStack> start = Commands.literal("start");
        for (Kind kind : Kind.values()) {
            start.then(Commands.literal(kind.id)
                    .executes(c -> start(c.getSource(), kind, 3))
                    .then(Commands.argument("sila", IntegerArgumentType.integer(kind == Kind.TORNADO ? 0 : 1, 5))
                            .executes(c -> start(c.getSource(), kind, IntegerArgumentType.getInteger(c, "sila")))));
        }
        root.then(start);
        root.then(Commands.literal("stop").executes(c -> {
            ServerLevel level = c.getSource().getServer().overworld();
            int n = DisasterData.get(level).stopAll(level);
            c.getSource().sendSuccess(() -> Component.translatable("kataklizm.stopped", n), true);
            return n;
        }));
        event.getDispatcher().register(root);
    }

    private int start(CommandSourceStack source, Kind kind, int strength) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.translatable("kataklizm.overworld_only"));
            return 0;
        }
        if (!DisasterData.get(level).start(level, kind, strength, player)) {
            source.sendFailure(Component.translatable("kataklizm.fail." + kind.id));
            return 0;
        }
        return 1;
    }
}
