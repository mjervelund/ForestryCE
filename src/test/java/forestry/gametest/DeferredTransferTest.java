package forestry.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import forestry.core.platform.legacy.LegacyCapabilities;
import forestry.core.platform.legacy.energy.EnergyStorage;
import forestry.core.platform.legacy.fluids.capability.templates.FluidTank;

/**
 * Two capability lookups of one legacy handler (two sides of a tile) used in one transaction.
 */
public class DeferredTransferTest {
	@ForestryGameTest
	public static void twoSidesGiveATankOnce(GameTestHelper helper) {
		FluidTank tank = new FluidTank(1000);
		tank.setFluid(new FluidStack(Fluids.WATER, 1000));
		ResourceHandler<FluidResource> a = LegacyCapabilities.fluids(tank);
		ResourceHandler<FluidResource> b = LegacyCapabilities.fluids(tank);
		int got;
		try (Transaction tx = Transaction.openRoot()) {
			got = a.extract(water(), 1000, tx) + b.extract(water(), 1000, tx);
			tx.commit();
		}
		helper.assertValueEqual(got, 1000, "mB taken out of a tank of 1000");
		helper.assertValueEqual(tank.getFluidAmount(), 0, "mB left");
		helper.succeed();
	}

	@ForestryGameTest
	public static void twoSidesFillATankOnce(GameTestHelper helper) {
		FluidTank tank = new FluidTank(1000);
		ResourceHandler<FluidResource> a = LegacyCapabilities.fluids(tank);
		ResourceHandler<FluidResource> b = LegacyCapabilities.fluids(tank);
		int took;
		try (Transaction tx = Transaction.openRoot()) {
			took = a.insert(water(), 600, tx) + b.insert(water(), 600, tx);
			tx.commit();
		}
		helper.assertValueEqual(took, 1000, "mB accepted by a tank of 1000");
		helper.assertValueEqual(tank.getFluidAmount(), 1000, "mB in the tank");
		helper.succeed();
	}

	@ForestryGameTest
	public static void secondFluidIsNotLost(GameTestHelper helper) {
		FluidTank tank = new FluidTank(1000);
		ResourceHandler<FluidResource> handler = LegacyCapabilities.fluids(tank);
		int took;
		try (Transaction tx = Transaction.openRoot()) {
			took = handler.insert(water(), 500, tx) + handler.insert(lava(), 500, tx);
			tx.commit();
		}
		helper.assertValueEqual(tank.getFluidAmount(), took, "mB in the tank, of what it accepted");
		helper.succeed();
	}

	@ForestryGameTest
	public static void twoSidesGiveEnergyOnce(GameTestHelper helper) {
		EnergyStorage storage = new EnergyStorage(1000, 1000, 1000, 1000);
		EnergyHandler a = LegacyCapabilities.energy(storage);
		EnergyHandler b = LegacyCapabilities.energy(storage);
		int got;
		try (Transaction tx = Transaction.openRoot()) {
			got = a.extract(1000, tx) + b.extract(1000, tx);
			tx.commit();
		}
		helper.assertValueEqual(got, 1000, "FE taken out of a storage of 1000");
		helper.succeed();
	}

	@ForestryGameTest
	public static void abortedTransactionLeavesNothingPending(GameTestHelper helper) {
		FluidTank tank = new FluidTank(1000);
		ResourceHandler<FluidResource> handler = LegacyCapabilities.fluids(tank);
		try (Transaction tx = Transaction.openRoot()) {
			handler.insert(water(), 1000, tx);
		}
		try (Transaction tx = Transaction.openRoot()) {
			helper.assertValueEqual(handler.insert(lava(), 1000, tx), 1000, "mB of lava accepted after the aborted water");
			tx.commit();
		}
		helper.assertValueEqual(tank.getFluidAmount(), 1000, "mB in the tank");
		helper.succeed();
	}

	// Not constants: this class is loaded before the fluids have their components.
	private static FluidResource water() {
		return FluidResource.of(Fluids.WATER);
	}

	private static FluidResource lava() {
		return FluidResource.of(Fluids.LAVA);
	}
}
