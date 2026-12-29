package com.ultramega.playershells.storage;

import com.ultramega.playershells.Differentiation;
import com.ultramega.playershells.Hunt;
import com.ultramega.playershells.blockentities.ShellForgeBlockEntity;
import com.ultramega.playershells.network.ModNetworking;
import com.ultramega.playershells.packet.s2c.SyncShellDataPacket;

import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Map.Entry;
import java.util.UUID;
import javax.annotation.Nullable;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.ListMultimap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;

import static com.ultramega.playershells.utils.MathUtils.findTargetLevel;
import static java.util.Objects.requireNonNull;

public class ShellSavedData extends SavedData {
    private static final String ENTRIES_TAG = "entries";
    private static final String PLAYER_UUID_TAG = "player_uuid";
    private static final String SHELL_STATE_TAG = "shell_state";
    private static final String TRUE_BODIES_TAG = "true_body_backups";
    private static final String PLAYER_DATA_TAG = "player_data";
    private static final String INF_LIFE_SHELL_TAG = "infLifeShell";

    private record Original(@Nullable UUID shell, CompoundTag data) {}

    private final ListMultimap<UUID, ShellState> entries = ArrayListMultimap.create();
    private final ListMultimap<UUID, Original> originals = ArrayListMultimap.create();
    private CompoundTag hunts = new CompoundTag();

    public ShellSavedData() {}

    public ShellSavedData(final CompoundTag tag) {
        hunts = tag.getCompound("hunts");
        final ListTag bodies = tag.getList(TRUE_BODIES_TAG, CompoundTag.TAG_COMPOUND);
        for (int i = 0; i < bodies.size(); i++) {
            final CompoundTag row = bodies.getCompound(i);
            if (!row.hasUUID(PLAYER_UUID_TAG) || !row.contains(PLAYER_DATA_TAG, CompoundTag.TAG_COMPOUND)) continue;
            final UUID owner = row.getUUID(PLAYER_UUID_TAG);
            final CompoundTag run = getHunt(owner);
            final UUID shell = row.hasUUID("shell_uuid") ? row.getUUID("shell_uuid") : run.hasUUID("home") ? run.getUUID("home") : null;
            originals.put(owner, new Original(shell, row.getCompound(PLAYER_DATA_TAG)));
        }
        final ListTag list = tag.getList(ENTRIES_TAG, CompoundTag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            final CompoundTag row = list.getCompound(i);
            if (!row.hasUUID(PLAYER_UUID_TAG) || !row.contains(SHELL_STATE_TAG, CompoundTag.TAG_COMPOUND)) continue;
            final UUID owner = row.getUUID(PLAYER_UUID_TAG);
            entries.put(owner, ShellState.fromNbt(row.getCompound(SHELL_STATE_TAG)));
        }
        // Old saves can mark several shells as original. Never choose one by list order.
        for (UUID owner : entries.keySet()) {
            final List<ShellState> states = entries.get(owner);
            final List<ShellState> marked = states.stream().filter(s -> s.trueBodyRef() || isOriginal(owner, s.playerData())).toList();
            if (marked.isEmpty() || marked.stream().anyMatch(ShellState::trueBodyRef)) continue;
            final List<Original> saved = originals.get(owner);
            if (saved.size() > 1) continue;
            final CompoundTag run = getHunt(owner);
            final List<ShellState> candidates = run.hasUUID("home")
                ? marked.stream().filter(s -> isHuntHome(owner, s.shellUUID())).toList() : marked;
            if (candidates.size() != 1 || states.stream().map(ShellState::shellUUID).distinct().count() != states.size()) continue;
            final ShellState state = candidates.get(0);
            // After a legacy round trip, only a matching hunt home AND backup disambiguate the other shells.
            if (marked.size() > 1 && (saved.isEmpty() || !run.contains("pos", CompoundTag.TAG_LONG)
                || !state.shellForgePos().dimension().equals(Level.OVERWORLD.location())
                || state.shellForgePos().pos().asLong() != run.getLong("pos"))) continue;
            if (!saved.isEmpty()) {
                final Original body = saved.get(0);
                if ((body.shell() != null && !body.shell().equals(state.shellUUID())) || !body.data().equals(state.playerData())) continue;
            }
            originals.replaceValues(owner, List.of(new Original(state.shellUUID(), state.playerData())));
            states.replaceAll(s -> s == state ? s.reference() : isOriginal(owner, s.playerData()) ? ordinary(s) : s);
            setDirty();
        }
    }

    public static boolean isOriginal(UUID owner, CompoundTag data) {
        return data.getBoolean(INF_LIFE_SHELL_TAG) && data.hasUUID("UUID") && owner.equals(data.getUUID("UUID"))
            && !Hunt.TYPE.equals(data.getString("playerType")) && data.contains("Inventory", CompoundTag.TAG_LIST);
    }

    public boolean hasStoredOriginal(UUID owner) {
        return originals.containsKey(owner) || entries.get(owner).stream().anyMatch(s -> s.trueBodyRef() || isOriginal(owner, s.playerData()));
    }

    private static ShellState ordinary(ShellState state) {
        final CompoundTag data = state.playerData().copy();
        data.putBoolean(INF_LIFE_SHELL_TAG, false);
        return new ShellState(state.shellUUID(), state.shellForgePos(), data, state.shellCreationProgress());
    }

    public void add(final UUID playerUuid, final ShellState shellState) {
        if (!isOriginal(playerUuid, shellState.playerData())) {
            entries.put(playerUuid, shellState);
        } else if (hasStoredOriginal(playerUuid)) {
            // Legacy Player.load can leave the active ordinary shell marked as original.
            entries.put(playerUuid, ordinary(shellState));
        } else {
            originals.put(playerUuid, new Original(shellState.shellUUID(), shellState.playerData()));
            entries.put(playerUuid, shellState.reference());
        }
        changed(playerUuid);
    }

    public void updateShellCreationProgress(final UUID playerUuid, final UUID shellUuid, final int newShellCreationProgress) {
        final Collection<ShellState> states = entries.get(playerUuid);
        for (ShellState state : states) {
            if (!state.shellUUID().equals(shellUuid) || state.shellCreationProgress() == newShellCreationProgress) continue;
            states.remove(state);
            states.add(new ShellState(shellUuid, state.shellForgePos(), state.playerData(), newShellCreationProgress, state.trueBodyRef()));
            changed(playerUuid);
            return;
        }
    }

    @Nullable
    private ShellState resolve(UUID owner, ShellState state) {
        if (!state.trueBodyRef()) return isOriginal(owner, state.playerData()) ? null : state;
        final Original body = original(owner, state.shellUUID());
        if (body == null) return null;
        return new ShellState(state.shellUUID(), state.shellForgePos(), body.data(), state.shellCreationProgress(), true);
    }

    public Collection<ShellState> getAll(final UUID playerUuid) {
        return entries.get(playerUuid).stream().map(state -> resolve(playerUuid, state)).filter(Objects::nonNull).toList();
    }

    @Nullable
    public ShellState get(final UUID playerUuid, final UUID shellUuid) {
        for (final ShellState state : entries.get(playerUuid)) {
            if (state.shellUUID().equals(shellUuid)) return resolve(playerUuid, state);
        }
        return null;
    }

    @Nullable
    public ShellState getNearestActive(final UUID playerUuid, final ResourceLocation location, final BlockPos playerPos) {
        ShellState nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        ShellState fallback = null;

        for (final ShellState shellState : this.getAll(playerUuid)) {
            if (shellState.playerData().contains(Differentiation.KEY) || isHuntHome(playerUuid, shellState.shellUUID())
                || Hunt.TYPE.equals(shellState.playerData().getString("playerType"))) continue;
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

    @Nullable
    private Original original(UUID owner, @Nullable UUID shell) {
        final List<Original> saved = originals.get(owner);
        // Inline originals left after migration are unresolved conflicts, not ordinary shells.
        if (saved.size() != 1 || entries.get(owner).stream().anyMatch(s -> isOriginal(owner, s.playerData()))) return null;
        final Original body = saved.get(0);
        if (shell != null && !shell.equals(body.shell()) || !isOriginal(owner, body.data())) return null;
        return body;
    }

    @Nullable
    public CompoundTag getOriginal(UUID owner, @Nullable UUID shell) {
        final Original body = original(owner, shell);
        return body == null ? null : body.data().copy();
    }

    public void consumeOriginal(UUID owner, @Nullable UUID shell) {
        final Original body = original(owner, shell);
        if (body == null) return;
        originals.remove(owner, body);
        if (entries.get(owner).removeIf(s -> s.trueBodyRef() && s.shellUUID().equals(body.shell()))) changed(owner);
        else setDirty();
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
        final ListTag bodies = new ListTag();
        originals.forEach((owner, body) -> {
            final CompoundTag row = new CompoundTag();
            row.putUUID(PLAYER_UUID_TAG, owner);
            if (body.shell() != null) row.putUUID("shell_uuid", body.shell());
            row.put(PLAYER_DATA_TAG, body.data().copy());
            bodies.add(row);
        });
        tag.put(TRUE_BODIES_TAG, bodies);
        tag.put("hunts", this.hunts.copy());
        return tag;
    }

    public void removeShell(UUID owner, UUID shell) {
        if (entries.get(owner).removeIf(state -> shell.equals(state.shellUUID()))) changed(owner);
    }

    private void changed(UUID owner) {
        setDirty();
        final MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        final ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) syncToClient(player);
    }

    public void validateShellData(final Level level) {
        final HashSet<UUID> removed = new HashSet<>();
        final Iterator<Entry<UUID, ShellState>> iterator = this.entries.entries().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, ShellState> entry = iterator.next();
            final ShellState shellState = entry.getValue();

            if (shellState == null || level.getServer() == null) {
                removed.add(entry.getKey());
                iterator.remove();
                continue;
            }

            if (isHuntHome(entry.getKey(), shellState.shellUUID()) || isOriginal(entry.getKey(), shellState.playerData())) continue;
            final ServerLevel targetLevel = findTargetLevel(level.getServer(), shellState.shellForgePos());
            if (targetLevel == null) {
                removed.add(entry.getKey());
                iterator.remove();
                continue;
            }

            final BlockPos pos = shellState.shellForgePos().pos();
            if (!targetLevel.hasChunkAt(pos)) {
                continue;
            }

            final BlockEntity blockEntity = targetLevel.getBlockEntity(pos);
            if (!(blockEntity instanceof ShellForgeBlockEntity shellForge)) {
                removed.add(entry.getKey());
                iterator.remove();
                continue;
            }

            if (!shellForge.getShellUuid().equals(shellState.shellUUID())) {
                removed.add(entry.getKey());
                iterator.remove();
            }
        }
        removed.forEach(this::changed);
    }

    public void syncToClient(ServerPlayer player) {
        final UUID owner = player.getUUID();
        final ImmutableListMultimap.Builder<UUID, ShellState> visible = ImmutableListMultimap.builder();
        for (ShellState state : getAll(owner)) {
            final CompoundTag preview = new CompoundTag();
            preview.putBoolean("original", state.trueBodyRef());
            for (String key : java.util.List.of("Inventory", "SelectedItemSlot", "Health", "foodLevel", "Attributes", "ActiveEffects")) {
                if (state.playerData().contains(key)) preview.put(key, state.playerData().get(key).copy());
            }
            if (state.playerData().contains(Differentiation.KEY)) {
                preview.putString(Differentiation.KEY, state.playerData().getCompound(Differentiation.KEY).getString("layout"));
            }
            visible.put(owner, new ShellState(state.shellUUID(), state.shellForgePos(), preview, state.shellCreationProgress()));
        }
        ModNetworking.sendToPlayer(player, new SyncShellDataPacket(visible.build()));
    }

    public static ShellSavedData getShellData(final ServerLevel level) {
        final ServerLevel serverLevel = requireNonNull(level.getServer().getLevel(Level.OVERWORLD));
        return serverLevel.getDataStorage().computeIfAbsent(ShellSavedData::new, ShellSavedData::new, "player_shells");
    }
}