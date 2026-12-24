package com.wrights.logistics;

import com.wrights.WrightsMod;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

/** Tells the chest filters when the game's tags were loaded anew, on the server and on the client. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class FilterTags {
    private FilterTags() {
    }

    @SubscribeEvent
    public static void onTags(TagsUpdatedEvent event) {
        ChestFilter.tagsChanged();
    }
}
