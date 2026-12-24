package com.wrights.logistics;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestLabelTest {
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld"));
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");

    private static ChestTag tag(ChestLabel label) {
        return new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(1, 2, 3)), null, UUID.randomUUID(), null, ChestRole.STORAGE, ChestFilter.any(), 0, "Ores", false, label);
    }

    @Test
    void aNewLabelGlowsInTheRoleColourWithNoPickedPicture() {
        assertTrue(ChestLabel.DEFAULT.glow());
        assertEquals(ChestLabel.ROLE_COLOR, ChestLabel.DEFAULT.color());
        assertNull(ChestLabel.DEFAULT.icon());
    }

    @Test
    void aLabelSurvivesSavingAndLoadingOnItsTag() {
        ChestLabel label = new ChestLabel(false, DyeColor.LIME.getId(), IRON);
        ChestTag tag = tag(label);
        assertEquals(label, ChestTag.load(tag.save()).label());
        assertEquals(tag, ChestTag.load(tag.save()));
    }

    @Test
    void aTagSavedBeforeThereWereLabelsGetsThePlainOne() {
        CompoundTag old = tag(new ChestLabel(false, 3, IRON)).save();
        old.remove("glow");
        old.remove("color");
        old.remove("icon");
        assertEquals(ChestLabel.DEFAULT, ChestTag.load(old).label());
        // And a plain label writes nothing, so old and new saves look the same.
        CompoundTag plain = tag(ChestLabel.DEFAULT).save();
        assertFalse(plain.contains("glow") || plain.contains("color") || plain.contains("icon"));
    }

    @Test
    void aColourThatIsNoDyeBecomesTheRoleColour() {
        assertEquals(ChestLabel.ROLE_COLOR, new ChestLabel(true, 16, null).color());
        assertEquals(ChestLabel.ROLE_COLOR, new ChestLabel(true, -7, null).color());
        assertEquals(15, new ChestLabel(true, 15, null).color());
    }

    @Test
    void everyChangeKeepsTheRest() {
        ChestLabel label = new ChestLabel(true, 4, IRON);
        assertEquals(new ChestLabel(false, 4, IRON), label.withGlow(false));
        assertEquals(new ChestLabel(true, 9, IRON), label.withColor(9));
        assertEquals(new ChestLabel(true, 4, null), label.withIcon(null));
        ChestTag tag = tag(label);
        assertEquals(label, tag.withName("Other").label());
        assertEquals(label, tag.withPriority(3).label());
        assertEquals(label, tag.withFilter(ChestFilter.remember(List.of())).label());
        assertEquals(label, tag.at(tag.pos(), new BlockPos(2, 2, 3)).label());
    }

    @Test
    void everyDyeReadsOnTheDarkPlateAndTheBrightOnesAreLeftAlone() {
        for (DyeColor dye : DyeColor.values()) {
            int shown = ChestLabel.textColor(dye.getId(), 0x123456);
            assertEquals(0xFF000000, shown & 0xFF000000, "Opaque");
            assertTrue(ChestLabel.brightness(shown & 0xFFFFFF) >= ChestLabel.READABLE, dye + " is drawn too dark: " + Integer.toHexString(shown));
            if (ChestLabel.brightness(dye.getTextColor()) >= ChestLabel.READABLE) {
                assertEquals(dye.getTextColor(), shown & 0xFFFFFF, dye + " was bright enough and must not change");
            }
        }
        for (DyeColor dark : List.of(DyeColor.BLACK, DyeColor.BROWN, DyeColor.BLUE)) {
            assertTrue((ChestLabel.textColor(dark.getId(), 0) & 0xFFFFFF) != dark.getTextColor(), dark + " must be lifted");
        }
        // Black and gray stay apart, so the choice still means something.
        int black = ChestLabel.brightness(ChestLabel.textColor(DyeColor.BLACK.getId(), 0) & 0xFFFFFF);
        int gray = ChestLabel.brightness(ChestLabel.textColor(DyeColor.GRAY.getId(), 0) & 0xFFFFFF);
        assertTrue(gray - black >= 16, "Black " + black + " and gray " + gray + " look the same");
        assertEquals(0xFF123456, ChestLabel.textColor(ChestLabel.ROLE_COLOR, 0x123456), "The role colour is used as it is");
    }

    @Test
    void thePictureIsTheFirstPickedItemThenTheFirstRememberedThenWhatThereIsMostOf() {
        Map<ResourceLocation, Integer> held = new LinkedHashMap<>();
        held.put(DIRT, 40);
        held.put(COAL, 90);
        assertEquals(IRON, ChestPlates.choose(ChestFilter.pick(List.of(IRON, COAL), List.of()), held));
        assertEquals(DIRT, ChestPlates.choose(ChestFilter.remember(List.of(DIRT)), held));
        assertEquals(IRON, ChestPlates.choose(ChestFilter.request(Map.of(IRON, 16)), held));
        assertEquals(COAL, ChestPlates.choose(ChestFilter.any(), held), "Most of");
        assertEquals(COAL, ChestPlates.choose(ChestFilter.remember(List.of()), held), "Nothing remembered yet: most of");
        assertEquals(COAL, ChestPlates.choose(ChestFilter.pick(List.of(), List.of(ResourceLocation.parse("c:ingots"))), held), "Only a tag picked: most of");
        assertNull(ChestPlates.choose(ChestFilter.any(), Map.of()), "An empty chest that takes anything has no picture");
        // The first "Take" rule decides: a tag gives its first item, and a "Not" rule is passed over.
        ResourceLocation ingots = ResourceLocation.parse("c:ingots");
        ChestFilter metals = ChestFilter.rules(List.of(ChestFilter.Rule.not(COAL), ChestFilter.Rule.takeTag(ingots), ChestFilter.Rule.take(DIRT)));
        assertEquals(IRON, ChestPlates.choose(metals, held, tag -> tag.equals(ingots) ? IRON : null));
        assertEquals(DIRT, ChestPlates.choose(metals, held, tag -> null), "A tag with nothing in it is passed over");
        assertEquals(COAL, ChestPlates.choose(ChestFilter.rules(List.of(ChestFilter.Rule.not(DIRT))), held, tag -> null), "Only Not rules: most of");
    }

    @Test
    void equalCountsGiveTheSamePictureWhateverOrderTheyWereCountedIn() {
        Map<ResourceLocation, Integer> one = new LinkedHashMap<>();
        one.put(DIRT, 8);
        one.put(COAL, 8);
        Map<ResourceLocation, Integer> other = new LinkedHashMap<>();
        other.put(COAL, 8);
        other.put(DIRT, 8);
        assertEquals(COAL, ChestPlates.choose(ChestFilter.any(), one));
        assertEquals(COAL, ChestPlates.choose(ChestFilter.any(), other));
    }
}
