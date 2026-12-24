package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import com.wrights.logistics.TagChoices.Choice;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TagChoicesTest {
    private static Choice tag(String id, int count) {
        return new Choice(ResourceLocation.parse(id), count);
    }

    @Test
    void sharedTagsComeFirstTheSmallerGroupBeforeTheLargerAndATagOfOneIsLeftOut() {
        // As an iron ingot has them.
        List<Choice> offered = TagChoices.offer(List.of(tag("minecraft:beacon_payment_items", 5), tag("c:ingots", 14), tag("c:ingots/iron", 1),
                tag("minecraft:trim_materials", 10), tag("somemod:metals", 30)));
        assertEquals(List.of(tag("c:ingots", 14), tag("somemod:metals", 30), tag("minecraft:beacon_payment_items", 5), tag("minecraft:trim_materials", 10)), offered);
    }

    @Test
    void noMoreThanAFewAreOfferedAndTheOrderIsTheSameEveryTime() {
        List<Choice> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add(tag("c:group_" + (char) ('a' + i), 5));
        }
        List<Choice> offered = TagChoices.offer(many);
        assertEquals(TagChoices.MOST, offered.size());
        assertEquals(tag("c:group_a", 5), offered.get(0));
        List<Choice> turned = new ArrayList<>(many);
        java.util.Collections.reverse(turned);
        assertEquals(offered, TagChoices.offer(turned));
        assertEquals(List.of(), TagChoices.offer(List.of(tag("c:alone", 1), tag("c:empty", 0))));
    }

    @Test
    void aTagWithoutANameOfItsOwnIsNamedFromItsId() {
        assertEquals("ingots", TagChoices.nameFromId(ResourceLocation.parse("c:ingots")));
        assertEquals("iron ingots", TagChoices.nameFromId(ResourceLocation.parse("c:ingots/iron")));
        assertEquals("beacon payment items", TagChoices.nameFromId(ResourceLocation.parse("minecraft:beacon_payment_items")));
        assertEquals("raw gold storage blocks", TagChoices.nameFromId(ResourceLocation.parse("c:storage_blocks/raw_gold")));
    }
}
