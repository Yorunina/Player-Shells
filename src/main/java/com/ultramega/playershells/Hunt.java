package com.ultramega.playershells;

import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.network.ModNetworking;
import com.ultramega.playershells.packet.s2c.FinishedSyncPacket;
import com.ultramega.playershells.storage.ShellSavedData;
import com.ultramega.playershells.storage.ShellState;
import com.ultramega.playershells.utils.PositionReference;
import com.ultramega.playershells.utils.ShellPlayer;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import static com.ultramega.playershells.blockentities.ShellForgeBlockEntity.ShellStates.CREATE;
import static com.ultramega.playershells.utils.MathUtils.findTargetLevel;

public final class Hunt {
    public static final String TYPE = "rogue_hunt";
    private static final String RUN = "huntRun";
    private static PositionReference entry;

    private enum Exit { PARK, DEATH }

    private Hunt() {}

    public static void setEntry(PositionReference gateway) {
        entry = gateway;
    }

    public static boolean isHunter(ServerPlayer player) {
        return TYPE.equals(((ShellPlayer) player).playershells$getPlayerType());
    }

    static boolean inHunt(ResourceKey<Level> dimension) {
        return entry != null && entry.dimension().equals(dimension.location());
    }

    public static boolean isGateway(Level level, BlockPos pos) {
        return inHunt(level.dimension()) && (entry.pos().equals(pos) || entry.pos().above().equals(pos));
    }

    public static boolean canTravel(ServerPlayer player, ResourceKey<Level> to) {
        final ResourceKey<Level> from = player.level().dimension();
        if (from == to || ((ShellPlayer) player).playershells$allowsTravel(to)) return true;
        if (inHunt(to)) return false;
        if (!inHunt(from)) return !isHunter(player);
        final CompoundTag run = ShellSavedData.getShellData(player.serverLevel()).getHunt(player.getUUID());
        return exitBlock(player, run) == null;
    }

    public static boolean restricted(PositionReference pos) {
        return entry != null && pos != null && entry.dimension().equals(pos.dimension());
    }

    public static String currentRun(ServerPlayer player) {
        return player.getPersistentData().getString(RUN);
    }

    public static boolean isActive(ServerPlayer player) {
        return isHunter(player) && active(player, ShellSavedData.getShellData(player.serverLevel()).getHunt(player.getUUID()));
    }

    private static boolean active(ServerPlayer player, CompoundTag run) {
        return inHunt(player.level().dimension()) && sameRun(player, run);
    }

    private static boolean sameRun(ServerPlayer player, CompoundTag run) {
        return isHunter(player) && !((ShellPlayer) player).playershells$isInfLifeShell() && player.isAlive()
            && run.hasUUID("home") && !run.getBoolean("dead") && !run.getBoolean("pending")
            && !run.getString("id").isEmpty() && run.getString("id").equals(currentRun(player));
    }

    private static boolean deny(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.translatable("status_msg.kubejs.rogue_hunt." + reason), true);
        ModNetworking.sendToPlayer(player, new FinishedSyncPacket());
        return false;
    }

    @Nullable
    private static ShellForgeBlockEntity forge(ServerLevel level, BlockPos pos) {
        level.getChunkAt(pos);
        return level.getBlockEntity(pos) instanceof ShellForgeBlockEntity f ? f : null;
    }

    @Nullable
    private static PositionReference landing(ServerLevel level, BlockPos center) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos pos = center.relative(side);
            if (level.getWorldBorder().isWithinBounds(pos) && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                return new PositionReference(pos, side, level.dimension().location());
            }
        }
        return null;
    }

    private static boolean move(ServerPlayer player, ServerLevel level, PositionReference target, CompoundTag run, BooleanSupplier commit) {
        final Level source = player.level();
        final ShellSavedData data = ShellSavedData.getShellData(level);
        final UUID owner = player.getUUID();
        boolean arrived = false;
        run.putBoolean("pending", true);
        data.setHunt(owner, run);
        try {
            player.stopRiding();
            player.ejectPassengers();
            ((ShellPlayer) player).playershells$travelTo(level, target);
            arrived = player.level() == level;
            if (arrived && target.pos().equals(player.blockPosition()) && commit.getAsBoolean()) return true;
        } catch (RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().error("Hunt transfer interrupted for {}", owner, ex);
        }
        if (!arrived && player.level() == source) {
            run.remove("pending");
            data.setHunt(owner, run.hasUUID("home") || run.contains("parked") ? run : new CompoundTag());
            return deny(player, "cancelled");
        }
        return hold(player);
    }

    private static boolean hold(ServerPlayer player) {
        player.connection.disconnect(Component.translatable("status_msg.kubejs.rogue_hunt.recover"));
        return false;
    }

    public static boolean enter(ServerPlayer player, PositionReference source, Function<ServerLevel, CompoundTag> create) {
        final ShellPlayer body = (ShellPlayer) player;
        final ServerLevel level = player.serverLevel();
        final ShellSavedData data = ShellSavedData.getShellData(level);
        final UUID owner = player.getUUID();
        final CompoundTag run = data.getHunt(owner);
        if (level.dimension() != Level.OVERWORLD || !source.dimension().equals(Level.OVERWORLD.location())
            || !body.playershells$isInfLifeShell() || !player.isAlive() || player.blockPosition().distSqr(source.pos()) > 64) {
            return deny(player, "original");
        }
        if ((!run.isEmpty() && (!run.contains("parked") || run.getBoolean("pending")))
            || data.getAll(owner).stream().anyMatch(s -> restricted(s.shellForgePos()))) return deny(player, "recover");
        final ShellForgeBlockEntity from = forge(level, source.pos());
        if (from == null || from.isGateway() || from.getShellState() != CREATE) return deny(player, "need_empty_forge");
        final ServerLevel hunt = findTargetLevel(player.getServer(), entry);
        if (hunt == null) return deny(player, "no_dim");
        final ShellForgeBlockEntity gate = forge(hunt, entry.pos());
        if (gate == null || !gate.isGateway() || gate.getShellState() != CREATE) return deny(player, "no_gateway");
        final PositionReference target = landing(hunt, entry.pos());
        if (target == null) return deny(player, "blocked");
        final boolean fresh = run.isEmpty();
        final CompoundTag hunter = fresh ? create.apply(hunt) : run.getCompound("parked").copy();
        if (fresh) run.putString("id", UUID.randomUUID().toString());
        else if (!run.getString("id").equals(hunter.getCompound("ForgeData").getString(RUN))) return deny(player, "recover");
        if (!TYPE.equals(hunter.getString("playerType")) || ShellSavedData.isTrueBody(hunter)) return deny(player, "recover");
        player.closeContainer();
        final CompoundTag home = body.playershells$getData();
        return move(player, hunt, target, run, () -> {
            if (from.isRemoved() || from.getShellState() != CREATE) return false;
            data.putTrueBodyBackup(owner, home);
            from.createShellByData(owner, home);
            run.putUUID("home", from.getShellUuid());
            run.putLong("pos", source.pos().asLong());
            hunter.putUUID("UUID", owner);
            body.playershells$applyData(hunter, target);
            if (!isHunter(player) || body.playershells$isInfLifeShell() || player.level() != hunt || !owner.equals(player.getUUID())
                || player.gameMode.getGameModeForPlayer() != GameType.ADVENTURE) return false;
            player.getPersistentData().putString(RUN, run.getString("id"));
            if (!sameHome(level, from, owner, run)) return false;
            run.remove("parked");
            run.remove("pending");
            data.setHunt(owner, run);
            return true;
        });
    }

    static void qualify(ServerPlayer player, String runId) {
        final ShellSavedData data = ShellSavedData.getShellData(player.serverLevel());
        final CompoundTag run = data.getHunt(player.getUUID());
        if (!active(player, run) || !run.getString("id").equals(runId) || run.getBoolean("qualified")) return;
        run.putBoolean("qualified", true);
        data.setHunt(player.getUUID(), run);
    }

    public static void signalGateway(ServerLevel level, BlockPos pos) {
        if (!isGateway(level, pos)) return;
        for (final ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, new AABB(pos).inflate(24))) {
            if (exitBlock(player, ShellSavedData.getShellData(level).getHunt(player.getUUID())) != null) continue;
            level.sendParticles(player, ParticleTypes.END_ROD, false, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5,
                6, 0.44, 0.65, 0.44, 0.015);
        }
    }

    @Nullable
    private static String exitBlock(ServerPlayer player, CompoundTag run) {
        if (!sameRun(player, run) || !run.getBoolean("qualified") || HuntTrial.busy(player)) return "locked";
        return null;
    }

    public static void finishExit(ServerPlayer player) {
        if (!isHunter(player) || inHunt(player.level().dimension())) return;
        final ShellSavedData data = ShellSavedData.getShellData(player.serverLevel());
        if (exitBlock(player, data.getHunt(player.getUUID())) != null) return;
        ((ShellPlayer) player).playershells$setPlayerType("default");
        player.setGameMode(GameType.SURVIVAL);
        player.getPersistentData().remove(RUN);
        data.setHunt(player.getUUID(), new CompoundTag());
    }

    public static boolean leave(ServerPlayer player, boolean extract) {
        final CompoundTag run = ShellSavedData.getShellData(player.serverLevel()).getHunt(player.getUUID());
        if (!active(player, run) || player.blockPosition().distSqr(entry.pos()) > 36) return deny(player, "recover");
        final ShellForgeBlockEntity gate = forge(player.serverLevel(), entry.pos());
        if (gate == null || !gate.isGateway() || gate.getShellState() != CREATE) return deny(player, "no_gateway");
        if (HuntTrial.busy(player)) return deny(player, "locked");
        if (extract) {
            final String reason = exitBlock(player, run);
            if (reason != null) return deny(player, reason);
            final ServerLevel level = player.getServer().overworld();
            final PositionReference target = landing(level, BlockPos.of(run.getLong("pos")));
            if (target == null) return deny(player, "blocked");
            final BlockPos pos = target.pos();
            player.teleportTo(level, pos.getX() + 0.5, pos.getY() + 0.0625, pos.getZ() + 0.5, target.facing().toYRot(), 0);
            return player.level() == level || deny(player, "cancelled");
        }
        if (player.containerMenu != player.inventoryMenu || !player.containerMenu.getCarried().isEmpty()
            || !player.inventoryMenu.getCraftSlots().isEmpty()) return deny(player, "items");
        return returnHome(player, run, Exit.PARK);
    }

    public static void die(ServerPlayer player) {
        final ShellSavedData data = ShellSavedData.getShellData(player.serverLevel());
        final CompoundTag run = data.getHunt(player.getUUID());
        run.putBoolean("dead", true);
        run.remove("qualified");
        HuntTrial.abandon(player);
        data.setHunt(player.getUUID(), run);
        player.closeContainer();
        restoreAfterDeath(player, run);
    }

    private static void restoreAfterDeath(ServerPlayer player, CompoundTag run) {
        if (!returnHome(player, run, Exit.DEATH) && !run.getBoolean("pending")) hold(player);
    }

    private static boolean sameHome(ServerLevel level, ShellForgeBlockEntity home, UUID owner, CompoundTag run) {
        final BlockPos pos = BlockPos.of(run.getLong("pos"));
        return home != null && !home.isRemoved() && level.getBlockEntity(pos) == home && !home.isGateway()
            && owner.equals(home.getPlayerUuid()) && run.getUUID("home").equals(home.getShellUuid())
            && home.getShellState() == ShellForgeBlockEntity.ShellStates.EXTERMINATE;
    }

    private static boolean returnHome(ServerPlayer player, CompoundTag run, Exit action) {
        final ServerLevel level = player.getServer().overworld();
        final ShellSavedData data = ShellSavedData.getShellData(level);
        final UUID owner = player.getUUID();
        final boolean dead = action == Exit.DEATH;
        if (!run.hasUUID("home") || run.getBoolean("pending")) return deny(player, "recover");
        final BlockPos pos = BlockPos.of(run.getLong("pos"));
        final ShellForgeBlockEntity home = forge(level, pos);
        final ShellState state = data.get(owner, run.getUUID("home"));
        final boolean live = sameHome(level, home, owner, run) && state != null && state.shellForgePos().pos().equals(pos)
            && state.shellForgePos().dimension().equals(Level.OVERWORLD.location());
        if (!live && (!dead || home != null)) return deny(player, "recover");
        final CompoundTag original = live ? state.playerData().copy() : data.getTrueBodyBackup(owner);
        if (original == null || !original.getBoolean("infLifeShell")) return deny(player, "recover");
        PositionReference target = landing(level, pos);
        if (target == null && dead) {
            final BlockPos spawn = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, level.getSharedSpawnPos());
            target = landing(level, spawn);
        }
        if (target == null) return deny(player, "blocked");
        final ShellPlayer body = (ShellPlayer) player;
        final CompoundTag parked = action == Exit.PARK ? body.playershells$getData() : null;
        final PositionReference destination = target;
        return move(player, level, destination, run, () -> {
            if (live && !sameHome(level, home, owner, run)) return false;
            body.playershells$applyData(original, destination);
            if (!body.playershells$isInfLifeShell()) return false;
            if (!owner.equals(player.getUUID()) || player.level() != level || !destination.pos().equals(player.blockPosition())) return false;
            if (live ? !sameHome(level, home, owner, run) : level.getBlockEntity(pos) != null) return false;
            player.getPersistentData().remove(RUN);
            run.remove("home");
            if (live) home.exterminateShell();
            else data.validateShellData(level);
            data.removeTrueBodyBackup(owner);
            if (action == Exit.PARK) {
                run.remove("pending");
                run.put("parked", parked);
            }
            data.setHunt(owner, action == Exit.PARK ? run : new CompoundTag());
            return true;
        });
    }

    public static void onLogin(ServerPlayer player) {
        finishExit(player);
        final CompoundTag run = ShellSavedData.getShellData(player.serverLevel()).getHunt(player.getUUID());
        if (run.getBoolean("pending")) {
            hold(player);
            return;
        }
        if (run.getBoolean("dead") && isHunter(player)) {
            restoreAfterDeath(player, run);
            return;
        }
        final boolean inRun = isHunter(player) || run.hasUUID("home") || inHunt(player.level().dimension());
        if (inRun && !active(player, run)) hold(player);
    }
}
