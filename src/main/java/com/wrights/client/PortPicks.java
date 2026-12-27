package com.wrights.client;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.wrights.client.HangarView.Does;
import com.wrights.client.HangarView.Tool;
import com.wrights.client.HangarView.Wright;
import com.wrights.drone.PartSlot;

/**
 * What the player has picked, marked and opened on the screen of a port. It remembers wrights by their id, never by their bay, so
 * a click always means the one that was drawn.
 */
abstract class PortPicks {
    protected final Does does;
    protected final AddWrights adding;
    /** The list a free place opens. */
    protected final WrightPick choosing = new WrightPick();
    protected final ModulePick picking = new ModulePick();
    protected final Set<UUID> marked = new HashSet<>();
    @Nullable
    protected UUID shown;
    protected int bay;
    @Nullable
    protected PartSlot card;
    protected boolean bag;
    /** The window where the storage of the port is picked. */
    protected boolean storing;
    /** The window where the player picks which work the wright takes. */
    protected boolean working;
    protected boolean naming;
    protected List<Wright> drawn = List.of();
    /** Until when to wait for the shown wright to turn up on the other side, at the assembler or at home. */
    protected long movesUntil;

    PortPicks(Does does) {
        this.does = does;
        adding = new AddWrights(does::add);
    }

    boolean bagOpen() {
        return bag;
    }

    /** Whether the places for items show. */
    boolean slotsShown() {
        return bag && !adding.isOpen() && !choosing.isOpen() && !picking.isOpen() && !storing && !working;
    }

    void showBag(boolean open) {
        bag = open;
        storing = false;
        working = false;
        card = null;
        choosing.close();
        picking.close();
    }

    /** Opens the window where the storage is picked, or shuts it. */
    protected void store() {
        boolean open = !storing;
        // What else is open there lies under it, and would show again when it shuts.
        while (back()) {
            continue;
        }
        storing = open;
    }

    /** Opens the window where the work of the wright is picked, or shuts it. */
    protected void work() {
        boolean open = !working;
        while (back()) {
            continue;
        }
        working = open;
    }

    /** Shows that wright with the window where its work is picked. */
    void work(UUID wright) {
        shown = wright;
        card = null;
        naming = false;
        movesUntil = 0;
        while (back()) {
            continue;
        }
        working = true;
    }

    void naming(boolean now) {
        naming = now;
    }

    @Nullable
    UUID shown() {
        return shown;
    }

    boolean shown(@Nullable UUID wright) {
        return wright != null && wright.equals(shown);
    }

    /** Closes what lies on top. False when nothing does. */
    boolean back() {
        if (adding.isOpen()) {
            adding.close();
        } else if (choosing.isOpen()) {
            choosing.close();
        } else if (picking.isOpen()) {
            picking.close();
        } else if (storing) {
            storing = false;
        } else if (working) {
            working = false;
        } else if (bag) {
            does.run(Tool.BAG);
            bag = false;
        } else if (card != null) {
            card = null;
        } else {
            return false;
        }
        return true;
    }

    protected void take(List<UUID> wrights) {
        wrights.forEach(marked::remove);
        does.take(wrights);
    }

    protected void add() {
        if (!does.putHeld()) {
            picking.close();
            storing = false;
            working = false;
            adding.close();
            choosing.open();
        }
    }

    /** From the list to the window for more than one. */
    protected void several() {
        choosing.close();
        adding.open();
    }

    boolean choosing() {
        return choosing.isOpen();
    }

    protected void moves(Runnable go) {
        movesUntil = net.minecraft.Util.getMillis() + 3000;
        go.run();
    }

    /** The wrights as they are now. Returns the one that shows, or null when there is none. */
    @Nullable
    protected Wright follow(List<Wright> wrights) {
        drawn = wrights;
        bay = PortView.follow(drawn.stream().map(Wright::id).toList(), shown, bay);
        Wright wright = bay < 0 ? null : drawn.get(bay);
        if (shown == null || net.minecraft.Util.getMillis() > movesUntil || wright != null && wright.id().equals(shown)) {
            shown = wright == null ? null : wright.id();
        }
        marked.removeIf(id -> drawn.stream().noneMatch(one -> one.id().equals(id) && !one.status().out()));
        picking.follow(wright);
        working &= wright != null;
        return wright;
    }

    /** What the button beside the wright takes out: those that are marked, or else the one that shows. */
    protected List<UUID> toTake(Wright wright) {
        return marked.isEmpty() ? List.of(wright.id()) : drawn.stream().map(Wright::id).filter(marked::contains).toList();
    }

    protected List<UUID> atHome() {
        return drawn.stream().filter(one -> !one.status().out()).map(Wright::id).toList();
    }

    protected void markAll(boolean on) {
        if (on) {
            marked.addAll(atHome());
        } else {
            marked.clear();
        }
    }
}
