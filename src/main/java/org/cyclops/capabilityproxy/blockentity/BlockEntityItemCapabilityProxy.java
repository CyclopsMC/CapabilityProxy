package org.cyclops.capabilityproxy.blockentity;

import com.google.common.collect.Maps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.apache.commons.lang3.tuple.Pair;
import org.cyclops.capabilityproxy.RegistryEntries;
import org.cyclops.capabilityproxy.block.BlockItemCapabilityProxy;
import org.cyclops.capabilityproxy.inventory.container.ContainerItemCapabilityProxy;
import org.cyclops.cyclopscore.blockentity.CyclopsBlockEntity;
import org.cyclops.cyclopscore.fluid.FluidHandlerWrapper;
import org.cyclops.cyclopscore.helper.BlockHelpers;
import org.cyclops.cyclopscore.inventory.SimpleInventory;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;

/**
 * An item capability proxy.
 * @author rubensworks
 */
public class BlockEntityItemCapabilityProxy extends CyclopsBlockEntity implements MenuProvider {

    private final SimpleInventory inventory;
    private final Map<Pair<String, Capability<?>>, LazyOptional<?>> cachedCapabilities = Maps.newHashMap();

    public BlockEntityItemCapabilityProxy(BlockPos blockPos, BlockState blockState) {
        super(RegistryEntries.TILE_ENTITY_ITEM_CAPABILITY_PROXY, blockPos, blockState);
        this.inventory = new SimpleInventory(1, 1) {
            @Override
            public void setItem(int slotId, ItemStack itemstack) {
                boolean wasEmpty = getItem(slotId).isEmpty();
                super.setItem(slotId, itemstack);
                boolean isEmpty = itemstack.isEmpty();
                if (wasEmpty != isEmpty) {
                    getLevel().setBlockAndUpdate(getBlockPos(), getLevel().getBlockState(getBlockPos())
                            .setValue(BlockItemCapabilityProxy.INACTIVE, isEmpty));
                } else {
                    // Trigger a block update anyway, so nearby blocks can recheck capabilities.
                    BlockHelpers.markForUpdate(getLevel(), getBlockPos());
                }
                invalidateCapsCached();
            }
        };
        this.inventory.addDirtyMarkListener(this);
        addCapabilityInternal(ForgeCapabilities.ITEM_HANDLER, LazyOptional.of(getInventory()::getItemHandler));
    }

    @Override
    public void read(CompoundTag tag) {
        super.read(tag);
        this.inventory.read(tag);
    }

    @Override
    public void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        this.inventory.write(tag);
    }

    public SimpleInventory getInventory() {
        return inventory;
    }

    public Direction getFacing() {
        return BlockHelpers.getSafeBlockStateProperty(getLevel().getBlockState(getBlockPos()), BlockItemCapabilityProxy.FACING, Direction.UP);
    }

    protected ItemStack getContents() {
        return this.inventory.getItem(0);
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction facing) {
        // Check if we are handling the fluid capability
        boolean transformFluidCapability = capability == ForgeCapabilities.FLUID_HANDLER;
        if (transformFluidCapability) {
            capability = (Capability<T>) ForgeCapabilities.FLUID_HANDLER_ITEM;
        }

        if (facing == getFacing()) {
            return super.getCapability(capability, facing);
        }
        ItemStack itemStack = getContents();
        Capability<T> finalCapability = capability;
        return BlockEntityCapabilityProxy.getCapabilityCached(cachedCapabilities, capability, "",
                () -> {
                    LazyOptional<T> cap = itemStack.getCapability(finalCapability, facing);

                    // Modify fluid capability instance so that the container is always updated into this tile after modifications
                    if (transformFluidCapability) {
                        cap = cap.<IFluidHandlerItem>cast()
                                .lazyMap(fluidHandler -> new FluidHandlerWrapperItem(fluidHandler, this))
                                .cast();
                    } else if (finalCapability == ForgeCapabilities.ITEM_HANDLER) {
                        cap = cap.<IItemHandler>cast()
                                .lazyMap(itemHandler -> ItemHandlerWrapperItem.of(itemHandler, this))
                                .cast();
                    } else if (finalCapability == ForgeCapabilities.ENERGY) {
                        cap = cap.<IEnergyStorage>cast()
                                .lazyMap(energyStorage -> new EnergyStorageWrapperItem(energyStorage, this))
                                .cast();
                    }
                    return cap;
                });
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.capabilityproxy.item_capability_proxy");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new ContainerItemCapabilityProxy(id, playerInventory, this.getInventory());
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        invalidateCapsCached();
    }

    protected void invalidateCapsCached() {
        for (LazyOptional<?> value : cachedCapabilities.values()) {
            value.invalidate();
        }
        cachedCapabilities.clear();
    }

    public static class FluidHandlerWrapperItem extends FluidHandlerWrapper implements IFluidHandlerItem {

        private final IFluidHandlerItem fluidHandler;
        private final BlockEntityItemCapabilityProxy tile;

        public FluidHandlerWrapperItem(IFluidHandlerItem fluidHandler, BlockEntityItemCapabilityProxy tile) {
            super(fluidHandler);
            this.fluidHandler = fluidHandler;
            this.tile = tile;
        }

        protected void updateContainerSlot() {
            tile.inventory.setItem(0, getContainer());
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
     * Marks the proxy as changed when the contained item's own item handler modifies it.
     */
    public static class ItemHandlerWrapperItem implements IItemHandler {

        private final IItemHandler itemHandler;
        protected final BlockEntityItemCapabilityProxy tile;

        public ItemHandlerWrapperItem(IItemHandler itemHandler, BlockEntityItemCapabilityProxy tile) {
            this.itemHandler = itemHandler;
            this.tile = tile;
        }

        public static IItemHandler of(IItemHandler itemHandler, BlockEntityItemCapabilityProxy tile) {
            if (itemHandler instanceof IItemHandlerModifiable itemHandlerModifiable) {
                return new ItemHandlerModifiableWrapperItem(itemHandlerModifiable, tile);
            }
            return new ItemHandlerWrapperItem(itemHandler, tile);
        }

        @Override
        public int getSlots() {
            return itemHandler.getSlots();
        }

        @Nonnull
        @Override
        public ItemStack getStackInSlot(int slot) {
            return itemHandler.getStackInSlot(slot);
        }

        @Nonnull
        @Override
        public ItemStack insertItem(int slot, @Nonnull ItemStack stack, boolean simulate) {
            int count = stack.getCount();
            ItemStack ret = itemHandler.insertItem(slot, stack, simulate);
            if (!simulate && ret.getCount() != count) {
                tile.setChanged();
            }
            return ret;
        }

        @Nonnull
        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemStack ret = itemHandler.extractItem(slot, amount, simulate);
            if (!simulate && !ret.isEmpty()) {
                tile.setChanged();
            }
            return ret;
        }

        @Override
        public int getSlotLimit(int slot) {
            return itemHandler.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, @Nonnull ItemStack stack) {
            return itemHandler.isItemValid(slot, stack);
        }
    }

    public static class ItemHandlerModifiableWrapperItem extends ItemHandlerWrapperItem implements IItemHandlerModifiable {

        private final IItemHandlerModifiable itemHandler;

        public ItemHandlerModifiableWrapperItem(IItemHandlerModifiable itemHandler, BlockEntityItemCapabilityProxy tile) {
            super(itemHandler, tile);
            this.itemHandler = itemHandler;
        }

        @Override
        public void setStackInSlot(int slot, @Nonnull ItemStack stack) {
            itemHandler.setStackInSlot(slot, stack);
            tile.setChanged();
        }
    }

    /**
     * Marks the proxy as changed when the contained item's own energy storage modifies it.
     */
    public static class EnergyStorageWrapperItem implements IEnergyStorage {

        private final IEnergyStorage energyStorage;
        private final BlockEntityItemCapabilityProxy tile;

        public EnergyStorageWrapperItem(IEnergyStorage energyStorage, BlockEntityItemCapabilityProxy tile) {
            this.energyStorage = energyStorage;
            this.tile = tile;
        }

        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            int ret = energyStorage.receiveEnergy(maxReceive, simulate);
            if (!simulate && ret > 0) {
                tile.setChanged();
            }
            return ret;
        }

        @Override
        public int extractEnergy(int maxExtract, boolean simulate) {
            int ret = energyStorage.extractEnergy(maxExtract, simulate);
            if (!simulate && ret > 0) {
                tile.setChanged();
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
