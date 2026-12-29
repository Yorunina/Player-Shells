package com.ultramega.playershells.gui;

import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.blockentities.ShellForgeBlockEntity.ShellStates;
import com.ultramega.playershells.container.ShellForgeContainerMenu;
import com.ultramega.playershells.gui.widgets.ProgressBarWidget;
import com.ultramega.playershells.gui.widgets.ShellButton;
import com.ultramega.playershells.network.ModNetworking;
import com.ultramega.playershells.packet.c2s.ShellButtonPressedPacket;
import com.ultramega.playershells.registry.ModSoundEvents;
import com.ultramega.playershells.utils.SoundHandler;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.Level;

import static com.ultramega.playershells.PlayerShells.MODID;

public class ShellForgeScreen extends AbstractContainerScreen<ShellForgeContainerMenu> {
    private static final ResourceLocation BACKGROUND = new ResourceLocation(MODID, "textures/gui/shell_forge.png");
    private static final ResourceLocation SLOT_SPRITE = new ResourceLocation(MODID, "textures/gui/slot.png");
    private static final float STATUS_TEXT_SCALE = 0.5F;

    @Nullable
    private ShellButton shellButton;
    @Nullable
    private ProgressBarWidget progressBar;

    @Nullable
    private Component randomStatusSubText;
    @Nullable
    private ShellStates lastShellState;

    public ShellForgeScreen(final ShellForgeContainerMenu menu, final Inventory playerInventory, final Component title) {
        super(menu, playerInventory, title);
        this.randomStatusSubText = this.getRandomStatusSubText();
    }

    @Override
    protected void init() {
        super.init();

        this.shellButton = new ShellButton(this.leftPos + (this.imageWidth - 80) / 2, this.topPos + 55, 80, 16, (button) -> {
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

        this.progressBar = new ProgressBarWidget(this.leftPos + (this.imageWidth - 80) / 2, this.topPos + 25, 80, 16, this.getMenu().getBlockEntity(),
            () -> this.getMenu().getBlockEntity().getShellPercentage());
        this.addRenderableWidget(this.progressBar);

        this.containerTick();
    }

    @Override
    protected void containerTick() {
        if (this.shellButton != null) {
            this.shellButton.tick();
        }
        if (this.progressBar != null) {
            this.progressBar.tick();
        }
        // Check if shell state has updated
        if (this.lastShellState != this.getMenu().getBlockEntity().getShellState()) {
            this.randomStatusSubText = this.getRandomStatusSubText();
        }
        this.lastShellState = this.getMenu().getBlockEntity().getShellState();
    }

    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(final GuiGraphics graphics, final float partialTicks, final int mouseX, final int mouseY) {
        super.renderBackground(graphics);
        graphics.blit(BACKGROUND, this.leftPos, this.topPos, 0, 0, this.getXSize(), this.getYSize());
        if (this.getMenu().getBlockEntity().getShellState() == ShellStates.CREATE) {
            graphics.blit(SLOT_SPRITE, this.leftPos + 79, this.topPos + 16, 0, 0, 18, 18, 18, 18);
            final Component hint = Component.translatable("gui.playershells.shell_forge.flesh_cost",
                this.menu.getSlot(0).getItem().getCount(), ShellForgeBlockEntity.FLESH_COST);
            graphics.drawString(this.font, hint, this.leftPos + (this.imageWidth - this.font.width(hint)) / 2, this.topPos + 39,
                this.menu.getBlockEntity().canCreateShell() ? 0x205C36 : 0x404040, false);
        }

        final PoseStack poseStack = graphics.pose();

        if (this.getMenu().getBlockEntity().getShellState() != ShellStates.CREATE) {
            if (this.randomStatusSubText != null) {
                final Component status = Component.translatable("gui.playershells.shell_forge.status", this.randomStatusSubText);
                final int x = (int) (this.leftPos + (this.imageWidth - this.font.width(status.getString()) * STATUS_TEXT_SCALE) / 2);
                final int y = this.topPos + 47;

                poseStack.pushPose();
                poseStack.translate(x, y, 0);
                poseStack.scale(STATUS_TEXT_SCALE, STATUS_TEXT_SCALE, STATUS_TEXT_SCALE);
                graphics.drawString(this.font, status.getString(), 0, 0, 0xFFFFFFFF);
                poseStack.popPose();
            }
        }
    }

    @Override
    protected void renderTooltip(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        super.renderTooltip(graphics, mouseX, mouseY);
    }

    @Nullable
    private Component getRandomStatusSubText() {
        final Level level = this.getMenu().getBlockEntity().getLevel();
        if (level == null) {
            return null;
        }
        final RandomSource random = level.random;

        // 70% chance to show the main/correct status
        final boolean useMainText = random.nextDouble() < 0.7;
        return switch (this.getMenu().getBlockEntity().getShellState()) {
            case CREATE -> null;
            case CREATING -> useMainText
                ? Component.translatable("gui.playershells.shell_forge.status.creating")
                : Component.translatable("gui.playershells.shell_forge.status.creating_" + random.nextInt(0, 5));
            case EXTERMINATE -> useMainText
                ? Component.translatable("gui.playershells.shell_forge.status.alive")
                : Component.translatable("gui.playershells.shell_forge.status.alive_" + random.nextInt(0, 7));
            case EXTERMINATING -> useMainText
                ? Component.translatable("gui.playershells.shell_forge.status.exterminating")
                : Component.translatable("gui.playershells.shell_forge.status.exterminating_" + random.nextInt(0, 2));
            case DECAYING -> useMainText
                ? Component.translatable("gui.playershells.shell_forge.status.decaying")
                : Component.translatable("gui.playershells.shell_forge.status.decaying_" + random.nextInt(0, 3));
        };
    }
}