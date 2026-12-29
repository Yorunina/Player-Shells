package com.ultramega.playershells.gui;

import com.ultramega.playershells.blockentities.renderer.ShellForgeBlockEntityRenderer.ShaderForcingBuffer;
import com.ultramega.playershells.entities.ShellEntity;
import com.ultramega.playershells.registry.ModRenderTypes;
import com.ultramega.playershells.utils.MathUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.mojang.math.Transformation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.apache.commons.lang3.ArrayUtils;
import org.joml.Quaternionf;

import static com.ultramega.playershells.utils.MathUtils.packRGB8;

/**
 * This is heavily inspired by <a href="https://github.com/MatyrobbrtMods/KeyBindBundles/blob/main/src/main/java/com/matyrobbrt/keybindbundles/render/RadialMenuRenderer.java">KeybindBundles</a>
 */
public abstract class RadialMenuRenderer<T> {
    public static final float INNER = 40;
    public static final float OUTER = 100;
    public static final float MIDDLE_DISTANCE = (INNER + OUTER) / 2F;

    private static final float DRAWS = 300;

    protected int lastIndexUnderMouse = -1;

    private int[] hoverGrows = new int[0];
    private long lastUpdate = System.currentTimeMillis();

    public abstract List<T> getEntries();

    public abstract Component getTitle(T entry);

    @Nullable
    public abstract ShellEntity getPlayerShell(T entry);

    public abstract int getPlayerShellCreationProgress(T entry);

    public void render(final GuiGraphics graphics) {
        final List<T> entries = this.getEntries();
        if (entries.isEmpty()) {
            return;
        }

        final Minecraft mc = Minecraft.getInstance();
        final PoseStack poseStack = graphics.pose();

        mc.mouseHandler.releaseMouse();

        if (this.hoverGrows.length < entries.size()) {
            this.hoverGrows = ArrayUtils.addAll(this.hoverGrows, IntStream.range(0, entries.size() - this.hoverGrows.length)
                .map(i -> 0).toArray());
        }

        final int count = entries.size();
        final float angleSize = 360F / count;

        final int indexUnderMouse = this.getElementUnderMouse();
        if (!mc.isPaused() && !(mc.screen instanceof ChatScreen)) {
            this.lastIndexUnderMouse = indexUnderMouse;
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        final float centerX = graphics.guiWidth() / 2f;
        final float centerY = graphics.guiHeight() / 2f;
        poseStack.pushPose();
        poseStack.translate(centerX, centerY, 0f);

        for (int i = 0; i < entries.size(); i++) {
            final boolean highlight = this.lastIndexUnderMouse == i;
            final float startAngle = -90F + 360F * (-0.5F + i) / count;
            final float edge = OUTER + this.hoverGrows[i] * 0.5F;
            final float gap = count > 1 ? 0.8F : 0;
            drawTorus(graphics, startAngle + gap, angleSize - gap * 2, INNER, edge,
                0.13f, highlight ? 0.28f : 0.13f, highlight ? 0.27f : 0.14f, highlight ? 0.91f : 0.79f);
            drawTorus(graphics, startAngle + gap, angleSize - gap * 2, edge, edge + 1.5F,
                highlight ? 0.51f : 0.69f, highlight ? 0.85f : 0.58f, highlight ? 0.76f : 0.42f, 0.95f);
        }

        if (!mc.mouseHandler.isMouseGrabbed()) {
            final long current = System.currentTimeMillis();
            if (current >= (this.lastUpdate + 1000 / 40)) {
                this.lastUpdate = current;
                for (int i = 0; i < entries.size(); i++) {
                    if (i == this.lastIndexUnderMouse) {
                        if (this.hoverGrows[i] < 10) {
                            this.hoverGrows[i]++;
                        }
                    } else if (this.hoverGrows[i] > 0) {
                        this.hoverGrows[i]--;
                    }
                }
            }
        }

        record PositionedText(float x, float y, Component text) {
        }

        final List<PositionedText> textToDraw = new ArrayList<>(entries.size());

        float position = 0;
        for (final T key : entries) {
            final float degrees = 270 + 360 * (position++ / count);
            final float angle = Mth.DEG_TO_RAD * degrees;
            final float x = Mth.cos(angle) * RadialMenuRenderer.MIDDLE_DISTANCE;
            final float y = Mth.sin(angle) * RadialMenuRenderer.MIDDLE_DISTANCE;

            final ShellEntity shellPlayer = this.getPlayerShell(key);
            if (shellPlayer != null) {
                shellPlayer.yBodyRotO = 0F;
                shellPlayer.yBodyRot = 0F;
                shellPlayer.setYRot(0F);
                shellPlayer.yHeadRotO = 0F;
                shellPlayer.yHeadRot = 0F;
                shellPlayer.setXRot(0f);

                final EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
                final MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

                final int shellCreationProgress = this.getPlayerShellCreationProgress(key);
                final ResourceLocation skinTexture = dispatcher.getRenderer(shellPlayer).getTextureLocation(shellPlayer);
                final RenderType renderType = ModRenderTypes.CREATE_SHADER_TYPE.apply(skinTexture, shellPlayer, shellCreationProgress, 20, packRGB8(54, 188, 184));
                final MultiBufferSource remappedBuffer = new ShaderForcingBuffer(bufferSource, renderType, shellCreationProgress != 100);
                final float scale = 20.0F;

                if (shellCreationProgress != 100) {
                    textToDraw.add(new PositionedText(x, y - 12, Component.literal(shellCreationProgress + "%")));
                }
                poseStack.pushPose();
                poseStack.translate(x, y + 12, 100F);
                poseStack.scale(scale, scale, scale);
                poseStack.mulPose(Axis.ZP.rotationDegrees(180F));
                poseStack.mulPose(Axis.YP.rotationDegrees(30f));

                final float yPos = new Transformation(poseStack.last().pose()).getTranslation().y;
                shellPlayer.setPos(0, -yPos + 2, 0);

                dispatcher.overrideCameraOrientation(new Quaternionf(0.0F, 0.0F, 0.0F, 1.0F));

                Lighting.setupForEntityInInventory();
                dispatcher.setRenderShadow(false);
                RenderSystem.runAsFancy(() -> {
                    dispatcher.render(
                        shellPlayer,
                        0.0D,
                        0.0D,
                        0.0D,
                        0.0F,
                        1.0F,
                        poseStack,
                        remappedBuffer,
                        LightTexture.FULL_BRIGHT
                    );
                });
                graphics.flush();
                dispatcher.setRenderShadow(true);
                Lighting.setupFor3DItems();
                poseStack.popPose();
            }
            textToDraw.add(new PositionedText(x, y + 12, this.getTitle(key)));
        }

        final Font font = mc.font;
        if (!textToDraw.isEmpty()) {
            for (final PositionedText toDraw : textToDraw) {
                poseStack.pushPose();
                poseStack.translate(toDraw.x, toDraw.y, 120F);
                poseStack.scale(0.8F, 0.8F, 0.8F);
                final Component text = toDraw.text;
                graphics.drawString(font, text.getVisualOrderText(), -font.width(text) / 2F, 8, 0xFFF6E6C8, true);
                poseStack.popPose();
            }
        }

        poseStack.popPose();

        RenderSystem.disableBlend();
    }

    public static MousePos getMousePos() {
        final Minecraft mc = Minecraft.getInstance();
        final MouseHandler mouse = mc.mouseHandler;
        final double mouseX = mouse.xpos() * (double) mc.getWindow().getGuiScaledWidth() / (double) mc.getWindow().getScreenWidth();
        final double mouseY = mouse.ypos() * (double) mc.getWindow().getGuiScaledHeight() / (double) mc.getWindow().getScreenHeight();
        return new MousePos(mouseX, mouseY);
    }

    public static MousePos getDiffFromCenter(final double mouseX, final double mouseY) {
        final Window window = Minecraft.getInstance().getWindow();
        final float centerX = window.getGuiScaledWidth() / 2f;
        final float centerY = window.getGuiScaledHeight() / 2f;

        final double xDiff = mouseX - centerX;
        final double yDiff = mouseY - centerY;
        return new MousePos(xDiff, yDiff);
    }

    public int getElementUnderMouse() {
        final MousePos mouse = getMousePos();
        final double mouseX = mouse.x;
        final double mouseY = mouse.y;
        final int count = this.getEntries().size();

        final MousePos diffFromCenter = getDiffFromCenter(mouseX, mouseY);
        final double distanceFromCenter = Mth.length(diffFromCenter.x(), diffFromCenter.y());
        if (distanceFromCenter > 30) {
            // draw mouse selection highlight
            final float angle = (float) (Mth.RAD_TO_DEG * Mth.atan2(diffFromCenter.y(), diffFromCenter.x()));
            final float modeSize = 180F / count;

            final float selectionAngle = MathUtils.wrapDegrees(angle + modeSize + 90F);
            return (int) (selectionAngle * (count / 360F));
        }
        return -1;
    }

    public void clearState() {
        this.hoverGrows = new int[0];
    }

    private static void drawTorus(final GuiGraphics graphics,
                                  final float startAngle,
                                  final float sizeAngle,
                                  final float inner,
                                  final float outer,
                                  final float red,
                                  final float green,
                                  final float blue,
                                  final float alpha) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        final BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        final var matrix4f = graphics.pose().last().pose();
        final float draws = DRAWS * (sizeAngle / 360F);
        for (int i = 0; i <= draws; i++) {
            final float degrees = startAngle + (i / DRAWS) * 360;
            final float angle = Mth.DEG_TO_RAD * degrees;
            final float cos = Mth.cos(angle);
            final float sin = Mth.sin(angle);
            buffer.vertex(matrix4f, outer * cos, outer * sin, 0)
                .color(red, green, blue, alpha)
                .endVertex();
            buffer.vertex(matrix4f, inner * cos, inner * sin, 0)
                .color(red, green, blue, alpha)
                .endVertex();
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    public record MousePos(double x, double y) {
    }
}
