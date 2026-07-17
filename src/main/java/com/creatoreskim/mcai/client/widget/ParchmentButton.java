package com.creatoreskim.mcai.client.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public class ParchmentButton extends Button {

    private final boolean ribbon;
    private boolean selected;

    public ParchmentButton(int x, int y, int width, int height, Component message,
                           OnPress onPress, boolean ribbon) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.ribbon = ribbon;
    }

    public static ParchmentButton parchment(int x, int y, int width, int height,
                                            Component message, OnPress onPress) {
        return new ParchmentButton(x, y, width, height, message, onPress, false);
    }

    public static ParchmentButton ribbon(int x, int y, int width, int height,
                                         Component message, OnPress onPress) {
        return new ParchmentButton(x, y, width, height, message, onPress, true);
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;

        int background;
        int border;
        int textColor;
        boolean textShadow;

        if (ribbon) {
            background = selected ? 0xFF6E36B4 : isHoveredOrFocused() ? 0xFF5B2D96 : 0xFF473068;
            border = selected ? 0xFF9B6BE0 : 0xFF2C1B45;
            textColor = 0xFFFFFFFF;
            textShadow = true;
        } else {
            background = !active ? 0xFFCDBE99
                    : selected ? 0xFFFAF2D4
                    : isHoveredOrFocused() ? 0xFFF9F0D8 : 0xFFEBDDB6;
            border = selected ? 0xFFC9A227 : 0xFF6B4A2F;
            textColor = active ? 0xFF3F2A18 : 0xFF80714F;
            textShadow = false;
        }

        graphics.fill(getX(), getY(), getX() + width, getY() + height, border);
        graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, background);

        int highlight = ribbon ? 0x30FFFFFF : 0x60FFFFFF;
        graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + 2, highlight);

        int textX = getX() + (width - font.width(getMessage())) / 2;
        int textY = getY() + (height - 8) / 2;
        graphics.drawString(font, getMessage(), textX, textY, textColor, textShadow);
    }
}
