package com.ultramega.playershells.gui.widgets;

import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.blockentities.ShellForgeBlockEntity.ShellStates;

import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import static com.ultramega.playershells.PlayerShells.MODID;

public class ShellButton extends Button {
    private static final ResourceLocation BUTTONS = new ResourceLocation(MODID, "textures/gui/shell_forge.png");
    private final ShellForgeBlockEntity shellForge;

    public ShellButton(final int x, final int y, final int width, final int height, final OnPress onPress, final ShellForgeBlockEntity shellForge) {
        super(x, y, width, height, Component.empty(), onPress, Button.DEFAULT_NARRATION);
        this.shellForge = shellForge;
        this.tick();
    }

    @Override
    protected void renderWidget(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        final boolean destroy = this.shellForge.getShellState() == ShellStates.EXTERMINATE;
        final int row = !this.active ? 0 : destroy ? 2 : 1;
        graphics.blit(BUTTONS, this.getX(), this.getY(), 0, 196 + row * 18, this.width, this.height);
        if (this.active && this.isHoveredOrFocused()) {
            graphics.renderOutline(this.getX(), this.getY(), this.width, this.height, 0xFFF4E9CE);
        }
        super.renderString(graphics, Minecraft.getInstance().font, this.active ? 0xFFFFFF : 0xB5B2AD);
    }

    public void tick() {
        final ShellStates state = this.shellForge.getShellState();
        this.active = state == ShellStates.CREATE ? this.shellForge.canCreateShell() : state == ShellStates.EXTERMINATE;
        this.setMessage(Component.translatable("gui.playershells.shell_forge." + state.name().toLowerCase(Locale.ROOT)));
    }
}
