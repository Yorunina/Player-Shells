package com.ultramega.playershells;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber
public final class HuntTrial {
    private static final Map<UUID, HuntTrial> active = new HashMap<>();
    private static final String MOB = "playershells.huntTrialMob";
    private static final int RIFT_SPAWN_RADIUS = 7, MEDIUM_GATE_WIDTH = 4;
    private static final double SPAWN_HALF_EXTENT = RIFT_SPAWN_RADIUS + MEDIUM_GATE_WIDTH / 2.0;
    private final String id, run;
    private final UUID attempt = UUID.randomUUID();
    private final ServerPlayer player;
    private final BlockPos station;
    private final ItemStack reward;
    private final HuntDefense defense;
    private Entity gate;
    private HuntOffering offering;
    private boolean started;

    private HuntTrial(ServerPlayer player, String id, BlockPos station, ItemStack reward) {
        this.player = player;
        this.id = id;
        this.defense = new HuntDefense(id);
        this.run = Hunt.currentRun(player);
        this.station = station;
        this.reward = reward.copy();
    }

    static boolean busy(ServerPlayer player) {
        return active.containsKey(player.getUUID());
    }

    static void abandon(ServerPlayer player) {
        final HuntTrial t = active.get(player.getUUID());
        if (t != null && t.player == player) t.abort();
    }

    private void abort() {
        if (!active.remove(player.getUUID(), this)) return;
        if (offering != null) offering.discard();
        defense.discard();
        if (gate != null && !gate.isRemoved()) gate.discard();
    }

    private boolean present() {
        return !player.isRemoved() && Hunt.isActive(player) && run.equals(Hunt.currentRun(player))
            && player.blockPosition().distSqr(station) <= 32 * 32;
    }

    private static HuntTrial reserve(ServerPlayer player, String id, BlockPos station, ItemStack reward) {
        for (final HuntTrial other : active.values()) if (other.station.equals(station)) return null;
        final HuntTrial trial = new HuntTrial(player, id, station, reward);
        return active.putIfAbsent(player.getUUID(), trial) == null ? trial : null;
    }

    public static boolean offer(ServerPlayer player, String id, BlockPos station, ItemStack fee, ItemStack reward,
                                Function<CompoundTag, Entity> spawn) {
        if (!Hunt.isActive(player) || busy(player) || player.blockPosition().distSqr(station) > 25
            || fee.isEmpty() || !player.getMainHandItem().is(fee.getItem()) || !player.level().isEmptyBlock(station.above())) return false;
        final HuntTrial trial = reserve(player, id, station, reward);
        if (trial == null) return false;
        boolean placed = false;
        try {
            trial.offering = new HuntOffering(player, station, spawn);
            placed = player.serverLevel().addFreshEntity(trial.offering);
            return placed;
        } finally {
            if (!placed) trial.abort();
        }
    }

    public static long nextGate(ItemStack necklace, boolean finalOnly) {
        return HuntField.tide(necklace).nextGate(finalOnly);
    }

    public static boolean encounter(ServerPlayer player, String id, ItemStack necklace, boolean finalOnly,
                                    Supplier<ItemStack> prize, BiFunction<CompoundTag, BlockPos, Entity> spawn) {
        if (!id.startsWith("ribcage:hunt_rift_") || necklace.isEmpty()) return false;
        final long node = nextGate(necklace, finalOnly);
        if (node == 0 || busy(player) || !Hunt.isActive(player)
            || HuntField.safe(player) || HuntField.nearGate(player)) return false;
        final ServerLevel level = player.serverLevel();
        final Direction facing = player.getDirection();
        for (int i = 0; i < 4; i++) {
            final Direction side = Direction.from2DDataValue(facing.get2DDataValue() + i);
            final BlockPos column = player.blockPosition().relative(side, 6);
            if (overlapsSafeZone(column.getX(), column.getZ()) || !level.isPositionEntityTicking(column)) continue;
            final BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            final AABB space = new AABB(pos).inflate(1, 0, 1).expandTowards(0, 3, 0);
            if (Math.abs(pos.getY() - player.getY()) > 2 || !level.getWorldBorder().isWithinBounds(pos)
                || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                || !level.noCollision(space) || level.containsAnyLiquid(space)) continue;
            final ItemStack reward = prize.get();
            if (reward.isEmpty()) return false;
            final HuntTrial trial = reserve(player, id, pos, reward);
            if (trial == null || !trial.start(data -> spawn.apply(data, pos))) return false;
            necklace.getOrCreateTagElement("HuntTide").putLong("delivered", node);
            return true;
        }
        return false;
    }

    private static boolean overlapsSafeZone(int x, int z) {
        // The gate is centered on the block (+0.5); open-field spawning adds another +0.5 on each axis.
        final double dx = Math.max(0, Math.abs(x + 1.0) - SPAWN_HALF_EXTENT);
        final double dz = Math.max(0, Math.abs(z + 1.0) - SPAWN_HALF_EXTENT);
        return HuntField.safe(dx, dz);
    }

    private boolean start(Function<CompoundTag, Entity> spawn) {
        final CompoundTag tag = new CompoundTag();
        tag.putUUID("attemptId", attempt);
        tag.putString("runId", run);
        Entity created = null;
        try {
            // The opened event and the gate carrying our attempt id must agree.
            created = spawn.apply(tag);
            if (created == null || created != gate || gate.isRemoved()
                || active.get(player.getUUID()) != this || !present()) return false;
            if (offering != null) {
                if (!offering.valid(player, station)) return false;
                offering.consume();
                offering = null;
            }
            started = true;
            return true;
        } finally {
            if (!started) {
                abort();
                if (created != null && !created.isRemoved()) created.discard();
            }
        }
    }

    private void advanceOffering() {
        if (!offering.valid(player, station)) {
            abort();
            return;
        }
        if (!offering.ready(player.serverLevel(), station)) return;
        try {
            if (start(offering.spawn)) return;
        } catch (RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().error("Could not open hunt trial {} at {}", id, station, ex);
        }
        player.sendSystemMessage(Component.translatable("hunt.kubejs.trial.interrupted"));
    }

    private static HuntTrial match(String id, UUID instance, UUID owner, Entity gate, CompoundTag data) {
        final HuntTrial t = active.get(owner);
        if (t == null || !t.id.equals(id) || !gate.getUUID().equals(instance) || gate.level() != t.player.level()
            || !data.hasUUID("attemptId") || !t.attempt.equals(data.getUUID("attemptId"))
            || !t.run.equals(data.getString("runId"))) return null;
        return t;
    }

    public static void opened(String id, UUID instance, UUID owner, Entity gate, CompoundTag data) {
        final HuntTrial trial = match(id, instance, owner, gate, data);
        if (trial != null && trial.gate == null && trial.present()) trial.gate = gate;
    }

    public static void muster(String id, UUID instance, UUID owner, Entity gate, CompoundTag data,
                              LivingEntity mob, int wave, int pad, int health, int armor, boolean link) {
        final HuntTrial trial = match(id, instance, owner, gate, data);
        if (trial == null || trial.gate != gate || !trial.started || !trial.present() || mob.level() != gate.level()) return;
        trial.defense.add(mob, wave, pad, health, armor, link);
    }

    public static void completed(String id, UUID instance, UUID owner, Entity gate, CompoundTag data) {
        final HuntTrial trial = match(id, instance, owner, gate, data);
        if (trial == null || trial.gate != gate || !trial.started || !active.remove(owner, trial) || !trial.present()) return;
        final ItemStack reward = trial.reward;
        final CompoundTag tag = reward.getTag();
        if (tag != null && tag.contains("HuntExtras", Tag.TAG_LIST)) {
            final var extras = tag.getList("HuntExtras", Tag.TAG_COMPOUND);
            reward.removeTagKey("HuntExtras");
            for (int i = 0; i < extras.size(); i++) HuntField.grant(trial.player, ItemStack.of(extras.getCompound(i)));
        }
        HuntField.grant(trial.player, reward);
    }

    public static void closed(String id, UUID instance, UUID owner, Entity gate, CompoundTag data) {
        final HuntTrial trial = match(id, instance, owner, gate, data);
        if (trial == null || trial.gate != gate) return;
        if (trial.started) active.remove(owner, trial);
        else trial.abort();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || active.isEmpty()) return;
        for (final HuntTrial t : List.copyOf(active.values())) {
            if (!t.present()) t.abort();
            else if (t.offering != null) t.advanceOffering();
            else if (t.gate == null || t.gate.isRemoved()) t.abort();
            else if (t.started) t.defense.tick(t.player, t.station);
        }
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) abandon(player);
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        for (final HuntTrial t : active.values()) if (t.offering != null) t.offering.discard();
        active.clear();
    }

    public static void mark(LivingEntity mob) {
        mob.getPersistentData().putBoolean(MOB, true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void drops(LivingDropsEvent event) {
        if (Hunt.inHunt(event.getEntity().level().dimension()) && event.getEntity().getPersistentData().getBoolean(MOB))
            event.getDrops().clear();
    }

    @SubscribeEvent
    public static void experience(LivingExperienceDropEvent event) {
        if (Hunt.inHunt(event.getEntity().level().dimension()) && event.getEntity().getPersistentData().getBoolean(MOB))
            event.setCanceled(true);
    }
}
