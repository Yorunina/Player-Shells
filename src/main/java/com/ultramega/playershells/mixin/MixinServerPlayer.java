package com.ultramega.playershells.mixin;

import com.ultramega.playershells.Differentiation;
import com.ultramega.playershells.Hunt;
import com.ultramega.playershells.Config;
import com.ultramega.playershells.network.ModNetworking;
import com.ultramega.playershells.packet.c2s.TransferPlayerPacket;
import com.ultramega.playershells.packet.s2c.AfterDeathPacket;
import com.ultramega.playershells.packet.s2c.FinishedSyncPacket;
import com.ultramega.playershells.storage.ShellSavedData;
import com.ultramega.playershells.storage.ShellState;
import com.ultramega.playershells.utils.ChestOwner;
import com.ultramega.playershells.utils.PositionReference;
import com.ultramega.playershells.utils.ShellPlayer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Team;
import net.minecraft.world.scores.Team.Visibility;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static com.ultramega.playershells.blocks.AbstractMultiblockBlock.FACING;
import static com.ultramega.playershells.utils.MathUtils.findTargetLevel;
import static com.ultramega.playershells.utils.MathUtils.overworldSpawn;

@Mixin(ServerPlayer.class)
public abstract class MixinServerPlayer extends Player implements ShellPlayer {
    @Shadow
    @Final
    public MinecraftServer server;

    @Shadow
    public ServerGamePacketListenerImpl connection;
    @Shadow
    @Final
    public ServerPlayerGameMode gameMode;

    @Unique
    public boolean infLifeShell = true;

    @Unique
    public String playerType = "default";
    @Unique
    private CompoundTag playershells$body = new CompoundTag();
    @Unique
    private ListTag playershells$pendingOrgans;

    @Unique
    private ResourceKey<Level> playershells$travelFrom;
    @Unique
    private ResourceKey<Level> playershells$travelTarget;

    public MixinServerPlayer(final Level level, final BlockPos pos, final float rotY, final GameProfile gameProfile) {
        super(level, pos, rotY, gameProfile);
    }

    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void die(final DamageSource cause, final CallbackInfo ci) {
        if (this.infLifeShell) return;
        final ServerPlayer player = (ServerPlayer) (Object) this;
        if (Hunt.isHunter(player)) {
            playershells$prepareDeathTransfer();
            Hunt.die(player);
            ci.cancel();
            return;
        }
        if (!Config.TRANSFER_INTO_SHELL_AFTER_DEATH.get()) return;
        final ShellSavedData savedData = ShellSavedData.getShellData(this.serverLevel());
        final ShellState shellState = savedData.getNearestActive(this.getUUID(), this.level().dimension().location(), this.blockPosition());
        final boolean liveShell = savedData.isLiveShell(this.server, shellState);
        final CompoundTag original = liveShell ? null : savedData.getOriginal(this.getUUID(), null);
        final PositionReference spawn = liveShell ? null : overworldSpawn(this.server);
        if (!liveShell && (original == null || spawn == null)) {
            return;
        }

        ChestOwner.closeViewers(player);
        final ListTag organs = this.playershells$organs();
        final ServerLevel deathLevel = player.serverLevel();
        final BlockPos deathPos = player.blockPosition();
        final boolean keep = deathLevel.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
        this.playershells$sendDeathMessageInChat();
        playershells$prepareDeathTransfer();
        if (!this.isSpectator()) {
            this.dropAllDeathLoot(cause);
        }

        if (liveShell) {
            if (this.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
                this.playershells$dropItemsAndExp(shellState.shellForgePos());
            }
            TransferPlayerPacket.transfer(this.server, player, null, shellState.shellForgePos());
            ModNetworking.sendToPlayer(player, new AfterDeathPacket(shellState.shellForgePos()));
        } else {
            if (this.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
                this.playershells$dropItemsAndExp(spawn);
            }
            this.playershells$applyData(original, spawn);
            if (this.infLifeShell && this.level().dimension() == Level.OVERWORLD && this.isAlive()) savedData.consumeOriginal(this.getUUID(), null);
            ModNetworking.sendToPlayer(player, new AfterDeathPacket(spawn));
        }
        if (player.isAlive() && !Differentiation.locked(player)) {
            playershells$release(organs, keep ? player.serverLevel() : deathLevel, keep ? player.blockPosition() : deathPos);
        }
        ci.cancel();
    }

    @Unique
    private ListTag playershells$organs() {
        return this.playershells$body.isEmpty() ? null
            : this.playershells$getData().getCompound("ChestCavity").getList("Inventory", CompoundTag.TAG_COMPOUND);
    }

    @Unique
    private static void playershells$release(@Nullable ListTag organs, ServerLevel level, BlockPos pos) {
        if (organs == null) return;
        for (int i = 0; i < organs.size(); i++) {
            ItemStack stack = ItemStack.of(organs.getCompound(i));
            if (stack.isEmpty()) continue;
            ItemEntity drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
            drop.setDefaultPickUpDelay();
            level.addFreshEntity(drop);
        }
    }

    @Inject(method = "restoreFrom", at = @At("HEAD"))
    private void playershells$restoreBody(ServerPlayer old, boolean alive, CallbackInfo ci) {
        if (!Differentiation.locked(old)) return;
        if (!alive) ChestOwner.closeViewers(old);
        CompoundTag data = ((ShellPlayer) old).playershells$getData();
        if (alive) {
            this.playershells$body = data.getCompound(Differentiation.KEY).copy();
            this.playerType = Differentiation.TYPE;
            this.infLifeShell = false;
        } else {
            ListTag organs = data.getCompound("ChestCavity").getList("Inventory", CompoundTag.TAG_COMPOUND);
            if (old.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
                this.playershells$pendingOrgans = organs;
            } else {
                playershells$release(organs, old.serverLevel(), old.blockPosition());
            }
        }
    }

    @Override
    public void playershells$releasePendingOrgans() {
        ListTag organs = this.playershells$pendingOrgans;
        this.playershells$pendingOrgans = null;
        playershells$release(organs, this.serverLevel(), this.blockPosition());
    }

    @Unique
    private void playershells$prepareDeathTransfer() {
        this.removeEntitiesOnShoulder();
        this.stopRiding();
        this.ejectPassengers();
        this.clearFire();
        this.setTicksFrozen(0);
        this.setSharedFlagOnFire(false);
        if (this.level().getGameRules().getBoolean(GameRules.RULE_FORGIVE_DEAD_PLAYERS)) {
            this.tellNeutralMobsThatIDied();
        }
    }

    @Override
    public void playershells$travelTo(ServerLevel level, PositionReference target) {
        BlockPos pos = target.pos();
        this.playershells$travelFrom = this.level().dimension();
        this.playershells$travelTarget = level.dimension();
        try {
            this.teleportTo(level, pos.getX() + 0.5, pos.getY() + 0.0625, pos.getZ() + 0.5, target.facing().toYRot(), 0);
        } finally {
            this.playershells$travelFrom = null;
            this.playershells$travelTarget = null;
        }
    }

    @Override
    public boolean playershells$allowsTravel(ResourceKey<Level> destination) {
        return this.level().dimension() == this.playershells$travelFrom && destination == this.playershells$travelTarget;
    }

    @Override
    public void playershells$applyData(final CompoundTag tag, final PositionReference posReference) {
        if (this.getServer() == null) {
            return;
        }
        final ServerLevel targetLevel = findTargetLevel(this.getServer(), posReference);
        if (targetLevel == null) {
            return;
        }

        final BlockPos pos = posReference.pos().immutable();
        final LevelChunk chunk = targetLevel.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        final double x = pos.getX() + 0.5;
        final double y = pos.getY() + 0.06250;
        final double z = pos.getZ() + 0.5;
        final BlockState state = chunk.getBlockState(pos);
        final float yaw = state.hasProperty(FACING) ? state.getValue(FACING).toYRot() : 0f;

        ChestOwner.closeViewers(this);
        this.removeAllEffects();
        this.stopRiding();
        this.ejectPassengers();
        playershells$sanitizePlayerData(tag);
        this.load(tag);
        this.loadGameTypes(tag);
        if (this.getHealth() <= 0.0F) {
            this.setHealth(1.0F);
        }
        this.dead = false;

        this.teleportTo(targetLevel, x, y, z, yaw, 0);
        this.setDeltaMovement(0.0, 0.0, 0.0);

        final ServerPlayer serverPlayer = (ServerPlayer) (Object) this;
        final PlayerList playerList = this.server.getPlayerList();

        this.onUpdateAbilities();
        playerList.broadcastAll(new ClientboundPlayerInfoUpdatePacket(Action.UPDATE_GAME_MODE, serverPlayer));
        this.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE, (float) this.gameMode.getGameModeForPlayer().getId()));
        this.getStats().markAllDirty();
        this.updateEffectVisibility();
        if (this.level() == targetLevel) {
            playerList.sendAllPlayerInfo(serverPlayer);
            ForgeEventFactory.firePlayerRespawnEvent(serverPlayer, targetLevel.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY));
        }

        ModNetworking.sendToPlayer(serverPlayer, new FinishedSyncPacket());
    }

    @Override
    public CompoundTag playershells$getData() {
        final CompoundTag tag = new CompoundTag();

        this.saveWithoutId(tag);
        this.storeGameTypes(tag);
        playershells$sanitizePlayerData(tag);
        if (tag.contains("Health") && tag.getFloat("Health") <= 0.0F) {
            tag.putFloat("Health", 1.0F);
        }

        return tag;
    }

    @Unique
    private void playershells$sendDeathMessageInChat() {
        if (this.level().getGameRules().getBoolean(GameRules.RULE_SHOWDEATHMESSAGES)) {
            final Component deathMessage = this.getCombatTracker().getDeathMessage();
            final Component transferredMessage = Component.translatable("death.playershells.transferred_to_shell_" + this.random.nextInt(0, 4));
            final Component betterDeathMessage = Component.literal(deathMessage.getString() + ". " + transferredMessage.getString());
            this.connection.send(new ClientboundPlayerCombatKillPacket(this.getId(), betterDeathMessage), PacketSendListener.exceptionallySend(() -> {
                final Component component1 = Component.translatable("death.attack.message_too_long", Component.literal(betterDeathMessage.getString(256))
                        .withStyle(ChatFormatting.YELLOW));
                final Component component2 = Component.translatable("death.attack.even_more_magic", this.getDisplayName()).withStyle((style) -> style
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, component1)));
                return new ClientboundPlayerCombatKillPacket(this.getId(), component2);
            }));
            final Team team = this.getTeam();
            if (team != null && team.getDeathMessageVisibility() != Visibility.ALWAYS) {
                if (team.getDeathMessageVisibility() == Visibility.HIDE_FOR_OTHER_TEAMS) {
                    this.server.getPlayerList().broadcastSystemToTeam(this, betterDeathMessage);
                } else if (team.getDeathMessageVisibility() == Visibility.HIDE_FOR_OWN_TEAM) {
                    this.server.getPlayerList().broadcastSystemToAllExceptTeam(this, betterDeathMessage);
                }
            } else {
                this.server.getPlayerList().broadcastSystemMessage(betterDeathMessage, false);
            }
        } else {
            this.connection.send(new ClientboundPlayerCombatKillPacket(this.getId(), CommonComponents.EMPTY));
        }
    }

    @Unique
    private void playershells$dropItemsAndExp(final PositionReference posReference) {
        final ServerLevel targetLevel = findTargetLevel(this.server, posReference);
        if (targetLevel == null) {
            return;
        }

        final BlockPos pos = posReference.pos();

        for (int i = 0; i < this.getInventory().getContainerSize(); ++i) {
            final ItemStack stack = this.getInventory().getItem(i);
            if (!stack.isEmpty()) {
                final ItemEntity itementity = new ItemEntity(targetLevel, pos.getX(), pos.getY(), pos.getZ(), stack.copy());
                targetLevel.addFreshEntity(itementity);
            }
        }

        ExperienceOrb.award(targetLevel, pos.getCenter(), this.totalExperience);
    }

    @Unique
    private static void playershells$sanitizePlayerData(final CompoundTag tag) {
        // Prevent stale vehicle/passenger links (e.g. "Received passengers for unknown entity") after body transfer.
        tag.remove("RootVehicle");
        tag.remove("Vehicle");
        tag.remove("Passengers");

        // Prevent carrying over transient death/damage/physics state between bodies.
        tag.remove("Pos");
        tag.remove("Motion");
        tag.remove("Rotation");
        tag.remove("FallDistance");
        tag.remove("OnGround");
        tag.remove("HurtTime");
        tag.remove("HurtByTimestamp");
        tag.remove("DeathTime");
        tag.remove("Fire");
        tag.remove("Air");
        tag.remove("PortalCooldown");
        tag.remove("TicksFrozen");
    }

    @Shadow
    public abstract void teleportTo(ServerLevel newLevel, double x, double y, double z, float yaw, float pitch);

    @Shadow
    protected abstract void tellNeutralMobsThatIDied();

    @Shadow
    public abstract ServerLevel serverLevel();

    @Shadow
    public abstract ServerStatsCounter getStats();

    @Shadow
    public abstract void loadGameTypes(@Nullable CompoundTag tag);

    @Shadow
    protected abstract void storeGameTypes(CompoundTag tag);

    @Unique
    public void playershells$setInfLifeShell(boolean isInf) {
        this.infLifeShell = isInf;
    }

    @Unique
    public boolean playershells$isInfLifeShell() {
        return this.infLifeShell;
    }

    @Unique
    public void playershells$setPlayerType(String playerType) {
        this.playerType = playerType;
    }

    @Unique
    public String playershells$getPlayerType() {
        return this.playerType;
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    public void readAdditionalSaveData(CompoundTag pCompound, CallbackInfo ci) {
        if (pCompound.contains("infLifeShell")) this.infLifeShell = pCompound.getBoolean("infLifeShell");
        this.playershells$body = pCompound.getCompound(Differentiation.KEY).copy();
        this.playerType = pCompound.contains("playerType") ? pCompound.getString("playerType") : "default";
        if (!this.playershells$body.isEmpty()) {
            this.playerType = Differentiation.TYPE;
            this.infLifeShell = false;
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    public void addAdditionalSaveData(CompoundTag pCompound, CallbackInfo ci) {
        pCompound.putBoolean("infLifeShell", this.infLifeShell);
        pCompound.putString("playerType", this.playerType);
        if (!this.playershells$body.isEmpty()) pCompound.put(Differentiation.KEY, this.playershells$body.copy());
    }
}