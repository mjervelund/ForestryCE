package forestry.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/**
 * A pipe offers a filled bucket to a machine that checks the fluid in it, inside the transaction of the pipe.
 */
public class ContainerInsertTest {
	@ForestryGameTest
	public static void machinesTakeBucketsFromPipes(GameTestHelper helper) {
		BlockPos pos = new BlockPos(1, 1, 1);
		for (String id : List.of("bottler", "carpenter", "fermenter", "moistener", "still", "squeezer", "thermionic_fabricator")) {
			Block block = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("forestry", id));
			helper.assertTrue(block != Blocks.AIR, "no block " + id);
			helper.setBlock(pos, block);
			for (Direction side : Direction.values()) {
				ResourceHandler<ItemResource> items = helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(pos), side);
				if (items == null) {
					continue;
				}
				try (Transaction tx = Transaction.openRoot()) {
					items.insert(ItemResource.of(Items.WATER_BUCKET), 1, tx);
				} catch (IllegalStateException e) {
					throw helper.assertionException(pos, id + " from " + side + ": " + e.getMessage());
				}
			}
		}
		helper.succeed();
	}

	@ForestryGameTest
	public static void bottlerTakesAWaterBucket(GameTestHelper helper) {
		BlockPos pos = new BlockPos(1, 1, 1);
		helper.setBlock(pos, BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("forestry", "bottler")));
		int took = 0;
		for (Direction side : Direction.values()) {
			ResourceHandler<ItemResource> items = helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(pos), side);
			try (Transaction tx = Transaction.openRoot()) {
				took += items.insert(ItemResource.of(Items.WATER_BUCKET), 1, tx);
			}
		}
		helper.assertTrue(took > 0, "no side of the bottler takes a water bucket");
		helper.succeed();
	}
}
