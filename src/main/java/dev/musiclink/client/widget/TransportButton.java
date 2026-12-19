package dev.musiclink.client.widget;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/**
 * A transport button drawn with rectangles: previous / play / pause / next.
 */
public final class TransportButton extends AbstractWidget {

    public enum Icon {
        PREVIOUS, PLAY, PAUSE, NEXT
    }

    private final Supplier<Icon> icon;
    private final Runnable action;

    public TransportButton(int x, int y, int width, int height, Supplier<Icon> icon, Runnable action) {
        super(x, y, width, height, Component.empty());
        this.icon = icon;
        this.action = action;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        boolean hovered = isHoveredOrFocused() && this.active;
        int background = hovered ? 0x3DFFFFFF : 0x1FFFFFFF;
        graphics.fill(getX(), getY(), getX() + this.width, getY() + this.height, background);
        graphics.fill(getX(), getY(), getX() + this.width, getY() + 1, 0x33FFFFFF);

        int centerX = getX() + this.width / 2;
        int centerY = getY() + this.height / 2;
        int color = this.active ? (hovered ? 0xFFFFFFFF : 0xFFE7E7F2) : 0xFF5A5E70;
        switch (this.icon.get()) {
            case PLAY -> triangle(graphics, centerX - 4, centerY, 9, 11, true, color);
            case PAUSE -> {
                graphics.fill(centerX - 5, centerY - 5, centerX - 2, centerY + 5, color);
                graphics.fill(centerX + 2, centerY - 5, centerX + 5, centerY + 5, color);
            }
            case PREVIOUS -> {
                graphics.fill(centerX - 6, centerY - 5, centerX - 4, centerY + 5, color);
                triangle(graphics, centerX - 3, centerY, 8, 10, false, color);
            }
            case NEXT -> {
                triangle(graphics, centerX - 5, centerY, 8, 10, true, color);
                graphics.fill(centerX + 3, centerY - 5, centerX + 5, centerY + 5, color);
            }
            default -> {
                // nothing to draw
            }
        }
    }

    /** Column-by-column triangle; {@code right} points the apex to the right. */
    private static void triangle(GuiGraphicsExtractor graphics, int x, int centerY, int width, int height,
                                 boolean right, int color) {
        for (int column = 0; column < width; column++) {
            double t = right ? 1.0 - column / (double) width : column / (double) width;
            int half = (int) Math.round(height / 2.0 * t);
            if (half <= 0) {
                continue;
            }
            graphics.fill(x + column, centerY - half, x + column + 1, centerY + half, color);
        }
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
