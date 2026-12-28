package com.wrights.network;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageBoard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoragePayloadsTest {
    private static final BlockPos POS = new BlockPos(-12, 70, 345);
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation ORES = ResourceLocation.parse("c:ores");

    private static <T> T sent(StreamCodec<FriendlyByteBuf, T> codec, T value) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        codec.encode(buf, value);
        T back = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "Bytes were left over");
        return back;
    }

    @Test
    void thePlatesOfNamedChestsArriveWithNameColourAndPicture() {
        var single = new StoragePayloads.PlateView(new BlockPos(1, 64, 2), Optional.empty(), ChestRole.DUMP, "Drop here", true, ChestLabel.ROLE_COLOR, Optional.empty());
        var pair = new StoragePayloads.PlateView(new BlockPos(4, 64, 2), Optional.of(new BlockPos(5, 64, 2)), ChestRole.STORAGE, "Ores", false, 15, Optional.of(IRON));
        var plates = new StoragePayloads.Plates(List.of(single, pair));
        assertEquals(plates, sent(StoragePayloads.Plates.STREAM_CODEC, plates));
        assertEquals(new StoragePayloads.Plates(List.of()), sent(StoragePayloads.Plates.STREAM_CODEC, new StoragePayloads.Plates(List.of())));
    }

    @Test
    void theChestsThatWaitArriveWithTheirReasonAndTheItemItNames() {
        var waits = new java.util.ArrayList<StoragePayloads.WaitView>();
        for (com.wrights.logistics.WaitReason reason : com.wrights.logistics.WaitReason.values()) {
            waits.add(new StoragePayloads.WaitView(at(reason.ordinal()), reason,
                    reason.namesItem() ? java.util.Optional.of(ResourceLocation.parse("minecraft:stone")) : java.util.Optional.empty(), reason.namesTime() ? 60 : 0));
        }
        assertEquals(waits, sent(StoragePayloads.Waits.STREAM_CODEC, new StoragePayloads.Waits(waits)).waits());
        assertEquals(java.util.List.of(), sent(StoragePayloads.Waits.STREAM_CODEC, new StoragePayloads.Waits(java.util.List.of())).waits());
        // Never more than the most that is sent.
        var many = new java.util.ArrayList<StoragePayloads.WaitView>();
        for (int i = 0; i < com.wrights.logistics.StorageWaits.MAX_SENT + 30; i++) {
            many.add(new StoragePayloads.WaitView(at(i), com.wrights.logistics.WaitReason.NO_PORT, java.util.Optional.empty()));
        }
        assertEquals(com.wrights.logistics.StorageWaits.MAX_SENT, sent(StoragePayloads.Waits.STREAM_CODEC, new StoragePayloads.Waits(many)).waits().size());
    }

    @Test
    void theTagsForTheSidesOfABlockArriveAndSoDoesEveryChangeToThem() {
        var parts = List.of(new com.wrights.logistics.SideTag(1, 2, ChestRole.REQUEST, ChestFilter.request(Map.of(IRON, 64)), null, null, null),
                new com.wrights.logistics.SideTag(3, 1, ChestRole.DUMP), new com.wrights.logistics.SideTag(4, 63, ChestRole.MACHINE, null, null, null, List.of(IRON)));
        var tag = new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.MACHINE, ChestFilter.rules(List.of()), 2, "Smelter", false, List.of(COAL), parts);
        var back = sent(StoragePayloads.Tags.STREAM_CODEC, new StoragePayloads.Tags(List.of(tag))).tags().getFirst();
        assertEquals(parts, back.parts());
        assertEquals("Smelter", back.name());
        for (var ask : List.of(StoragePayloads.SideEdit.click(POS, ChestRole.DUMP, net.minecraft.core.Direction.DOWN), StoragePayloads.SideEdit.less(POS, 3, 1),
                StoragePayloads.SideEdit.add(POS, ChestRole.REQUEST, 63), StoragePayloads.SideEdit.sides(POS, 1, 48), StoragePayloads.SideEdit.remove(POS, 8),
                StoragePayloads.SideEdit.role(POS, 2, ChestRole.SUPPLY))) {
            assertEquals(ask, sent(StoragePayloads.SideEdit.STREAM_CODEC, ask));
        }
        assertEquals(3, sent(StoragePayloads.SetWant.STREAM_CODEC, new StoragePayloads.SetWant(POS, IRON, 5, 3)).part());
        assertEquals(3, sent(StoragePayloads.RuleEdit.STREAM_CODEC, StoragePayloads.RuleEdit.remove(at(1), 0).on(3)).part());
    }

    /** How a rule takes things out arrives, for a whole chest and for a side, and so does every change to it. */
    @Test
    void howThingsAreTakenOutArrives() {
        ChestFilter filter = ChestFilter.rules(List.of(ChestFilter.Rule.not(COAL), ChestFilter.Rule.take(IRON), ChestFilter.Rule.takeTag(ORES))).withAmount(false, IRON, 8);
        for (Boolean all : new Boolean[] {null, true, false}) {
            ChestFilter told = filter.withTaking(new ChestFilter.Taking(all, 64, 5, Map.of(ChestFilter.Rule.take(IRON), 16, ChestFilter.Rule.takeTag(ORES), 1)));
            var whole = new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.DUMP, ChestFilter.any(), 0, "", false, List.of(), List.of(), Optional.of(told));
            var side = new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.MACHINE, ChestFilter.rules(List.of()), 0, "", false, List.of(COAL),
                    List.of(new com.wrights.logistics.SideTag(1, 1, ChestRole.DUMP, told, null, null, null), new com.wrights.logistics.SideTag(2, 2, ChestRole.SUPPLY)));
            assertEquals(List.of(whole, side), sent(StoragePayloads.Tags.STREAM_CODEC, new StoragePayloads.Tags(List.of(whole, side))).tags());
        }
        for (var ask : List.of(StoragePayloads.TakingEdit.all(at(3), 0, true), StoragePayloads.TakingEdit.all(at(3), 2, false), StoragePayloads.TakingEdit.waits(at(3), 1, 64),
                StoragePayloads.TakingEdit.leaves(at(3), 1, 9), StoragePayloads.TakingEdit.waits(at(3), 1, ChestFilter.Rule.takeTag(ORES), 7))) {
            assertEquals(ask, sent(StoragePayloads.TakingEdit.STREAM_CODEC, ask));
        }
        // A number no player could set is held within what one can.
        int most = sent(StoragePayloads.TakingEdit.STREAM_CODEC, StoragePayloads.TakingEdit.waits(at(3), 1, Integer.MAX_VALUE)).count();
        assertTrue(most > 0 && most < Integer.MAX_VALUE, "It came as " + most);
        assertEquals(0, sent(StoragePayloads.TakingEdit.STREAM_CODEC, StoragePayloads.TakingEdit.waits(at(3), 1, -4)).count());
    }

    @Test
    void theLabelOfAnOpenChestArrives() {
        var label = new StoragePayloads.OpenLabel(7, at(3), ChestRole.SUPPLY, "Tools", false, 4, Optional.of(IRON), Optional.of(COAL));
        assertEquals(label, sent(StoragePayloads.OpenLabel.STREAM_CODEC, label));
        var plain = new StoragePayloads.OpenLabel(0, at(3), ChestRole.STORAGE, "", true, ChestLabel.ROLE_COLOR, Optional.empty(), Optional.empty());
        assertEquals(plain, sent(StoragePayloads.OpenLabel.STREAM_CODEC, plain));
    }

    @Test
    void theWayAChestSortsArrivesWithItsLabelAndSoDoesTheAskToSort() {
        for (var sort : com.wrights.logistics.ChestSort.values()) {
            var label = new StoragePayloads.OpenLabel(7, at(3), ChestRole.STORAGE, "Ores", true, 2, Optional.empty(), Optional.of(COAL), sort);
            assertEquals(sort, sent(StoragePayloads.OpenLabel.STREAM_CODEC, label).sort());
        }
        assertEquals(new StoragePayloads.SortAsk(at(3), false), sent(StoragePayloads.SortAsk.STREAM_CODEC, new StoragePayloads.SortAsk(at(3), false)));
        assertEquals(new StoragePayloads.SortAsk(at(3), true), sent(StoragePayloads.SortAsk.STREAM_CODEC, new StoragePayloads.SortAsk(at(3), true)));
    }

    @Test
    void everyChangeToARuleArrivesAndAFilterKeepsItsRulesInOrder() {
        ResourceLocation ingots = ResourceLocation.parse("c:ingots");
        for (var ask : List.of(StoragePayloads.RuleEdit.add(at(3), ChestFilter.Rule.takeTag(ingots)), StoragePayloads.RuleEdit.add(at(3), ChestFilter.Rule.not(IRON)),
                StoragePayloads.RuleEdit.notThis(at(3), IRON), StoragePayloads.RuleEdit.remove(at(3), 4), StoragePayloads.RuleEdit.flip(at(3), 0),
                StoragePayloads.RuleEdit.move(at(3), 5, 2), StoragePayloads.RuleEdit.toTag(at(3), 1, ingots))) {
            assertEquals(ask, sent(StoragePayloads.RuleEdit.STREAM_CODEC, ask));
        }
        ChestFilter ruled = ChestFilter.rules(List.of(ChestFilter.Rule.not(IRON), ChestFilter.Rule.takeTag(ingots), ChestFilter.Rule.notTag(ORES), ChestFilter.Rule.take(COAL)));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        StoragePayloads.writeFilter(buf, ruled);
        ChestFilter back = StoragePayloads.readFilter(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(ruled, back);
        assertEquals(ruled.rules(), back.rules());
    }

    private static ChestFilter long_(int rules, String prefix) {
        List<ChestFilter.Rule> list = new java.util.ArrayList<>();
        for (int i = 0; i < rules; i++) {
            list.add(i % 7 == 0 ? ChestFilter.Rule.not(ResourceLocation.parse("minecraft:" + prefix + i)) : ChestFilter.Rule.take(ResourceLocation.parse("minecraft:" + prefix + i)));
        }
        return ChestFilter.rules(list);
    }

    @Test
    void aFilterOfAHundredRulesArrivesWholeAndWhatFollowsItIsStillRead() {
        ChestFilter filter = long_(100, "item_");
        StoragePayloads.Tags tags = sent(StoragePayloads.Tags.STREAM_CODEC, new StoragePayloads.Tags(List.of(
                new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.STORAGE, filter, 3, "Old chest"),
                new StoragePayloads.TagView(POS.above(), Optional.empty(), ChestRole.DUMP, ChestFilter.any(), 0, "After it"))));
        assertEquals(filter.rules(), tags.tags().get(0).filter().rules());
        assertEquals("Old chest", tags.tags().get(0).name());
        assertEquals(3, tags.tags().get(0).priority());
        assertEquals("After it", tags.tags().get(1).name());
        assertEquals(ChestRole.DUMP, tags.tags().get(1).role());
    }

    @Test
    void manyLongFiltersInOneListAreSentInPartFromTheTopAndThePacketStaysSmall() {
        List<StoragePayloads.TagView> views = new java.util.ArrayList<>();
        for (int i = 0; i < StoragePayloads.MAX_TAGS; i++) {
            views.add(new StoragePayloads.TagView(POS.offset(i, 0, 0), Optional.empty(), ChestRole.STORAGE, long_(1500, "some_rather_long_item_name_" + i + "_"), i, "Chest " + i));
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        StoragePayloads.Tags.STREAM_CODEC.encode(buf, new StoragePayloads.Tags(views));
        assertTrue(buf.readableBytes() < 1_000_000, "the list is " + buf.readableBytes() + " bytes");
        StoragePayloads.Tags tags = StoragePayloads.Tags.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(StoragePayloads.MAX_TAGS, tags.tags().size());
        int each = StoragePayloads.MAX_WIRE_RULES_IN_ALL / StoragePayloads.MAX_TAGS;
        assertTrue(each >= ChestFilter.MAX_RULES, "a filter a player can make is always sent whole");
        for (int i = 0; i < tags.tags().size(); i++) {
            assertEquals(views.get(i).filter().rules().subList(0, each), tags.tags().get(i).filter().rules(), "chest " + i);
            assertEquals("Chest " + i, tags.tags().get(i).name());
        }
        // One long filter alone is sent up to the limit for one filter.
        ChestFilter one = sent(StoragePayloads.Tags.STREAM_CODEC, new StoragePayloads.Tags(views.subList(0, 1))).tags().get(0).filter();
        assertEquals(views.get(0).filter().rules().subList(0, StoragePayloads.MAX_WIRE_RULES), one.rules());
    }

    @Test
    void everyChangeToALabelArrives() {
        for (var ask : List.of(StoragePayloads.LabelSet.glow(at(3), true), StoragePayloads.LabelSet.glow(at(3), false), StoragePayloads.LabelSet.color(at(3), ChestLabel.ROLE_COLOR),
                StoragePayloads.LabelSet.color(at(3), 15), StoragePayloads.LabelSet.icon(at(3), IRON), StoragePayloads.LabelSet.icon(at(3), null))) {
            assertEquals(ask, sent(StoragePayloads.LabelSet.STREAM_CODEC, ask));
        }
    }

    @Test
    void aRoleAndNoTagBothArrive() {
        for (ChestRole role : ChestRole.values()) {
            assertEquals(new StoragePayloads.SetRole(POS, role), sent(StoragePayloads.SetRole.STREAM_CODEC, new StoragePayloads.SetRole(POS, role)));
        }
        assertNull(sent(StoragePayloads.SetRole.STREAM_CODEC, new StoragePayloads.SetRole(POS, null)).role());
    }

    @Test
    void anIdLongerThanAnyRealOneFailsTheWholeMessage() {
        ResourceLocation longest = ResourceLocation.parse("wrights:" + "a".repeat(StoragePayloads.MAX_ID - 8));
        assertEquals(List.of(longest), sent(StoragePayloads.SetFilter.STREAM_CODEC, new StoragePayloads.SetFilter(POS, ChestFilter.Mode.PICK, List.of(longest), List.of())).items());
        ResourceLocation tooLong = ResourceLocation.parse("wrights:" + "a".repeat(StoragePayloads.MAX_ID - 7));
        List<Runnable> messages = List.of(
                () -> sent(StoragePayloads.SetFilter.STREAM_CODEC, new StoragePayloads.SetFilter(POS, ChestFilter.Mode.PICK, List.of(IRON), List.of(tooLong))),
                () -> sent(StoragePayloads.SetFilter.STREAM_CODEC, new StoragePayloads.SetFilter(POS, ChestFilter.Mode.PICK, List.of(tooLong), List.of())),
                () -> sent(StoragePayloads.SetWant.STREAM_CODEC, new StoragePayloads.SetWant(POS, tooLong, 4)),
                () -> sent(StoragePayloads.PageWant.STREAM_CODEC, new StoragePayloads.PageWant(at(1), tooLong, 4)),
                () -> sent(StoragePayloads.PageToggle.STREAM_CODEC, new StoragePayloads.PageToggle(at(1), tooLong)),
                () -> sent(StoragePayloads.LabelSet.STREAM_CODEC, new StoragePayloads.LabelSet(at(1), StoragePayloads.LabelSet.ICON, 0, Optional.of(tooLong))),
                () -> sent(StoragePayloads.RuleEdit.STREAM_CODEC, new StoragePayloads.RuleEdit(at(1), StoragePayloads.RuleEdit.ADD, 0, 0, Optional.of(ChestFilter.Rule.takeTag(tooLong)))));
        for (Runnable message : messages) {
            org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class, message::run);
        }
    }

    @Test
    void aFilterArrivesWithItsItemsAndTagsInOrder() {
        var filter = new StoragePayloads.SetFilter(POS, ChestFilter.Mode.PICK, List.of(IRON, COAL), List.of(ORES));
        assertEquals(filter, sent(StoragePayloads.SetFilter.STREAM_CODEC, filter));
        var remember = new StoragePayloads.SetFilter(POS, ChestFilter.Mode.REMEMBER, List.of(), List.of());
        assertEquals(remember, sent(StoragePayloads.SetFilter.STREAM_CODEC, remember));
    }

    @Test
    void aFilterWithTooManyNamesIsCut() {
        List<ResourceLocation> many = new ArrayList<>();
        for (int i = 0; i < StoragePayloads.MAX_NAMES + 20; i++) {
            many.add(ResourceLocation.parse("minecraft:item_" + i));
        }
        var back = sent(StoragePayloads.SetFilter.STREAM_CODEC, new StoragePayloads.SetFilter(POS, ChestFilter.Mode.PICK, many, List.of()));
        assertEquals(many.subList(0, StoragePayloads.MAX_NAMES), back.items());
    }

    @Test
    void aNumberForAnItemOrAGroupArrivesAndSoDoTheNumbersOfAFilter() {
        for (boolean tag : new boolean[] {true, false}) {
            var set = new StoragePayloads.SetAmount(at(3), 2, tag, tag ? ORES : COAL, 32);
            assertEquals(set, sent(StoragePayloads.SetAmount.STREAM_CODEC, set));
        }
        assertEquals(StoragePayloads.MAX_COUNT, sent(StoragePayloads.SetAmount.STREAM_CODEC, new StoragePayloads.SetAmount(at(3), 0, false, COAL, Integer.MAX_VALUE)).count());
        var filter = ChestFilter.pick(List.of(IRON), List.of(ORES)).withAmount(false, IRON, 9).withAmount(true, ORES, 40);
        var asks = ChestFilter.request(Map.of(COAL, 5)).withAmount(true, ORES, 7);
        var tags = new StoragePayloads.Tags(List.of(new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.STORAGE, filter, 0, ""),
                new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.REQUEST, asks, 0, "")));
        assertEquals(tags, sent(StoragePayloads.Tags.STREAM_CODEC, tags));
    }

    @Test
    void aWantedCountAndAPriorityArrive() {
        assertEquals(new StoragePayloads.SetWant(POS, COAL, 64), sent(StoragePayloads.SetWant.STREAM_CODEC, new StoragePayloads.SetWant(POS, COAL, 64)));
        assertEquals(StoragePayloads.MAX_COUNT,
                sent(StoragePayloads.SetWant.STREAM_CODEC, new StoragePayloads.SetWant(POS, COAL, Integer.MAX_VALUE)).count());
        assertEquals(new StoragePayloads.SetPriority(POS, -3), sent(StoragePayloads.SetPriority.STREAM_CODEC, new StoragePayloads.SetPriority(POS, -3)));
    }

    @Test
    void thePlayersTagsArriveWithEveryKindOfFilter() {
        Map<ResourceLocation, Integer> wanted = new LinkedHashMap<>();
        wanted.put(COAL, 64);
        wanted.put(IRON, 16);
        var tags = new StoragePayloads.Tags(List.of(
                new StoragePayloads.TagView(POS, Optional.of(POS.east()), ChestRole.STORAGE, ChestFilter.pick(List.of(IRON), List.of(ORES)), 2, "Metals"),
                new StoragePayloads.TagView(POS.above(), Optional.empty(), ChestRole.STORAGE, ChestFilter.remember(List.of(COAL, IRON)), 0, ""),
                new StoragePayloads.TagView(POS.below(), Optional.empty(), ChestRole.STORAGE, ChestFilter.remember(List.of()), 0, ""),
                new StoragePayloads.TagView(POS.north(), Optional.empty(), ChestRole.DUMP, ChestFilter.any(), -1, ""),
                new StoragePayloads.TagView(POS.south(), Optional.empty(), ChestRole.REQUEST, ChestFilter.request(wanted), 0, ""),
                new StoragePayloads.TagView(POS.west(), Optional.empty(), ChestRole.REQUEST, ChestFilter.request(Map.of()), 0, ""),
                // A Dump chest that keeps rules from when it was a Storage chest, or has a label of its own: sent as "more".
                new StoragePayloads.TagView(POS.west().above(), Optional.empty(), ChestRole.DUMP, ChestFilter.any(), 0, "", true)));
        assertEquals(tags, sent(StoragePayloads.Tags.STREAM_CODEC, tags));
        assertEquals(true, sent(StoragePayloads.Tags.STREAM_CODEC, tags).tags().getLast().more());
        assertEquals(false, sent(StoragePayloads.Tags.STREAM_CODEC, tags).tags().getFirst().more());
    }

    @Test
    void noMoreTagsThanTheCapAreSent() {
        List<StoragePayloads.TagView> many = new ArrayList<>();
        for (int i = 0; i < StoragePayloads.MAX_TAGS + 10; i++) {
            many.add(new StoragePayloads.TagView(POS.above(i), Optional.empty(), ChestRole.SUPPLY, ChestFilter.any(), 0, ""));
        }
        assertEquals(many.subList(0, StoragePayloads.MAX_TAGS), sent(StoragePayloads.Tags.STREAM_CODEC, new StoragePayloads.Tags(many)).tags());
    }

    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(String name) {
        return net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse("minecraft:" + name));
    }

    private static GlobalPos at(int x) {
        return GlobalPos.of(dimension("overworld"), new BlockPos(x, 64, -7));
    }

    @Test
    void thePageAsksForAPortOrThePersonalNet() {
        var port = new StoragePayloads.PageAsk(Optional.of(GlobalPos.of(dimension("the_nether"), POS)), false, 3);
        assertEquals(port, sent(StoragePayloads.PageAsk.STREAM_CODEC, port));
        var auto = new StoragePayloads.PageAsk(Optional.empty(), true, 0);
        assertEquals(auto, sent(StoragePayloads.PageAsk.STREAM_CODEC, auto));
        assertEquals(StorageBoard.MAX_PAGES - 1, sent(StoragePayloads.PageAsk.STREAM_CODEC, new StoragePayloads.PageAsk(Optional.empty(), false, 5000)).page());
    }

    @Test
    void aNetArrivesWithItsRowsTotalsAndWhatHasNoRoom() {
        Map<ResourceLocation, Integer> wanted = new LinkedHashMap<>();
        wanted.put(COAL, 64);
        ResourceLocation barrel = ResourceLocation.parse("minecraft:barrel");
        var view = new StoragePayloads.PageView(Optional.of(at(0)), true, List.of(at(0), at(500)), List.of(
                new StorageBoard.Row(at(1), ChestRole.STORAGE, ChestFilter.pick(List.of(IRON), List.of(ORES)), 3, "Metals", barrel, 26, 27, true).looks(15, IRON, false),
                new StorageBoard.Row(at(6), ChestRole.MACHINE, ChestFilter.rules(List.of()), 0, "", barrel, 0, 3, true).stopped(true).looks(0, null, true),
                new StorageBoard.Row(at(2), ChestRole.REQUEST, ChestFilter.request(wanted), -1, "", ResourceLocation.parse("minecraft:air"), 0, 0, false),
                new StorageBoard.Row(at(3), ChestRole.DUMP, ChestFilter.any(), 0, "", barrel, 5, 54, true),
                // Two chests the digital storage sees, one of them out of reach: both marks arrive, each on its own.
                new StorageBoard.Row(at(4), ChestRole.DUMP, ChestFilter.any(), 0, "", barrel, 5, 54, true, true),
                new StorageBoard.Row(at(5), ChestRole.REQUEST, ChestFilter.request(wanted), 0, "", barrel, 1, 27, false, true)), 2, 5,
                List.of(new StorageBoard.Total(COAL, 5_000_000_000L), new StorageBoard.Total(IRON, 20)), 1, 4, List.of(new StorageBoard.Stuck(COAL, 128)));
        assertEquals(view, sent(StoragePayloads.PageView.STREAM_CODEC, view));
        var empty = new StoragePayloads.PageView(Optional.empty(), false, List.of(), List.of(), 0, 0, List.of(), 0, 1, List.of());
        assertEquals(empty, sent(StoragePayloads.PageView.STREAM_CODEC, empty));
    }

    @Test
    void whatWaitsAtThePortArrivesWithTheNetAndTheAskToTakeItToo() {
        var waiting = List.of(new StorageBoard.Stuck(IRON, 5_000_000_000L), new StorageBoard.Stuck(COAL, 12));
        var view = new StoragePayloads.PageView(Optional.of(at(0)), false, List.of(at(0)), List.of(), 0, 2, List.of(), 0, 1, List.of(new StorageBoard.Stuck(COAL, 1)),
                Optional.empty(), waiting);
        var back = sent(StoragePayloads.PageView.STREAM_CODEC, view);
        assertEquals(view, back);
        assertEquals(waiting, back.held());
        List<StorageBoard.Stuck> many = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            many.add(new StorageBoard.Stuck(ResourceLocation.parse("minecraft:item_" + i), i + 1));
        }
        assertEquals(many.subList(0, StorageBoard.MAX_NO_ROOM), sent(StoragePayloads.PageView.STREAM_CODEC,
                new StoragePayloads.PageView(Optional.of(at(0)), false, List.of(), List.of(), 0, 0, List.of(), 0, 1, List.of(), Optional.empty(), many)).held());
        // The page of one port, or of none, that tells of what waits at another, and of a row that is no longer fed.
        for (Optional<net.minecraft.core.GlobalPos> shown : List.of(Optional.of(at(0)), Optional.<net.minecraft.core.GlobalPos>empty())) {
            var other = new StoragePayloads.PageView(shown, false, List.of(), List.of(), 0, 0, List.of(), 0, 1, List.of(), Optional.empty(), waiting, Optional.of(at(9)), 2, 3);
            var heard = sent(StoragePayloads.PageView.STREAM_CODEC, other);
            assertEquals(other, heard);
            assertEquals(Optional.of(at(9)), heard.heldPort());
            assertEquals(2, heard.heldMore());
            assertEquals(3, heard.sharing());
        }
        var ask = new StoragePayloads.PageHeld(at(7));
        assertEquals(ask, sent(StoragePayloads.PageHeld.STREAM_CODEC, ask));
    }

    @Test
    void aNetThatIsTooBigIsCutBeforeItIsSent() {
        List<GlobalPos> nets = new ArrayList<>();
        List<StorageBoard.Row> rows = new ArrayList<>();
        List<StorageBoard.Total> totals = new ArrayList<>();
        List<StorageBoard.Stuck> stuck = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            nets.add(at(i));
            rows.add(new StorageBoard.Row(at(i), ChestRole.SUPPLY, ChestFilter.any(), 0, "", ResourceLocation.parse("minecraft:chest"), 0, 27, true));
            totals.add(new StorageBoard.Total(ResourceLocation.parse("minecraft:item_" + i), i + 1));
            stuck.add(new StorageBoard.Stuck(ResourceLocation.parse("minecraft:item_" + i), i + 1));
        }
        var back = sent(StoragePayloads.PageView.STREAM_CODEC, new StoragePayloads.PageView(Optional.empty(), false, nets, rows, 0, 0, totals, 0, 99, stuck));
        assertEquals(nets.subList(0, StorageBoard.MAX_NETS), back.nets());
        assertEquals(rows.subList(0, StorageBoard.MAX_ROWS), back.rows());
        assertEquals(totals.subList(0, StorageBoard.TOTALS_PER_PAGE), back.totals());
        assertEquals(stuck.subList(0, StorageBoard.MAX_NO_ROOM), back.noRoom());
        assertEquals(StorageBoard.MAX_PAGES, back.pages());
    }

    @Test
    void aNameArrivesAndALongOneIsCut() {
        assertEquals(new StoragePayloads.PageRename(at(1), "Ores and ingots"), sent(StoragePayloads.PageRename.STREAM_CODEC, new StoragePayloads.PageRename(at(1), "Ores and ingots")));
        assertEquals("", sent(StoragePayloads.PageRename.STREAM_CODEC, new StoragePayloads.PageRename(at(1), "")).name());
        String longName = "x".repeat(ChestTag.MAX_NAME + 40);
        assertEquals(ChestTag.MAX_NAME, sent(StoragePayloads.PageRename.STREAM_CODEC, new StoragePayloads.PageRename(at(1), longName)).name().length());
    }

    @Test
    void changesFromThePageArrive() {
        var priority = new StoragePayloads.PageSet(at(1), StoragePayloads.PageSet.PRIORITY, -4);
        assertEquals(priority, sent(StoragePayloads.PageSet.STREAM_CODEC, priority));
        var remove = new StoragePayloads.PageSet(at(1), StoragePayloads.PageSet.REMOVE, 0);
        assertEquals(remove, sent(StoragePayloads.PageSet.STREAM_CODEC, remove));
        for (ChestFilter.Mode mode : ChestFilter.Mode.values()) {
            assertEquals(mode, sent(StoragePayloads.PageSet.STREAM_CODEC, StoragePayloads.PageSet.mode(at(1), mode)).mode());
        }
        assertEquals(new StoragePayloads.PageToggle(at(2), IRON), sent(StoragePayloads.PageToggle.STREAM_CODEC, new StoragePayloads.PageToggle(at(2), IRON)));
    }

    @Test
    void aRoleFromThePageArrivesAndOneThatIsNoneIsNone() {
        for (ChestRole role : ChestRole.values()) {
            var ask = StoragePayloads.PageSet.role(at(1), role);
            assertEquals(ask, sent(StoragePayloads.PageSet.STREAM_CODEC, ask));
        }
        var tag = StoragePayloads.RuleEdit.notTag(at(3), ORES);
        assertEquals(tag, sent(StoragePayloads.RuleEdit.STREAM_CODEC, tag));
    }

    @Test
    void theSwitchForDigitalStorageArrivesWithAPortAndWithout() {
        for (GlobalPos port : new GlobalPos[] {at(4), null}) {
            var ask = new StoragePayloads.PageDigital(port, StoragePayloads.PageDigital.SWITCH, 1);
            assertEquals(ask, sent(StoragePayloads.PageDigital.STREAM_CODEC, ask));
        }
    }

    @Test
    void theCountsForTheFrontPageArrive() {
        assertEquals(new StoragePayloads.CountAsk(), sent(StoragePayloads.CountAsk.STREAM_CODEC, new StoragePayloads.CountAsk()));
        for (var counts : List.of(StorageBoard.Counts.NONE, new StorageBoard.Counts(2, 1, true, List.of(1, 5, 0, 3, 0)))) {
            assertEquals(counts, sent(StoragePayloads.CountView.STREAM_CODEC, new StoragePayloads.CountView(counts)).counts());
        }
    }

    @Test
    void theItemsOfTheDigitalStorageArriveInPagesOfABoundedSize() {
        assertEquals(3, sent(StoragePayloads.DigitalAsk.STREAM_CODEC, new StoragePayloads.DigitalAsk(3)).page());
        assertEquals(0, sent(StoragePayloads.DigitalAsk.STREAM_CODEC, new StoragePayloads.DigitalAsk(-1)).page());
        for (var state : com.wrights.logistics.DigitalItems.State.values()) {
            var view = new StoragePayloads.DigitalView(9, state, 1, 4, List.of(new StorageBoard.Total(COAL, 5_000_000_000L)));
            assertEquals(view, sent(StoragePayloads.DigitalView.STREAM_CODEC, view));
        }
        List<StorageBoard.Total> many = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            many.add(new StorageBoard.Total(ResourceLocation.parse("minecraft:item_" + i), i + 1));
        }
        assertEquals(many.subList(0, StorageBoard.TOTALS_PER_PAGE), sent(StoragePayloads.DigitalView.STREAM_CODEC,
                new StoragePayloads.DigitalView(1, com.wrights.logistics.DigitalItems.State.READ, 0, 2, many)).totals());
    }

    @Test
    void aRequestLineFromThePageArrivesWithItsCountInBounds() {
        assertEquals(new StoragePayloads.PageWant(at(2), IRON, 48), sent(StoragePayloads.PageWant.STREAM_CODEC, new StoragePayloads.PageWant(at(2), IRON, 48)));
        assertEquals(0, new StoragePayloads.PageWant(at(2), IRON, -5).count());
        assertEquals(StoragePayloads.MAX_COUNT, sent(StoragePayloads.PageWant.STREAM_CODEC, new StoragePayloads.PageWant(at(2), IRON, Integer.MAX_VALUE)).count());
    }

    @Test
    void aTagCarriesTheChestsNameCutToItsLongest() {
        var long40 = "x".repeat(40);
        var tag = new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.DUMP, ChestFilter.any(), 0, long40);
        assertEquals(com.wrights.logistics.ChestTag.MAX_NAME, tag.name().length());
        assertEquals("Sand pit", sent(StoragePayloads.Tags.STREAM_CODEC, new StoragePayloads.Tags(List.of(
                new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.DUMP, ChestFilter.any(), 0, "Sand pit")))).tags().getFirst().name());
    }

    @Test
    void aMachinesTagArrivesWithWhatItIsFedAndWhatItBurnsAndAChestsHasNoFuels() {
        var feed = ChestFilter.rules(List.of(ChestFilter.Rule.takeTag(ORES), ChestFilter.Rule.not(IRON)));
        var tags = new StoragePayloads.Tags(List.of(
                new StoragePayloads.TagView(POS, Optional.empty(), ChestRole.MACHINE, feed, 1, "Smelter", false, List.of(COAL, IRON)),
                // No fuel at all, and a chest in between, so that what follows a machine is still read right.
                new StoragePayloads.TagView(POS.above(), Optional.empty(), ChestRole.MACHINE, ChestFilter.rules(List.of()), 0, "", true, List.of()),
                new StoragePayloads.TagView(POS.below(), Optional.of(POS.east()), ChestRole.STORAGE, ChestFilter.any(), 0, "After", false, List.of(COAL)),
                new StoragePayloads.TagView(POS.north(), Optional.empty(), ChestRole.MACHINE, feed, -2, "Last", false, List.of(COAL))));
        var back = sent(StoragePayloads.Tags.STREAM_CODEC, tags).tags();
        assertEquals(tags.tags(), back);
        assertEquals(List.of(COAL, IRON), back.get(0).fuel());
        assertEquals(feed.rules(), back.get(0).filter().rules());
        assertEquals(List.of(), back.get(1).fuel());
        assertEquals(List.of(), back.get(2).fuel(), "A chest has no fuels, whatever it was made with");
        assertEquals("Last", back.get(3).name());
    }

    @Test
    void everyChangeToAMachinesFuelsArrives() {
        var pos = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, POS);
        for (var ask : List.of(new StoragePayloads.FuelEdit(pos, StoragePayloads.FuelEdit.ADD, Optional.of(COAL)),
                new StoragePayloads.FuelEdit(pos, StoragePayloads.FuelEdit.REMOVE, Optional.of(IRON)),
                new StoragePayloads.FuelEdit(pos, StoragePayloads.FuelEdit.USUAL, Optional.empty()))) {
            assertEquals(ask, sent(StoragePayloads.FuelEdit.STREAM_CODEC, ask));
        }
    }
}
