package com.ultramega.playershells;

import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.network.ModNetworking;
import com.ultramega.playershells.packet.s2c.FinishedSyncPacket;
import com.ultramega.playershells.storage.ShellSavedData;
import com.ultramega.playershells.utils.ChestOwner;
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

    private enum Exit { PARK, DEATH, RECOVER }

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
        final CompoundTag previous = data.getHunt(owner);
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
            data.setHunt(owner, previous);
            run.remove("pending");
            return deny(player, "cancelled");
        }
        if (level != player.getServer().overworld() && recover(player, run)) return false;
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
        final CompoundTag run = data.getHunt(owner).copy();
        if (level.dimension() != Level.OVERWORLD || !source.dimension().equals(Level.OVERWORLD.location())
            || !body.playershells$isInfLifeShell() || data.hasStoredOriginal(owner)
            || !player.isAlive() || player.blockPosition().distSqr(source.pos()) > 64) {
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
        ChestOwner.closeViewers(player);
        final CompoundTag home = body.playershells$getData();
        if (!ShellSavedData.isOriginal(owner, home)) return deny(player, "recover");
        run.putLong("pos", source.pos().asLong());
        return move(player, hunt, target, run, () -> {
            if (from.isRemoved() || from.getShellState() != CREATE || data.hasStoredOriginal(owner)) return false;
            from.createShellByData(owner, home);
            run.putUUID("home", from.getShellUuid());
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
        return returnHome(player, run.copy(), Exit.PARK);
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
        if (!returnHome(player, run.copy(), Exit.DEATH) && !player.hasDisconnected()) hold(player);
    }

    private static boolean sameHome(ServerLevel level, ShellForgeBlockEntity home, UUID owner, CompoundTag run) {
        final BlockPos pos = BlockPos.of(run.getLong("pos"));
        return home != null && !home.isRemoved() && level.getBlockEntity(pos) == home && !home.isGateway()
            && owner.equals(home.getPlayerUuid()) && run.getUUID("home").equals(home.getShellUuid())
            && home.getShellState() == ShellForgeBlockEntity.ShellStates.EXTERMINATE;
    }

    @Nullable
    private static PositionReference homeLanding(ServerLevel level, BlockPos pos) {
        final PositionReference nearby = landing(level, pos);
        if (nearby != null) return nearby;
        for (BlockPos column : BlockPos.spiralAround(level.getSharedSpawnPos(), 8, Direction.EAST, Direction.SOUTH)) {
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            final BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            final PositionReference target = landing(level, surface);
            if (target != null) return target;
        }
        return null;
    }

    private static boolean returnHome(ServerPlayer player, CompoundTag run, Exit action) {
        final ServerLevel level = player.getServer().overworld();
        final ShellSavedData data = ShellSavedData.getShellData(level);
        final UUID owner = player.getUUID();
        if (!run.hasUUID("home") || !run.contains("pos") || run.getString("id").isEmpty()) return deny(player, "recover");
        final BlockPos pos = BlockPos.of(run.getLong("pos"));
        final UUID shell = run.getUUID("home");
        final ShellForgeBlockEntity home = forge(level, pos);
        final CompoundTag original = data.getOriginal(owner, shell);
        if (original == null) return deny(player, "recover");
        final PositionReference destination = homeLanding(level, pos);
        if (destination == null) return deny(player, "blocked");
        final ShellPlayer body = (ShellPlayer) player;
        ChestOwner.closeViewers(player);
        if (action == Exit.PARK) run.put("parked", body.playershells$getData());
        if (action == Exit.DEATH) run.remove("parked");
        return move(player, level, destination, run, () -> {
            body.playershells$applyData(original, destination);
            if (!body.playershells$isInfLifeShell() || isHunter(player) || !player.isAlive()) return false;
            if (!owner.equals(player.getUUID()) || player.level() != level || !destination.pos().equals(player.blockPosition())) return false;
            player.getPersistentData().remove(RUN);
            if (sameHome(level, home, owner, run)) home.exterminateShell();
            data.removeShell(owner, shell);
            run.remove("home");
            run.remove("pending");
            data.setHunt(owner, run.contains("parked") ? run : new CompoundTag());
            data.consumeOriginal(owner, shell);
            return true;
        });
    }

    private static boolean recover(ServerPlayer player, CompoundTag pending) {
        final CompoundTag run = pending.copy();
        final ShellPlayer body = (ShellPlayer) player;
        if (run.hasUUID("home")) {
            if (isHunter(player) && !currentRun(player).isEmpty() && !currentRun(player).equals(run.getString("id"))) return false;
            if (!isHunter(player) && !body.playershells$isInfLifeShell()) return false;
            return returnHome(player, run, run.getBoolean("dead") ? Exit.DEATH : Exit.RECOVER);
        }
        if (!body.playershells$isInfLifeShell() || isHunter(player) || run.getBoolean("dead")) return false;
        final ServerLevel level = player.getServer().overworld();
        if (inHunt(player.level().dimension())) {
            final BlockPos pos = run.contains("pos") ? BlockPos.of(run.getLong("pos")) : level.getSharedSpawnPos();
            final PositionReference destination = homeLanding(level, pos);
            if (destination == null) return false;
            body.playershells$travelTo(level, destination);
        }
        if (player.level() != level) return false;
        run.remove("pending");
        ShellSavedData.getShellData(level).setHunt(player.getUUID(), run.contains("parked") ? run : new CompoundTag());
        ModNetworking.sendToPlayer(player, new FinishedSyncPacket());
        return true;
    }

    public static void onLogin(ServerPlayer player) {
        finishExit(player);
        final CompoundTag run = ShellSavedData.getShellData(player.serverLevel()).getHunt(player.getUUID());
        if (run.getBoolean("pending")) {
            if (!recover(player, run) && !player.hasDisconnected()) hold(player);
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
