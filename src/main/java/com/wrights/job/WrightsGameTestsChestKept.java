package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.RoleChestBlock;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.item.RoleChestItem;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestSort;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.StorageLedger;
import com.wrights.menu.RoleChestMenu;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.platform.Stacks;

/**
 * A chest of the mod that is broken keeps what it holds: it becomes one item with everything in it, and set down
 * again it is the chest it was. Every test counts each kind of item exactly, before and after.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsChestKept {
    private static final BlockPos AT = WrightsGameTestsStackUpgrade.AT;

    private WrightsGameTestsChestKept() {
    }

    private static ServerPlayer player(GameTestHelper helper, String name, int tier) {
        return WrightsGameTestsStackUpgrade.player(helper, name, 3, tier);
    }

    private static GlobalPos at(GameTestHelper helper) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(AT));
    }

    /** The one item that lies where the chest was, after checking that it is the only one. */
    private static ItemStack onlyDrop(GameTestHelper helper, String when) {
        return onlyDrop(helper, when, false);
    }

    /** @param rubble an explosion also throws the blocks around the chest: those are cleared away, and no chest may be among them */
    private static ItemStack onlyDrop(GameTestHelper helper, String when, boolean rubble) {
        List<ItemEntity> drops = WrightsGameTestsStackUpgrade.droppedOfAnyKind(helper);
        if (rubble) {
            drops.stream().filter(drop -> !(drop.getItem().getItem() instanceof RoleChestItem)).forEach(ItemEntity::discard);
            drops = drops.stream().filter(drop -> drop.getItem().getItem() instanceof RoleChestItem).toList();
        }
        helper.assertTrue(drops.size() == 1, when + ": " + drops.size() + " items on the ground: " + drops.stream().map(ItemEntity::getItem).toList());
        ItemStack stack = drops.getFirst().getItem().copy();
        helper.assertTrue(stack.getCount() == 1 && stack.getItem() instanceof RoleChestItem, when + ": on the ground lies " + stack);
        drops.getFirst().discard();
        return stack;
    }

    /** Sets a chest item down as a player does, with the item in hand. */
    private static RoleChestBlockEntity setDown(GameTestHelper helper, ServerPlayer player, ItemStack stack) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(pos.below().getCenter().add(0.0D, 0.5D, 0.0D), Direction.UP, pos.below(), false);
        var result = ((BlockItem) stack.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit));
        helper.assertTrue(result.consumesAction() && level.getBlockEntity(pos) instanceof RoleChestBlockEntity, "The chest was not set down: " + result);
        return (RoleChestBlockEntity) level.getBlockEntity(pos);
    }

    private static Map<String, Integer> inside(RoleChestBlockEntity chest) {
        List<ItemStack> all = new ArrayList<>(WrightsGameTestsStackUpgrade.held(chest.inside()));
        all.add(chest.upgrade().copy());
        return WrightsGameTestsStackUpgrade.counts(all);
    }

    /** Fills every slot to an odd count below or at what it holds, with four kinds, one of them named and one that does not stack. */
    private static int fill(RoleChestBlockEntity chest, int stacks) {
        ItemStack named = new ItemStack(Items.DIAMOND);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
        int total = 0;
        for (int slot = 0; slot < 54; slot++) {
            ItemStack one = slot < 30 ? new ItemStack(Items.COBBLESTONE) : slot < 40 ? new ItemStack(Items.ENDER_PEARL) : slot < 50 ? named.copy() : new ItemStack(Items.IRON_SWORD);
            // The first slots are full; the others hold three less, or one less where the limit is small.
            int limit = one.getMaxStackSize() * stacks;
            int count = slot % 3 == 0 ? limit : Math.max(1, limit - (limit > 3 ? 3 : 1) - slot % 2);
            chest.inside().setItem(slot, one.copyWithCount(count));
            total += count;
        }
        return total;
    }

    // ------------------------------------------------------------------ the round trip

    @GameTest(template = "test_empty")
    public static void aBrokenChestIsOneItemAndSetDownAgainItHoldsEverythingAtEveryTier(GameTestHelper helper) {
        var level = helper.getLevel();
        var ledger = StorageLedger.get(level.getServer());
        ResourceLocation ores = ResourceLocation.parse("c:ores");
        for (int tier = 0; tier <= 4; tier++) {
            var owner = player(helper, "Owner" + tier, tier);
            var chest = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, tier);
            int total = fill(chest, chest.stacks());
            if (tier == 4) {
                // The fullest chest there can be: 54 slots of 16 stacks.
                total = 0;
                for (int slot = 0; slot < 54; slot++) {
                    ItemStack held = chest.inside().getItem(slot);
                    chest.inside().setItem(slot, held.copyWithCount(held.getMaxStackSize() * 16));
                    total += held.getMaxStackSize() * 16;
                }
                helper.assertTrue(total == 43_584, "The full chest holds " + total);
            }
            ChestTag tag = ledger.tag(at(helper));
            helper.assertTrue(tag != null, "Tier " + tier + ": the chest has no tag");
            ChestFilter filter = ChestFilter.rules(List.of(ChestFilter.Rule.not(ResourceLocation.parse("minecraft:gold_ore")), ChestFilter.Rule.takeTag(ores)));
            ChestLabel label = new ChestLabel(false, 5, ResourceLocation.parse("minecraft:diamond"), ChestSort.COUNT);
            ledger.put(tag.withName("Ores " + tier).withPriority(7 - tier).withFilter(filter).withLabel(label));
            var before = inside(chest);

            long start = System.nanoTime();
            level.destroyBlock(helper.absolutePos(AT), false);
            long micros = (System.nanoTime() - start) / 1000L;
            helper.assertTrue(ledger.tag(at(helper)) == null, "Tier " + tier + ": the tag of the broken chest is still there");
            ItemStack item = onlyDrop(helper, "Tier " + tier);
            helper.assertTrue(RoleChestItem.filled(item) && item.getMaxStackSize() == 1, "Tier " + tier + ": the item stacks to " + item.getMaxStackSize());
            // What the item says it holds is what the chest held, kind by kind.
            long said = RoleChestItem.held(item, level.registryAccess()).stream().mapToLong(RoleChestItem.Held::count).sum();
            helper.assertTrue(said == total && RoleChestItem.held(item, level.registryAccess()).size() == 4, "Tier " + tier + ": the item says it holds " + said + " of " + total);
            // The item can be saved and sent, which a stack of more than 99 could not.
            ItemStack saved = Stacks.parse(level.registryAccess(), Stacks.save(item, level.registryAccess())).orElse(ItemStack.EMPTY);
            helper.assertTrue(ItemStack.matches(saved, item), "Tier " + tier + ": the item changed when it was saved");
            var buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, item);
            int bytes = buf.readableBytes();
            helper.assertTrue(ItemStack.matches(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), item), "Tier " + tier + ": the item changed when it was sent");
            WrightsMod.LOGGER.info("A broken chest of tier {} with {} items: one item of {} bytes sent, {} compressed, size count {}, in {} microseconds", tier, total, bytes,
                    RoleChestItem.packed(item, level.registryAccess()), RoleChestItem.size(item), micros);

            // Set down by another player, who has not researched the upgrade or the rows: everything is there all the same.
            var other = WrightsGameTestsStackUpgrade.player(helper, "Other" + tier, 0, 0);
            var again = setDown(helper, other, saved);
            helper.assertTrue(other.getMainHandItem().isEmpty(), "Tier " + tier + ": the item was not used up");
            helper.assertTrue(before.equals(inside(again)), "Tier " + tier + ": the chest held " + before + " and holds " + inside(again));
            helper.assertTrue(other.getUUID().equals(again.owner()), "Tier " + tier + ": the chest is not its new placer's");
            ChestTag back = ledger.tag(at(helper));
            helper.assertTrue(back != null && back.owner().equals(other.getUUID()) && back.name().equals("Ores " + tier) && back.priority() == 7 - tier
                    && back.filter().equals(filter) && back.label().equals(label), "Tier " + tier + ": the set-up came back as " + back);
            // And out of it comes what went in, an ordinary stack at a time.
            ItemStack taken = again.pipes().extractItem(0, 1000, false);
            helper.assertTrue(taken.is(Items.COBBLESTONE) && taken.getCount() == 64, "Tier " + tier + ": the chest gave " + taken);
            again.give();
            level.setBlockAndUpdate(helper.absolutePos(AT), Blocks.AIR.defaultBlockState());
            WrightsGameTestsStackUpgrade.tidy(helper);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void anEmptyChestIsThePlainItemAndAFilledOneIsThrownOnceHoweverItIsBroken(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        var owner = player(helper, "Breaker", 0);
        // Empty and not set up: the plain item with a pickaxe, and it stacks and sets down as an empty chest.
        WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.DUMP, 0);
        owner.setGameMode(GameType.SURVIVAL);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(owner.gameMode.destroyBlock(pos), "The empty chest was not broken");
        ItemStack plain = onlyDrop(helper, "Empty");
        helper.assertTrue(!RoleChestItem.filled(plain) && plain.getMaxStackSize() == 64 && plain.getComponentsPatch().isEmpty(), "An empty chest dropped " + plain + plain.getComponentsPatch());
        var empty = setDown(helper, owner, plain);
        helper.assertTrue(!empty.holdsAnything(), "A plain item set down holds something");
        // In creative an empty chest drops nothing, as every block.
        owner.setGameMode(GameType.CREATIVE);
        helper.assertTrue(owner.gameMode.destroyBlock(pos) && WrightsGameTestsStackUpgrade.droppedOfAnyKind(helper).isEmpty(), "An empty chest dropped something in creative");

        // With something in it: one item, by hand without a tool, with the tool, and in creative. Never the plain item too.
        for (String way : List.of("hand", "pickaxe", "creative", "explosion", "code")) {
            var chest = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.SUPPLY, 0);
            chest.inside().setItem(3, new ItemStack(Items.GOLD_INGOT, 37));
            chest.inside().setItem(20, new ItemStack(Items.IRON_SWORD));
            owner.getInventory().clearContent();
            owner.setGameMode(way.equals("creative") ? GameType.CREATIVE : GameType.SURVIVAL);
            if (way.equals("pickaxe")) {
                owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            }
            switch (way) {
                case "explosion" -> level.explode(null, pos.getX() + 0.5D, pos.getY() + 1.5D, pos.getZ() + 0.5D, 4.0F, Level.ExplosionInteraction.TNT);
                case "code" -> level.destroyBlock(pos, true);
                default -> helper.assertTrue(owner.gameMode.destroyBlock(pos), way + ": not broken");
            }
            helper.assertTrue(level.getBlockState(pos).isAir(), way + ": the chest still stands");
            ItemStack item = onlyDrop(helper, way, way.equals("explosion"));
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            var held = RoleChestItem.held(item, level.registryAccess());
            helper.assertTrue(held.size() == 2 && held.get(0).item().is(Items.GOLD_INGOT) && held.get(0).count() == 37 && held.get(1).item().is(Items.IRON_SWORD) && held.get(1).count() == 1,
                    way + ": the item holds " + held);
        }
        // Only set up, with nothing in it: the item keeps the set-up.
        WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 0);
        var ledger = StorageLedger.get(level.getServer());
        ledger.put(ledger.tag(at(helper)).withName("Stone"));
        level.destroyBlock(pos, false);
        ItemStack named = onlyDrop(helper, "Named");
        helper.assertTrue(RoleChestItem.filled(named) && !named.has(DataComponents.BLOCK_ENTITY_DATA), "A named, empty chest dropped " + named.getComponentsPatch());
        setDown(helper, owner, named);
        helper.assertTrue(ledger.tag(at(helper)).name().equals("Stone"), "The name did not come back");
        // A command that replaces the block clears it first, as with any chest: nothing is thrown.
        var doomed = (RoleChestBlockEntity) level.getBlockEntity(pos);
        doomed.inside().setItem(0, new ItemStack(Items.DIRT, 5));
        net.minecraft.world.Clearable.tryClear(doomed);
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        helper.assertTrue(WrightsGameTestsStackUpgrade.droppedOfAnyKind(helper).isEmpty(), "A chest replaced by a command threw " + WrightsGameTestsStackUpgrade.droppedOfAnyKind(helper).size() + " items");
        WrightsGameTestsStackUpgrade.tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ the item on the ground and in other things

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aFilledChestOnTheGroundIsNotLostToFireLavaCactusOrExplosionsAndNeverFades(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        var owner = player(helper, "Owner", 0);
        var chest = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 0);
        chest.inside().setItem(0, new ItemStack(Items.DIAMOND, 64));
        level.destroyBlock(pos, false);
        List<ItemEntity> drops = WrightsGameTestsStackUpgrade.droppedOfAnyKind(helper);
        helper.assertTrue(drops.size() == 1, "The chest dropped " + drops.size());
        ItemEntity entity = drops.getFirst();
        var sources = level.damageSources();
        for (var source : List.of(sources.inFire(), sources.onFire(), sources.lava(), sources.cactus(), sources.explosion(null, null), sources.generic(), sources.fellOutOfWorld())) {
            boolean kills = source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
            helper.assertTrue(entity.hurt(source, 1000.0F) == false || kills, source.type().msgId() + " hurt the item");
            helper.assertTrue(entity.isAlive() != kills, source.type().msgId() + ": the item is " + (entity.isAlive() ? "still there" : "gone"));
            if (kills) {
                // Only the void takes it. Put one back for the rest of the test.
                entity = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, entity.getItem().copy());
                level.addFreshEntity(entity);
            }
        }
        helper.assertTrue(entity.lifespan == Integer.MAX_VALUE, "The item fades after " + entity.lifespan + " ticks");
        // A plain chest item is an item like any other.
        ItemEntity plain = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 3.5D, pos.getZ() + 0.5D, new ItemStack(ModBlocks.roleChest(ChestRole.STORAGE).get()));
        helper.assertTrue(plain.lifespan == 6000 && plain.hurt(sources.cactus(), 1000.0F) && !plain.isAlive(), "A plain chest item is not an ordinary item");
        // Lying in lava and in fire, with an explosion beside it, for a few seconds.
        level.setBlockAndUpdate(pos, Blocks.LAVA.defaultBlockState());
        ItemEntity lying = entity;
        lying.setPos(pos.getX() + 0.5D, pos.getY() + 0.2D, pos.getZ() + 0.5D);
        helper.runAfterDelay(40, () -> level.explode(null, pos.getX() + 0.5D, pos.getY() + 1.5D, pos.getZ() + 0.5D, 4.0F, Level.ExplosionInteraction.NONE));
        helper.runAfterDelay(100, () -> {
            helper.assertTrue(lying.isAlive() && RoleChestItem.held(lying.getItem(), level.registryAccess()).getFirst().count() == 64, "The item did not last in lava");
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            lying.discard();
            WrightsGameTestsStackUpgrade.tidy(helper);
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void aFilledChestGoesIntoNoChestOfTheModNoShulkerBoxAndDoesNotStack(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        var owner = player(helper, "Owner", 0);
        var first = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 0);
        first.inside().setItem(0, new ItemStack(Items.DIAMOND, 9));
        level.destroyBlock(pos, false);
        ItemStack filled = onlyDrop(helper, "Filled");
        ItemStack plain = new ItemStack(ModBlocks.roleChest(ChestRole.STORAGE).get(), 3);

        var chest = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 0);
        var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP);
        // A pipe or a hopper, which both go through the chest's item handler: pretending and for real.
        for (int slot = 0; slot < 27; slot++) {
            helper.assertTrue(!handler.isItemValid(slot, filled) && handler.insertItem(slot, filled.copy(), true).getCount() == 1 && handler.insertItem(slot, filled.copy(), false).getCount() == 1,
                    "A pipe put a filled chest into slot " + slot);
        }
        // A wright, which goes through the mod's own access.
        ItemAccess access = ItemAccess.at(level, pos);
        helper.assertTrue(access.insert(filled.copy()).getCount() == 1 && !access.accepts(0, filled), "A wright put a filled chest into a chest");
        // The chest's own slots, however they are asked.
        helper.assertTrue(chest.inside().put(0, filled.copy(), true) == 0 && chest.inside().add(filled.copy(), 0, 54) == 0 && !chest.inside().canPlaceItem(0, filled), "The slots took a filled chest");
        // A player: a click with it in hand, and a shift-click from their own slots.
        RoleChestMenu menu = (RoleChestMenu) chest.createMenu(1, owner.getInventory(), owner);
        menu.setCarried(filled.copy());
        menu.clicked(0, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().getCount() == 1 && chest.inside().isEmpty(), "A click put a filled chest into a chest");
        menu.setCarried(ItemStack.EMPTY);
        owner.getInventory().setItem(9, filled.copy());
        menu.clicked(54, 0, ClickType.QUICK_MOVE, owner);
        helper.assertTrue(chest.inside().isEmpty() && RoleChestItem.filled(owner.getInventory().getItem(9)), "A shift-click put a filled chest into a chest");
        // A number key over a slot of the chest, with the filled chest in that hotbar slot.
        owner.getInventory().setItem(0, filled.copy());
        menu.clicked(5, 0, ClickType.SWAP, owner);
        helper.assertTrue(chest.inside().isEmpty() && RoleChestItem.filled(owner.getInventory().getItem(0)), "A number key put a filled chest into a chest");
        // The plain item goes in like anything else.
        helper.assertTrue(handler.insertItem(0, plain.copy(), false).isEmpty() && chest.inside().getItem(0).getCount() == 3, "A plain chest item was refused");
        // Not into a shulker box or a bundle, which ask the item itself; the plain one may.
        helper.assertTrue(!filled.canFitInsideContainerItems() && plain.canFitInsideContainerItems(), "A filled chest fits inside a shulker box");
        var box = new net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity(pos.above(), Blocks.SHULKER_BOX.defaultBlockState());
        helper.assertTrue(!box.canPlaceItemThroughFace(0, filled, Direction.UP), "A hopper may put a filled chest into a shulker box");
        // Two that hold the same do not stack, in a player's slots or on the ground.
        owner.getInventory().clearContent();
        helper.assertTrue(owner.getInventory().add(filled.copy()) && owner.getInventory().add(filled.copy()), "The player could not take two");
        int slots = 0;
        for (ItemStack stack : Players.items(owner.getInventory())) {
            helper.assertTrue(stack.getCount() <= 1, "Filled chests stacked to " + stack.getCount());
            slots += stack.isEmpty() ? 0 : 1;
        }
        helper.assertTrue(slots == 2, "Two filled chests lie in " + slots + " slots");
        // A player's slots with a filled chest in them are saved and read again unchanged.
        ListTag saved = owner.getInventory().save(new ListTag());
        owner.getInventory().clearContent();
        owner.getInventory().load(saved);
        helper.assertTrue(ItemStack.matches(owner.getInventory().getItem(0), filled) && ItemStack.matches(owner.getInventory().getItem(1), filled), "The saved slots came back changed");
        chest.give();
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        WrightsGameTestsStackUpgrade.tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ how much one item can carry

    @GameTest(template = "test_empty")
    public static void aChestThatHoldsTooMuchForOneItemIsNotBrokenAndLosesNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(AT);
        var owner = player(helper, "Owner", 4);
        var chest = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 4);
        // 54 slots of 16 swords each, every sword with every enchantment there is and a long name: heavy, and still one item.
        ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
        var enchantments = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).holders().forEach(each -> enchantments.set(each, 5));
        sword.set(DataComponents.ENCHANTMENTS, enchantments.toImmutable());
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("A sword with a long name of fifty signs, more or less"));
        for (int slot = 0; slot < 54; slot++) {
            ItemStack each = sword.copyWithCount(16);
            each.set(DataComponents.DAMAGE, slot);
            chest.inside().setItem(slot, each);
        }
        ItemStack gear = RoleChestItem.pack(chest, null, level.registryAccess());
        var buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, gear);
        int gearBytes = buf.readableBytes();
        var gearWeight = RoleChestItem.weight(gear, level.registryAccess());
        WrightsMod.LOGGER.info("54 slots of fully enchanted swords: {} bytes plain, {} bytes compressed; the most allowed is {} and {}", gearWeight.plain(), gearWeight.packed(),
                RoleChestItem.MAX_PLAIN, RoleChestItem.MAX_PACKED);
        helper.assertTrue(!RoleChestBlock.tooMuch(level, pos), "A chest of enchanted swords is too much: " + gearWeight);

        // 54 slots of written books of a hundred full pages: more than one item may carry.
        for (int slot = 0; slot < 54; slot++) {
            List<net.minecraft.server.network.Filterable<Component>> pages = new ArrayList<>();
            for (int page = 0; page < 100; page++) {
                pages.add(net.minecraft.server.network.Filterable.passThrough(Component.literal(("Page " + page + " of book " + slot + ". ").repeat(40))));
            }
            ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
            book.set(DataComponents.WRITTEN_BOOK_CONTENT, new net.minecraft.world.item.component.WrittenBookContent(net.minecraft.server.network.Filterable.passThrough("Book " + slot), "Owner", 0, pages, true));
            chest.inside().setItem(slot, book.copyWithCount(16));
        }
        var before = inside(chest);
        ItemStack books = RoleChestItem.pack(chest, null, level.registryAccess());
        buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, books);
        WrightsMod.LOGGER.info("One chest item: 54 slots of fully enchanted swords = {} bytes sent, size count {}; 54 slots of full written books = {} bytes sent, size count {}; the most allowed is {}",
                gearBytes, RoleChestItem.size(gear), buf.readableBytes(), RoleChestItem.size(books), RoleChestItem.MAX_SIZE);
        helper.assertTrue(RoleChestBlock.tooMuch(level, pos), "A chest of 54 full books is not too much: " + RoleChestItem.size(books));
        // A player does not break it, with or without a tool, in survival or creative.
        for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
            owner.setGameMode(mode);
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            helper.assertTrue(!owner.gameMode.destroyBlock(pos) && level.getBlockEntity(pos) == chest && before.equals(inside(chest)), mode + ": the heavy chest was broken");
        }
        // An explosion leaves it standing.
        level.explode(null, pos.getX() + 0.5D, pos.getY() + 1.5D, pos.getZ() + 0.5D, 6.0F, Level.ExplosionInteraction.TNT);
        helper.assertTrue(level.getBlockEntity(pos) == chest && before.equals(inside(chest)), "An explosion took the heavy chest");
        // What lies about is the floor the explosion broke, and nothing from the chest.
        for (ItemEntity rubble : WrightsGameTestsStackUpgrade.droppedOfAnyKind(helper)) {
            helper.assertTrue(!rubble.getItem().is(Items.WRITTEN_BOOK) && !(rubble.getItem().getItem() instanceof RoleChestItem), "The explosion threw " + rubble.getItem());
            rubble.discard();
        }
        // Taken away by force all the same, it spills in ordinary stacks and nothing is lost.
        level.destroyBlock(pos, false);
        List<ItemStack> ground = new ArrayList<>();
        for (ItemEntity entity : WrightsGameTestsStackUpgrade.droppedOfAnyKind(helper)) {
            helper.assertTrue(entity.getItem().getCount() <= entity.getItem().getMaxStackSize() && !(entity.getItem().getItem() instanceof RoleChestItem), "On the ground lies " + entity.getItem());
            ground.add(entity.getItem().copy());
        }
        helper.assertTrue(before.equals(WrightsGameTestsStackUpgrade.counts(ground)), "The heavy chest held " + before.size() + " kinds and spilled " + WrightsGameTestsStackUpgrade.counts(ground).size());
        // With a few books taken out it is one item again.
        WrightsGameTestsStackUpgrade.tidy(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ items the game cannot read

    /** A chest's saved data with a slot of an item that no mod here has, as after a mod was taken out. */
    private static CompoundTag withUnknown(RoleChestBlockEntity chest, HolderLookup.Provider registries, int slot, int count) {
        CompoundTag saved = chest.saveWithoutMetadata(registries);
        CompoundTag item = new CompoundTag();
        item.putString("id", "gone_mod:strange_gear");
        item.putInt("count", 1);
        CompoundTag parts = new CompoundTag();
        parts.putString("gone_mod:charge", "seventeen");
        item.put("components", parts);
        CompoundTag entry = new CompoundTag();
        entry.putByte("Slot", (byte) slot);
        entry.putInt(RoleChestBlockEntity.COUNT, count);
        entry.put(RoleChestBlockEntity.ITEM, item);
        Nbt.getList(saved, RoleChestBlockEntity.STORED, net.minecraft.nbt.Tag.TAG_COMPOUND).add(entry);
        return saved;
    }

    private static CompoundTag slot(CompoundTag saved, int slot) {
        ListTag list = Nbt.getList(saved, RoleChestBlockEntity.STORED, net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            if ((Nbt.getByte(Nbt.getCompound(list, i), "Slot") & 255) == slot) {
                return Nbt.getCompound(list, i);
            }
        }
        return null;
    }

    @GameTest(template = "test_empty")
    public static void anItemTheGameCannotReadStaysInItsSlotThroughSavingLoadingAndBreaking(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var pos = helper.absolutePos(AT);
        var owner = player(helper, "Keeper", 4);
        var chest = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 4);
        chest.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 777));
        chest.inside().setItem(9, new ItemStack(Items.COAL, 5));
        // Slot 5 holds 700 of an item no mod here has, with data of its own.
        CompoundTag written = withUnknown(chest, registries, 5, 700);
        CompoundTag kept = slot(written, 5).copy();
        Levels.load(chest, written, registries);
        // As the chest saves it, with its slots in order.
        CompoundTag first = chest.saveWithoutMetadata(registries);
        helper.assertTrue(chest.unreadable() == 1L << 5 && chest.inside().getItem(5).isEmpty() && !chest.open(5) && chest.open(4) && chest.holdsAnything(),
                "After loading, the unreadable slots are " + Long.toBinaryString(chest.unreadable()));

        // Save, load, save, load: the slot's data is the same to the last bit, and the rest of the chest too.
        for (int round = 0; round < 2; round++) {
            CompoundTag saved = chest.saveWithoutMetadata(registries);
            helper.assertTrue(kept.equals(slot(saved, 5)), "Round " + round + " saved " + slot(saved, 5) + " for " + kept);
            helper.assertTrue(saved.equals(first), "Round " + round + " saved another chest: " + saved);
            Levels.load(chest, saved, registries);
            helper.assertTrue(chest.unreadable() == 1L << 5 && chest.inside().getItem(0).getCount() == 777 && chest.inside().getItem(9).getCount() == 5, "Round " + round + " loaded another chest");
        }

        // Nothing goes into the slot and nothing comes out of it, however it is asked.
        var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP);
        ItemStack coal = new ItemStack(Items.COAL, 3);
        helper.assertTrue(!handler.isItemValid(5, coal) && handler.insertItem(5, coal.copy(), true).getCount() == 3 && handler.insertItem(5, coal.copy(), false).getCount() == 3
                && handler.extractItem(5, 64, false).isEmpty() && handler.getStackInSlot(5).isEmpty(), "A pipe reached the unreadable slot");
        ItemAccess access = ItemAccess.at(level, pos);
        helper.assertTrue(!access.accepts(5, coal) && !access.open(5), "A wright may use the unreadable slot");
        helper.assertTrue(!chest.inside().open(5) && !chest.inside().canPlaceItem(5, coal) && chest.inside().add(new ItemStack(Items.GOLD_INGOT, 3), 5, 6) == 0,
                "The slots took something into the unreadable slot");
        var menu = new RoleChestMenu(1, owner.getInventory(), chest);
        owner.containerMenu = menu;
        helper.assertTrue(menu.blocked(5) && !menu.blocked(4) && !menu.blocked(0), "The menu does not show slot 5 as blocked");
        menu.setCarried(coal.copy());
        menu.clicked(5, 0, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().getCount() == 3 && chest.inside().getItem(5).isEmpty(), "A click put coal into the unreadable slot");
        menu.setCarried(ItemStack.EMPTY);
        // What is added to the chest goes around the slot: eight kinds take slots 1, 2, 3, 4, 6, 7, 8 and 10.
        var kinds = List.of(Items.STICK, Items.FLINT, Items.BONE, Items.STRING, Items.FEATHER, Items.CLAY_BALL, Items.BRICK, Items.PAPER);
        for (var kind : kinds) {
            helper.assertTrue(access.insert(new ItemStack(kind, 3)).isEmpty(), kind + " did not go in");
        }
        helper.assertTrue(chest.inside().getItem(5).isEmpty() && chest.inside().getItem(4).is(Items.STRING) && chest.inside().getItem(6).is(Items.FEATHER) && chest.inside().getItem(10).is(Items.PAPER),
                "What was added lies in " + WrightsGameTestsStackUpgrade.held(chest.inside()));
        for (int slot = 1; slot < 11; slot++) {
            if (slot != 9) {
                chest.inside().setItem(slot, ItemStack.EMPTY);
            }
        }
        owner.containerMenu = owner.inventoryMenu;

        // Broken, it is one item that says so, and set down again the slot is as it was.
        level.destroyBlock(pos, false);
        ItemStack item = onlyDrop(helper, "Unreadable");
        helper.assertTrue(RoleChestItem.unknown(item) == 1 && RoleChestItem.usedSlots(item) == 3, "The item counts " + RoleChestItem.unknown(item) + " unknown of " + RoleChestItem.usedSlots(item));
        var held = RoleChestItem.held(item, registries);
        helper.assertTrue(held.size() == 2 && held.get(0).count() == 777 && held.get(1).count() == 5, "The item says it holds " + held);
        var again = setDown(helper, owner, item);
        CompoundTag last = again.saveWithoutMetadata(registries);
        helper.assertTrue(again.unreadable() == 1L << 5 && kept.equals(slot(last, 5)) && again.inside().getItem(0).getCount() == 777 && again.inside().getItem(9).getCount() == 5
                && again.upgrade().is(ModItems.stackUpgrade(4)), "Set down again the chest saved " + last);

        // A chest that holds nothing but the unreadable item is still not an empty chest.
        again.inside().clearContent();
        again.upgrades().clearContent();
        helper.assertTrue(again.holdsAnything(), "A chest with only an unreadable item counts as empty");
        level.destroyBlock(pos, false);
        ItemStack only = onlyDrop(helper, "Only unreadable");
        helper.assertTrue(RoleChestItem.filled(only) && RoleChestItem.unknown(only) == 1, "It dropped as " + only);

        // A chest saved before Stack Upgrades, in the game's own list: the unreadable item is kept from there too.
        var old = WrightsGameTestsStackUpgrade.place(helper, owner, AT, ChestRole.STORAGE, 0);
        CompoundTag before = old.saveWithoutMetadata(registries);
        before.remove(RoleChestBlockEntity.STORED);
        ListTag items = new ListTag();
        CompoundTag strange = new CompoundTag();
        strange.putByte("Slot", (byte) 2);
        strange.putString("id", "gone_mod:strange_gear");
        strange.putInt("count", 40);
        items.add(strange);
        before.put("Items", items);
        Levels.load(old, before, registries);
        CompoundTag after = old.saveWithoutMetadata(registries);
        helper.assertTrue(old.unreadable() == 1L << 2 && slot(after, 2) != null && Nbt.getInt(slot(after, 2), RoleChestBlockEntity.COUNT) == 40
                && Nbt.getString(Nbt.getCompound(slot(after, 2), RoleChestBlockEntity.ITEM), "id").equals("gone_mod:strange_gear"), "The old chest saved " + after);
        old.clearContent();
        WrightsGameTestsStackUpgrade.tidy(helper);
        helper.succeed();
    }
}
