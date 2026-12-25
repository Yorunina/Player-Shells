package com.ultramega.playershells.events;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ultramega.playershells.PlayerShells;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.registries.ForgeRegistries;

@EventBusSubscriber(modid = PlayerShells.MODID, value = Dist.CLIENT)
public final class AltarMist {
    private static final ResourceLocation HUNT = new ResourceLocation("kubejs", "rogue_hunt");
    private static final ResourceLocation ALTAR = new ResourceLocation("kubejs", "hunt_altar");
    private static final ResourceLocation GATE = new ResourceLocation("gateways", "normal_gateway");
    private static final RenderType LIGHT = RenderType.entityTranslucentEmissive(new ResourceLocation(PlayerShells.MODID, "textures/altar_mist.png"));
    private static final Map<BlockPos, AltarMist> altars = new HashMap<>();
    private static final int JADE = 0x258d86, MINT = 0x80ead0;
    private final BlockPos pos;
    private final AABB bowl;
    private int charge, awaitingGate, launch = -1;
    private Vec3 target;

    private AltarMist(BlockPos pos) {
        this.pos = pos;
        bowl = AABB.ofSize(Vec3.atBottomCenterOf(pos).add(0, 1.29, 0), .14, .18, .14);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) altars.clear();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.getCameraEntity() == null || !level.dimension().location().equals(HUNT) || mc.isPaused()) return;
        var camera = mc.getCameraEntity();
        var altar = ForgeRegistries.BLOCKS.getValue(ALTAR);
        if (altar == null || altar == net.minecraft.world.level.block.Blocks.AIR) return;
        if (level.getGameTime() % 10 == 0) {
            var center = camera.chunkPosition();
            for (int x = center.x-2; x <= center.x+2; ++x) {
                for (int z = center.z-2; z <= center.z+2; ++z) {
                    var chunk = level.getChunkSource().getChunkNow(x,z);
                    if (chunk == null) continue;
                    var layer = chunk.getSection(chunk.getSectionIndex(64));
                    if (!layer.maybeHas(s -> s.is(altar))) continue;
                    for (int i = 0; i < 256; ++i) {
                        if (layer.getBlockState(i & 15, 0, i >> 4).is(altar)) {
                            BlockPos point = new BlockPos((x<<4)+(i&15), 64, (z<<4)+(i>>4));
                            altars.computeIfAbsent(point, AltarMist::new);
                        }
                    }
                }
            }
        }
        altars.keySet().removeIf(p -> !p.closerToCenterThan(camera.position(), 48) || !level.hasChunkAt(p) || !level.getBlockState(p).is(altar));
        for (var effect : altars.values()) effect.advance(level);
    }

    private void advance(ClientLevel level) {
        if (launch >= 0 && ++launch > 22) launch = -1;
        if (!level.getEntitiesOfClass(Display.ItemDisplay.class, bowl).isEmpty()) {
            charge = Math.min(24, charge+1);
            launch = -1;
            awaitingGate = 4;
            return;
        }
        charge = 0;
        if (awaitingGate > 0) {
            --awaitingGate;
            var point = Vec3.atBottomCenterOf(pos.east(8));
            var gates = level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, AABB.ofSize(point.add(0,.3,0), .5, 1, .5),
                e -> e.tickCount < 5 && e.position().distanceToSqr(point) < .05 && GATE.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType())));
            if (!gates.isEmpty()) {
                launch = 0;
                awaitingGate = 0;
                target = gates.get(0).position().subtract(Vec3.atBottomCenterOf(pos)).add(0, 1.65, 0);
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || altars.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(HUNT)) return;
        var camera = event.getCamera().getPosition();
        var stack = event.getPoseStack();
        var source = mc.renderBuffers().bufferSource();
        float dt = event.getPartialTick();
        float time = mc.level.getGameTime() % 24000 + dt;
        for (var e : altars.values()) {
            if (!mc.level.isEmptyBlock(e.pos.above())) continue;
            var origin = Vec3.atBottomCenterOf(e.pos);
            float distance = (float) origin.distanceTo(camera);
            if (distance > 36) continue;
            stack.pushPose();
            stack.translate(origin.x-camera.x, origin.y-camera.y, origin.z-camera.z);
            var brush = new Brush(source.getBuffer(LIGHT), stack.last());
            e.draw(brush, time, dt, distance, camera.subtract(origin));
            stack.popPose();
        }
        source.endBatch(LIGHT);
    }

    private void draw(Brush b, float time, float dt, float dist, Vec3 eye) {
        float age = charge == 0 ? 0 : charge-1+dt;
        float release = launch < 0 ? -1 : launch+dt;
        float idle = release < 0 ? 1 : BasinLight.ease((release-5)/14);
        float power = BasinLight.charge(age);
        float pulse = .5f+.5f*Mth.sin(time*Mth.TWO_PI/80);
        float h = BasinLight.height(time,power);
        float rate = BasinLight.ease((36-dist)/10) * idle;
        float r = BasinLight.radius(age);
        float alpha = (.39f + .30f*pulse + .94f*power)*rate;
        int n = dist < 9 ? 20 : 8;
        b.floor(0,.879f,0,r,2,MINT,(.25f+.15f*pulse+.4f*power)*rate);
        for (int i=0; i<n; ++i) {
            float v = (i+.5f)/n;
            float d = .008f*Mth.sin(v*4+time*.11f);
            float a = alpha*(1-v)*(1-v)*6.2f/n;
            b.floor(d,.881f+h*v,0,r*(1-.13f*v),0,v<.23f ? JADE : MINT,a);
        }
        if (dist < 12) {
            for (int k=0; k<3; k++) {
                float f = (time/38+k/3f)%1;
                b.floor(0,.884f+h*f,0,r*(.98f-.22f*f),2,MINT,alpha*.22f*Mth.sin(f*Mth.PI));
            }
            for (int j=0; j<12; j++) {
                float f=(time/(26+j%3*6)+j*.38197f)%1;
                float t = time*.047f+j*2.39996f;
                float w = r*(.57f+.28f*Mth.sin(t*2))*(1-.26f*f);
                float x=w*Mth.cos(t), z=w*Mth.sin(t);
                float y=.884f+f*h*(1.38f+.38f*power);
                float shine=Mth.sin(f*Mth.PI)*rate*(j%4==0 ? .72f : power*.9f);
                b.star(x,y,z,.008f+.015f*power,shine,eye);
            }
        }
        if (age>17) b.halo(0,1.09f,0,.29f,BasinLight.ease((age-17)/6)*.6f,eye);
        if (release >= 0) trail(b,release,eye);
    }

    private void trail(Brush b, float t, Vec3 eye) {
        float fade=1-BasinLight.ease((t-13)/9);
        float x=(float)target.x, y=(float)target.y, z=(float)target.z;
        for (int i=0;i<56;i++) {
            float back=i/55f;
            float at=t-back*7;
            if (at<0 || at>14) continue;
            float u=BasinLight.flight(at);
            float ht=1.12f+(y-1.12f)*u+1.1f*Mth.sin(u*Mth.PI);
            float k=(1-back)*fade;
            float dy=.088f*Mth.sin(u*18), dz=.11f*Mth.cos(u*18);
            b.halo(x*u,ht,z*u,.18f+.13f*k,.30f*k,eye);
            b.halo(x*u,ht,z*u,.056f+.041f*k,.96f*k,eye);
            if (i%3==0) b.star(x*u,ht+dy,z*u+dz,.055f,k,eye);
        }
        if (t<14) {
            float u=BasinLight.flight(t), ht=1.12f+(y-1.12f)*u+1.1f*Mth.sin(u*Mth.PI);
            b.star(x*u,ht,z*u,.22f,1,eye);
        } else b.halo(x,y,z,.38f+(t-14)*.117f,fade*.84f,eye);
    }

    private record Brush(VertexConsumer sink, PoseStack.Pose mat) {
        void vertex(float x,float y,float z,float u,float v,int rgb,float a) {
            sink.vertex(mat.pose(),x,y,z).color(rgb>>16&255,rgb>>8&255,rgb&255,Mth.clamp(Math.round(a*255),0,255))
                .uv(u,v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(mat.normal(),0,1,0).endVertex();
        }

        void floor(float x,float y,float z,float r,int tile,int rgb,float a) {
            float u=tile*.25f;
            vertex(x-r,y,z-r,u,0,rgb,a); vertex(x-r,y,z+r,u,1,rgb,a);
            vertex(x+r,y,z+r,u+.25f,1,rgb,a); vertex(x+r,y,z-r,u+.25f,0,rgb,a);
        }

        void star(float x,float y,float z,float r,float a,Vec3 eye) {
            halo(x,y,z,r*2.5f,a*.55f,eye);
            sprite(x,y,z,r,3,a,eye);
        }

        void halo(float x,float y,float z,float r,float a,Vec3 eye) {
            sprite(x,y,z,r,1,a,eye);
        }

        void sprite(float x,float y,float z,float r,int tile,float a,Vec3 eye) {
            if (a<.005f) return;
            float u=tile*.25f;
            float dx=(float)(eye.x-x), dz=(float)(eye.z-z);
            float scale=r/Math.max(.001f,Mth.sqrt(dx*dx+dz*dz));
            float i=dz*scale,k=-dx*scale;
            vertex(x-i,y+r,z-k,u,0,MINT,a);vertex(x-i,y-r,z-k,u,1,MINT,a);
            vertex(x+i,y-r,z+k,u+.25f,1,MINT,a);vertex(x+i,y+r,z+k,u+.25f,0,MINT,a);
        }
    }
}
