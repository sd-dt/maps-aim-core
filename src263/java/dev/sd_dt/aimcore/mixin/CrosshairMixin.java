package dev.sd_dt.aimcore.mixin;

import dev.sd_dt.aimcore.CrosshairRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class CrosshairMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void aimcore$renderCrosshair(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, CallbackInfo ci) {
        try {
            CrosshairRenderer.render(ctx);
        } catch (Throwable ignored) {
            // 渲染异常绝不能让游戏崩
        }
    }
}
