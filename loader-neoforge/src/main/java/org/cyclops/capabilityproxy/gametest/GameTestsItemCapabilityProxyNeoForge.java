package org.cyclops.capabilityproxy.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import org.cyclops.capabilityproxy.RegistryEntries;
import org.cyclops.capabilityproxy.block.BlockItemCapabilityProxy;
import org.cyclops.capabilityproxy.blockentity.BlockEntityItemCapabilityProxyNeoForge;

import java.util.List;

/**
 * Checks that changes to the item in an item capability proxy are saved.
 * @author rubensworks
 */
public class GameTestsItemCapabilityProxyNeoForge {

    private static final BlockPos POS = new BlockPos(2, 2, 2);

    private static BlockEntityItemCapabilityProxyNeoForge placeProxy(GameTestHelper helper, ItemStack contents) {
        helper.setBlock(POS, RegistryEntries.BLOCK_ITEM_CAPABILITY_PROXY.value().defaultBlockState()
                .setValue(BlockItemCapabilityProxy.FACING, Direction.UP));
        BlockEntityItemCapabilityProxyNeoForge blockEntity = helper.getBlockEntity(POS);
        blockEntity.getInventory().setItem(0, contents);
        markSaved(helper);
        return blockEntity;
    }

    private static <T> T getCapability(GameTestHelper helper, BlockCapability<T, Direction> capability, Direction side) {
        return helper.getLevel().getCapability(capability, helper.absolutePos(POS), side);
    }

    // Looks up a capability like a caller that keeps it, so that only later modifications are checked
    private static <T> T getCapabilityKept(GameTestHelper helper, BlockCapability<T, Direction> capability) {
        T value = getCapability(helper, capability, Direction.DOWN);
        helper.assertTrue(value != null, "capability is present");
        markSaved(helper);
        return value;
    }

    private static void markSaved(GameTestHelper helper) {
        helper.getLevel().getChunkAt(helper.absolutePos(POS)).setUnsaved(false);
    }

    private static boolean isUnsaved(GameTestHelper helper) {
        return helper.getLevel().getChunkAt(helper.absolutePos(POS)).isUnsaved();
    }

    private static ItemStack shulkerBoxWith(ItemStack contents) {
        ItemStack shulkerBox = new ItemStack(Items.SHULKER_BOX);
        shulkerBox.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(contents)));
        return shulkerBox;
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyLookupMarksChanged(GameTestHelper helper) {
        placeProxy(helper, new ItemStack(Items.SHULKER_BOX));
        helper.assertTrue(getCapability(helper, Capabilities.ItemHandler.BLOCK, Direction.DOWN) != null, "capability is present");
        helper.assertTrue(isUnsaved(helper), "looking up a capability of the item did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyLookupOfAbsentCapabilityDoesNotMarkChanged(GameTestHelper helper) {
        placeProxy(helper, new ItemStack(Items.STICK));
        helper.assertTrue(getCapability(helper, Capabilities.ItemHandler.BLOCK, Direction.DOWN) == null, "capability is absent");
        helper.assertTrue(getCapability(helper, Capabilities.ItemHandler.BLOCK, Direction.UP) != null, "proxy inventory is present");
        helper.assertFalse(isUnsaved(helper), "looking up an absent capability marked the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyItemInsertMarksChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.SHULKER_BOX));
        IItemHandler itemHandler = getCapabilityKept(helper, Capabilities.ItemHandler.BLOCK);
        helper.assertTrue(itemHandler.insertItem(0, new ItemStack(Items.APPLE), false).isEmpty(), "apple is inserted");
        helper.assertTrue(blockEntity.getInventory().getItem(0).get(DataComponents.CONTAINER).stream().anyMatch(s -> s.is(Items.APPLE)), "shulker box contains the apple");
        helper.assertTrue(isUnsaved(helper), "inserting did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyItemExtractMarksChanged(GameTestHelper helper) {
        placeProxy(helper, shulkerBoxWith(new ItemStack(Items.APPLE, 3)));
        IItemHandler itemHandler = getCapabilityKept(helper, Capabilities.ItemHandler.BLOCK);
        helper.assertValueEqual(itemHandler.extractItem(0, 2, false).getCount(), 2, "extracted apples");
        helper.assertTrue(isUnsaved(helper), "extracting did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyItemSetStackInSlotMarksChanged(GameTestHelper helper) {
        placeProxy(helper, new ItemStack(Items.SHULKER_BOX));
        IItemHandler itemHandler = getCapabilityKept(helper, Capabilities.ItemHandler.BLOCK);
        helper.assertTrue(itemHandler instanceof IItemHandlerModifiable, "item handler is still modifiable");
        ((IItemHandlerModifiable) itemHandler).setStackInSlot(0, new ItemStack(Items.APPLE));
        helper.assertTrue(isUnsaved(helper), "setting a slot did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyItemSimulateAndNoopDoNotMarkChanged(GameTestHelper helper) {
        placeProxy(helper, new ItemStack(Items.SHULKER_BOX));
        IItemHandler itemHandler = getCapabilityKept(helper, Capabilities.ItemHandler.BLOCK);
        helper.assertTrue(itemHandler.insertItem(0, new ItemStack(Items.APPLE), true).isEmpty(), "apple can be inserted");
        helper.assertTrue(itemHandler.extractItem(0, 1, false).isEmpty(), "nothing to extract");
        helper.assertValueEqual(itemHandler.insertItem(0, new ItemStack(Items.SHULKER_BOX), false).getCount(), 1, "shulker box is refused");
        helper.assertFalse(isUnsaved(helper), "a simulated or failed operation marked the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyFluidFillMarksChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.BUCKET));
        IFluidHandler fluidHandler = getCapabilityKept(helper, Capabilities.FluidHandler.BLOCK);
        helper.assertValueEqual(fluidHandler.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE), 1000, "filled");
        helper.assertTrue(blockEntity.getInventory().getItem(0).is(Items.WATER_BUCKET), "bucket is filled");
        helper.assertTrue(isUnsaved(helper), "filling did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyFluidDrainMarksChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.WATER_BUCKET));
        IFluidHandler fluidHandler = getCapabilityKept(helper, Capabilities.FluidHandler.BLOCK);
        helper.assertValueEqual(fluidHandler.drain(1000, IFluidHandler.FluidAction.EXECUTE).getAmount(), 1000, "drained");
        helper.assertTrue(blockEntity.getInventory().getItem(0).is(Items.BUCKET), "bucket is empty");
        helper.assertTrue(isUnsaved(helper), "draining did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyFluidSimulateAndNoopDoNotMarkChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.WATER_BUCKET));
        IFluidHandler fluidHandler = getCapabilityKept(helper, Capabilities.FluidHandler.BLOCK);
        helper.assertValueEqual(fluidHandler.drain(1000, IFluidHandler.FluidAction.SIMULATE).getAmount(), 1000, "can be drained");
        helper.assertValueEqual(fluidHandler.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE), 0, "bucket is full");
        helper.assertTrue(fluidHandler.drain(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE).isEmpty(), "no lava to drain");
        helper.assertTrue(blockEntity.getInventory().getItem(0).is(Items.WATER_BUCKET), "bucket is unchanged");
        helper.assertFalse(isUnsaved(helper), "a simulated or failed operation marked the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyEnergyMarksChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.STICK));
        // No vanilla item stores energy, so the wrapper is checked directly
        IEnergyStorage energyStorage = new BlockEntityItemCapabilityProxyNeoForge.EnergyStorageWrapperItem(new EnergyStorage(1000), blockEntity);

        helper.assertValueEqual(energyStorage.receiveEnergy(100, true), 100, "can receive");
        helper.assertValueEqual(energyStorage.extractEnergy(100, false), 0, "nothing to extract");
        helper.assertFalse(isUnsaved(helper), "a simulated or failed operation marked the proxy as changed");

        helper.assertValueEqual(energyStorage.receiveEnergy(100, false), 100, "received");
        helper.assertTrue(isUnsaved(helper), "receiving did not mark the proxy as changed");

        markSaved(helper);
        helper.assertValueEqual(energyStorage.extractEnergy(40, false), 40, "extracted");
        helper.assertTrue(isUnsaved(helper), "extracting did not mark the proxy as changed");
        helper.succeed();
    }

}
