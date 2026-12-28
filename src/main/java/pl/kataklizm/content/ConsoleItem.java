package pl.kataklizm.content;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.net.Net;
import pl.kataklizm.world.ServerNet;

/** Przenośne urządzenie: konsola kataklizmów (sterowanie i radar) albo tablet pogodowy (sam radar). */
public class ConsoleItem extends Item {
    private final boolean control;

    public ConsoleItem(Properties p, boolean control) {
        super(p);
        this.control = control;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p) PacketDistributor.sendToPlayer(p, new Net.Open((byte) (control ? 0 : 1), control && ServerNet.mayControl(p)));
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}
