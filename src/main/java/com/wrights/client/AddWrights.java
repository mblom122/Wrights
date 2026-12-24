package com.wrights.client;

import java.util.function.BiConsumer;

import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.Swarm;

/** How many wrights to put into a port, from the bag, the storage and, when asked, the Advanced Assembler. Both ports show it. */
final class AddWrights {
    static final int W = 300;
    static final int H = 134;

    /** @param order the player can have wrights made, @param creative there is no end to them */
    record Stock(int bag, int storage, boolean order, boolean creative) {
        boolean any() {
            return creative || order || bag + storage > 0;
        }

        boolean enough(int count, boolean ordered) {
            return creative || count <= bag + storage || order && ordered;
        }
    }

    private final BiConsumer<Integer, Boolean> add;
    private boolean open;
    private boolean order;

    /** @param add how many, and whether the assembler makes the ones that are missing */
    AddWrights(BiConsumer<Integer, Boolean> add) {
        this.add = add;
    }

    boolean isOpen() {
        return open;
    }

    void open() {
        open = true;
        order = false;
    }

    void close() {
        open = false;
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.add_" + key, values);
    }

    /** Lists the window with its corner at {@code x, y}. */
    void parts(MenuParts parts, int x, int y, Stock stock, int room) {
        parts.panel(new Area(x, y, W, H), HoloStyle.CYAN);
        parts.text(new Area(x + 10, y + 9, W - 44, 10), text("title"), 1.25F, HoloStyle.TEXT);
        parts.button("close", new Area(x + W - 26, y + 6, 20, 20), Component.literal("x"), false, this::close);
        parts.text(new Area(x + 10, y + 26, W - 44, 9), stock.creative() ? text("creative") : text("from", stock.bag(), stock.storage()), 1F, HoloStyle.LIGHT_CYAN);
        for (int i = 0; i < Swarm.HANGAR_SLOTS; i++) {
            int count = i + 1;
            boolean ordered = order;
            parts.button("count_" + count, new Area(x + 10 + i % 5 * 57, y + 42 + i / 5 * 25, 52, 21), Component.literal(Integer.toString(count)), false, () -> {
                add.accept(count, ordered);
                close();
            }).lock(count > room ? text("no_room", room) : stock.enough(count, order) ? null : text("too_few"));
        }
        parts.toggle("order", new Area(x + 10, y + 100, W - 20, 20), text("order"), order && stock.order(), () -> order = !order)
                .lock(stock.order() ? null : text("order_locked"));
    }
}
