package dev.sd_dt.aimcore.mixin;

import dev.sd_dt.aimcore.CrosshairConfigScreen;
import dev.sd_dt.aimcore.SensitivityScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.MouseSettingsScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在「鼠标设置」里追加一行两个按钮。
 * 采用 xplus-keyhints 的做法：把按钮作为 OptionListWidget 的一条 entry 塞进去，
 * 布局与点击全部交给原版列表，不需要自己算坐标、也不会偏移。
 */
@Mixin(MouseSettingsScreen.class)
public abstract class MouseOptionsScreenMixin extends OptionsSubScreen {

    protected MouseOptionsScreenMixin(Screen parent, Options gameOptions, Component title) {
        super(parent, gameOptions, title);
    }

    @Inject(method = "addOptions", at = @At("TAIL"))
    private void aimcore$addEntries(CallbackInfo ci) {
        Button b1 = Button.builder(
                Component.literal("准星调整"),
                button -> {
                    if (this.minecraft != null) {
                        this.minecraft.setScreenAndShow(new CrosshairConfigScreen(this));
                    }
                }
        ).width(150).build();

        Button b2 = Button.builder(
                Component.literal("灵敏度调整"),
                button -> {
                    if (this.minecraft != null) {
                        this.minecraft.setScreenAndShow(new SensitivityScreen(this));
                    }
                }
        ).width(150).build();

        this.list.addSmall(b1, b2);
        System.out.println("[aimcore] entries added via list.addSmall");
    }
}
