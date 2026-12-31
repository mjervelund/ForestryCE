package forestry.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import forestry.api.mail.ILetter;
import forestry.api.mail.IMailAddress;
import forestry.mail.blocks.MailBlockType;
import forestry.mail.carriers.players.POBox;
import forestry.mail.carriers.players.POBoxRegistry;
import forestry.mail.carriers.trading.TradeStation;
import forestry.mail.carriers.trading.TradeStationRegistry;
import forestry.mail.features.MailBlocks;
import forestry.mail.features.MailItems;
import forestry.mail.letters.EnumStampDefinition;
import forestry.mail.letters.Letter;
import forestry.mail.letters.LetterUtils;
import forestry.mail.letters.MailAddress;

/**
 * A mailbox filled by a pipe: a letter the post office refuses must stay with the sender, and asking
 * whether it is accepted must not send anything.
 */
public class MailboxAutomationTest {
	private static final BlockPos MAILBOX = new BlockPos(3, 2, 3);
	private static final int FULL = POBox.SLOT_SIZE;

	@ForestryGameTest
	public static void aLetterToAFullPoBoxIsNotTaken(GameTestHelper helper) {
		IMailAddress to = player("mailfull");
		POBox box = fill(helper, to, FULL);
		helper.assertValueEqual(send(helper, mailbox(helper, MAILBOX), letter(to), true), 0, "letters taken for a full PO box");
		helper.assertValueEqual(letters(box), FULL, "letters in the PO box");
		helper.succeed();
	}

	@ForestryGameTest
	public static void aLetterToAnUnknownTraderIsNotTaken(GameTestHelper helper) {
		helper.assertValueEqual(send(helper, mailbox(helper, MAILBOX), letter(new MailAddress("nosuchtrader")), true), 0,
			"letters taken for a trade station that does not exist");
		helper.succeed();
	}

	@ForestryGameTest
	public static void aGoodLetterIsDeliveredOnce(GameTestHelper helper) {
		IMailAddress to = player("mailgood");
		POBox box = fill(helper, to, 0);
		ResourceHandler<ItemResource> mailbox = mailbox(helper, MAILBOX);
		helper.assertValueEqual(send(helper, mailbox, letter(to), false), 1, "letters accepted in an aborted transaction");
		helper.assertValueEqual(letters(box), 0, "letters after the aborted transaction");
		helper.assertValueEqual(send(helper, mailbox, letter(to), true), 1, "letters accepted");
		helper.assertValueEqual(letters(box), 1, "letters in the PO box");
		helper.succeed();
	}

	@ForestryGameTest
	public static void askingDoesNotTrade(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		IMailAddress shop = new MailAddress("maildryrun");
		TradeStationRegistry stations = TradeStationRegistry.getOrCreate(level);
		stations.deleteTradeStation(shop);
		TradeStation station = new TradeStation(new GameProfile(UUID.nameUUIDFromBytes("dryowner".getBytes()), "dryowner"), shop);
		stations.registerTradeStation(shop, station);
		station.setItem(TradeStation.SLOT_TRADEGOOD, new ItemStack(Items.DIAMOND));
		station.setItem(TradeStation.SLOT_EXCHANGE_1, new ItemStack(Items.EMERALD));
		station.setItem(TradeStation.SLOT_LETTERS_1, new ItemStack(Items.PAPER, 8));
		station.setItem(TradeStation.SLOT_STAMPS_1, MailItems.STAMPS.stack(EnumStampDefinition.P_10, 8));
		station.setItem(TradeStation.SLOT_SEND_BUFFER, new ItemStack(Items.DIAMOND, 4));
		ILetter order = new Letter(player("drybuyer"), shop);
		order.addAttachment(new ItemStack(Items.EMERALD));
		order.addStamps(MailItems.STAMPS.stack(EnumStampDefinition.P_10, 1));
		ItemStack stack = LetterUtils.createLetterStack(order);

		ResourceHandler<ItemResource> mailbox = mailbox(helper, MAILBOX);
		int asked = send(helper, mailbox, stack, false);
		int goodsAfterAsking = station.getItem(TradeStation.SLOT_SEND_BUFFER).getCount();
		int paperAfterAsking = station.getItem(TradeStation.SLOT_LETTERS_1).getCount();
		int sent = send(helper, mailbox, stack, true);
		int goods = station.getItem(TradeStation.SLOT_SEND_BUFFER).getCount();

		// The owner's notice needs a second paper: asking must see that too
		station.setItem(TradeStation.SLOT_LETTERS_1, new ItemStack(Items.PAPER, 1));
		int withoutPaper = send(helper, mailbox, stack, true);
		stations.deleteTradeStation(shop);

		helper.assertValueEqual(asked, 1, "orders accepted in an aborted transaction");
		helper.assertValueEqual(goodsAfterAsking, 4, "goods after the aborted transaction");
		helper.assertValueEqual(paperAfterAsking, 8, "paper after the aborted transaction");
		helper.assertValueEqual(sent, 1, "orders accepted");
		helper.assertValueEqual(goods, 3, "goods after one order");
		helper.assertValueEqual(withoutPaper, 0, "orders taken by a station without paper");
		helper.succeed();
	}

	@ForestryGameTest
	public static void aLetterRefusedOnCommitIsDropped(GameTestHelper helper) {
		IMailAddress to = player("mailrace");
		POBox box = fill(helper, to, FULL - 1);
		ResourceHandler<ItemResource> a = mailbox(helper, MAILBOX);
		ResourceHandler<ItemResource> b = mailbox(helper, MAILBOX.east(3));
		int taken;
		try (Transaction tx = Transaction.openRoot()) {
			taken = a.insert(ItemResource.of(letter(to)), 1, tx) + b.insert(ItemResource.of(letter(to)), 1, tx);
			tx.commit();
		}
		int dropped = helper.getEntities(EntityTypes.ITEM).stream()
			.filter(e -> LetterUtils.isLetter(e.getItem())).mapToInt(e -> e.getItem().getCount()).sum();
		helper.assertValueEqual(letters(box) - (FULL - 1) + dropped, taken, "letters delivered or dropped, of those taken");
		helper.assertValueEqual(letters(box), FULL, "letters in the PO box");
		helper.succeed();
	}

	private static ResourceHandler<ItemResource> mailbox(GameTestHelper helper, BlockPos pos) {
		helper.setBlock(pos, MailBlocks.BASE.get(MailBlockType.MAILBOX).defaultState());
		return helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(pos), Direction.UP);
	}

	private static int send(GameTestHelper helper, ResourceHandler<ItemResource> mailbox, ItemStack letter, boolean commit) {
		try (Transaction tx = Transaction.openRoot()) {
			int taken = mailbox.insert(ItemResource.of(letter), 1, tx);
			if (commit) {
				tx.commit();
			}
			return taken;
		}
	}

	private static IMailAddress player(String name) {
		return new MailAddress(new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
	}

	private static ItemStack letter(IMailAddress to) {
		ILetter letter = new Letter(player("mailsender"), to);
		letter.setText("hello");
		letter.addStamps(MailItems.STAMPS.stack(EnumStampDefinition.P_1, 1));
		return LetterUtils.createLetterStack(letter);
	}

	private static POBox fill(GameTestHelper helper, IMailAddress to, int letters) {
		POBox box = POBoxRegistry.getOrCreate(helper.getLevel()).getOrCreatePOBox(to);
		for (int i = 0; i < box.getContainerSize(); i++) {
			box.setItem(i, ItemStack.EMPTY);
		}
		for (int i = 0; i < letters; i++) {
			helper.assertTrue(box.storeLetter(letter(to)), "rig: letter " + i + " did not fit");
		}
		return box;
	}

	private static int letters(POBox box) {
		int count = 0;
		for (int i = 0; i < box.getContainerSize(); i++) {
			count += box.getItem(i).getCount();
		}
		return count;
	}
}
