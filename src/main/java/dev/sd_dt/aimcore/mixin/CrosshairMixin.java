package dev.sd_dt.aimcore.mixin;

import dev.sd_dt.aimcore.CrosshairRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class CrosshairMixin {

    @Inject(method = "method_1753", at = @At("TAIL"))
    private void aimcore$renderCrosshair(DrawContext ctx, RenderTickCounter tickCounter, CallbackInfo ci) {
        try {
            CrosshairRenderer.render(ctx);
        } catch (Throwable ignored) {
            // 渲染异常绝不能让游戏崩
        }
    }
}
