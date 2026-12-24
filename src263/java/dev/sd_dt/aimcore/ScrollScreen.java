package dev.sd_dt.aimcore;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/**
 * 可滚动界面基类。
 *
 * 布局仍在 init() 里用「累加 y」完成，只是把每一行控件用 addScrolled() 登记，
 * init() 末尾调用 finishScrollLayout() 后由基类统一施加滚动偏移：
 *   - setY 移动控件
 *   - 滚出可视带的控件 visible=false（同时失去点击与焦点，避免误触）
 *
 * 为什么不在滚动时 rebuildWidgets() 重建：输入框会丢焦点、丢正在输入的文本。
 */
public abstract class ScrollScreen extends Screen {

    private static final int WHEEL_STEP = 18;

    private final List<AbstractWidget> items = new ArrayList<AbstractWidget>();
    private final List<Integer> baseYs = new ArrayList<Integer>();

    private int scroll;
    private int maxScroll;
    private int bandTop;
    private int bandBottom;

    protected ScrollScreen(Component title) {
        super(title);
    }

    /** init() 开头调用，清掉上一次布局记录（clearAndInit 会重跑 init） */
    protected void beginScrollLayout() {
        items.clear();
        baseYs.clear();
    }

    /** 登记一个随内容滚动的控件，等价于 addDrawableChild */
    protected <T extends AbstractWidget> T addScrolled(T w) {
        items.add(w);
        baseYs.add(Integer.valueOf(w.getY()));
        return addRenderableWidget(w);
    }

    /** init() 末尾调用：contentTop/contentBottom 用未滚动的基准坐标 */
    protected void finishScrollLayout(int contentTop, int contentBottom) {
        this.bandTop = contentTop;
        this.bandBottom = height - 34;
        int visible = Math.max(24, bandBottom - bandTop);
        this.maxScroll = Math.max(0, contentBottom - bandTop - visible);
        if (scroll < 0) scroll = 0;
        if (scroll > maxScroll) scroll = maxScroll;
        applyScroll();
    }

    private void applyScroll() {
        for (int i = 0; i < items.size(); i++) {
            AbstractWidget w = items.get(i);
            int y = baseYs.get(i).intValue() - scroll;
            w.setY(y);
            boolean shown = (y + w.getHeight() > bandTop) && (y < bandBottom);
            w.visible = shown;
            if (!shown && w.isFocused()) w.setFocused(false);
        }
    }

    protected int scrollOffset() {
        return scroll;
    }

    protected boolean canScroll() {
        return maxScroll > 0;
    }

    protected boolean inViewport(int y, int h) {
        return (y + h > bandTop) && (y < bandBottom);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (maxScroll > 0) {
            int next = (int) Math.round(scroll - vertical * WHEEL_STEP);
            if (next < 0) next = 0;
            if (next > maxScroll) next = maxScroll;
            if (next != scroll) {
                scroll = next;
                applyScroll();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    /** 右侧细滚动条，仅在内容超出时绘制 */
    protected void renderScrollbar(GuiGraphicsExtractor ctx) {
        if (maxScroll <= 0) return;
        int x = width - 6;
        int y1 = bandTop;
        int y2 = bandBottom;
        int track = y2 - y1;
        if (track <= 8) return;
        ctx.fill(x, y1, x + 3, y2, 0x50FFFFFF);
        int thumb = Math.max(14, (int) ((long) track * track / (track + maxScroll)));
        int ty = y1 + (int) ((long) (track - thumb) * scroll / Math.max(1, maxScroll));
        ctx.fill(x, ty, x + 3, ty + thumb, 0xFFDADADA);
    }
}
