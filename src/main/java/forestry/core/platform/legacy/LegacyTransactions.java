package forestry.core.platform.legacy;

import net.neoforged.neoforge.transfer.transaction.Transaction;

/**
 * Opens the transaction of a call through the old simulate/execute interfaces. Those calls also happen while a pipe
 * has a transaction open: a machine looks at the fluid in a container to decide whether it takes the item. A second
 * root transaction throws there, so this nests in the open one.
 */
public final class LegacyTransactions {
	private LegacyTransactions() {
	}

	@SuppressWarnings("deprecation")
	public static Transaction open() {
		return Transaction.open(Transaction.getCurrentOpenedTransaction());
	}
}
