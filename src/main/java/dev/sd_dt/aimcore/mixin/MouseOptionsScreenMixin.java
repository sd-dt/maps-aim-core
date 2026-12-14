package dev.sd_dt.aimcore.mixin;

import dev.sd_dt.aimcore.CrosshairConfigScreen;
import dev.sd_dt.aimcore.SensitivityScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.GameOptionsScreen;
import net.minecraft.client.gui.screen.option.MouseOptionsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.GameOptions;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在「鼠标设置」里追加一行两个按钮。
 * 采用 xplus-keyhints 的做法：把按钮作为 OptionListWidget 的一条 entry 塞进去，
 * 布局与点击全部交给原版列表，不需要自己算坐标、也不会偏移。
 */
@Mixin(MouseOptionsScreen.class)
public abstract class MouseOptionsScreenMixin extends GameOptionsScreen {

    protected MouseOptionsScreenMixin(Screen parent, GameOptions gameOptions, Text title) {
        super(parent, gameOptions, title);
    }

    @Inject(method = "method_60325", at = @At("TAIL"))
    private void aimcore$addEntries(CallbackInfo ci) {
        ButtonWidget b1 = ButtonWidget.builder(
                Text.literal("准星调整"),
                button -> {
                    if (this.client != null) {
                        this.client.setScreen(new CrosshairConfigScreen(this));
                    }
                }
        ).width(150).build();

        ButtonWidget b2 = ButtonWidget.builder(
                Text.literal("灵敏度调整"),
                button -> {
                    if (this.client != null) {
                        this.client.setScreen(new SensitivityScreen(this));
                    }
                }
        ).width(150).build();

        // method_20407: addWidgetEntry(ClickableWidget, ClickableWidget)
        this.body.addWidgetEntry(b1, b2);
        System.out.println("[aimcore] entries added via body.addWidgetEntry");
    }
}
