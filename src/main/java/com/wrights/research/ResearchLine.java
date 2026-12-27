package com.wrights.research;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * What a player's labs research together: one project now, and the ones that wait after it. Every lab of
 * the player shows and changes the same one. A project with levels waits once for each level that is to come, so the first
 * time it is there is its next level, the second time the one after that. No game classes, so it can be tested on its own.
 */
public final class ResearchLine {
    private ResearchNode target;
    private final List<ResearchNode> waiting = new ArrayList<>();
    private final List<Unknown> unknown = new ArrayList<>();

    /** The project being researched, or null. */
    public ResearchNode target() {
        return target;
    }

    /** The projects after it, first first. */
    public List<ResearchNode> waiting() {
        return List.copyOf(waiting);
    }

    public boolean empty() {
        return target == null && waiting.isEmpty() && unknown.isEmpty();
    }

    boolean has(ResearchNode node) {
        return node != null && (node == target || waiting.contains(node));
    }

    /**
     * Research this now, or its next level. The project it was on goes first in the queue. Picking the one it is on stops it, with
     * the levels of it that wait, and the next in the queue starts. False when it cannot be picked.
     *
     * @param age    the player's age
     * @param labAge the last age the lab it is picked in can do
     */
    public boolean pick(ResearchNode node, ResearchSet mask, int age, int labAge) {
        if (!ResearchQueue.canPick(node, mask, Math.min(age, labAge), target)) {
            return false;
        }
        if (node == target) {
            target = null;
            waiting.removeIf(other -> other == node);
        } else {
            waiting.remove(node);
            if (target != null) {
                waiting.addFirst(target);
            }
            target = node;
        }
        settle(mask, age);
        return true;
    }

    /**
     * Puts a project last in the queue, or takes it out. One with levels is not taken out, but goes in once more for the level
     * after ({@link #remove}). It may wait for one that is ahead of it. False when nothing changed.
     */
    public boolean toggle(ResearchNode node, ResearchSet mask, int age, int labAge) {
        if (node == null || node == target && node.levels() == 1) {
            return false;
        }
        if (node.levels() > 1 || !waiting.remove(node)) {
            if (!ResearchQueue.canQueue(node, mask, Math.min(age, labAge), target, waiting)) {
                return false;
            }
            waiting.add(node);
        }
        settle(mask, age);
        return true;
    }

    /** Takes a project out of the queue. {@code nth}: which of its levels that wait there, 0 for the first. False when it is not there. */
    public boolean remove(ResearchNode node, int nth, ResearchSet mask, int age) {
        int at = place(waiting, node, nth);
        if (at < 0) {
            return false;
        }
        waiting.remove(at);
        settle(mask, age);
        return true;
    }

    /** One place sooner or later. False when that would put it before a project it needs. */
    public boolean move(ResearchNode node, int nth, boolean up, ResearchSet mask) {
        List<ResearchNode> moved = ResearchQueue.moved(waiting, place(waiting, node, nth), up, mask, target);
        if (moved == null) {
            return false;
        }
        waiting.clear();
        waiting.addAll(moved);
        return true;
    }

    /** Where a project is in a queue for the nth time, counted from 0. -1 when it is not. */
    public static int place(List<ResearchNode> waiting, ResearchNode node, int nth) {
        for (int at = 0, seen = 0; at < waiting.size(); at++) {
            if (waiting.get(at) == node && seen++ == nth) {
                return at;
            }
        }
        return -1;
    }

    /** The player got so many levels of that project: they are done with, here too. The next level only starts when it waits. */
    void gained(ResearchNode node, int levels) {
        for (int i = 0; i < levels; i++) {
            if (node == target) {
                target = null;
            } else {
                waiting.remove(node);
            }
        }
    }

    /** Adds levels of projects at the end, none that is done or here already: the queue of a lab from before all labs shared one. */
    public void merge(Collection<ResearchNode.Level> old, ResearchSet mask, int age) {
        for (ResearchNode.Level saved : old) {
            join(saved, mask);
        }
        settle(mask, age);
    }

    /** Puts a level last, if the player will not have it already by then. A project of one level that is done goes out in {@link #settle}. */
    private boolean join(ResearchNode.Level saved, ResearchSet mask) {
        boolean joins = saved.node().levels() == 1 ? !has(saved.node()) : ResearchQueue.coming(mask, target, waiting).level(saved.node()) < saved.level();
        if (joins) {
            waiting.add(saved.node());
        }
        return joins;
    }

    /** Lets go of what is done or out of reach, and starts the next project when none is running. True when that changed anything. */
    public boolean settle(ResearchSet mask, int age) {
        boolean changed = waiting.removeIf(node -> node.done(mask));
        ResearchNode late = null;
        if (target != null && !target.available(mask, age)) {
            // Chosen before there were ages: it waits first in the queue, and one that can start goes before it.
            late = target.available(mask) ? target : null;
            if (late == null) {
                target = null;
                changed = true;
            } else if (ResearchQueue.next(waiting, mask, age) != null) {
                waiting.addFirst(late);
                target = null;
                changed = true;
            }
        }
        List<ResearchNode> keep = ResearchQueue.kept(waiting, mask, target);
        changed |= keep.size() != waiting.size();
        waiting.clear();
        waiting.addAll(keep);
        if (target != null) {
            return changed;
        }
        target = ResearchQueue.next(waiting, mask, age);
        waiting.remove(target);
        return changed || target != null;
    }

    /** For loading, by the names they were saved under, for a player with {@code mask}. One this version does not know is kept with its place in the queue. */
    void restore(String now, Collection<String> after, ResearchSet mask) {
        ResearchNode.Level first = ResearchNode.byName(now);
        target = first == null || mask.level(first.node()) >= first.level() ? null : first.node();
        waiting.clear();
        unknown.clear();
        int place = 0;
        if (first == null && !now.isEmpty() && ResearchNode.retired(now).isEmpty()) {
            unknown.add(new Unknown(now, place++));
        }
        for (String id : after) {
            ResearchNode.Level saved = ResearchNode.byName(id);
            if (saved == null && ResearchNode.retired(id).isEmpty()) {
                unknown.add(new Unknown(id, place++));
            } else if (saved != null && join(saved, mask)) {
                place++;
            }
        }
    }

    /**
     * For loading: {@code later} needs {@code first} now and did not when it was chosen. So {@code first} goes in just
     * before it, and what is in hand waits for that. Nothing happens when {@code later} is not here.
     */
    void putBefore(ResearchNode first, ResearchNode later) {
        if (target == later) {
            waiting.remove(first);
            waiting.addFirst(later);
            target = first;
        } else if (waiting.contains(later) && !has(first)) {
            waiting.add(waiting.indexOf(later), first);
        }
    }

    /** For saving: the name of the level the labs are on, or null. {@code mask}: what the player has. */
    String savedTarget(ResearchSet mask) {
        return target == null ? null : target.stepId(target.next(mask));
    }

    /** For saving: the names of what waits, with the unknown ones where they were. */
    List<String> saved(ResearchSet mask) {
        List<String> ids = new ArrayList<>();
        ResearchSet coming = ResearchQueue.coming(mask, target, List.of());
        for (ResearchNode node : waiting) {
            ids.add(node.stepId(node.next(coming)));
            coming = ResearchQueue.coming(coming, node, List.of());
        }
        unknown.forEach(project -> ids.add(Math.min(project.place(), ids.size()), project.id()));
        return ids;
    }

    void forgetUnknown() {
        unknown.clear();
    }

    /** A project of a newer version, and its place in the queue. */
    private record Unknown(String id, int place) {
    }
}
