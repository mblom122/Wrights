package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.CompressionDecoder;
import net.minecraft.network.CompressionEncoder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.Varint21FrameDecoder;
import net.minecraft.network.Varint21LengthFieldPrepender;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.RoleChestBlock;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.item.RoleChestItem;
import com.wrights.logistics.ChestRole;

/**
 * A broken chest is one item, and the game sends a whole inventory in one message that may be 2 MiB at the most
 * after it is compressed. A player who is sent more is thrown out, and at the next login again. So the heaviest
 * chest items the mod lets anyone make are sent here as the game sends them: a full inventory, an ender chest and a
 * double chest of them, each with text that does not compress.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsChestSize {
    private static final BlockPos AT = WrightsGameTestsStackUpgrade.AT;
    /** What the game refuses to send or read: a compressed message of this many bytes or more. */
    private static final int GAME_LIMIT = 2 * 1024 * 1024;
    /** The network's own setting in a normal game. */
    private static final int THRESHOLD = 256;

    private WrightsGameTestsChestSize() {
    }

    /** A page of signs that take three bytes each and follow no pattern: nothing for the compression to find. */
    private static Filterable<Component> page(Random random, int signs) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < signs; i++) {
            text.append((char) (0x4E00 + random.nextInt(0x5000)));
        }
        return Filterable.passThrough(Component.literal(text.toString()));
    }

    private static ItemStack book(Random random, int pages, int signs) {
        List<Filterable<Component>> all = new ArrayList<>();
        for (int page = 0; page < pages; page++) {
            all.add(page(random, signs));
        }
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Book"), "Owner", 0, all, true));
        return book;
    }

    /**
     * The heaviest chest the mod still lets a player break, as its item: books of such pages are added, a slot at a
     * time and then a page at a time, until one more page would be too much.
     */
    private static ItemStack heaviest(GameTestHelper helper, RoleChestBlockEntity chest, long seed) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        Random random = new Random(seed);
        chest.inside().clearContent();
        int slot = 0;
        // Whole books of five pages first, then single pages of fewer and fewer signs, to end close under the limit.
        for (; slot < 54; slot++) {
            chest.inside().setItem(slot, book(random, 5, 200).copyWithCount(16));
            if (RoleChestBlock.tooMuch(level, pos)) {
                chest.inside().setItem(slot, ItemStack.EMPTY);
                break;
            }
        }
        for (int signs : new int[] {200, 50, 10}) {
            for (int more = 0; more < 60 && slot < 54; more++) {
                List<ItemStack> books = new ArrayList<>();
                ItemStack before = chest.inside().getItem(slot).copy();
                int pages = before.isEmpty() ? 0 : before.get(DataComponents.WRITTEN_BOOK_CONTENT).pages().size();
                if (pages >= 100) {
                    break;
                }
                List<Filterable<Component>> all = new ArrayList<>(before.isEmpty() ? List.of() : before.get(DataComponents.WRITTEN_BOOK_CONTENT).pages());
                all.add(page(random, signs));
                ItemStack next = new ItemStack(Items.WRITTEN_BOOK, 16);
                next.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Book"), "Owner", 0, all, true));
                chest.inside().setItem(slot, next);
                if (RoleChestBlock.tooMuch(level, pos)) {
                    chest.inside().setItem(slot, before);
                    break;
                }
            }
        }
        helper.assertTrue(!RoleChestBlock.tooMuch(level, pos), "The heaviest chest is too heavy");
        ItemStack item = RoleChestItem.pack(chest, null, level.registryAccess());
        helper.assertTrue(RoleChestItem.filled(item), "The heaviest chest is not a filled item");
        return item;
    }

    /** The message that carries a whole container, as bytes on the wire: written, compressed and given its length, by the game's own steps. */
    private static int[] sent(GameTestHelper helper, List<ItemStack> items, ItemStack carried) {
        NonNullList<ItemStack> all = NonNullList.create();
        all.addAll(items);
        var packet = new ClientboundContainerSetContentPacket(1, 1, all, carried);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        // The message's number, which the game writes first: one byte.
        buf.writeByte(0x13);
        ClientboundContainerSetContentPacket.STREAM_CODEC.encode(buf, packet);
        int plain = buf.readableBytes();
        EmbeddedChannel out = new EmbeddedChannel(new Varint21LengthFieldPrepender(), new CompressionEncoder(THRESHOLD));
        int wire;
        try {
            out.writeOutbound(buf);
            ByteBuf framed = Unpooled.buffer();
            for (ByteBuf part = out.readOutbound(); part != null; part = out.readOutbound()) {
                framed.writeBytes(part);
                part.release();
            }
            wire = framed.readableBytes();
            // And the other end takes it: the length is read and the message is unpacked, with the game's own checks.
            EmbeddedChannel in = new EmbeddedChannel(new Varint21FrameDecoder(null), new CompressionDecoder(THRESHOLD, true));
            in.writeInbound(framed);
            ByteBuf back = in.readInbound();
            if (back == null || back.readableBytes() != plain) {
                throw new IllegalStateException("the other end read " + (back == null ? "nothing" : back.readableBytes() + " bytes") + " of " + plain);
            }
            back.release();
            in.finishAndReleaseAll();
        } catch (RuntimeException refused) {
            // The game's own steps refuse it: a player would be thrown out.
            return new int[] {plain, -1};
        } finally {
            out.finishAndReleaseAll();
        }
        return new int[] {plain, wire};
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aFullInventoryEnderChestOrDoubleChestOfTheHeaviestChestItemsFitsInOneMessage(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStackUpgrade.player(helper, "Heavy", 3, 4);
        var chest = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 4);
        // 55 of them, no two alike: 54 for the largest container and one on the cursor.
        List<ItemStack> heavy = new ArrayList<>();
        int largest = 0;
        for (int i = 0; i < 55; i++) {
            ItemStack item = heaviest(helper, chest, 1000L + i);
            largest = Math.max(largest, RoleChestItem.packed(item, level.registryAccess()));
            heavy.add(item);
        }
        chest.clearContent();
        helper.assertTrue(largest <= RoleChestItem.MAX_PACKED && largest > RoleChestItem.MAX_PACKED * 8 / 10,
                "The heaviest chest item is " + largest + " bytes compressed, and the most allowed is " + RoleChestItem.MAX_PACKED);
        // A player's 41 slots, an ender chest of 27, and a double chest of 54 with the player's 36 slots under it: 90.
        int[][] sizes = new int[3][];
        String[] names = {"A full inventory of 41", "An ender chest of 27 with the player's 36", "A double chest of 54 with the player's 36"};
        int[] counts = {41, 27 + 36, 54 + 36};
        for (int i = 0; i < counts.length; i++) {
            List<ItemStack> items = new ArrayList<>();
            for (int slot = 0; slot < counts[i]; slot++) {
                // More slots than there are different chests: the same ones again, which compress no better within the window.
                items.add(heavy.get(slot % 54).copy());
            }
            sizes[i] = sent(helper, items, heavy.get(54).copy());
            WrightsMod.LOGGER.info("{} heaviest chest items: {} bytes plain, {} bytes on the wire, of {} allowed", names[i], sizes[i][0], sizes[i][1], GAME_LIMIT);
        }
        for (int i = 0; i < counts.length; i++) {
            helper.assertTrue(sizes[i][1] > 0, names[i] + " heaviest chest items is refused by the game: " + sizes[i][0] + " bytes plain");
            helper.assertTrue(sizes[i][1] < GAME_LIMIT * 9 / 10, names[i] + " heaviest chest items is " + sizes[i][1] + " bytes on the wire, too near " + GAME_LIMIT);
        }
        // The largest container alone, as most players meet it, with clear room: under two thirds.
        List<ItemStack> chestOnly = new ArrayList<>();
        for (int slot = 0; slot < 54; slot++) {
            chestOnly.add(heavy.get(slot).copy());
        }
        int[] alone = sent(helper, chestOnly, ItemStack.EMPTY);
        WrightsMod.LOGGER.info("54 heaviest chest items alone: {} bytes plain, {} bytes on the wire; the heaviest one is {} bytes compressed", alone[0], alone[1], largest);
        helper.assertTrue(alone[1] > 0 && alone[1] < GAME_LIMIT * 2 / 3, "54 heaviest chest items are " + alone[1] + " bytes on the wire");
        WrightsGameTestsStackUpgrade.tidy(helper);
        helper.succeed();
    }

    /**
     * A chest item from before there was a limit, heavier than one may be now: it does not stay in a player's slots.
     * It is taken out and opened, and what it held is there as ordinary stacks, every one of them.
     */
    @GameTest(template = "test_empty")
    public static void aChestItemHeavierThanAllowedIsTakenOutOfAPlayersSlotsAndOpenedWithNothingLost(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var owner = WrightsGameTestsStackUpgrade.player(helper, "Old", 3, 4);
        var chest = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 4);
        Random random = new Random(7L);
        // 20 books of 40 pages that do not compress, 16 of each, and 1000 cobblestone: far over the limit. Opened, that
        // is 20 stacks of 16 books and 16 stacks of cobblestone.
        for (int slot = 0; slot < 20; slot++) {
            chest.inside().setItem(slot, book(random, 40, 200).copyWithCount(16));
        }
        chest.inside().setItem(30, new ItemStack(Items.COBBLESTONE, 1000));
        helper.assertTrue(RoleChestBlock.tooMuch(level, helper.absolutePos(AT)), "The chest of books is not too much");
        var before = WrightsGameTestsStackUpgrade.counts(WrightsGameTestsStackUpgrade.held(chest.inside()));
        // As a chest was packed before the limit: whatever it weighs.
        ItemStack heavy = RoleChestItem.pack(chest, null, registries);
        var weight = RoleChestItem.weight(heavy, registries);
        helper.assertTrue(RoleChestItem.tooHeavy(heavy, registries) && weight.packed() > RoleChestItem.MAX_PACKED, "The old chest item weighs " + weight);
        chest.clearContent();
        level.setBlockAndUpdate(helper.absolutePos(AT), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());

        // In a player's slots beside an ordinary filled chest, a plain chest and other things: only the heavy one is taken.
        var light = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 0);
        light.inside().setItem(0, new ItemStack(Items.COAL, 9));
        ItemStack ordinary = RoleChestItem.pack(light, null, registries);
        light.clearContent();
        owner.getInventory().clearContent();
        owner.getInventory().setItem(0, heavy.copy());
        owner.getInventory().setItem(1, ordinary.copy());
        owner.getInventory().setItem(2, new ItemStack(com.wrights.block.ModBlocks.roleChest(ChestRole.STORAGE).get(), 4));
        owner.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 5));
        owner.getInventory().setItem(40, heavy.copy());
        List<ItemStack> taken = com.wrights.item.RoleChestWeights.takeHeavy(owner.getInventory(), registries);
        helper.assertTrue(taken.size() == 2 && owner.getInventory().getItem(0).isEmpty() && owner.getInventory().getItem(40).isEmpty()
                && ItemStack.matches(owner.getInventory().getItem(1), ordinary) && owner.getInventory().getItem(2).getCount() == 4 && owner.getInventory().getItem(3).getCount() == 5,
                "Taken out of the slots: " + taken.size());

        // Opened: every stack is an ordinary one, the counts are what the chest held, and the chest itself is there, empty.
        List<ItemStack> out = com.wrights.item.RoleChestWeights.opened(taken.getFirst(), registries);
        ItemStack shell = out.removeLast();
        helper.assertTrue(shell.getItem() instanceof RoleChestItem && !RoleChestItem.filled(shell) && shell.getMaxStackSize() == 64, "The opened chest is " + shell + ", filled " + RoleChestItem.filled(shell));
        ItemStack upgrade = out.removeLast();
        helper.assertTrue(upgrade.is(com.wrights.item.ModItems.stackUpgrade(4)), "The upgrade came out as " + upgrade);
        helper.assertTrue(out.stream().allMatch(stack -> stack.getCount() <= stack.getMaxStackSize() && !RoleChestItem.filled(stack)), "A stack is larger than a stack");
        helper.assertTrue(before.equals(WrightsGameTestsStackUpgrade.counts(out)) && out.size() == 20 + 16, "Opened it held " + out.size() + " stacks: " + WrightsGameTestsStackUpgrade.counts(out).values());
        owner.getInventory().clearContent();
        WrightsGameTestsStackUpgrade.tidy(helper);
        helper.succeed();
    }
}
