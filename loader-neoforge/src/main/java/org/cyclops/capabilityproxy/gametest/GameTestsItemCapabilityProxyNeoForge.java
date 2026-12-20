package org.cyclops.capabilityproxy.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.cyclops.capabilityproxy.RegistryEntries;
import org.cyclops.capabilityproxy.block.BlockItemCapabilityProxy;
import org.cyclops.capabilityproxy.blockentity.BlockEntityItemCapabilityProxyNeoForge;
import org.cyclops.cyclopscore.gametest.GameTest;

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
        BlockEntityItemCapabilityProxyNeoForge blockEntity = helper.getBlockEntity(POS, BlockEntityItemCapabilityProxyNeoForge.class);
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
        helper.assertTrue(value != null, "capability is absent");
        markSaved(helper);
        return value;
    }

    private static void markSaved(GameTestHelper helper) {
        helper.getLevel().getChunkAt(helper.absolutePos(POS)).tryMarkSaved();
    }

    private static boolean isUnsaved(GameTestHelper helper) {
        return helper.getLevel().getChunkAt(helper.absolutePos(POS)).isUnsaved();
    }

    private static ItemStack shulkerBoxWith(ItemStack contents) {
        ItemStack shulkerBox = new ItemStack(Items.SHULKER_BOX);
        shulkerBox.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(contents)));
        return shulkerBox;
    }

    private static int countApples(BlockEntityItemCapabilityProxyNeoForge blockEntity) {
        return blockEntity.getInventory().getItem(0).getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                .allItemsCopyStream()
                .filter(stack -> stack.is(Items.APPLE))
                .mapToInt(ItemStack::getCount)
                .sum();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyLookupDoesNotMarkChanged(GameTestHelper helper) {
        placeProxy(helper, new ItemStack(Items.SHULKER_BOX));
        helper.assertTrue(getCapability(helper, Capabilities.Item.BLOCK, Direction.DOWN) != null, "capability is absent");
        helper.assertFalse(isUnsaved(helper), "looking up a capability marked the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyLookupOfAbsentCapabilityDoesNotMarkChanged(GameTestHelper helper) {
        placeProxy(helper, new ItemStack(Items.STICK));
        helper.assertTrue(getCapability(helper, Capabilities.Item.BLOCK, Direction.DOWN) == null, "capability is present");
        helper.assertTrue(getCapability(helper, Capabilities.Item.BLOCK, Direction.UP) != null, "proxy inventory is absent");
        helper.assertFalse(isUnsaved(helper), "looking up an absent capability marked the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyItemInsertMarksChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.SHULKER_BOX));
        ResourceHandler<ItemResource> itemHandler = getCapabilityKept(helper, Capabilities.Item.BLOCK);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(itemHandler.insert(0, ItemResource.of(Items.APPLE), 1, transaction), 1, "inserted apples");
            transaction.commit();
        }
        helper.assertValueEqual(countApples(blockEntity), 1, "apples in shulker box");
        helper.assertTrue(isUnsaved(helper), "inserting did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyItemExtractMarksChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, shulkerBoxWith(new ItemStack(Items.APPLE, 3)));
        ResourceHandler<ItemResource> itemHandler = getCapabilityKept(helper, Capabilities.Item.BLOCK);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(itemHandler.extract(0, ItemResource.of(Items.APPLE), 2, transaction), 2, "extracted apples");
            transaction.commit();
        }
        helper.assertValueEqual(countApples(blockEntity), 1, "apples in shulker box");
        helper.assertTrue(isUnsaved(helper), "extracting did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyItemNoopDoesNotMarkChanged(GameTestHelper helper) {
        placeProxy(helper, shulkerBoxWith(new ItemStack(Items.APPLE)));
        ResourceHandler<ItemResource> itemHandler = getCapabilityKept(helper, Capabilities.Item.BLOCK);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(itemHandler.extract(1, ItemResource.of(Items.APPLE), 1, transaction), 0, "extracted apples");
            helper.assertValueEqual(itemHandler.insert(0, ItemResource.of(Items.STICK), 1, transaction), 0, "inserted sticks");
            transaction.commit();
        }
        helper.assertFalse(isUnsaved(helper), "a failed operation marked the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyItemAbortedInsertIsReverted(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.SHULKER_BOX));
        ResourceHandler<ItemResource> itemHandler = getCapabilityKept(helper, Capabilities.Item.BLOCK);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(itemHandler.insert(0, ItemResource.of(Items.APPLE), 1, transaction), 1, "inserted apples");
        }
        helper.assertTrue(blockEntity.getInventory().getItem(0).is(Items.SHULKER_BOX), "shulker box is gone");
        helper.assertValueEqual(countApples(blockEntity), 0, "apples in shulker box");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyFluidFillMarksChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.BUCKET));
        ResourceHandler<FluidResource> fluidHandler = getCapabilityKept(helper, Capabilities.Fluid.BLOCK);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(fluidHandler.insert(0, FluidResource.of(Fluids.WATER), 1000, transaction), 1000, "filled amount");
            transaction.commit();
        }
        helper.assertTrue(blockEntity.getInventory().getItem(0).is(Items.WATER_BUCKET), "bucket is not filled");
        helper.assertTrue(isUnsaved(helper), "filling did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyFluidDrainMarksChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.WATER_BUCKET));
        ResourceHandler<FluidResource> fluidHandler = getCapabilityKept(helper, Capabilities.Fluid.BLOCK);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(fluidHandler.extract(0, FluidResource.of(Fluids.WATER), 1000, transaction), 1000, "drained amount");
            transaction.commit();
        }
        helper.assertTrue(blockEntity.getInventory().getItem(0).is(Items.BUCKET), "bucket is not empty");
        helper.assertTrue(isUnsaved(helper), "draining did not mark the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyFluidNoopDoesNotMarkChanged(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.WATER_BUCKET));
        ResourceHandler<FluidResource> fluidHandler = getCapabilityKept(helper, Capabilities.Fluid.BLOCK);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(fluidHandler.insert(0, FluidResource.of(Fluids.WATER), 1000, transaction), 0, "filled amount");
            helper.assertValueEqual(fluidHandler.extract(0, FluidResource.of(Fluids.LAVA), 1000, transaction), 0, "drained lava amount");
            transaction.commit();
        }
        helper.assertTrue(blockEntity.getInventory().getItem(0).is(Items.WATER_BUCKET), "bucket is changed");
        helper.assertFalse(isUnsaved(helper), "a failed operation marked the proxy as changed");
        helper.succeed();
    }

    @GameTest(template = GameTestsCommon.TEMPLATE_EMPTY)
    public void testItemProxyFluidAbortedDrainIsReverted(GameTestHelper helper) {
        BlockEntityItemCapabilityProxyNeoForge blockEntity = placeProxy(helper, new ItemStack(Items.WATER_BUCKET));
        ResourceHandler<FluidResource> fluidHandler = getCapabilityKept(helper, Capabilities.Fluid.BLOCK);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(fluidHandler.extract(0, FluidResource.of(Fluids.WATER), 1000, transaction), 1000, "drained amount");
        }
        helper.assertTrue(blockEntity.getInventory().getItem(0).is(Items.WATER_BUCKET), "bucket is changed");
        helper.succeed();
    }

}
