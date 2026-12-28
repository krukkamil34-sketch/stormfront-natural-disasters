package pl.kataklizm.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.kataklizm.client.ClientSky;

/** Pogoda widziana przez gracza zależy od miejsca: pod chmurą burzową jest ciemno, a w oku huraganu świeci słońce. */
@Mixin(Level.class)
public abstract class RainLevelMixin {
    @Inject(method = "getRainLevel", at = @At("RETURN"), cancellable = true)
    private void kataklizm$rain(float delta, CallbackInfoReturnable<Float> cir) {
        if ((Object) this instanceof ClientLevel && ClientSky.active()) cir.setReturnValue(ClientSky.rainLevel(cir.getReturnValueF()));
    }

    @Inject(method = "getThunderLevel", at = @At("RETURN"), cancellable = true)
    private void kataklizm$thunder(float delta, CallbackInfoReturnable<Float> cir) {
        if ((Object) this instanceof ClientLevel && ClientSky.active()) cir.setReturnValue(ClientSky.thunderLevel(cir.getReturnValueF()));
    }
}
