package dev.sd_dt.aimcore.mixin;

import dev.sd_dt.aimcore.CrosshairConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 用自绘准星时隐藏 Minecraft 原版准星。 */
@Mixin(Hud.class)
public class HideVanillaCrosshairMixin {

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void aimcore$hideVanillaCrosshair(GuiGraphicsExtractor ctx, DeltaTracker tick, CallbackInfo ci) {
        try {
            CrosshairConfig cfg = CrosshairConfig.get();
            if (cfg.enabled && cfg.hideVanilla) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
        }
    }
}
