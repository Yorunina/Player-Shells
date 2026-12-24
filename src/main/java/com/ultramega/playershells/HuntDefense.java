package com.ultramega.playershells;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;

final class HuntDefense {
    private static final int CHARGE = 40;
    private static final int SEGMENTS = 20;
    private static final double RADIUS = 2.75;
    private record Unit(LivingEntity mob, int core, boolean shell, boolean link) {}
    private final List<Unit> units = new ArrayList<>();
    private final String id;
    private int wave, side, remaining, progress, age;
    private boolean broken;

    HuntDefense(String id) {
        this.id = id;
    }

    void add(LivingEntity mob, int number, int pad, int health, int armor, boolean link) {
        if (number < wave || number < 1) return;
        if (number > wave) {
            units.clear();
            wave = number;
            remaining = Math.abs(pad);
            side = pad == 2 ? -1 : Integer.signum(pad);
            age = progress = 0;
            broken = false;
        }
        for (final Unit unit : units) if (unit.mob == mob) return;
        units.add(new Unit(mob, health, armor > 0, link));
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health + armor);
        mob.setHealth(mob.getMaxHealth());
        if (link) mob.setGlowingTag(true);
    }

    void discard() {
        for (final Unit unit : units) if (unit.mob.isAlive()) unit.mob.discard();
        units.clear();
    }

    void tick(ServerPlayer owner, BlockPos base) {
        if (broken || units.isEmpty()) return;
        age++;
        boolean shell = false;
        boolean linked = false;
        for (final Unit unit : units) {
            if (!unit.mob.isAlive()) continue;
            if (unit.link) linked = true;
            if (unit.shell) shell = true;
        }
        if (!shell) return;
        if (linked && "ribcage:hunt_feast".equals(id) && age % 100 == 0) {
            for (final Unit unit : units) {
                if (unit.link || !unit.mob.isAlive()) continue;
                unit.mob.heal(unit.mob.getMaxHealth() * 0.2f);
                owner.serverLevel().sendParticles(ParticleTypes.HEART, unit.mob.getX(), unit.mob.getEyeY(), unit.mob.getZ(), 2, 0.2, 0.2, 0.2, 0);
            }
        }
        if (remaining > 0 && (!linked || !"ribcage:hunt_rose".equals(id))) charge(owner, base);
        if (!linked && remaining == 0) {
            broken = true;
            for (final Unit unit : units) {
                final LivingEntity mob = unit.mob;
                if (!unit.shell || !mob.isAlive()) continue;
                float hp = mob.getHealth(), fraction = hp / mob.getMaxHealth();
                mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(unit.core);
                mob.setHealth(Math.min(hp, Math.max(1, fraction * mob.getMaxHealth())));
                mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1));
                owner.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, mob.getX(), mob.getY() + 1, mob.getZ(), 14, 0.4, 0.5, 0.4, 0.12);
            }
            owner.playNotifySound(SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.5f, 1.3f);
            return;
        }
        if ("ribcage:hunt_factory".equals(id) && age % 120 == 0) {
            for (final Unit unit : units) if (unit.shell && unit.mob.isAlive()) unit.mob.heal(unit.mob.getMaxHealth() * 0.03f);
        }
    }

    private void charge(ServerPlayer owner, BlockPos base) {
        final boolean rotary = "ribcage:hunt_dynamo".equals(id);
        final double angle = rotary ? age * Math.PI / 140 : Math.PI / 2;
        final double x = base.getX() + 8.5 + (rotary ? side * 5 * Math.cos(angle) : 0);
        final double z = base.getZ() + 0.5 + side * 5 * Math.sin(angle), y = base.getY();
        final double dx = owner.getX() - x, dz = owner.getZ() - z;
        if (dx * dx + dz * dz <= RADIUS * RADIUS && Math.abs(owner.getY() - y) <= 1.5) {
            if (++progress == CHARGE) {
                progress = 0;
                side = -side;
                remaining--;
                owner.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.25f);
                return;
            }
        }
        if (age == 1 || age % 5 == 0) {
            final SimpleParticleType light = "ribcage:hunt_factory".equals(id) ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME;
            int lit = progress * SEGMENTS / CHARGE;
            for (int i = 0; i < SEGMENTS; i++) {
                double a = i * 2 * Math.PI / SEGMENTS;
                final SimpleParticleType particle = i < lit ? ParticleTypes.END_ROD : light;
                owner.serverLevel().sendParticles(particle, x + RADIUS * Math.sin(a), y + 0.17, z - RADIUS * Math.cos(a), 1, 0, 0, 0, 0);
            }
            if (progress == 0) owner.serverLevel().sendParticles(light, x, y + 0.6, z, 2, 0.1, 0.4, 0.1, 0.01);
        }
    }
}
