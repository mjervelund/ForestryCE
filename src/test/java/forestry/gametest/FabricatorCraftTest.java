package forestry.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import forestry.core.content.machines.tiles.TileFabricator;

/**
 * No recipe of the thermionic fabricator needs a plan, so each of them has to match an empty plan slot.
 */
public class FabricatorCraftTest {
	@ForestryGameTest(timeoutTicks = 400)
	public static void craftsWithoutAPlan(GameTestHelper helper) {
		BlockPos pos = new BlockPos(1, 1, 1);
		helper.setBlock(pos, BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("forestry", "thermionic_fabricator")));
		TileFabricator fabricator = helper.getBlockEntity(pos, TileFabricator.class);
		fabricator.setItem(0, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("forestry", "beeswax")), 2));
		fabricator.setItem(3, new ItemStack(Items.IRON_INGOT, 8));
		for (int slot = 0; slot < 9; slot++) {
			if (slot != 4) {
				fabricator.getCraftingInventory().setItem(slot, new ItemStack(Items.IRON_INGOT));
			}
		}
		helper.onEachTick(() -> {
			EnergyHandler energy = helper.getLevel().getCapability(Capabilities.Energy.BLOCK, helper.absolutePos(pos), null);
			try (Transaction tx = Transaction.openRoot()) {
				energy.insert(1000, tx);
				tx.commit();
			}
		});
		helper.succeedWhen(() -> {
			ItemStack result = fabricator.getItem(2);
			helper.assertTrue(BuiltInRegistries.ITEM.getKey(result.getItem()).getPath().equals("metal_plating_iron") && result.getCount() == 8,
				"no iron plating, result slot: " + result);
			helper.assertTrue(fabricator.getItem(3).isEmpty(), "the iron is still there");
		});
	}
}
