package com.mohistmc.youer.bukkit.inventory;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.bukkit.Location;
import org.bukkit.craftbukkit.entity.CraftHumanEntity;
import org.bukkit.craftbukkit.util.CraftLocation;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.InventoryHolder;

/**
 * @author Mgazul by MohistMC
 * @date 2023/7/10 22:30:10
 */
public class YouerModsInventory implements Container {

    @Getter
    private final AbstractContainerMenu container;
    private final InventoryHolder owner;
    private final List<HumanEntity> viewers = new ArrayList<>();
    /** Block entity the menu is attached to, if any. */
    private final BlockEntity blockEntity;

    public YouerModsInventory(AbstractContainerMenu container, Player owner) {
        this.container = container;
        this.owner = owner.getBukkitEntity();
        this.blockEntity = this.findBlockEntity();
    }

    /**
     * Finds the block a mod menu is attached to, so plugins can resolve the block from the
     * inventory holder the same way they do for vanilla chests (issue #622).
     */
    private BlockEntity findBlockEntity() {
        try {
            for (Slot slot : this.container.slots) {
                if (slot.container instanceof BlockEntity entity) {
                    return entity;
                }
            }
        } catch (Throwable throwable) {
            // ignore broken menus
        }
        return this.findInteractedBlockEntity();
    }

    /**
     * Menus of blocks that only expose an item handler do not reference the block entity in
     * their slots, so fall back to the block the player interacted with to open the menu.
     */
    private BlockEntity findInteractedBlockEntity() {
        try {
            // Player here is the nms one, the holder is the bukkit player
            if (!(this.owner instanceof org.bukkit.entity.Player)) {
                return null;
            }
            if (!(((CraftHumanEntity) this.owner).getHandle() instanceof ServerPlayer handle)) {
                return null;
            }
            BlockPos position = handle.gameMode == null ? null : handle.gameMode.interactPosition;
            if (position == null) {
                return null;
            }
            Level level = handle.level();
            if (!level.getBlockState(position).hasBlockEntity()) {
                return null;
            }
            // a far away interaction is a stale one
            if (handle.position().distanceToSqr(Vec3.atCenterOf(position)) > 64.0D) {
                return null;
            }
            BlockEntity entity = level.getBlockEntity(position);
            if (entity == null || this.countContainerSlots() < containerSize(entity)) {
                return null;
            }
            return entity;
        } catch (Throwable throwable) {
            return null;
        }
    }

    /** Slots of the menu that do not belong to the player inventory. */
    private int countContainerSlots() {
        net.minecraft.world.entity.player.Inventory playerInventory = ((CraftHumanEntity) this.owner).getHandle().getInventory();
        int count = 0;
        for (Slot slot : this.container.slots) {
            if (slot.container != playerInventory) {
                count++;
            }
        }
        return count;
    }

    /** Number of item slots the block entity holds. */
    private static int containerSize(BlockEntity entity) {
        if (entity instanceof Container container) {
            return container.getContainerSize();
        }
        Level level = entity.getLevel();
        if (level == null) {
            return 0;
        }
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, entity.getBlockPos(), entity.getBlockState(), entity, null);
        return handler != null ? handler.getSlots() : 0;
    }

    @Override
    public void clearContent() {
        for (Slot slot : this.container.slots) {
            slot.remove(Integer.MAX_VALUE);
        }
    }

    @Override
    public int getContainerSize() {
        return this.container.lastSlots.size();
    }

    @Override
    public int getMaxStackSize() {
        if (getContainerSize() <= 0)
            return 0;
        return container.getSlot(0).getMaxStackSize();
    }

    @Override
    public void setMaxStackSize(int size) {
    }

    @Override
    public boolean isEmpty() {
        for (Slot slot : container.slots) {
            if (!slot.getItem().isEmpty())
                return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int p_18941_) {
        if (p_18941_ >= getContainerSize())
            return ItemStack.EMPTY;
        return container.getSlot(p_18941_).getItem();
    }

    @Override
    public ItemStack removeItem(int p_18942_, int p_18943_) {
        if (p_18942_ >= getContainerSize())
            return ItemStack.EMPTY;
        return container.getSlot(p_18942_).remove(p_18943_);
    }

    @Override
    public ItemStack removeItemNoUpdate(int p_18951_) {
        if (p_18951_ >= getContainerSize())
            return ItemStack.EMPTY;
        return container.getSlot(p_18951_).remove(Integer.MAX_VALUE);
    }

    @Override
    public void setItem(int p_18944_, ItemStack p_18945_) {
        if (p_18944_ >= getContainerSize())
            return;
        container.getSlot(p_18944_).set(p_18945_);
    }

    @Override
    public void setChanged() {

    }

    @Override
    public boolean stillValid(Player p_18946_) {
        return this.container.stillValid(p_18946_);
    }

    @Override
    public List<ItemStack> getContents() {
        container.broadcastChanges();
        return container.lastSlots.subList(0, getContainerSize());
    }

    @Override
    public void onOpen(CraftHumanEntity who) {
        viewers.add(who);
    }

    @Override
    public void onClose(CraftHumanEntity who) {
        viewers.remove(who);
    }

    @Override
    public List<HumanEntity> getViewers() {
        return viewers;
    }

    @Override
    public InventoryHolder getOwner() {
        // prefer the block state so plugins can resolve the block, fall back to the player
        if (this.blockEntity != null) {
            InventoryHolder holder = this.blockEntity.getOwner(false);
            if (holder != null) {
                return holder;
            }
        }
        return owner;
    }

    @Override
    public Location getLocation() {
        if (this.blockEntity != null && this.blockEntity.getLevel() != null) {
            return CraftLocation.toBukkit(this.blockEntity.getBlockPos(), this.blockEntity.getLevel());
        }
        return null;
    }
}
