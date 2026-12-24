package com.ultramega.playershells;

import com.ultramega.playershells.storage.ShellSavedData;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/** Only mobs actually spawned by lure() earn hunt rewards. Server thread only. */
@EventBusSubscriber
public final class HuntField {
    private HuntField() {}
    private static final String PREY = "rogue_hunt_mob";
    private static final int PERSONAL = 8, REGIONAL = 12;
    private static final Map<Mob, Target> tracked = new HashMap<>();
    private static final Map<ServerPlayer, Long> lastKills = new HashMap<>();

    @FunctionalInterface
    public interface Reward {
        void accept(ServerPlayer killer, Mob mob, CompoundTag prey, boolean rapid);
    }

    private static Reward reward;

    private record Target(ServerPlayer owner, String run) {
        boolean valid(Mob mob) {
            return owner.level() == mob.level() && !owner.isRemoved() && Hunt.isActive(owner)
                && run.equals(Hunt.currentRun(owner)) && owner.distanceToSqr(mob) <= 96 * 96
                && !safe(mob) && !safe(owner) && mob.tickCount < 20 * 180;
        }
    }

    public static void register(Reward settle) {
        reward = settle;
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        tracked.clear();
        lastKills.clear();
        reward = null;
    }

    private static boolean safe(Entity e) {
        return e.getX() * e.getX() + e.getZ() * e.getZ() < 64 * 64;
    }

    private static boolean place(Mob mob, ServerPlayer player) {
        final ServerLevel level = player.serverLevel();
        final RandomSource rng = level.random;
        for (int i = 0; i < 8; i++) {
            double angle = rng.nextDouble() * Math.PI * 2, r = 16 + rng.nextDouble() * 16;
            final BlockPos column = BlockPos.containing(player.getX() + Math.cos(angle) * r, player.getY(), player.getZ() + Math.sin(angle) * r);
            if (!level.hasChunkAt(column) || !level.isPositionEntityTicking(column)) continue;
            final BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (Math.abs(pos.getY() - player.getY()) > 5 || !level.getWorldBorder().isWithinBounds(pos)
                || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) continue;
            mob.moveTo(pos, rng.nextFloat() * 360, 0);
            final AABB box = mob.getBoundingBox();
            if (!safe(mob) && level.noCollision(mob, box) && !level.containsAnyLiquid(box)
                && level.getEntities(mob, box).isEmpty() && mob.hasLineOfSight(player)) return true;
        }
        return false;
    }

    private static HuntTide tide(ItemStack necklace) {
        final CompoundTag tag = necklace.getTagElement("HuntTide");
        return tag == null ? new HuntTide(0, 0) : new HuntTide(tag.getLong("total"), tag.getLong("delivered"));
    }

    public static int tideCharge(ItemStack necklace) {
        return tide(necklace).charge();
    }

    public static int advanceTide(ItemStack necklace, CompoundTag prey) {
        final int gain = prey.getInt("tideGain");
        if (necklace.isEmpty() || gain <= 0) return 0;
        final HuntTide before = tide(necklace);
        final HuntTide after = before.add(gain);
        necklace.getOrCreateTagElement("HuntTide").putLong("total", after.total());
        return before.crossed(after);
    }

    private static void enhanceTide(Mob mob, int stage) {
        if (stage < 2) return;
        final AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(health.getBaseValue() * (stage == 3 ? 2.5 : 1.5));
        final AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(speed.getBaseValue() * (stage == 3 ? 1.25 : 1.15));
    }

    public static void lure(ServerPlayer player, ItemStack tracker, int interval, int count, Supplier<Mob> create,
                            BiConsumer<Mob, Integer> enhance) {
        final ServerLevel level = player.serverLevel();
        if (!Hunt.isActive(player) || safe(player) || level.getDifficulty() == Difficulty.PEACEFUL) return;
        int own = 0, area = 0;
        for (final Map.Entry<Mob, Target> pair : tracked.entrySet()) {
            Mob mob = pair.getKey();
            if (!mob.isAlive() || mob.level() != level) continue;
            if (pair.getValue().owner == player) own++;
            if (mob.distanceToSqr(player) <= 64 * 64) area++;
        }
        int slots = Math.min(PERSONAL - own, REGIONAL - area);
        if (slots <= 0 || !level.getEntities(player, player.getBoundingBox().inflate(64),
            e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("gateways")).isEmpty()) return;
        final int rank = Math.max(0, (int) ((Math.hypot(player.getX(), player.getZ()) - 128) / 32));
        final HuntTide tide = tide(tracker);
        int stage = rank > 0 && !tracker.isEmpty() ? tide.next() : 0;
        slots = Math.min(slots, count + (stage == 0 ? 0 : 1));
        int spawned = 0;
        for (int i = 0; i < slots; i++) {
            Mob mob = create.get();
            if (mob == null || !place(mob, player)) continue;
            final CompoundTag tag = mob.getPersistentData();
            tag.putBoolean(PREY, true);
            tag.putInt("rogue_hunt_rank", rank);
            boolean bonus = stage != 0;
            if (bonus) tag.putInt("tideEvent", stage);
            else if (rank > 0) tag.putInt("tideGain", HuntTide.gain(interval, count));
            enhance.accept(mob, rank);
            if (bonus) enhanceTide(mob, stage);
            mob.setHealth(mob.getMaxHealth());
            mob.setTarget(player);
            if (bonus) mob.setGlowingTag(true);
            if (!level.addFreshEntity(mob)) continue;
            tracked.put(mob, new Target(player, Hunt.currentRun(player)));
            if (bonus) {
                tracker.getOrCreateTagElement("HuntTide").putLong("delivered", tide.issued().delivered());
                stage = 0;
            }
            spawned++;
        }
        if (spawned == 0) player.displayClientMessage(Component.translatable("hunt.kubejs.no_space"), true);
    }

    @SubscribeEvent
    public static void expire(TickEvent.LevelTickEvent event) {
        if (tracked.isEmpty() || event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
            || !Hunt.inHunt(level.dimension()) || level.getGameTime() % 20 != 0) return;
        tracked.entrySet().stream().filter(e -> !e.getValue().valid(e.getKey()))
            .map(Map.Entry::getKey).toList().forEach(Entity::discard);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof Mob mob) tracked.remove(mob);
        if (event.getEntity() instanceof ServerPlayer player) {
            lastKills.remove(player);
            final List<Mob> leaving = tracked.entrySet().stream().filter(e -> e.getValue().owner == player).map(Map.Entry::getKey).toList();
            leaving.forEach(Entity::discard);
        }
    }

    @SubscribeEvent
    public static void reload(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.loadedFromDisk() && event.getEntity() instanceof Mob mob
            && mob.getPersistentData().getBoolean(PREY)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void settle(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) return;
        final Target prey = tracked.remove(mob);
        if (prey == null) return;
        event.getDrops().removeIf(drop -> drop.getItem().is(Items.IRON_INGOT));
        if (reward == null || !(mob.getKillCredit() instanceof ServerPlayer killer) || !Hunt.isActive(killer)) return;
        final CompoundTag tag = mob.getPersistentData();
        boolean rapid = false;
        if (tag.getInt("rogue_hunt_rank") > 0) {
            final long now = killer.serverLevel().getGameTime();
            final Long previous = lastKills.put(killer, now);
            rapid = previous != null && now >= previous && now - previous <= 8 * 20;
        }
        reward.accept(killer, mob, tag, rapid);
    }

    public static boolean collectSample(ServerPlayer player) {
        if (!Hunt.isActive(player)) return false;
        final ShellSavedData data = ShellSavedData.getShellData(player.serverLevel());
        final CompoundTag run = data.getHunt(player.getUUID());
        if (!run.contains("samples")) return false;
        final CompoundTag offer = run.getCompound("samples");
        final ItemStack first = ItemStack.of(offer.getCompound("first"));
        final ItemStack second = ItemStack.of(offer.getCompound("second"));
        if (!player.getMainHandItem().isEmpty()) {
            player.sendSystemMessage(Component.translatable("hunt.kubejs.choose", first.getHoverName(), second.getHoverName()));
            return true;
        }
        run.remove("samples");
        data.setHunt(player.getUUID(), run);
        grant(player, player.isShiftKeyDown() ? second : first);
        return true;
    }

    public static void grant(ServerPlayer player, ItemStack stack) {
        if (!Hunt.isActive(player) || stack.isEmpty()) return;
        final ItemStack left = stack.copy();
        player.getInventory().add(left);
        if (!left.isEmpty()) player.drop(left, false);
    }

    static void unpackLegacy(ServerPlayer player, CompoundTag run) {
        if (!run.contains("mail") && !run.contains("lureProgress") && !run.contains("lastFieldKill") && !run.contains("dockInstance")
            && !run.contains("tideTotal") && !run.contains("tideDelivered")) return;
        final ListTag items = run.getList("mail", Tag.TAG_COMPOUND);
        run.remove("mail");
        run.remove("lureProgress");
        run.remove("lastFieldKill");
        run.remove("dockInstance");
        run.remove("tideTotal");
        run.remove("tideDelivered");
        ShellSavedData.getShellData(player.serverLevel()).setHunt(player.getUUID(), run);
        for (int i = 0; i < items.size(); i++) grant(player, ItemStack.of(items.getCompound(i)));
    }
}
