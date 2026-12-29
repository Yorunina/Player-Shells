package com.ultramega.playershells.blockentities;

import com.ultramega.playershells.Differentiation;
import com.ultramega.playershells.Config;
import com.ultramega.playershells.Hunt;
import com.ultramega.playershells.blocks.AbstractMultiblockBlock;
import com.ultramega.playershells.blocks.ShellForgeBlock.BoolProperty;
import com.ultramega.playershells.container.ShellForgeContainerMenu;
import com.ultramega.playershells.registry.ModBlockEntityTypes;
import com.ultramega.playershells.registry.ModBlocks;
import com.ultramega.playershells.registry.ModSoundEvents;
import com.ultramega.playershells.storage.ShellSavedData;
import com.ultramega.playershells.storage.ShellState;
import com.ultramega.playershells.utils.ChestOwner;
import com.ultramega.playershells.utils.PositionReference;
import com.ultramega.playershells.utils.ShellPlayer;
import com.ultramega.playershells.utils.SoundHandler;

import java.util.UUID;
import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

import static com.ultramega.playershells.blocks.AbstractMultiblockBlock.FACING;
import static com.ultramega.playershells.blocks.ShellForgeBlock.OPEN;
import static com.ultramega.playershells.blocks.ShellForgeBlock.isOpen;
import static com.ultramega.playershells.blocks.ShellForgeBlock.movePlayerInside;
import static com.ultramega.playershells.blocks.ShellForgeBlock.movePlayerTo;
import static com.ultramega.playershells.blocks.ShellForgeBlock.setValue;
import static com.ultramega.playershells.utils.MathUtils.EMPTY_UUID;
import static com.ultramega.playershells.utils.MathUtils.hasPlayerInside;
import static com.ultramega.playershells.utils.MathUtils.isPlayerInFront;

public class ShellForgeBlockEntity extends BlockEntity implements MenuProvider, Nameable {
    public static final int FLESH_COST = 8;
    private static final ResourceLocation LIVING_FLESH = new ResourceLocation("biomancy", "living_flesh");
    private static final float OPEN_SPEED = 0.12f;

    public final ItemStackHandler inventoryHandler = new ItemStackHandler(2) {
        @Override
        public boolean isItemValid(final int slot, final ItemStack stack) {
            return !gateway && shellState == ShellStates.CREATE && !stack.isEmpty()
                && (slot == 0 ? stack.is(livingFlesh()) : stack.is(Differentiation.CORES) && !stack.is(livingFlesh()));
        }

        @Override
        public int getSlotLimit(final int slot) {
            return slot == 0 ? FLESH_COST : 1;
        }

        @Override
        public void onContentsChanged(final int slot) {
            ShellForgeBlockEntity.super.setChanged();
        }
    };

    private LazyOptional<IItemHandler> itemHandlerCapability = LazyOptional.of(() -> this.inventoryHandler);

    private UUID playerUuid = EMPTY_UUID;
    private PlayerStates playerState = PlayerStates.NONE;
    private UUID shellUuid = EMPTY_UUID;
    private ShellStates shellState = ShellStates.CREATE;
    private int shellPercentage;
    private int shellPercentageCooldownTick;
    private boolean gateway;

    private float animProgress;
    private float animPrevProgress;

    public ShellForgeBlockEntity(final BlockPos pos,
                                 final BlockState blockState) {
        super(ModBlockEntityTypes.SHELL_FORGE.get(), pos, blockState);
    }

    public static void serverTick(final Level level, final BlockPos pos, final BlockState state, final ShellForgeBlockEntity blockEntity) {
        if (blockEntity.gateway && level.getGameTime() % 10 == 0 && level instanceof ServerLevel server) {
            Hunt.signalGateway(server, pos);
        }
        blockEntity.updatePlayerStateAndOpened(state, pos);

        // Decay/Exterminating shell stuff
        if (blockEntity.shellState == ShellStates.DECAYING || blockEntity.shellState == ShellStates.EXTERMINATING) {
            if (blockEntity.shellPercentage <= 0) {
                blockEntity.exterminateShell();
                return;
            }
            if (blockEntity.shellState == ShellStates.DECAYING && blockEntity.shellPercentageCooldownTick++ <= Config.SHELL_FORGE_DECAY_COOLDOWN.get()) {
                blockEntity.setChanged();
                return;
            }
            blockEntity.shellPercentageCooldownTick = 0;
            blockEntity.shellPercentage -= 1;
            blockEntity.updateShellCreationProgressOnClient();
            blockEntity.setChanged();
        }

        // Create shell stuff
        if (blockEntity.shellState != ShellStates.CREATING) {
            return;
        }
        if (blockEntity.shellPercentage == 100) {
            blockEntity.shellState = ShellStates.EXTERMINATE;
            blockEntity.setChanged();
            return;
        }

        if (blockEntity.shellPercentageCooldownTick++ <= Config.SHELL_FORGE_CREATION_COOLDOWN.get()) {
            blockEntity.setChanged();
            return;
        }

        blockEntity.shellPercentageCooldownTick = 0;
        blockEntity.shellPercentage += 1;
        blockEntity.updateShellCreationProgressOnClient();
        blockEntity.setChanged();
    }

    @OnlyIn(Dist.CLIENT)
    public static void clientTick(final Level level, final BlockPos pos, final BlockState state, final ShellForgeBlockEntity blockEntity) {
        blockEntity.animPrevProgress = blockEntity.animProgress;
        final float target = state.getValue(OPEN) ? 1.0f : 0.0f;

        if (blockEntity.animProgress < target) {
            blockEntity.animProgress = Math.min(target, blockEntity.animProgress + OPEN_SPEED);
        } else if (blockEntity.animProgress > target) {
            blockEntity.animProgress = Math.max(target, blockEntity.animProgress - OPEN_SPEED);
        }

        if (blockEntity.shellState == ShellStates.EXTERMINATING) {
            if (level.random.nextDouble() < 0.1) {
                SoundHandler.startBlockSound(ModSoundEvents.FLAMETHROWER.get(), SoundSource.BLOCKS, 1.5F, 1.0F, level.random, pos);
            }
        } else {
            SoundHandler.stopAllBlockSounds(pos);
        }

        final Player player = Minecraft.getInstance().player;
        if (player == null || !state.getValue(OPEN)) {
            return;
        }

        if (blockEntity.level != null && !isPlayerInFront(pos, blockEntity.level, player.getUUID(), state.getValue(FACING))) {
            return;
        }
        if (blockEntity.playerState == PlayerStates.GOING_IN || blockEntity.playerState == PlayerStates.INSIDE) {
            movePlayerInside(player, pos, state.getValue(FACING));
        } else if (blockEntity.playerState == PlayerStates.GOING_OUT) {
            movePlayerTo(player, pos.relative(state.getValue(FACING)), 0);
        }
    }

    private void updateShellCreationProgressOnClient() {
        if (this.level instanceof ServerLevel serverLevel) {
            ShellSavedData.getShellData(serverLevel).updateShellCreationProgress(this.playerUuid, this.shellUuid, this.shellPercentage);
        }
    }

    public void transferPlayerTo(final Player player) {
        //TODO decrease water level, remove mask on client
        if (this.level instanceof ServerLevel serverLevel && player instanceof ShellPlayer shellPlayer) {
            final ShellSavedData data = ShellSavedData.getShellData(serverLevel);
            final ShellState shellState = data.get(this.playerUuid, this.shellUuid);
            if (shellState != null && this.playerUuid.equals(player.getUUID())) {
                final CompoundTag body = shellState.playerData().copy();
                final boolean original = shellState.trueBodyRef();
                body.putUUID("UUID", this.playerUuid);
                body.putBoolean("infLifeShell", original);
                shellPlayer.playershells$applyData(body, shellState.shellForgePos());
                if (player.level() != serverLevel || !player.isAlive() || !this.playerUuid.equals(player.getUUID())
                    || shellPlayer.playershells$isInfLifeShell() != original) return;
                if (original) data.consumeOriginal(this.playerUuid, this.shellUuid);
                this.playerState = PlayerStates.TRANSFERRED;
                this.exterminateShell();

                setValue(this.getBlockState(), this.level, this.getBlockPos(), new BoolProperty(OPEN, true));
            }
        }
    }

    public void transferPlayerFrom(final Player player) {
        this.setPlayerUuid(player.getUUID());
        this.shellState = ShellStates.EXTERMINATE;
        this.playerState = PlayerStates.NONE;
        this.shellPercentage = 100;
        if (this.level instanceof ServerLevel serverLevel && player instanceof ShellPlayer shellPlayer) {
            ChestOwner.closeViewers(player);
            this.shellUuid = UUID.randomUUID();
            ShellSavedData.getShellData(serverLevel).add(this.playerUuid, new ShellState(
                this.shellUuid, new PositionReference(this.getBlockPos(), this.getBlockState().getValue(FACING), this.level.dimension().location()),
                shellPlayer.playershells$getData(), 100));
        }
        this.setChanged();
    }

    public static Item livingFlesh() {
        return BuiltInRegistries.ITEM.get(LIVING_FLESH);
    }

    public boolean canCreateShell() {
        final ItemStack input = this.inventoryHandler.getStackInSlot(0);
        final ItemStack core = this.inventoryHandler.getStackInSlot(1);
        return this.inventoryHandler.isItemValid(0, input) && input.getCount() == FLESH_COST
            && (core.isEmpty() || core.getCount() == 1 && this.inventoryHandler.isItemValid(1, core));
    }

    public boolean createFromFlesh(final Player player) {
        if (!(this.level instanceof ServerLevel level) || !this.canCreateShell()) return false;

        final CompoundTag body = this.createFreshPlayerData(level);
        final ItemStack core = this.inventoryHandler.getStackInSlot(1);
        if (!core.isEmpty()) {
            if (!Differentiation.initialize(level, player, core, body)) return false;
            this.inventoryHandler.extractItem(1, 1, false);
        }
        this.inventoryHandler.extractItem(0, FLESH_COST, false);
        this.setPlayerUuid(player.getUUID());
        this.shellState = ShellStates.CREATING;
        this.shellPercentage = 0;
        this.shellPercentageCooldownTick = 0;
        this.shellUuid = UUID.randomUUID();
        ShellSavedData.getShellData(level).add(this.playerUuid, new ShellState(
            this.shellUuid, new PositionReference(this.getBlockPos(), this.getBlockState().getValue(FACING), level.dimension().location()),
            body, 0));
        this.setChanged();
        return true;
    }

    public void createShellByUUID(final UUID playerUUID) {
        this.setPlayerUuid(playerUUID);
        this.shellPercentage = 100;
        this.shellState = ShellStates.EXTERMINATE;
        if (this.level instanceof ServerLevel serverLevel) {
            this.shellUuid = UUID.randomUUID();
            ShellSavedData.getShellData(serverLevel).add(this.playerUuid, new ShellState(
                    this.shellUuid, new PositionReference(this.getBlockPos(), this.getBlockState().getValue(FACING), this.level.dimension().location()),
                    this.createFreshPlayerData(serverLevel), 100));
            ShellSavedData.getShellData(serverLevel).updateShellCreationProgress(this.playerUuid, this.shellUuid, 100);
        }
        this.setChanged();
    }

    public void createShellByData(final UUID playerUUID, CompoundTag playerData) {
        this.setPlayerUuid(playerUUID);
        this.shellPercentage = 100;
        this.shellState = ShellStates.EXTERMINATE;
        if (this.level instanceof ServerLevel serverLevel) {
            this.shellUuid = UUID.randomUUID();
            ShellSavedData.getShellData(serverLevel).add(this.playerUuid, new ShellState(
                    this.shellUuid, new PositionReference(this.getBlockPos(), this.getBlockState().getValue(FACING), this.level.dimension().location()),
                    playerData, 100));
            ShellSavedData.getShellData(serverLevel).updateShellCreationProgress(this.playerUuid, this.shellUuid, 100);
        }
        this.setChanged();
    }

    public void exterminateShell() {
        this.setPlayerUuid(EMPTY_UUID);
        this.shellPercentage = 0;
        this.shellState = ShellStates.CREATE;
        this.shellUuid = EMPTY_UUID;
        if (this.level instanceof ServerLevel serverLevel) {
            ShellSavedData.getShellData(serverLevel).validateShellData(serverLevel);
        }
        this.setChanged();
    }

    public CompoundTag createFreshPlayerData(final ServerLevel serverLevel) {
        return FakePlayerFactory.get(serverLevel, new GameProfile(UUID.randomUUID(), "PlayerShells"))
            .saveWithoutId(new CompoundTag());
    }

    private void updatePlayerStateAndOpened(final BlockState state, final BlockPos pos) {
        if (this.level == null) {
            return;
        }

        if (!isOpen(state) && (this.playerState == PlayerStates.GOING_IN || this.playerState == PlayerStates.TRANSFERRED)) {
            setValue(state, this.level, pos, new BoolProperty(OPEN, true));
        } else if (this.playerState == PlayerStates.GOING_IN) {
            if (hasPlayerInside(pos, this.level)) {
                this.playerState = PlayerStates.INSIDE;
                this.setChanged();
            }
        } else if (!hasPlayerInside(pos, this.level)) {
            this.playerState = PlayerStates.NONE;
            this.setChanged();
            setValue(state, this.level, pos, new BoolProperty(OPEN, false));
        }
    }

    public void shellButtonPressed(final Player player) {
        if (this.shellState == ShellStates.EXTERMINATE) {
            if (!player.getUUID().equals(this.playerUuid)
                || this.level instanceof ServerLevel server && ShellSavedData.getShellData(server).isHuntHome(this.playerUuid, this.shellUuid)) {
                return;
            }
            this.shellState = ShellStates.EXTERMINATING;
            this.setChanged();
        }
    }

    @Override
    public void load(final CompoundTag tag) {
        super.load(tag);

        if (tag.contains("inv")) {
            final CompoundTag inventory = tag.getCompound("inv").copy();
            inventory.putInt("Size", 2);
            this.inventoryHandler.deserializeNBT(inventory);
        }
        if (tag.contains("playerUuid")) {
            this.playerUuid = tag.getUUID("playerUuid");
        }
        if (tag.contains("playerState")) {
            this.playerState = PlayerStates.values()[tag.getInt("playerState")];
        }
        if (tag.contains("shellUuid")) {
            this.shellUuid = tag.getUUID("shellUuid");
        }
        if (tag.contains("shellState")) {
            this.shellState = ShellStates.values()[tag.getInt("shellState")];
        }
        if (tag.contains("shellPercentage")) {
            this.shellPercentage = tag.getInt("shellPercentage");
        }
        if (tag.contains("shellPercentageCooldownTick")) {
            this.shellPercentageCooldownTick = tag.getInt("shellPercentageCooldownTick");
        }
        this.gateway = tag.getBoolean("gateway");
    }

    @Override
    protected void saveAdditional(final CompoundTag tag) {
        super.saveAdditional(tag);

        tag.put("inv", this.inventoryHandler.serializeNBT());
        tag.putUUID("playerUuid", this.playerUuid);
        tag.putInt("playerState", this.playerState.ordinal());
        tag.putUUID("shellUuid", this.shellUuid);
        tag.putInt("shellState", this.shellState.ordinal());
        tag.putInt("shellPercentage", this.shellPercentage);
        tag.putInt("shellPercentageCooldownTick", this.shellPercentageCooldownTick);
        tag.putBoolean("gateway", this.gateway);
    }

    @Override
    public CompoundTag getUpdateTag() {
        final CompoundTag tag = new CompoundTag();
        this.saveAdditional(tag);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(this.getBlockPos()).expandTowards(0, AbstractMultiblockBlock.isBottomHalf(this.getBlockState()) ? 1 : -1, 0);
    }

    @Override
    public void setChanged() {
        super.setChanged();

        if (this.level != null && !this.level.isClientSide()) {
            this.level.sendBlockUpdated(this.getBlockPos(), this.getBlockState(), this.getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        this.itemHandlerCapability.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        this.itemHandlerCapability = LazyOptional.of(() -> this.inventoryHandler);
    }

    @Override
    public <T> LazyOptional<T> getCapability(final Capability<T> cap, @Nullable final Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return this.itemHandlerCapability.cast();
        }
        return super.getCapability(cap, side);
    }

    public void setPlayerUuid(final UUID uuid) {
        this.playerUuid = uuid;
    }

    public UUID getPlayerUuid() {
        return this.playerUuid;
    }

    public UUID getShellUuid() {
        return this.shellUuid;
    }

    public ShellStates getShellState() {
        return this.shellState;
    }

    public void setPlayerState(final PlayerStates playerState) {
        this.playerState = playerState;
    }

    public PlayerStates getPlayerState() {
        return this.playerState;
    }

    public int getShellPercentage() {
        return this.shellPercentage;
    }

    public boolean isGateway() {
        return this.gateway;
    }

    public void setGateway(final boolean gateway) {
        this.gateway = gateway;
        this.setChanged();
    }

    public float getAnimPrevProgress() {
        return this.animPrevProgress;
    }

    public float getAnimProgress() {
        return this.animProgress;
    }

    @Override
    public Component getDisplayName() {
        return this.getName();
    }

    @Override
    public Component getName() {
        return Component.translatable(ModBlocks.SHELL_FORGE.get().getDescriptionId());
    }

    @Override
    public AbstractContainerMenu createMenu(final int containerId, final Inventory inventory, final Player player) {
        return new ShellForgeContainerMenu(containerId, inventory, this, ContainerLevelAccess.create(this.level, this.getBlockPos()));
    }

    public enum ShellStates {
        CREATE,
        CREATING,
        EXTERMINATE,
        EXTERMINATING,
        DECAYING
    }

    public enum PlayerStates {
        NONE,
        GOING_IN,
        INSIDE,
        GOING_OUT,
        TRANSFERRED
    }
}
