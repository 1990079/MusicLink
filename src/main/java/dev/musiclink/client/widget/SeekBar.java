package dev.musiclink.client.widget;

import dev.musiclink.client.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * Click-and-drag playback progress bar. The bar always follows the bridge snapshot; while the mouse
 * is held down it previews the target position and only seeks once the button is released.
 */
public final class SeekBar extends AbstractWidget {

    private final DoubleSupplier durationSupplier;
    private final DoubleSupplier positionSupplier;
    private final DoubleConsumer onSeek;

    private boolean dragging;
    private double dragFraction;

    public SeekBar(int x, int y, int width, int height, DoubleSupplier durationSupplier,
                   DoubleSupplier positionSupplier, DoubleConsumer onSeek) {
        super(x, y, width, height, Component.empty());
        this.durationSupplier = durationSupplier;
        this.positionSupplier = positionSupplier;
        this.onSeek = onSeek;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        double duration = this.durationSupplier.getAsDouble();
        double position = this.dragging ? this.dragFraction * duration : this.positionSupplier.getAsDouble();
        double fraction = duration > 0 ? Math.max(0, Math.min(1, position / duration)) : 0;

        boolean hovered = isHoveredOrFocused() && this.active;
        int trackY = getY() + this.height / 2 - 2;
        int trackHeight = 4;

        graphics.fill(getX(), trackY, getX() + this.width, trackY + trackHeight,
                hovered ? 0x66FFFFFF : 0x40FFFFFF);
        int filled = (int) Math.round(this.width * fraction);
        if (filled > 0) {
            graphics.fill(getX(), trackY, getX() + filled, trackY + trackHeight, Ui.ACCENT);
        }
        int knob = getX() + filled;
        graphics.fill(knob - 2, trackY - 4, knob + 3, trackY + trackHeight + 4,
                hovered ? 0xFFFFFFFF : 0xFFD9D9E6);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (!this.active) {
            return;
        }
        this.dragging = true;
        updateFraction(event.x());
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dragX, double dragY) {
        if (this.dragging) {
            updateFraction(event.x());
        }
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        if (!this.dragging) {
            return;
        }
        this.dragging = false;
        double duration = this.durationSupplier.getAsDouble();
        if (duration > 0) {
            this.onSeek.accept(this.dragFraction * duration);
        }
    }

    private void updateFraction(double mouseX) {
        double fraction = (mouseX - getX()) / (double) Math.max(1, this.width);
        this.dragFraction = Math.max(0, Math.min(1, fraction));
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
