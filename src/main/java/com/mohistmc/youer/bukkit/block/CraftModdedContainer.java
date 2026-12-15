package com.mohistmc.youer.bukkit.block;

import com.mohistmc.youer.bukkit.inventory.YouerIItemHandlerInventory;
import io.papermc.paper.adventure.PaperAdventure;
import net.minecraft.world.LockCode;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Container;
import org.bukkit.craftbukkit.block.CraftBlockEntityState;
import org.bukkit.craftbukkit.inventory.CraftInventory;
import org.bukkit.craftbukkit.util.CraftChatMessage;
import org.bukkit.inventory.Inventory;

/**
 * Container state for block entities that have no dedicated CraftBukkit state.
 *
 * <p>Modded storage blocks register their own {@link BlockEntityType}, so {@code getState()}
 * returned a plain {@code CraftBlockState} and plugins could not see the contents at all.
 *
 * <p>Used only when the block entity has no dedicated state and either implements
 * {@link net.minecraft.world.Container} or exposes an item handler capability.
 *
 * @author Mgazul
 */
public class CraftModdedContainer extends CraftBlockEntityState<BlockEntity> implements Container {

    private final IItemHandler itemHandler;
    /**
     * Detached copy of the contents of an item handler backed block entity.
     * {@code null} for block entities that are a {@link net.minecraft.world.Container}.
     */
    private final SimpleContainer snapshotItems;

    public CraftModdedContainer(World world, BlockEntity tileEntity) {
        this(world, tileEntity, (tileEntity instanceof net.minecraft.world.Container) ? null : findItemHandler(tileEntity));
    }

    public CraftModdedContainer(World world, BlockEntity tileEntity, IItemHandler itemHandler) {
        super(world, tileEntity);

        this.itemHandler = itemHandler;
        this.snapshotItems = (itemHandler != null) ? copyOf(itemHandler) : null;
    }

    protected CraftModdedContainer(CraftModdedContainer state, Location location) {
        super(state, location);

        // a copy must not keep using the source block's live handler (#624)
        this.itemHandler = null;
        this.snapshotItems = (state.snapshotItems != null) ? copyOf(state.snapshotItems) : null;
    }

    /**
     * Creates the container state, or returns null if the block entity cannot be exposed.
     */
    public static CraftModdedContainer create(World world, BlockEntity tileEntity) {
        try {
            if (tileEntity instanceof net.minecraft.world.Container) {
                return new CraftModdedContainer(world, tileEntity);
            }

            IItemHandler itemHandler = findItemHandler(tileEntity);
            if (itemHandler != null) {
                return new CraftModdedContainer(world, tileEntity, itemHandler);
            }
        } catch (Throwable throwable) {
            if (throwable instanceof ThreadDeath) {
                throw (ThreadDeath) throwable;
            }
            // a broken mod must not break block state creation
            return null;
        }

        return null;
    }

    private static IItemHandler findItemHandler(BlockEntity tileEntity) {
        try {
            Level level = tileEntity.getLevel();
            if (level == null) {
                return null;
            }

            return level.getCapability(Capabilities.ItemHandler.BLOCK, tileEntity.getBlockPos(), tileEntity.getBlockState(), tileEntity, null);
        } catch (Throwable throwable) {
            if (throwable instanceof ThreadDeath) {
                throw (ThreadDeath) throwable;
            }
            return null;
        }
    }

    /**
     * Captures the current contents of an item handler, so block state snapshots do not alias
     * the live block entity (#624).
     */
    private static SimpleContainer copyOf(IItemHandler handler) {
        int slots;
        try {
            slots = handler.getSlots();
        } catch (Throwable throwable) {
            if (throwable instanceof ThreadDeath) {
                throw (ThreadDeath) throwable;
            }
            return new SimpleContainer(0);
        }

        SimpleContainer container = new SimpleContainer(slots);
        for (int slot = 0; slot < slots; slot++) {
            try {
                container.setItem(slot, handler.getStackInSlot(slot).copy());
            } catch (Throwable throwable) {
                if (throwable instanceof ThreadDeath) {
                    throw (ThreadDeath) throwable;
                }
            }
        }
        return container;
    }

    private static SimpleContainer copyOf(SimpleContainer source) {
        SimpleContainer container = new SimpleContainer(source.getContainerSize());
        for (int slot = 0; slot < source.getContainerSize(); slot++) {
            container.setItem(slot, source.getItem(slot).copy());
        }
        return container;
    }

    @Override
    public Inventory getInventory() {
        // a copied state has no live handler, its inventory is the captured snapshot
        if (!this.isPlaced() || (this.snapshotItems != null && this.itemHandler == null)) {
            return this.getSnapshotInventory();
        }

        if (this.itemHandler != null) {
            return this.createItemHandlerInventory(this.getTileEntity());
        }

        return this.createInventory(this.getTileEntity());
    }

    @Override
    public Inventory getSnapshotInventory() {
        if (this.snapshotItems != null) {
            return new CraftInventory(this.snapshotItems);
        }

        if (this.itemHandler != null) {
            // snapshots are disabled or could not be captured
            return this.createItemHandlerInventory(this.getTileEntity());
        }

        return this.createInventory(this.getSnapshot());
    }

    private Inventory createItemHandlerInventory(BlockEntity tileEntity) {
        // the handler is backed by the block entity in the world, use it as the owner
        return new CraftInventory(new YouerIItemHandlerInventory(this.itemHandler, tileEntity));
    }

    private Inventory createInventory(BlockEntity tileEntity) {
        if (tileEntity instanceof net.minecraft.world.Container container) {
            return new CraftInventory(container);
        }

        return new CraftInventory(new SimpleContainer(0));
    }

    private BaseContainerBlockEntity getLockableContainer() {
        BlockEntity snapshot = this.getSnapshot();
        if (snapshot instanceof BaseContainerBlockEntity container) {
            return container;
        }

        BlockEntity tileEntity = this.getTileEntity();
        return (tileEntity instanceof BaseContainerBlockEntity container) ? container : null;
    }

    @Override
    public boolean isLocked() {
        BaseContainerBlockEntity container = this.getLockableContainer();

        return container != null && !container.lockKey.key().isEmpty();
    }

    @Override
    public String getLock() {
        BaseContainerBlockEntity container = this.getLockableContainer();

        return container != null ? container.lockKey.key() : "";
    }

    @Override
    public void setLock(String key) {
        BaseContainerBlockEntity container = this.getLockableContainer();
        if (container != null) {
            container.lockKey = (key == null) ? LockCode.NO_LOCK : new LockCode(key);
        }
    }

    @Override
    public String getCustomName() {
        BaseContainerBlockEntity container = this.getLockableContainer();
        if (container == null || container.name == null) {
            return null;
        }

        return CraftChatMessage.fromComponent(container.getCustomName());
    }

    @Override
    public void setCustomName(String name) {
        BaseContainerBlockEntity container = this.getLockableContainer();
        if (container != null) {
            container.name = CraftChatMessage.fromStringOrNull(name);
        }
    }

    @Override
    public net.kyori.adventure.text.Component customName() {
        BaseContainerBlockEntity container = this.getLockableContainer();
        if (container == null || !container.hasCustomName()) {
            return null;
        }

        return PaperAdventure.asAdventure(container.getCustomName());
    }

    @Override
    public void customName(net.kyori.adventure.text.Component customName) {
        BaseContainerBlockEntity container = this.getLockableContainer();
        if (container != null) {
            container.name = (customName != null) ? PaperAdventure.asVanilla(customName) : null;
        }
    }

    @Override
    protected void applyTo(BlockEntity tileEntity) {
        super.applyTo(tileEntity);

        // the nbt copy does not clear a custom name that is missing in the snapshot
        if (tileEntity instanceof BaseContainerBlockEntity container) {
            BlockEntity snapshot = this.getSnapshot();
            if (snapshot instanceof BaseContainerBlockEntity snapshotContainer && snapshotContainer.name == null) {
                container.name = null;
            }
        }

        // item handler contents are not part of the vanilla container snapshot, write them back
        if (this.snapshotItems != null && tileEntity != this.getSnapshot()) {
            this.applySnapshotItems(tileEntity);
        }
    }

    private void applySnapshotItems(BlockEntity tileEntity) {
        IItemHandler handler = findItemHandler(tileEntity);
        if (handler == null) {
            return;
        }

        int slots;
        int captured;
        try {
            slots = handler.getSlots();
            captured = this.snapshotItems.getContainerSize();
        } catch (Throwable throwable) {
            if (throwable instanceof ThreadDeath) {
                throw (ThreadDeath) throwable;
            }
            return;
        }

        boolean changed = false;
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = (slot < captured) ? this.snapshotItems.getItem(slot) : ItemStack.EMPTY;
            try {
                changed |= setHandlerStack(handler, slot, stack);
            } catch (Throwable throwable) {
                if (throwable instanceof ThreadDeath) {
                    throw (ThreadDeath) throwable;
                }
                // a handler that does not support this slot must not break the update
            }
        }

        if (changed) {
            tileEntity.setChanged();
        }
    }

    private static boolean setHandlerStack(IItemHandler handler, int slot, ItemStack stack) {
        if (ItemStack.matches(handler.getStackInSlot(slot), stack)) {
            return false;
        }

        if (handler instanceof IItemHandlerModifiable modifiable) {
            modifiable.setStackInSlot(slot, stack.copy());
            return true;
        }

        // read-only handlers can only be changed through insert/extract
        handler.extractItem(slot, Integer.MAX_VALUE, false);
        if (!stack.isEmpty()) {
            handler.insertItem(slot, stack.copy(), false);
        }
        return true;
    }

    @Override
    public CraftModdedContainer copy() {
        return new CraftModdedContainer(this, null);
    }

    @Override
    public CraftModdedContainer copy(Location location) {
        return new CraftModdedContainer(this, location);
    }
}
