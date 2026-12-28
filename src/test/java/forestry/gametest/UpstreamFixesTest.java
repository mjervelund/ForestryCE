package forestry.gametest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.connection.ConnectionType;

import forestry.api.apiculture.IBeeModifier;
import forestry.api.arboriculture.ForestryTreeSpecies;
import forestry.api.arboriculture.ITreeSpecies;
import forestry.api.arboriculture.genetics.TreeLifeStage;
import forestry.apiculture.features.ApicultureItems;
import forestry.arboriculture.worldgen.PadaukFeature;
import forestry.arboriculture.worldgen.TreeBlockTypeLog;
import forestry.core.content.energy.blocks.EngineBlockType;
import forestry.core.content.energy.features.EnergyBlocks;
import forestry.core.content.energy.tiles.CombustionEngineBlockEntity;
import forestry.core.features.CoreBlocks;
import forestry.core.platform.fluids.ForestryFluids;
import forestry.core.platform.inventory.InventoryPlain;
import forestry.core.platform.legacy.fluids.capability.IFluidHandler;
import forestry.core.platform.util.RecipeUtils;
import forestry.core.platform.util.SpeciesUtil;
import forestry.mail.features.MailDataComponents;
import forestry.mail.letters.Letter;
import forestry.mail.letters.MailAddress;

/** The faults that upstream fixed after our version branched off. */
public class UpstreamFixesTest {
	private static ItemStack enchantedSword(ServerLevel level) {
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
		return sword;
	}

	@ForestryGameTest
	public static void enchantedItemsSurviveSavingAnInventory(GameTestHelper helper) {
		HolderLookup.Provider registries = helper.getLevel().registryAccess();
		ItemStack sword = enchantedSword(helper.getLevel());
		InventoryPlain saved = new InventoryPlain(2, "test", 64);
		saved.setItem(0, sword.copy());
		saved.setItem(1, new ItemStack(Items.DIRT, 5));
		CompoundTag nbt = saved.write(new CompoundTag(), registries);

		InventoryPlain loaded = new InventoryPlain(2, "test", 64);
		loaded.read(nbt, registries);
		helper.assertTrue(loaded.getItem(1).is(Items.DIRT) && loaded.getItem(1).getCount() == 5, "the plain item did not come back");
		helper.assertTrue(ItemStack.matches(sword, loaded.getItem(0)), "the enchanted sword came back as " + loaded.getItem(0));
		helper.succeed();
	}

	@ForestryGameTest
	public static void letterWithAnEnchantedItemCanBeSent(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Letter letter = new Letter(new MailAddress(new GameProfile(java.util.UUID.randomUUID(), "sender")), null);
		letter.addAttachment(enchantedSword(level));
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
		try {
			MailDataComponents.LETTER_DATA.get().streamCodec().encode(buffer, letter);
			MailDataComponents.LETTER_DATA.get().streamCodec().decode(buffer);
		} catch (RuntimeException e) {
			helper.fail("the letter cannot go over the network, which kicks the player: " + e);
			return;
		} finally {
			buffer.release();
		}
		helper.succeed();
	}

	@ForestryGameTest
	public static void saplingInACraftingGridDoesNotThrow(GameTestHelper helper) {
		ItemStack sapling = SpeciesUtil.TREE_TYPE.get().createStack(ForestryTreeSpecies.PADAUK, TreeLifeStage.SAPLING);
		CraftingInput input = CraftingInput.of(2, 1, List.of(sapling, new ItemStack(Items.BEDROCK)));
		try {
			helper.assertTrue(RecipeUtils.findMatchingRecipes(input, helper.getLevel()).isEmpty(), "a sapling and bedrock made something");
		} catch (ClassCastException e) {
			helper.fail("looking up a recipe for a sapling threw " + e);
			return;
		}
		helper.succeed();
	}

	@ForestryGameTest
	public static void padaukGivesUpWhenNoBranchFits(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos start = helper.absolutePos(new BlockPos(8, 2, 8));
		for (BlockPos pos : BlockPos.betweenClosed(start.offset(-6, 0, -6), start.offset(6, 18, 6))) {
			if (pos.getX() != start.getX() || pos.getZ() != start.getZ()) {
				level.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		// Stands in for the watchdog: the loop used to run for ever
		List<BlockPos> branches = new ArrayList<>() {
			private int attempts;

			@Override
			public boolean addAll(Collection<? extends BlockPos> ends) {
				if (++this.attempts > 10_000) {
					throw new IllegalStateException("still trying to place a branch after 10000 attempts");
				}
				return super.addAll(ends);
			}
		};
		ITreeSpecies species = SpeciesUtil.TREE_TYPE.get().getSpecies(ForestryTreeSpecies.PADAUK);
		PadaukFeature feature = new PadaukFeature(species);
		RandomSource random = RandomSource.create(7);
		try {
			feature.preGenerate(species.getDefaultGenome(), level, random, start);
			feature.generateTrunk(level, new ArrayList<>(), branches, random, new TreeBlockTypeLog(species, species.getDefaultGenome()), start);
		} catch (IllegalStateException e) {
			helper.fail(e.getMessage());
			return;
		} finally {
			for (BlockPos pos : BlockPos.betweenClosed(start.offset(-6, 0, -6), start.offset(6, 18, 6))) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		helper.succeed();
	}

	@ForestryGameTest
	public static void worktableSkipsStockThatDoesNotFit(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		var matrix = new forestry.core.content.worktable.inventory.WorktableCraftingContainer();
		matrix.setItem(0, new ItemStack(Items.OAK_LOG));
		var recipe = RecipeUtils.findMatchingRecipes(matrix.asCraftInput(), level).getFirst().value();
		NonNullList<ItemStack> stock = NonNullList.of(ItemStack.EMPTY, new ItemStack(Items.DIRT, 3), new ItemStack(Items.OAK_LOG, 3));
		var used = RecipeUtils.getUsedMatrix(matrix, stock, level, recipe);
		helper.assertTrue(used != null && used.getItem(0).is(Items.OAK_LOG), "the worktable did not find the log behind the dirt");
		helper.succeed();
	}

	private static CombustionEngineBlockEntity runningEngine(GameTestHelper helper, BlockPos pos) {
		helper.setBlock(pos, EnergyBlocks.ENGINES.get(EngineBlockType.COMBUSTION).block());
		helper.setBlock(pos.east(), Blocks.REDSTONE_BLOCK);
		return (CombustionEngineBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
	}

	@ForestryGameTest
	public static void combustionEngineKeepsItsFuelWithoutCoolant(GameTestHelper helper) {
		CombustionEngineBlockEntity engine = runningEngine(helper, new BlockPos(2, 2, 2));
		IFluidHandler tanks = engine.getFluidHandler(null);
		tanks.fill(ForestryFluids.BIO_ETHANOL.getFluid(3_000), IFluidHandler.FluidAction.EXECUTE);
		helper.runAfterDelay(20, () -> {
			int fuel = engine.getTankManager().getFluidInTank(0).getAmount();
			helper.assertTrue(fuel == 2_000, "one bucket of fuel should be in use and 2000 mB left, there is " + fuel);
			helper.succeed();
		});
	}

	@ForestryGameTest
	public static void combustionEngineCountsTheCoolantItGot(GameTestHelper helper) {
		CombustionEngineBlockEntity engine = runningEngine(helper, new BlockPos(2, 2, 2));
		engine.getFluidHandler(null).fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.EXECUTE);
		helper.runAfterDelay(5, () -> {
			// a bucket of water takes up 10000 units of heat
			int cooling = engine.getTankManager().getFluidInTank(3).getAmount();
			helper.assertTrue(cooling > 0 && cooling <= 1_000, "100 mB of water should cool for 1000 units, it is " + cooling);
			helper.succeed();
		});
	}

	@ForestryGameTest
	public static void doubleSlabDropsBothSlabs(GameTestHelper helper) {
		BlockState slab = CoreBlocks.ASH_BRICKS.slab().defaultState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
		int count = 0;
		for (ItemStack drop : Block.getDrops(slab, helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)), null)) {
			count += drop.getCount();
		}
		helper.assertTrue(count == 2, "a double slab dropped " + count);
		helper.succeed();
	}

	@ForestryGameTest
	public static void hiveFramesAddUp(GameTestHelper helper) {
		ItemStack frame = ApicultureItems.FRAME_PROVEN.stack();
		IBeeModifier modifier = ApicultureItems.FRAME_PROVEN.item().getBeeModifier(frame);
		var genome = SpeciesUtil.BEE_TYPE.get().getAllSpecies().iterator().next().getDefaultGenome();
		float once = modifier.modifyGeneticDecay(genome, 1f);
		float twice = modifier.modifyGeneticDecay(genome, once);
		helper.assertTrue(Math.abs(twice - once * once) < 1e-4, "two frames give " + twice + ", one " + once);
		float fast = modifier.modifyProductionSpeed(genome, 12f);
		helper.assertTrue(fast >= 12f, "a frame slowed a 12x hive down to " + fast);
		helper.succeed();
	}
}
