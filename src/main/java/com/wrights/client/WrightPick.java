package com.wrights.client;

import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.Loadout;
import com.wrights.drone.WrightTier;

/** The window where a wright is picked for a free place of a port: which there are, of what tier, how many and where they lie. Both ports show it. */
final class WrightPick {
    static final int W = AddWrights.W;
    static final int H = AddWrights.H;
    static final int ROW = 24;
    private static final int MODULE = 17;

    record Module(Component name, HangarView.Sign picture) {
    }

    /** Wrights that are the same in everything. @param name what the player calls them, or empty, @param one what is asked for */
    record Have(String name, Loadout parts, List<Module> modules, @Nullable ItemStack one, int bag, int chest, int net) {
        Component where() {
            return ModulePick.where(bag, chest, net);
        }

        Component title() {
            return name.isBlank() ? Component.translatable(WrightTier.nameKey(parts.chassis())) : Component.literal(name);
        }

        Component tip() {
            MutableComponent tip = WrightTier.numbered(title(), parts.chassis()).copy().append("\n").append(HangarPage.parts(parts));
            for (Module module : modules) {
                tip.append("\n").append(module.name());
            }
            return tip.append("\n").append(where()).append("\n").append(text("tip"));
        }
    }

    /** @param have the highest tier first, @param left how many more wrights the owner may have, @param most how many that is in all */
    record Stock(List<Have> have, int left, int most) {
    }

    private boolean open;
    private int scroll;

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.pick_" + key, values);
    }

    boolean isOpen() {
        return open;
    }

    void open() {
        open = true;
        scroll = 0;
    }

    void close() {
        open = false;
    }

    /**
     * Lists the window with its corner at {@code x, y}.
     *
     * @param stock what there is, or null until it is known
     * @param room how many free places the port has
     * @param many opens the window for more than one
     */
    void parts(MenuParts parts, int x, int y, @Nullable Stock stock, AddWrights.Stock several, int room, Consumer<Have> put, Runnable many) {
        parts.panel(new Area(x, y, W, H), HoloStyle.CYAN);
        parts.text(new Area(x + 10, y + 9, W - 136, 10), text("title"), 1.25F, HoloStyle.TEXT);
        parts.button("several", new Area(x + W - 116, y + 6, 84, 20), text("several"), false, many).tip(text("several_tip"));
        parts.button("close", new Area(x + W - 26, y + 6, 20, 20), Component.literal("x"), false, this::close);
        Area view = new Area(x + 10, y + 32, W - 20, H - 38);
        if (stock == null || stock.have().isEmpty()) {
            parts.wrapped(view, nothing(stock, several), 1F, HoloStyle.MUTED);
            return;
        }
        Component why = room <= 0 ? Component.translatable("screen.wrights.port_full") : stock.left() <= 0 ? Component.translatable("message.wrights.wright_cap", stock.most()) : null;
        int content = stock.have().size() * ROW - 2;
        scroll = Math.clamp(scroll, 0, Math.max(0, content - view.h()));
        parts.scroll(view, content, scroll, ROW, at -> scroll = at);
        for (int i = 0; i < stock.have().size(); i++) {
            int top = view.y() + i * ROW - scroll;
            if (top + ROW > view.y() && top < view.y() + view.h()) {
                row(parts, "pick_" + i, new Area(view.x(), top, view.w() - 6, ROW - 2), stock.have().get(i), why, put);
            }
        }
        parts.clip(null);
    }

    /** What stands there when there is no wright to pick: how to get one. */
    static Component nothing(@Nullable Stock stock, AddWrights.Stock several) {
        return stock == null ? text("wait") : several.creative() ? text("none_creative")
                : several.order() ? text("none").copy().append("\n").append(text("none_order")) : text("none");
    }

    private void row(MenuParts parts, String id, Area area, Have one, @Nullable Component why, Consumer<Have> put) {
        int modules = one.modules().size() * MODULE;
        int tier = one.parts().chassis();
        parts.add(id, area, (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), false, hover && why == null);
            draw.item(WrightPicture.item(one.parts()), at.x() + 14, at.y() + at.h() / 2F, 20);
            for (int i = 0; i < one.modules().size(); i++) {
                one.modules().get(i).picture().paint(draw, new Area(at.x() + at.w() - 4 - modules + i * MODULE, at.y(), MODULE, at.h()));
            }
            int room = at.w() - 36 - modules;
            // A long name is cut, never the number of the tier.
            int number = draw.font.width(WrightTier.numbered(Component.empty(), tier));
            Component title = WrightTier.numbered(draw.cut(one.title().getString(), room - number, 1F), tier);
            draw.text(title, at.x() + 28, at.y() + 3, room, 1F, why == null ? WrightTier.textColor(tier) : HoloStyle.MUTED);
            draw.text(why == null ? one.where() : why, at.x() + 28, at.y() + 13, room, 0.9F, why == null ? HoloStyle.LIGHT_CYAN : HangarView.AMBER);
            if (why != null) {
                MenuParts.overItems(draw, () -> {
                    draw.rect(at.x() + 2, at.y() + 2, 24, at.h() - 4, 0xA00A0C14);
                    draw.lock(at.x() + 11, at.y() + at.h() / 2F - 4);
                });
            }
        }).click(() -> {
            close();
            put.accept(one);
        }).tip(one.tip()).lock(why);
    }
}
