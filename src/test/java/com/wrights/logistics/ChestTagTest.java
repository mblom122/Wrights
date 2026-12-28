package com.wrights.logistics;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.ChestType;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestTagTest {
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld"));
    private static final ResourceKey<Level> NETHER = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:the_nether"));

    @Test
    void bothHalvesOfADoubleChestGiveTheSamePosition() {
        BlockPos west = new BlockPos(10, 64, -5);
        BlockPos east = new BlockPos(11, 64, -5);
        assertEquals(west, ChestSpots.normal(west, east));
        assertEquals(west, ChestSpots.normal(east, west));
        BlockPos north = new BlockPos(10, 64, -6);
        assertEquals(north, ChestSpots.normal(west, north));
        assertEquals(north, ChestSpots.normal(north, west));
        assertEquals(west, ChestSpots.normal(west, null), "A single chest is its own position");
    }

    @Test
    void theOtherHalfIsFoundFromFacingAndSide() {
        BlockPos pos = new BlockPos(0, 70, 0);
        assertNull(ChestSpots.partner(pos, Direction.NORTH, ChestType.SINGLE));
        // As the game joins them: the left half's partner is clockwise of where the chest faces.
        assertEquals(pos.east(), ChestSpots.partner(pos, Direction.NORTH, ChestType.LEFT));
        assertEquals(pos.west(), ChestSpots.partner(pos, Direction.NORTH, ChestType.RIGHT));
        assertEquals(pos.south(), ChestSpots.partner(pos, Direction.EAST, ChestType.LEFT));
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos right = ChestSpots.partner(pos, facing, ChestType.LEFT);
            assertEquals(pos, ChestSpots.partner(right, facing, ChestType.RIGHT), "The halves must point at each other");
            assertEquals(ChestSpots.normal(pos, right), ChestSpots.normal(right, pos));
        }
    }

    @Test
    void aTagSurvivesSavingAndLoading() {
        UUID owner = UUID.randomUUID();
        ChestTag tag = new ChestTag(GlobalPos.of(NETHER, new BlockPos(1, 2, 3)), new BlockPos(2, 2, 3), owner,
                GlobalPos.of(NETHER, new BlockPos(9, 9, 9)), ChestRole.STORAGE,
                ChestFilter.pick(List.of(ResourceLocation.parse("minecraft:stone")), List.of()), 7, "Stone", true);
        assertEquals(tag, ChestTag.load(tag.save()));
        ChestTag personal = new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(-1, -2, -3)), null, owner, null,
                ChestRole.DUMP, ChestFilter.any(), 0, "", false);
        assertEquals(personal, ChestTag.load(personal.save()));
    }

    @Test
    void aDamagedOrUnknownEntryIsSkipped() {
        assertNull(ChestTag.load(new CompoundTag()));
        ChestTag tag = new ChestTag(GlobalPos.of(OVERWORLD, BlockPos.ZERO), null, UUID.randomUUID(), null,
                ChestRole.SUPPLY, null, 0, null, false);
        CompoundTag saved = tag.save();
        saved.putString("role", "a_role_from_a_newer_version");
        assertNull(ChestTag.load(saved));
    }

    @Test
    void aPlacedPortAndAPlayerHaveSeparateNets() {
        UUID owner = UUID.randomUUID();
        GlobalPos port = GlobalPos.of(OVERWORLD, new BlockPos(0, 64, 0));
        ChestTag placed = new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(1, 64, 0)), null, owner, port,
                ChestRole.STORAGE, ChestFilter.any(), 0, "", false);
        ChestTag personal = new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(2, 64, 0)), null, owner, null,
                ChestRole.STORAGE, ChestFilter.any(), 0, "", false);
        assertEquals(NetKey.placed(port), placed.net());
        assertEquals(NetKey.personal(owner), personal.net());
        assertNotEquals(placed.net(), personal.net());
        // The same coordinates in another dimension are another port.
        assertNotEquals(NetKey.placed(port), NetKey.placed(GlobalPos.of(NETHER, port.pos())));
        assertTrue(placed.ownedBy(owner) && !placed.ownedBy(UUID.randomUUID()));
    }

    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");
    private static final List<ChestFilter.Rule> TWO_RULES = List.of(ChestFilter.Rule.not(COAL), ChestFilter.Rule.take(DIRT));

    private static ChestTag tagged(ChestRole role, ChestFilter filter) {
        return new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(1, 2, 3)), null, UUID.randomUUID(), null, role, filter, 4, "Ores", false);
    }

    /** The tag as it is once the role is changed, as tagging does it. */
    private static ChestTag as(ChestTag old, ChestRole role, ChestFilter given) {
        ChestTag.Settings next = ChestTag.settings(old, role, given);
        return new ChestTag(old.pos(), old.other(), old.owner(), old.port(), role, next.filter(), old.priority(), old.name(), false, old.label(),
                next.restRules(), next.restLines());
    }

    @Test
    void aChangeOfRoleKeepsTheRulesAndTheLinesForWhenTheRoleComesBack() {
        ChestTag storage = tagged(ChestRole.STORAGE, ChestFilter.rules(TWO_RULES));
        // Storage to Supply and back: the rules stay in use the whole way.
        ChestTag supply = as(storage, ChestRole.SUPPLY, null);
        assertEquals(TWO_RULES, supply.filter().rules());
        assertEquals(TWO_RULES, as(supply, ChestRole.STORAGE, null).filter().rules());
        // Through Dump and Request the rules are not in use, and are kept.
        ChestTag dump = as(storage, ChestRole.DUMP, null);
        assertEquals(ChestFilter.any(), dump.filter());
        assertEquals(TWO_RULES, dump.restRules().rules());
        ChestTag request = as(dump, ChestRole.REQUEST, null);
        assertTrue(request.filter().wanted().isEmpty() && request.filter().rules().isEmpty());
        ChestTag asked = request.withFilter(request.filter().want(COAL, 5).want(DIRT, 2));
        assertEquals(TWO_RULES, asked.restRules().rules());
        ChestTag back = as(asked, ChestRole.STORAGE, null);
        assertEquals(2, back.filter().rules().size());
        assertEquals(TWO_RULES, back.filter().rules());
        assertNull(back.restRules());
        // And the two lines are kept in turn, through Storage, Supply and Dump.
        assertEquals(java.util.Map.of(COAL, 5, DIRT, 2), back.restLines().wanted());
        ChestTag again = as(as(as(back, ChestRole.SUPPLY, null), ChestRole.DUMP, null), ChestRole.REQUEST, null);
        assertEquals(java.util.Map.of(COAL, 5, DIRT, 2), again.filter().wanted());
        assertEquals(2, again.filter().wanted().size());
        assertNull(again.restLines());
        assertEquals(TWO_RULES, again.restRules().rules());
        assertEquals(4, again.priority());
        assertEquals("Ores", again.name());
    }

    @Test
    void aGivenFilterReplacesTheOneOfItsKindAndLeavesTheOtherKindAlone() {
        ChestTag request = as(tagged(ChestRole.STORAGE, ChestFilter.rules(TWO_RULES)), ChestRole.REQUEST, ChestFilter.request(java.util.Map.of(COAL, 9)));
        assertEquals(java.util.Map.of(COAL, 9), request.filter().wanted());
        assertEquals(TWO_RULES, request.restRules().rules());
        // New rules for Storage: the old rules are replaced, the line is kept.
        ChestTag storage = as(request, ChestRole.STORAGE, ChestFilter.pick(List.of(DIRT), List.of()));
        assertEquals(List.of(ChestFilter.Rule.take(DIRT)), storage.filter().rules());
        assertEquals(java.util.Map.of(COAL, 9), storage.restLines().wanted());
        // "Any" takes the rules away; a filter of the wrong kind changes nothing.
        assertEquals(ChestFilter.any(), as(storage, ChestRole.STORAGE, ChestFilter.any()).filter());
        assertEquals(List.of(ChestFilter.Rule.take(DIRT)), as(storage, ChestRole.SUPPLY, ChestFilter.request(java.util.Map.of(COAL, 1))).filter().rules());
        // A remembering filter is kept like rules.
        ChestTag remembering = as(as(tagged(ChestRole.STORAGE, ChestFilter.remember(List.of(COAL))), ChestRole.DUMP, null), ChestRole.STORAGE, null);
        assertEquals(ChestFilter.Mode.REMEMBER, remembering.filter().mode());
        assertEquals(java.util.Set.of(COAL), remembering.filter().items());
        // A chest that never had a tag starts with nothing.
        ChestTag.Settings fresh = ChestTag.settings(null, ChestRole.STORAGE, null);
        assertEquals(ChestFilter.any(), fresh.filter());
        assertNull(fresh.restRules());
        assertNull(fresh.restLines());
    }

    @Test
    void whatIsKeptUnusedIsSavedAndATagWithoutSavesAsItAlwaysDid() {
        ChestTag plain = tagged(ChestRole.STORAGE, ChestFilter.rules(TWO_RULES));
        CompoundTag saved = plain.save();
        assertTrue(!saved.contains("rest_rules") && !saved.contains("rest_lines"));
        assertEquals(plain, ChestTag.load(saved));
        ChestTag both = as(as(plain, ChestRole.REQUEST, ChestFilter.request(java.util.Map.of(COAL, 9))), ChestRole.DUMP, null);
        CompoundTag kept = both.save();
        assertTrue(kept.contains("rest_rules") && kept.contains("rest_lines"));
        ChestTag loaded = ChestTag.load(kept);
        assertEquals(both, loaded);
        assertEquals(TWO_RULES, loaded.restRules().rules());
        assertEquals(java.util.Map.of(COAL, 9), loaded.restLines().wanted());
        // A filter that takes anything and a request with no lines are nothing to keep.
        ChestTag empty = new ChestTag(plain.pos(), null, plain.owner(), null, ChestRole.DUMP, ChestFilter.any(), 0, "", false, ChestLabel.DEFAULT,
                ChestFilter.any(), ChestFilter.request(java.util.Map.of()));
        assertNull(empty.restRules());
        assertNull(empty.restLines());
    }

    @Test
    void aTagSaysWhetherItHoldsMoreThanIsSentWithIt() {
        ChestTag plain = tagged(ChestRole.STORAGE, ChestFilter.rules(TWO_RULES));
        // Rules in use are sent with the tag: nothing more.
        assertEquals(false, com.wrights.network.StoragePayloads.TagView.more(plain));
        // Rules or lines kept unused, and a label that is not the plain one.
        assertEquals(true, com.wrights.network.StoragePayloads.TagView.more(as(plain, ChestRole.DUMP, null)));
        assertEquals(true, com.wrights.network.StoragePayloads.TagView.more(as(as(plain, ChestRole.REQUEST, ChestFilter.request(java.util.Map.of(COAL, 1))), ChestRole.STORAGE, null)));
        assertEquals(true, com.wrights.network.StoragePayloads.TagView.more(plain.withLabel(new ChestLabel(true, 4, null, ChestLabel.DEFAULT.sort()))));
        assertEquals(true, com.wrights.network.StoragePayloads.TagView.more(plain.withLabel(new ChestLabel(false, ChestLabel.ROLE_COLOR, null, ChestLabel.DEFAULT.sort()))));
        assertEquals(false, com.wrights.network.StoragePayloads.TagView.more(plain.withLabel(ChestLabel.DEFAULT)));
    }

    @Test
    void aMachineStartsWithNothingToBeFedAndKeepsItsOwnRules() {
        // A furnace that kept ingots as a Storage chest is not fed ingots as a machine: its list starts empty.
        ChestTag storage = tagged(ChestRole.STORAGE, ChestFilter.rules(TWO_RULES));
        ChestTag machine = as(storage, ChestRole.MACHINE, null);
        assertEquals(true, machine.filter().ruled());
        assertEquals(List.of(), machine.filter().rules());
        assertEquals(false, machine.feeds());
        assertEquals(TWO_RULES, machine.restRules().rules(), "What it kept as a chest waits unused");
        // Rules named for the machine are its own, and a click on the role it has changes nothing.
        ChestTag fed = machine.withFilter(ChestFilter.rules(List.of(ChestFilter.Rule.take(DIRT))));
        assertEquals(true, fed.feeds());
        assertEquals(fed.filter(), as(fed, ChestRole.MACHINE, null).filter());
        // Back as a Storage chest it takes what it took before, not what the machine was fed.
        assertEquals(TWO_RULES, as(fed, ChestRole.STORAGE, null).filter().rules());
        // A tag with no rules of any kind is a machine with an empty list too.
        assertEquals(List.of(), ChestTag.settings(null, ChestRole.MACHINE, null).filter().rules());
        assertEquals(false, tagged(ChestRole.STORAGE, ChestFilter.rules(TWO_RULES)).feeds(), "Only a machine is fed");
    }

    @Test
    void aMachineBurnsCoalAndCharcoalUntilThePlayerMarksSomethingElse() {
        ChestTag machine = as(tagged(ChestRole.DUMP, ChestFilter.any()), ChestRole.MACHINE, null);
        assertEquals(List.of(ResourceLocation.parse("minecraft:coal"), ResourceLocation.parse("minecraft:charcoal")), machine.fuels());
        assertEquals(null, machine.fuel());
        assertEquals(false, com.wrights.network.StoragePayloads.TagView.more(machine));
        ChestTag own = machine.withFuel(List.of(DIRT));
        assertEquals(List.of(DIRT), own.fuels());
        assertEquals(true, com.wrights.network.StoragePayloads.TagView.more(own));
        // No fuel at all is a choice too, and not the same as the usual ones.
        assertEquals(List.of(), machine.withFuel(List.of()).fuels());
        // Naming the usual ones is having marked nothing.
        assertEquals(null, own.withFuel(ChestTag.DEFAULT_FUEL).fuel());
        // Never a longer list than the screen can show.
        List<ResourceLocation> many = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add(ResourceLocation.parse("minecraft:fuel_" + i));
        }
        assertEquals(ChestTag.MAX_FUELS, machine.withFuel(many).fuels().size());
        // The fuels stay through a change of role and of rules.
        assertEquals(List.of(DIRT), own.withFilter(ChestFilter.rules(TWO_RULES)).withPriority(3).withName("Smelter").fuels());
    }

    @Test
    void aMachinesFuelsAreSavedAndReadAndOldDataHasTheUsualOnes() {
        net.minecraft.nbt.CompoundTag data = new net.minecraft.nbt.CompoundTag();
        assertEquals(null, ChestTag.loadFuel(data));
        data.put("fuel", ChestTag.saveFuel(List.of(DIRT, COAL)));
        assertEquals(List.of(DIRT, COAL), ChestTag.loadFuel(data));
        // An empty list is kept apart from none, a name that cannot be read is left out, and the same one is not there twice.
        data.put("fuel", ChestTag.saveFuel(List.of()));
        assertEquals(List.of(), ChestTag.loadFuel(data));
        net.minecraft.nbt.ListTag odd = new net.minecraft.nbt.ListTag();
        for (String name : List.of("minecraft:coal", "Not A Name", "minecraft:coal", "minecraft:dirt")) {
            odd.add(net.minecraft.nbt.StringTag.valueOf(name));
        }
        data.put("fuel", odd);
        assertEquals(List.of(COAL, DIRT), ChestTag.loadFuel(data));
    }

    /** What a whole chest that is emptied gives is kept apart from what routes put in it, through saving and another role. */
    @Test
    void whatAWholeChestGivesIsSavedByItself() {
        ChestTag old = tagged(ChestRole.DUMP, ChestFilter.any());
        assertTrue(!old.save().contains("out") && old.tags().getFirst().filter().everything());
        ChestTag told = old.edit(0, one -> one.withFilter(one.filter().withRules(TWO_RULES)));
        assertEquals(TWO_RULES, told.out().rules());
        assertEquals(old.filter(), told.filter());
        assertEquals(told, ChestTag.load(told.save()));
        assertEquals(TWO_RULES, told.view(told.tags().getFirst()).filter().rules());
        assertEquals(TWO_RULES, told.withName("Sand").out().rules());
        // Sent to the client and back, with the whole block's tag as it is shown.
        var view = com.wrights.network.StoragePayloads.TagView.of(told);
        assertEquals(TWO_RULES, view.tags().getFirst().filter().rules());
        assertEquals(TWO_RULES, view.view(view.tags().getFirst()).filter().rules());
        assertEquals(TWO_RULES, view.view(view.tags().getFirst()).tags().getFirst().filter().rules());
    }
}
