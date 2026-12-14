package dev.sd_dt.aimcore.mixin;

import dev.sd_dt.aimcore.CrosshairConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 用自绘准星时隐藏 Minecraft 原版准星。 */
@Mixin(InGameHud.class)
public class HideVanillaCrosshairMixin {

    @Inject(method = "method_1736", at = @At("HEAD"), cancellable = true)
    private void aimcore$hideVanillaCrosshair(DrawContext ctx, RenderTickCounter tick, CallbackInfo ci) {
        try {
            CrosshairConfig cfg = CrosshairConfig.get();
            if (cfg.enabled && cfg.hideVanilla) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
        }
    }
}
