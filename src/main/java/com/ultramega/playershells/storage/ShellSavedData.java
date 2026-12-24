package com.ultramega.playershells.storage;

import com.ultramega.playershells.Hunt;
import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.network.ModNetworking;
import com.ultramega.playershells.packet.s2c.SyncShellDataPacket;

import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;
import javax.annotation.Nullable;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;

import static com.ultramega.playershells.utils.MathUtils.findTargetLevel;
import static java.util.Objects.requireNonNull;

public class ShellSavedData extends SavedData {
    private static final String ENTRIES_TAG = "entries";
    private static final String PLAYER_UUID_TAG = "player_uuid";
    private static final String SHELL_STATE_TAG = "shell_state";
    private static final String TRUE_BODY_BACKUPS_TAG = "true_body_backups";
    private static final String PLAYER_DATA_TAG = "player_data";
    private static final String INF_LIFE_SHELL_TAG = "infLifeShell";

    private final Multimap<UUID, ShellState> entries;
    private CompoundTag hunts = new CompoundTag();
    /**
     * Last infLifeShell=true body per player. Independent from {@link #entries};
     * breaking a forge must not delete this, and the radial menu never lists it.
     */
    private final Map<UUID, CompoundTag> trueBodyBackups;

    public ShellSavedData() {
        this.entries = ArrayListMultimap.create();
        this.trueBodyBackups = new HashMap<>();
    }

    public ShellSavedData(final CompoundTag tag) {
        this.entries = ArrayListMultimap.create();
        this.trueBodyBackups = new HashMap<>();
        this.hunts = tag.getCompound("hunts");
        if (tag.contains(ENTRIES_TAG, CompoundTag.TAG_LIST)) {
            final ListTag list = tag.getList(ENTRIES_TAG, CompoundTag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                final CompoundTag entryTag = list.getCompound(i);
                if (!entryTag.hasUUID(PLAYER_UUID_TAG) || !entryTag.contains(SHELL_STATE_TAG, CompoundTag.TAG_COMPOUND)) {
                    continue;
                }
                final UUID playerUuid = entryTag.getUUID(PLAYER_UUID_TAG);
                final ShellState shellState = ShellState.fromNbt(entryTag.getCompound(SHELL_STATE_TAG));
                this.entries.put(playerUuid, shellState);
            }
        }
        if (tag.contains(TRUE_BODY_BACKUPS_TAG, CompoundTag.TAG_LIST)) {
            final ListTag list = tag.getList(TRUE_BODY_BACKUPS_TAG, CompoundTag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                final CompoundTag entryTag = list.getCompound(i);
                if (!entryTag.hasUUID(PLAYER_UUID_TAG) || !entryTag.contains(PLAYER_DATA_TAG, CompoundTag.TAG_COMPOUND)) {
                    continue;
                }
                this.trueBodyBackups.put(entryTag.getUUID(PLAYER_UUID_TAG), entryTag.getCompound(PLAYER_DATA_TAG).copy());
            }
        }
    }

    public void add(final UUID playerUuid, final ShellState shellState) {
        this.entries.put(playerUuid, shellState);
        this.setDirty();
    }

    public void updateShellCreationProgress(final UUID playerUuid, final UUID shellUuid, final int newShellCreationProgress) {
        final ShellState oldShellState = this.get(playerUuid, shellUuid);
        if (oldShellState != null) {
            final ShellState newShellState = new ShellState(
                oldShellState.shellUUID(),
                oldShellState.shellForgePos(),
                oldShellState.playerData(),
                newShellCreationProgress
            );

            final Collection<ShellState> states = this.entries.get(playerUuid);
            states.remove(oldShellState);
            states.add(newShellState);

            this.setDirty();
        }
    }

    public Collection<ShellState> getAll(final UUID playerUuid) {
        return this.entries.get(playerUuid);
    }

    @Nullable
    public ShellState get(final UUID playerUuid, final UUID shellUuid) {
        for (final ShellState state : this.entries.get(playerUuid)) {
            if (state != null && state.shellUUID().equals(shellUuid)) {
                return state;
            }
        }

        return null;
    }

    @Nullable
    public ShellState getNearestActive(final UUID playerUuid, final ResourceLocation location, final BlockPos playerPos) {
        ShellState nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        ShellState fallback = null;

        for (final ShellState shellState : this.getAll(playerUuid)) {
            if (isHuntHome(playerUuid, shellState.shellUUID()) || Hunt.TYPE.equals(shellState.playerData().getString("playerType"))) continue;
            if (shellState.shellCreationProgress() == 100) {
                if (shellState.shellForgePos().dimension().equals(location)) {
                    final double distSqr = playerPos.distSqr(shellState.shellForgePos().pos());
                    if (distSqr < bestDistSq) {
                        bestDistSq = distSqr;
                        nearest = shellState;
                    }
                } else if (fallback == null) {
                    fallback = shellState;
                }
            }
        }

        return nearest != null ? nearest : fallback;
    }

    public CompoundTag getHunt(UUID owner) {
        return this.hunts.getCompound(owner.toString());
    }

    public boolean isHuntHome(UUID owner, UUID shell) {
        final CompoundTag run = getHunt(owner);
        return run.hasUUID("home") && run.getUUID("home").equals(shell);
    }

    public void setHunt(UUID owner, CompoundTag hunt) {
        if (hunt.isEmpty()) this.hunts.remove(owner.toString());
        else this.hunts.put(owner.toString(), hunt);
        super.setDirty();
    }

    public void putTrueBodyBackup(final UUID playerUuid, final CompoundTag playerData) {
        this.trueBodyBackups.put(playerUuid, playerData.copy());
        super.setDirty();
    }

    @Nullable
    public CompoundTag getTrueBodyBackup(final UUID playerUuid) {
        final CompoundTag tag = this.trueBodyBackups.get(playerUuid);
        return tag == null ? null : tag.copy();
    }

    public void removeTrueBodyBackup(final UUID playerUuid) {
        if (this.trueBodyBackups.remove(playerUuid) != null) {
            super.setDirty();
        }
    }

    public boolean isLiveShell(final MinecraftServer server, final ShellState shellState) {
        if (shellState == null) {
            return false;
        }
        final ServerLevel targetLevel = findTargetLevel(server, shellState.shellForgePos());
        if (targetLevel == null) {
            return false;
        }
        final BlockPos pos = shellState.shellForgePos().pos();
        targetLevel.getChunkAt(pos);
        if (!(targetLevel.getBlockEntity(pos) instanceof ShellForgeBlockEntity shellForge)) {
            return false;
        }
        return shellForge.getShellUuid().equals(shellState.shellUUID())
            && shellForge.getShellState() == ShellForgeBlockEntity.ShellStates.EXTERMINATE;
    }

    public static boolean isTrueBody(final CompoundTag tag) {
        return !tag.contains(INF_LIFE_SHELL_TAG) || tag.getBoolean(INF_LIFE_SHELL_TAG);
    }

    @Override
    public CompoundTag save(final CompoundTag tag) {
        final ListTag list = new ListTag();
        for (final Entry<UUID, ShellState> entry : this.entries.entries()) {
            final ShellState shellState = entry.getValue();
            if (shellState == null) {
                continue;
            }
            final CompoundTag entryTag = new CompoundTag();
            entryTag.putUUID(PLAYER_UUID_TAG, entry.getKey());
            entryTag.put(SHELL_STATE_TAG, shellState.toNbt());
            list.add(entryTag);
        }
        tag.put(ENTRIES_TAG, list);
        final ListTag backupList = new ListTag();
        for (final Entry<UUID, CompoundTag> entry : this.trueBodyBackups.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            final CompoundTag entryTag = new CompoundTag();
            entryTag.putUUID(PLAYER_UUID_TAG, entry.getKey());
            entryTag.put(PLAYER_DATA_TAG, entry.getValue().copy());
            backupList.add(entryTag);
        }
        tag.put(TRUE_BODY_BACKUPS_TAG, backupList);
        tag.put("hunts", this.hunts.copy());
        return tag;
    }

    @Override
    public void setDirty() {
        super.setDirty();
        this.syncToClient();
    }

    public void validateShellData(final Level level) {
        final Iterator<Entry<UUID, ShellState>> iterator = this.entries.entries().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, ShellState> entry = iterator.next();
            final ShellState shellState = entry.getValue();

            if (shellState == null || level.getServer() == null) {
                iterator.remove();
                continue;
            }

            if (isHuntHome(entry.getKey(), shellState.shellUUID())) continue;
            final ServerLevel targetLevel = findTargetLevel(level.getServer(), shellState.shellForgePos());
            if (targetLevel == null) {
                iterator.remove();
                continue;
            }

            final BlockPos pos = shellState.shellForgePos().pos();
            if (!targetLevel.hasChunkAt(pos)) {
                continue;
            }

            final BlockEntity blockEntity = targetLevel.getBlockEntity(pos);
            if (!(blockEntity instanceof ShellForgeBlockEntity shellForge)) {
                iterator.remove();
                continue;
            }

            if (!shellForge.getShellUuid().equals(shellState.shellUUID())) {
                iterator.remove();
            }
        }
        this.setDirty();
    }

    public void syncToClient() {
        ModNetworking.sendToAll(new SyncShellDataPacket(ImmutableListMultimap.copyOf(this.entries)));
    }

    public static ShellSavedData getShellData(final ServerLevel level) {
        final ServerLevel serverLevel = requireNonNull(level.getServer().getLevel(Level.OVERWORLD));
        return serverLevel.getDataStorage().computeIfAbsent(ShellSavedData::new, ShellSavedData::new, "player_shells");
    }
}