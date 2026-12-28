package pl.kataklizm.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.kataklizm.world.WorldWeather;

/** Gracz porwany przez tornado nie jest wyrzucany z serwera za latanie. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class FloatingMixin {
    @Shadow public ServerPlayer player;
    @Shadow private int aboveGroundTickCount;

    @Inject(method = "tick", at = @At("HEAD"))
    private void kataklizm$lifted(CallbackInfo ci) {
        if (aboveGroundTickCount < 20 || !WorldWeather.supports(player.level())) return;
        float[] w = WorldWeather.get(player.serverLevel()).windAt(player.getX(), player.getY() + 1, player.getZ());
        if (w[1] > 6 || Math.hypot(w[0], w[2]) > 28) aboveGroundTickCount = 0;
    }
}
