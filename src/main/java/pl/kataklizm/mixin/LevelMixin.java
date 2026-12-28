package pl.kataklizm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.kataklizm.world.WaterOverlay;

/** Woda powodziowa liczona symulacją jest dla gry prawdziwą wodą. */
@Mixin(Level.class)
public abstract class LevelMixin {
    @Inject(method = "getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;", at = @At("RETURN"), cancellable = true)
    private void kataklizm$flood(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        if (!WaterOverlay.active || !cir.getReturnValue().isEmpty()) return;
        FluidState f = WaterOverlay.at((Level) (Object) this, pos);
        if (f != null) cir.setReturnValue(f);
    }
}
