package com.ultramega.playershells.gui;

import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.blockentities.ShellForgeBlockEntity.ShellStates;
import com.ultramega.playershells.container.ShellForgeContainerMenu;
import com.ultramega.playershells.gui.widgets.ShellButton;
import com.ultramega.playershells.network.ModNetworking;
import com.ultramega.playershells.packet.c2s.ShellButtonPressedPacket;
import com.ultramega.playershells.registry.ModSoundEvents;
import com.ultramega.playershells.utils.SoundHandler;

import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import static com.ultramega.playershells.PlayerShells.MODID;

public class ShellForgeScreen extends AbstractContainerScreen<ShellForgeContainerMenu> {
    private static final ResourceLocation BACKGROUND = new ResourceLocation(MODID, "textures/gui/shell_forge.png");
    private final ItemStack flesh = new ItemStack(ShellForgeBlockEntity.livingFlesh());
    @Nullable
    private ShellButton shellButton;

    public ShellForgeScreen(final ShellForgeContainerMenu menu, final Inventory playerInventory, final Component title) {
        super(menu, playerInventory, title);
    }

    @Override
    protected void init() {
        super.init();

        this.shellButton = new ShellButton(this.leftPos + 14, this.topPos + 54, 80, 18, (button) -> {
            if (this.menu.getBlockEntity().getShellState() == ShellStates.CREATE) {
                if (this.minecraft.gameMode != null) {
                    this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, ShellForgeContainerMenu.CREATE_FROM_FLESH);
                }
                return;
            }
            if (this.getMenu().getBlockEntity().getShellState() == ShellStates.EXTERMINATE && this.getMenu().getBlockEntity().getLevel() != null) {
                SoundHandler.startBlockSound(ModSoundEvents.FLAMETHROWER.get(), SoundSource.BLOCKS, 1.5F, 1.0F,
                    this.getMenu().getBlockEntity().getLevel().random, this.getMenu().getBlockEntity().getBlockPos());
            }

            ModNetworking.sendToServer(new ShellButtonPressedPacket(this.getMenu().getBlockEntity().getBlockPos()));
        }, this.getMenu().getBlockEntity());
        this.addRenderableWidget(this.shellButton);

        this.containerTick();
    }

    @Override
    protected void containerTick() {
        if (this.shellButton != null) this.shellButton.tick();
    }

    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        graphics.drawString(this.font, this.title, 54 - this.font.width(this.title) / 2, 10, 0xF1DCB4, false);
    }

    @Override
    protected void renderBg(final GuiGraphics graphics, final float partialTicks, final int mouseX, final int mouseY) {
        super.renderBackground(graphics);
        final int x = this.leftPos;
        final int y = this.topPos;
        graphics.blit(BACKGROUND, x, y, 0, 0, this.imageWidth, this.imageHeight);
        final ShellStates state = this.menu.getBlockEntity().getShellState();
        if (state == ShellStates.CREATE) {
            final Slot input = this.menu.getSlot(0);
            final Slot core = this.menu.getSlot(1);
            graphics.blit(BACKGROUND, x + 12, y + 21, 0, 166, 82, 30);
            if (!input.hasItem()) {
                graphics.renderItem(this.flesh, x + input.x, y + input.y);
                graphics.fill(x + input.x, y + input.y, x + input.x + 16, y + input.y + 16, 180, 0x85232223);
            }
            if (!core.hasItem()) graphics.blit(BACKGROUND, x + core.x, y + core.y, 82, 166, 16, 16);
            final boolean ready = this.menu.getBlockEntity().canCreateShell();
            if (ready) {
                graphics.blit(BACKGROUND, x + 41, y + 29, 110, 166, 10, 8);
            } else {
                graphics.drawString(this.font, "×" + ShellForgeBlockEntity.FLESH_COST, x + 41, y + 29, 0xFFAC99, false);
            }
            if (core.hasItem()) graphics.blit(BACKGROUND, x + 129, y + 31, 98, 166, 12, 12);
            for (int i = 0; i < Math.min(input.getItem().getCount(), ShellForgeBlockEntity.FLESH_COST); i++) {
                graphics.fill(x + 16 + i * 3, y + 46, x + 18 + i * 3, y + 48, ready ? 0xFF94DCA7 : 0xFFEF9077);
            }
        } else {
            final int progress = this.menu.getBlockEntity().getShellPercentage();
            final boolean loss = state == ShellStates.EXTERMINATING || state == ShellStates.DECAYING;
            graphics.drawCenteredString(this.font, progress + "%", x + 54, y + 26, 0xEEE7D9);
            graphics.fill(x + 14, y + 39, x + 94, y + 46, 0xFF141517);
            graphics.fill(x + 15, y + 40, x + 15 + progress * 78 / 100, y + 45, loss ? 0xFFD86151 : 0xFF65C7B0);
        }
    }

    @Override
    protected void renderTooltip(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        super.renderTooltip(graphics, mouseX, mouseY);
        if (!this.menu.getCarried().isEmpty() || this.menu.getBlockEntity().getShellState() != ShellStates.CREATE) return;
        final Slot input = this.menu.getSlot(0);
        final Slot core = this.menu.getSlot(1);
        if (!input.hasItem() && this.isHovering(input.x, input.y, 16, 16, mouseX, mouseY)) {
            graphics.renderTooltip(this.font, this.flesh.getHoverName(), mouseX, mouseY);
        } else if (!core.hasItem() && this.isHovering(core.x, core.y, 16, 16, mouseX, mouseY)) {
            graphics.renderTooltip(this.font, Component.translatable("gui.playershells.shell_forge.core"), mouseX, mouseY);
        } else if (this.isHovering(110, 7, 50, 67, mouseX, mouseY) || this.isHovering(14, 54, 80, 18, mouseX, mouseY)) {
            graphics.renderComponentTooltip(this.font, List.of(
                Component.translatable(core.hasItem() ? "gui.playershells.shell_forge.innate" : "gui.playershells.shell_forge.standard"),
                Component.translatable(core.hasItem() ? "gui.playershells.shell_forge.chest_loss" : "gui.playershells.shell_forge.loss")
                    .withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        }
    }
}
