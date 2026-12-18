package org.cyclops.capabilityproxy.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.cyclops.cyclopscore.fluid.FluidHandlerWrapper;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;

/**
 * An item capability proxy.
 * @author rubensworks
 */
public class BlockEntityItemCapabilityProxyNeoForge extends BlockEntityItemCapabilityProxyCommon {

    public static Map<BlockCapability<?, ?>, ItemCapability<?, ?>> BLOCK_TO_ITEM_CAPABILITIES;

    public BlockEntityItemCapabilityProxyNeoForge(BlockPos blockPos, BlockState blockState) {
        super(blockPos, blockState);
    }

    @Override
    protected void onInventoryChanged() {
        super.onInventoryChanged();
        level.invalidateCapabilities(getBlockPos());
    }

    public <T, C1, C2> T getCapability(BlockCapability<T, C1> blockCapability, C1 context) {
        if (context instanceof Direction && context == getFacing() && blockCapability == Capabilities.ItemHandler.BLOCK) {
            return (T) new InvWrapper(getInventory());
        }

        ItemStack itemStack = getContents();
        ItemCapability<T, C2> itemCapability = blockCapabilityToItemCapability(blockCapability);
        if (itemCapability == null) {
            return null;
        }
        T cap = itemStack.getCapability(itemCapability, itemCapability.contextClass() == Direction.class ? (C2) getFacing().getOpposite() : null);
        if (cap == null) {
            return null;
        }

        // Capabilities can modify the item without notifying this proxy, so assume they will when they are looked up.
        // This covers callers that look up capabilities for every use, or once per tick.
        markContentsChanged();

        // Modify fluid capability instance so that the container is always updated into this tile after modifications
        if (cap instanceof IFluidHandlerItem fluidHandlerItem) {
            cap = (T) new FluidHandlerWrapperItem(fluidHandlerItem, this);
        } else if (blockCapability == Capabilities.ItemHandler.BLOCK) {
            cap = (T) ItemHandlerWrapperItem.of((IItemHandler) cap, this);
        } else if (blockCapability == Capabilities.EnergyStorage.BLOCK) {
            cap = (T) new EnergyStorageWrapperItem((IEnergyStorage) cap, this);
        }
        return cap;
    }

    /**
     * Mark the contained item as changed, so that it is saved.
     */
    public void markContentsChanged() {
        if (level != null && !level.isClientSide()) {
            level.blockEntityChanged(getBlockPos());
        }
    }

    @Nullable
    public static <T, C1, C2> ItemCapability<T, C2> blockCapabilityToItemCapability(BlockCapability<T, C1> capability) {
        return (ItemCapability<T, C2>) BLOCK_TO_ITEM_CAPABILITIES.get(capability);
    }

    public static class FluidHandlerWrapperItem extends FluidHandlerWrapper implements IFluidHandlerItem {

        private final IFluidHandlerItem fluidHandler;
        private final BlockEntityItemCapabilityProxyNeoForge tile;

        public FluidHandlerWrapperItem(IFluidHandlerItem fluidHandler, BlockEntityItemCapabilityProxyNeoForge tile) {
            super(fluidHandler);
            this.fluidHandler = fluidHandler;
            this.tile = tile;
        }

        protected void updateContainerSlot() {
            tile.getInventory().setItem(0, getContainer());
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            int ret = super.fill(resource, action);
            if (action.execute() && ret > 0) {
                updateContainerSlot();
            }
            return ret;
        }

        @Nonnull
        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            FluidStack ret = super.drain(maxDrain, action);
            if (action.execute() && !ret.isEmpty()) {
                updateContainerSlot();
            }
            return ret;
        }

        @Nonnull
        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            FluidStack ret = super.drain(resource, action);
            if (action.execute() && !ret.isEmpty()) {
                updateContainerSlot();
            }
            return ret;
        }

        @Nonnull
        @Override
        public ItemStack getContainer() {
            return this.fluidHandler.getContainer();
        }
    }

    /**
     * Marks the proxy as changed when the item handler of the contained item modifies it,
     * for callers that keep the capability instead of looking it up again.
     */
    public static class ItemHandlerWrapperItem implements IItemHandler {

        private final IItemHandler itemHandler;
        protected final BlockEntityItemCapabilityProxyNeoForge tile;

        public ItemHandlerWrapperItem(IItemHandler itemHandler, BlockEntityItemCapabilityProxyNeoForge tile) {
            this.itemHandler = itemHandler;
            this.tile = tile;
        }

        public static IItemHandler of(IItemHandler itemHandler, BlockEntityItemCapabilityProxyNeoForge tile) {
            if (itemHandler instanceof IItemHandlerModifiable itemHandlerModifiable) {
                return new ItemHandlerModifiableWrapperItem(itemHandlerModifiable, tile);
            }
            return new ItemHandlerWrapperItem(itemHandler, tile);
        }

        @Override
        public int getSlots() {
            return itemHandler.getSlots();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return itemHandler.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            int count = stack.getCount();
            ItemStack ret = itemHandler.insertItem(slot, stack, simulate);
            if (!simulate && ret.getCount() != count) {
                tile.markContentsChanged();
            }
            return ret;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemStack ret = itemHandler.extractItem(slot, amount, simulate);
            if (!simulate && !ret.isEmpty()) {
                tile.markContentsChanged();
            }
            return ret;
        }

        @Override
        public int getSlotLimit(int slot) {
            return itemHandler.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return itemHandler.isItemValid(slot, stack);
        }
    }

    public static class ItemHandlerModifiableWrapperItem extends ItemHandlerWrapperItem implements IItemHandlerModifiable {

        private final IItemHandlerModifiable itemHandler;

        public ItemHandlerModifiableWrapperItem(IItemHandlerModifiable itemHandler, BlockEntityItemCapabilityProxyNeoForge tile) {
            super(itemHandler, tile);
            this.itemHandler = itemHandler;
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            itemHandler.setStackInSlot(slot, stack);
            tile.markContentsChanged();
        }
    }

    /**
     * Marks the proxy as changed when the energy storage of the contained item modifies it,
     * for callers that keep the capability instead of looking it up again.
     */
    public static class EnergyStorageWrapperItem implements IEnergyStorage {

        private final IEnergyStorage energyStorage;
        private final BlockEntityItemCapabilityProxyNeoForge tile;

        public EnergyStorageWrapperItem(IEnergyStorage energyStorage, BlockEntityItemCapabilityProxyNeoForge tile) {
            this.energyStorage = energyStorage;
            this.tile = tile;
        }

        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            int ret = energyStorage.receiveEnergy(maxReceive, simulate);
            if (!simulate && ret > 0) {
                tile.markContentsChanged();
            }
            return ret;
        }

        @Override
        public int extractEnergy(int maxExtract, boolean simulate) {
            int ret = energyStorage.extractEnergy(maxExtract, simulate);
            if (!simulate && ret > 0) {
                tile.markContentsChanged();
            }
            return ret;
        }

        @Override
        public int getEnergyStored() {
            return energyStorage.getEnergyStored();
        }

        @Override
        public int getMaxEnergyStored() {
            return energyStorage.getMaxEnergyStored();
        }

        @Override
        public boolean canExtract() {
            return energyStorage.canExtract();
        }

        @Override
        public boolean canReceive() {
            return energyStorage.canReceive();
        }
    }
}
