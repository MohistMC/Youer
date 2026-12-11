package com.mohistmc.youer.bukkit.block;

import com.mohistmc.youer.bukkit.inventory.YouerIItemHandlerInventory;
import io.papermc.paper.adventure.PaperAdventure;
import net.minecraft.world.LockCode;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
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

    public CraftModdedContainer(World world, BlockEntity tileEntity) {
        this(world, tileEntity, (tileEntity instanceof net.minecraft.world.Container) ? null : findItemHandler(tileEntity));
    }

    public CraftModdedContainer(World world, BlockEntity tileEntity, IItemHandler itemHandler) {
        super(world, tileEntity);

        this.itemHandler = itemHandler;
    }

    protected CraftModdedContainer(CraftModdedContainer state, Location location) {
        super(state, location);

        this.itemHandler = state.itemHandler;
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

    @Override
    public Inventory getInventory() {
        if (!this.isPlaced()) {
            return this.getSnapshotInventory();
        }

        return this.createInventory(this.getTileEntity());
    }

    @Override
    public Inventory getSnapshotInventory() {
        return this.createInventory(this.getSnapshot());
    }

    private Inventory createInventory(BlockEntity tileEntity) {
        if (tileEntity instanceof net.minecraft.world.Container container) {
            return new CraftInventory(container);
        }

        if (this.itemHandler != null) {
            // the handler is backed by the block entity in the world, use it as the owner
            return new CraftInventory(new YouerIItemHandlerInventory(this.itemHandler, this.getTileEntity()));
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
