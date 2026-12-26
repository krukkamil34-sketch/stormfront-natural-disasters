package pl.kataklizm.content;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;
import pl.kataklizm.server.DisasterData;

/** Stacja pogodowa: ciśnienie, wiatr, a w zamieci temperatura odczuwalna. */
public class BarometerItem extends Item {
    public BarometerItem(Properties properties) { super(properties); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level instanceof ServerLevel server && level.dimension() == Level.OVERWORLD) {
            double pressure = 1013, wx = 0, wz = 0;
            Double chill = null;
            for (Snapshot s : DisasterData.get(server).snapshots()) {
                pressure += s.pressure(player.getX(), player.getZ()) - 1013;
                double[] w = s.wind(player.getX(), player.getY(), player.getZ(), level.getGameTime());
                wx += w[0];
                wz += w[2];
                if (s.kind() == Kind.BLIZZARD && Math.hypot(w[0], w[2]) > 0) {
                    chill = Snapshot.windChill(-8 - 3 * s.level(), Math.hypot(w[0], w[2]));
                }
            }
            double speed = Math.hypot(wx, wz);
            player.sendSystemMessage(Component.translatable("kataklizm.barometer",
                    Math.round(pressure), Math.round(speed), Math.round(speed * 3.6)));
            if (chill != null) player.sendSystemMessage(Component.translatable("kataklizm.chill", Math.round(chill)));
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}
