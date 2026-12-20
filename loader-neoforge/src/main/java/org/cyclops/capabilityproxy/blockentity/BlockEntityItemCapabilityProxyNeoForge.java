package org.cyclops.capabilityproxy.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;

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
        ResourceHandler<ItemResource> inventoryHandler = VanillaContainerWrapper.of(getInventory());
        if (context instanceof Direction && context == getFacing() && blockCapability == Capabilities.Item.BLOCK) {
             return (T) inventoryHandler;
        }

        ItemStack itemStack = getContents();
        ItemCapability<T, C2> itemCapability = blockCapabilityToItemCapability(blockCapability);
        if (itemCapability == null) {
            return null;
        }
        if (itemCapability.contextClass() == ItemAccess.class) {
            // All modifications go through the inventory, which marks this proxy as changed.
            return itemStack.getCapability(itemCapability, (C2) ItemAccess.forHandlerIndexStrict(inventoryHandler, 0));
        }

        T cap = itemStack.getCapability(itemCapability, null);
        if (cap != null) {
            // Capabilities without item access can modify the item without notifying this proxy, so assume they will when they are looked up.
            markContentsChanged();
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
}
