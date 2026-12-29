package com.ultramega.playershells;

import com.ultramega.playershells.utils.ShellPlayer;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;

public final class Differentiation {
    public static final String TYPE = "playershells:innate";
    public static final String KEY = "playershells:body";
    public static final TagKey<Item> CORES = TagKey.create(Registries.ITEM, new ResourceLocation(PlayerShells.MODID, "differentiation_cores"));

    private Differentiation() {
    }

    public static boolean locked(LivingEntity entity) {
        return entity instanceof ShellPlayer shell && TYPE.equals(shell.playershells$getPlayerType());
    }

    public static boolean initialize(ServerLevel level, Player player, ItemStack core, CompoundTag body) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(core.getItem());
        ResourceLocation path = id.withPath("playershells/cores/" + id.getPath() + ".json");
        try (var reader = level.getServer().getResourceManager().openAsReader(path)) {
            JsonObject profile = GsonHelper.parse(reader);
            ResourceLocation layout = new ResourceLocation(GsonHelper.getAsString(profile, "inventoryType"));
            int capacity = capacity(layout);
            if (capacity <= 0 || !body.contains("ChestCavity", CompoundTag.TAG_COMPOUND)) {
                throw new IllegalArgumentException("Missing chest layout " + layout);
            }
            UUID bodyId = UUID.randomUUID();
            CompoundTag compatibility = new CompoundTag();
            compatibility.putUUID("owner", bodyId);
            compatibility.putString("name", player.getName().getString());
            ListTag inventory = new ListTag();
            var occupied = new HashSet<Integer>();
            for (var element : GsonHelper.getAsJsonArray(profile, "defaultChestCavity")) {
                JsonObject organ = element.getAsJsonObject();
                int slot = organ.get("position").getAsBigDecimal().intValueExact();
                Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(GsonHelper.getAsString(organ, "item")));
                if (item == Items.AIR || slot < 0 || slot >= capacity || !occupied.add(slot)) {
                    throw new IllegalArgumentException("Invalid organ: " + organ);
                }
                ItemStack stack = new ItemStack(item);
                stack.addTagElement("chestcavity:organ_compatibility", compatibility.copy());
                CompoundTag entry = stack.save(new CompoundTag());
                entry.putInt("Slot", slot);
                inventory.add(entry);
            }
            if (inventory.isEmpty()) throw new IllegalArgumentException("Missing starting organs");
            CompoundTag chest = new CompoundTag();
            chest.putString("InventoryType", layout.toString());
            chest.putBoolean("opened", true);
            chest.putUUID("CompatibilityId", bodyId);
            chest.put("Inventory", inventory);
            CompoundTag identity = new CompoundTag();
            identity.putUUID("id", bodyId);
            identity.putString("core", id.toString());
            identity.putString("layout", layout.toString());
            body.put(KEY, identity);
            body.putString("playerType", TYPE);
            body.putBoolean("infLifeShell", false);
            body.put("ChestCavity", chest);
            return true;
        } catch (IOException | ReflectiveOperationException | RuntimeException ex) {
            LogUtils.getLogger().warn("Cannot cultivate {}: {}", path, ex.toString());
            player.displayClientMessage(Component.translatable("gui.playershells.shell_forge.invalid_core"), true);
            return false;
        }
    }

    private static int capacity(ResourceLocation layout) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("chestcavity")) return 0;
        Class<?> manager = Class.forName("net.tigereye.chestcavity.chestcavities.json.ccInvType.InventoryTypeManager");
        Object type = ((Map<?, ?>) manager.getField("InventoryTypeData").get(null)).get(layout);
        return type == null ? 0 : (int) type.getClass().getMethod("getSlotSize").invoke(type);
    }
}
