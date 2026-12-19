package dev.musiclink.client.widget;

import dev.musiclink.client.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * A flat, translucent text button. Vanilla buttons paint an opaque grey sprite, which would hide
 * the semi-transparent panel behind them; this one only adds a light wash so the world stays
 * visible through the whole page.
 */
public final class GlassButton extends AbstractWidget {

    private static final int BG_IDLE = 0x1FFFFFFF;
    private static final int BG_HOVER = 0x3DFFFFFF;
    private static final int TEXT_IDLE = 0xFFE7E7F2;
    private static final int TEXT_HOVER = 0xFFFFFFFF;
    private static final int TEXT_DISABLED = 0xFF5A5E70;

    private final Runnable action;

    public GlassButton(int x, int y, int width, int height, Component message, Runnable action) {
        super(x, y, width, height, message);
        this.action = action;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        boolean hovered = isHoveredOrFocused() && this.active;
        int background = this.active ? (hovered ? BG_HOVER : BG_IDLE) : 0x0FFFFFFF;
        graphics.fill(getX(), getY(), getX() + this.width, getY() + this.height, background);
        graphics.fill(getX(), getY(), getX() + this.width, getY() + 1, 0x33FFFFFF);
        graphics.fill(getX(), getY() + this.height - 1, getX() + this.width, getY() + this.height, 0x22000000);

        Font font = Minecraft.getInstance().font;
        String fitted = Ui.fit(font, this.getMessage().getString(), this.width - 4);
        int color = !this.active ? TEXT_DISABLED : (hovered ? TEXT_HOVER : TEXT_IDLE);
        graphics.text(font, Component.literal(fitted),
                getX() + (this.width - font.width(fitted)) / 2,
                getY() + (this.height - font.lineHeight) / 2 + 1, color);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (this.active) {
            this.action.run();
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
