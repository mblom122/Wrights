package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.network.StoragePayloads;

import org.junit.jupiter.api.Test;

class StorageTagsTest {
    private static StoragePayloads.TagView tag(String name) {
        return new StoragePayloads.TagView(new BlockPos(1, 64, 1), Optional.empty(), ChestRole.STORAGE, ChestFilter.any(), 0, name);
    }

    @Test
    void theNameThePlayerGaveIsTheFirstLine() {
        var lines = StorageTags.lines(tag("Sand pit"), Component.literal("Sand"), false);
        assertEquals(3, lines.size());
        assertEquals("Sand pit", lines.get(0).text().getString());
        assertEquals(HoloStyle.TEXT, lines.get(0).color());
        assertEquals(StorageTool.color(ChestRole.STORAGE), lines.get(1).color());
        // What a storage chest takes is called its filter.
        var filter = (net.minecraft.network.chat.contents.TranslatableContents) lines.get(2).text().getContents();
        assertEquals("menu.wrights.filter_rules", filter.getKey());
        assertEquals("Sand", ((Component) filter.getArgs()[0]).getString());
    }

    @Test
    void aChestWithoutANameShowsOnlyItsRoleAndWhatItIsFor() {
        assertEquals(2, StorageTags.lines(tag(""), Component.literal("Sand"), false).size());
        assertEquals(1, StorageTags.lines(tag("  "), null, false).size());
        assertEquals(StorageTags.lines(tag(""), null, false).get(0).color(), StorageTags.lines(tag("Named"), null, false).get(1).color());
    }

    /** Each rule has its picture: a star where everything is taken. */
    @Test
    void aRuleForEverythingHasAStar() {
        assertEquals(StorageTags.Sign.EVERYTHING, StorageTags.lines(tag(""), null, false).getFirst().sign());
        assertEquals(StorageTags.Sign.EVERYTHING, StorageTags.sign(new com.wrights.logistics.SideTag(1, 1, ChestRole.DUMP)));
        var part = new com.wrights.logistics.SideTag(1, 1, ChestRole.REQUEST);
        assertEquals(null, StorageTags.sign(part), "It asks for nothing yet");
        assertEquals(null, StorageTags.sign(new com.wrights.logistics.SideTag(1, 1, ChestRole.MACHINE)));
    }

    /** On one line each rule still has its picture, and those there is no room for are counted. */
    @Test
    void theShortLineHasThePictureOfEachRule() {
        assertEquals(StorageTags.Sign.EVERYTHING, StorageTags.role(tag("")).sign());
        java.util.List<com.wrights.logistics.SideTag> rules = new java.util.ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            rules.add(new com.wrights.logistics.SideTag(i, 1, i == 2 ? ChestRole.REQUEST : ChestRole.DUMP));
        }
        var line = StorageTags.role(new StoragePayloads.TagView(new BlockPos(1, 64, 1), Optional.empty(), ChestRole.DUMP, ChestFilter.any(), 0, "", false, java.util.List.of(), rules));
        for (int i = 1; i <= StorageTags.MOST_BRIEF; i++) {
            assertEquals(StorageTool.mark(i == 2 ? ChestRole.REQUEST : ChestRole.DUMP), line.text().getString());
            assertEquals(i == 2 ? null : StorageTags.Sign.EVERYTHING, line.sign());
            line = line.next();
        }
        assertEquals("+2", line.text().getString());
        assertEquals(null, line.next());
    }

    @Test
    void aTagFloatsOverChestsCloseByAndOverTheOneLookedAtAndOnlyWithTheController() {
        net.minecraft.world.phys.Vec3 eye = new net.minecraft.world.phys.Vec3(0.5D, 64.5D, 0.5D);
        var five = new StoragePayloads.TagView(new BlockPos(5, 64, 0), Optional.empty(), ChestRole.STORAGE, ChestFilter.any(), 0, "");
        var six = new StoragePayloads.TagView(new BlockPos(6, 64, 0), Optional.empty(), ChestRole.STORAGE, ChestFilter.any(), 0, "");
        var far = new StoragePayloads.TagView(new BlockPos(30, 64, 0), Optional.empty(), ChestRole.STORAGE, ChestFilter.any(), 0, "");
        // Within five blocks, in any direction, without looking at it.
        assertEquals(true, StorageTags.shows(five, eye, null, true));
        assertEquals(true, StorageTags.shows(new StoragePayloads.TagView(new BlockPos(0, 59, 0), Optional.empty(), ChestRole.DUMP, ChestFilter.any(), 0, ""), eye, null, true));
        assertEquals(true, StorageTags.shows(new StoragePayloads.TagView(new BlockPos(-3, 66, -3), Optional.empty(), ChestRole.DUMP, ChestFilter.any(), 0, ""), eye, null, true));
        // Six blocks away: not shown.
        assertEquals(false, StorageTags.shows(six, eye, null, true));
        // Looked straight at from thirty blocks: shown. Through either half of a double chest.
        assertEquals(true, StorageTags.shows(far, eye, new BlockPos(30, 64, 0), true));
        var pair = new StoragePayloads.TagView(new BlockPos(30, 64, 0), Optional.of(new BlockPos(31, 64, 0)), ChestRole.STORAGE, ChestFilter.any(), 0, "");
        assertEquals(true, StorageTags.shows(pair, eye, new BlockPos(31, 64, 0), true));
        // A wall in between is the block that is looked at: the chest behind it shows nothing.
        assertEquals(false, StorageTags.shows(far, eye, new BlockPos(20, 64, 0), true));
        // Without the controller in hand nothing floats, near or looked at.
        assertEquals(false, StorageTags.shows(five, eye, null, false));
        assertEquals(false, StorageTags.shows(far, eye, new BlockPos(30, 64, 0), false));
        assertEquals(5.0D, StorageTags.NEAR_BLOCKS);
        assertEquals(64.0D, StorageTags.AIM_BLOCKS);
    }
}
