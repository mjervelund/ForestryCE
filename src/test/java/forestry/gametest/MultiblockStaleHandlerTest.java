package forestry.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import forestry.agriculture.features.MultifarmBlocks;
import forestry.agriculture.multifarm.blocks.MultifarmBlockType;
import forestry.agriculture.multifarm.blocks.MultifarmMaterialType;
import forestry.agriculture.multifarm.multiblock.FarmController;
import forestry.api.apiculture.genetics.BeeLifeStage;
import forestry.core.platform.util.SpeciesUtil;

/**
 * A pipe looks a neighbour's handler up once and keeps it until the block's capabilities are invalidated. The farm
 * valve's tank and the alveary's inventory belong to the controller, and a machine that is broken and repaired gets a
 * new one, so a pipe that was not told kept filling the discarded controller: the farm ran dry and stopped harvesting
 * until its chunk reloaded. The caches here stand in for such a pipe.
 */
public class MultiblockStaleHandlerTest {
	// same spot as MultiblockGameTests: the grid's cells are 6x8 blocks, a machine elsewhere could touch a neighbour's
	private static final BlockPos BASE = new BlockPos(6, 1, 6);
	private static final BlockPos VALVE = BASE.offset(1, 1, 0);
	private static final int TIMEOUT = 200;

	@ForestryGameTest(timeoutTicks = TIMEOUT)
	public static void farmValveFillsRepairedFarm(GameTestHelper helper) {
		farmValve(helper, false);
	}

	@ForestryGameTest(timeoutTicks = TIMEOUT)
	public static void farmValveFillsFarmWithReplacedHolder(GameTestHelper helper) {
		farmValve(helper, true);
	}

	@ForestryGameTest(timeoutTicks = TIMEOUT)
	public static void alvearyTakesItemsAfterRepair(GameTestHelper helper) {
		alvearyItems(helper, false);
	}

	@ForestryGameTest(timeoutTicks = TIMEOUT)
	public static void alvearyTakesItemsAfterHolderReplaced(GameTestHelper helper) {
		alvearyItems(helper, true);
	}

	private static void farmValve(GameTestHelper helper, boolean breakHolder) {
		ServerLevel level = helper.getLevel();
		BlockPos valve = helper.absolutePos(VALVE);
		List<BlockPos> members = MultiblockTestSupport.buildFarm(helper, BASE);
		helper.setBlock(VALVE, MultifarmBlocks.FARM.get(MultifarmBlockType.VALVE, MultifarmMaterialType.STONE_BRICK).defaultState());
		var pipe = BlockCapabilityCache.create(Capabilities.Fluid.BLOCK, level, valve, Direction.NORTH);

		breakAndRepair(helper, members, breakHolder,
			() -> {
				helper.assertTrue(fill(pipe.getCapability()) == 1000, "the valve took no water");
				helper.assertTrue(water(level, valve) == 1000, "the water did not reach the farm");
			},
			() -> fill(pipe.getCapability()),
			() -> {
				int before = water(level, valve);
				helper.assertTrue(before == 1000, "the repaired farm holds " + before + " mB instead of the 1000 it had");
				fill(pipe.getCapability());
				int after = water(level, valve);
				helper.assertTrue(after == 2000, "the pipe filled a stale tank, the repaired farm holds " + after + " mB instead of 2000");
			});
	}

	private static void alvearyItems(GameTestHelper helper, boolean breakHolder) {
		ServerLevel level = helper.getLevel();
		List<BlockPos> members = MultiblockTestSupport.buildAlveary(helper, BASE);
		BlockPos part = helper.absolutePos(BASE.offset(1, 1, 0));
		ItemStack drone = SpeciesUtil.BEE_TYPE.get().getDefaultSpecies().createStack(BeeLifeStage.DRONE);
		var pipe = BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, part, null);

		breakAndRepair(helper, members, breakHolder,
			() -> {
				insert(pipe.getCapability(), drone);
				helper.assertTrue(drones(level, part, drone) == 1, "the drone did not reach the alveary");
			},
			() -> insert(pipe.getCapability(), drone),
			() -> {
				int before = drones(level, part, drone);
				helper.assertTrue(before == 1, "the repaired alveary holds " + before + " drones instead of the 1 it had");
				insert(pipe.getCapability(), drone);
				int after = drones(level, part, drone);
				helper.assertTrue(after == 2, "the drone went to a stale inventory, the repaired alveary holds " + after + " instead of 2");
			});
	}

	// whileBroken is the pipe trying once more before the repair, so that it also caches what a broken machine hands out
	private static void breakAndRepair(GameTestHelper helper, List<BlockPos> members, boolean breakHolder, Runnable whileFormed, Runnable whileBroken, Runnable afterRepair) {
		ServerLevel level = helper.getLevel();
		// sorted lowest first, and the lowest member is the holder; the last one is a plain corner
		BlockPos broken = breakHolder ? members.getFirst() : members.getLast();
		BlockState state = level.getBlockState(broken);
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(MultiblockTestSupport.isAssembled(level, members.getFirst()), "the machine did not form");
				whileFormed.run();
				level.destroyBlock(broken, false);
			})
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(!MultiblockTestSupport.isAssembled(level, members.get(1)), "the broken machine is still assembled");
				whileBroken.run();
				level.setBlockAndUpdate(broken, state);
			})
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(MultiblockTestSupport.isAssembled(level, members.getFirst()), "the repaired machine did not form");
				afterRepair.run();
			})
			.thenSucceed();
	}

	private static int fill(ResourceHandler<FluidResource> handler) {
		if (handler == null) {
			return 0;
		}
		try (Transaction transaction = Transaction.openRoot()) {
			int filled = handler.insert(FluidResource.of(Fluids.WATER), 1000, transaction);
			transaction.commit();
			return filled;
		}
	}

	private static void insert(ResourceHandler<ItemResource> handler, ItemStack stack) {
		if (handler == null) {
			return;
		}
		try (Transaction transaction = Transaction.openRoot()) {
			handler.insert(ItemResource.of(stack), 1, transaction);
			transaction.commit();
		}
	}

	private static int water(ServerLevel level, BlockPos valve) {
		return MultiblockTestSupport.controllerAt(level, valve) instanceof FarmController farm
			? farm.getTankManager().getFluidInTank(0).getAmount() : -1;
	}

	private static int drones(ServerLevel level, BlockPos part, ItemStack drone) {
		return MultiblockTestSupport.snapshot(level, part).stream().filter(stack -> stack.is(drone.getItem())).mapToInt(ItemStack::getCount).sum();
	}
}
