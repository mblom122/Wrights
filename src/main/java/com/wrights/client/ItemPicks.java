package com.wrights.client;

import java.util.List;

import net.minecraft.network.chat.Component;

import com.wrights.logistics.ChestFilter.Rule;

/** A list of items and item tags that {@link RouteItemsPage} is opened to fill. */
interface ItemPicks {
    Component title();

    List<Rule> picked();

    boolean has(Rule rule);

    void toggle(Rule rule);

    int most();
}
