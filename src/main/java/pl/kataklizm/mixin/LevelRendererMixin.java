package pl.kataklizm.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.kataklizm.client.ClientConfig;
import pl.kataklizm.client.ClientSky;

/** Zwykły pionowy deszcz i płaskie chmury ustępują miejsca tym z moda. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void kataklizm$rain(CallbackInfo ci) { if (ClientSky.active()) ci.cancel(); }

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void kataklizm$clouds(CallbackInfo ci) { if (ClientSky.active() && ClientConfig.CLOUDS.get()) ci.cancel(); }
}
