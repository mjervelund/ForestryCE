package forestry.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import forestry.api.mail.ILetter;
import forestry.api.mail.IMailAddress;
import forestry.api.mail.IPostalState;
import forestry.mail.carriers.players.POBox;
import forestry.mail.carriers.players.POBoxRegistry;
import forestry.mail.carriers.trading.TradeStation;
import forestry.mail.carriers.trading.TradeStationRegistry;
import forestry.mail.features.MailItems;
import forestry.mail.letters.EnumStampDefinition;
import forestry.mail.letters.Letter;
import forestry.mail.letters.LetterUtils;
import forestry.mail.letters.MailAddress;
import forestry.mail.postoffice.PostOffice;

/**
 * A trade station answers with one letter of 18 attachments. Goods and change that do not fit went into the postage
 * slots, which the delivery empties.
 */
public class TradeStationReplyTest {
	@ForestryGameTest
	public static void changeOfAFullLetterIsNotDestroyed(GameTestHelper helper) {
		// 18 stacks of emeralds for pickaxes at one emerald each: a pickaxe and the change need 19 slots
		trade(helper, "replyfull", 18, 3);
	}

	@ForestryGameTest
	public static void asManyOrdersAsFitAreFilled(GameTestHelper helper) {
		// 16 stacks: two pickaxes and the change fit, five do not
		int sold = trade(helper, "replypart", 16, 5);
		helper.assertValueEqual(sold, 2, "pickaxes sold");
	}

	private static int trade(GameTestHelper helper, String name, int stacks, int goods) {
		ServerLevel level = helper.getLevel();
		IMailAddress shop = new MailAddress(name);
		IMailAddress buyer = new MailAddress(new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
		TradeStationRegistry stations = TradeStationRegistry.getOrCreate(level);
		stations.deleteTradeStation(shop);
		TradeStation station = new TradeStation(null, shop);
		stations.registerTradeStation(shop, station);
		station.setItem(TradeStation.SLOT_TRADEGOOD, new ItemStack(Items.DIAMOND_PICKAXE));
		station.setItem(TradeStation.SLOT_EXCHANGE_1, new ItemStack(Items.EMERALD));
		station.setItem(TradeStation.SLOT_LETTERS_1, new ItemStack(Items.PAPER, 8));
		station.setItem(TradeStation.SLOT_STAMPS_1, MailItems.STAMPS.stack(EnumStampDefinition.P_10, 16));
		for (int i = 0; i < goods; i++) {
			station.setItem(TradeStation.SLOT_SEND_BUFFER + i, new ItemStack(Items.DIAMOND_PICKAXE));
		}

		ILetter order = new Letter(buyer, shop);
		for (int i = 0; i < stacks; i++) {
			order.addAttachment(new ItemStack(Items.EMERALD, 64));
		}
		order.addStamps(MailItems.STAMPS.stack(EnumStampDefinition.P_10, 2));
		POBox box = POBoxRegistry.getOrCreate(level).getOrCreatePOBox(buyer);
		for (int i = 0; i < box.getContainerSize(); i++) {
			box.setItem(i, ItemStack.EMPTY);
		}
		IPostalState state = PostOffice.getOrCreate(level).lodgeLetter(level, LetterUtils.createLetterStack(order), true);

		int change = 0;
		int bought = 0;
		for (int i = 0; i < box.getContainerSize(); i++) {
			ILetter letter = LetterUtils.getLetter(box.getItem(i));
			if (letter != null) {
				change += count(letter, Items.EMERALD);
				bought += count(letter, Items.DIAMOND_PICKAXE);
			}
		}
		int paid = 0;
		int left = 0;
		for (int i = TradeStation.SLOT_RECEIVE_BUFFER; i < TradeStation.SLOT_SEND_BUFFER; i++) {
			paid += station.getItem(i).getCount();
		}
		for (int i = TradeStation.SLOT_SEND_BUFFER; i < TradeStation.SLOT_SIZE; i++) {
			left += station.getItem(i).getCount();
		}
		stations.deleteTradeStation(shop);

		helper.assertValueEqual(bought + left, goods, "pickaxes with the buyer and in the station");
		if (state.isOk()) {
			helper.assertValueEqual(change + paid, stacks * 64, "emeralds with the buyer and in the station");
		} else {
			// The sender keeps a refused letter
			helper.assertValueEqual(change + paid, 0, "emeralds taken from a refused letter");
		}
		helper.succeed();
		return bought;
	}

	private static int count(ILetter letter, Item item) {
		int count = 0;
		for (ItemStack stack : letter.getAttachments()) {
			if (stack.is(item)) {
				count += stack.getCount();
			}
		}
		return count;
	}
}
