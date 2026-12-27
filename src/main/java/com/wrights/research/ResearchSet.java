package com.wrights.research;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * Some of the research projects, such as those a player has finished, each with the level it has. It never changes; {@link #with}
 * and {@link #without} give a new one. There is no limit to how many projects there can be. A project has one number for each of
 * its levels, and those up to the one it has are set. The numbers are only places in {@link ResearchNode} while the game runs: worlds and other computers are told the names.
 */
public final class ResearchSet {
    public static final ResearchSet EMPTY = new ResearchSet(new BitSet());
    /** Levels per number where they travel as shorts. */
    private static final int PART = 15;

    private final BitSet bits;

    private ResearchSet(BitSet bits) {
        this.bits = bits;
    }

    public static ResearchSet of(ResearchNode... nodes) {
        BitSet bits = new BitSet();
        for (ResearchNode node : nodes) {
            bits.set(node.place(), node.place() + node.levels());
        }
        return new ResearchSet(bits);
    }

    /** Every project there is, with all levels. */
    public static ResearchSet all() {
        return of(ResearchNode.values());
    }

    /** The projects with those names, which {@link #ids} gave. One this version does not know is left out. */
    public static ResearchSet ofIds(Collection<String> ids) {
        BitSet bits = new BitSet();
        for (String id : ids) {
            ResearchNode.Level saved = ResearchNode.byName(id);
            if (saved != null) {
                bits.set(saved.node().place(), saved.node().place() + saved.level());
            }
        }
        return new ResearchSet(bits);
    }

    /** The names of their levels, in tree order. */
    public List<String> ids() {
        List<String> ids = new ArrayList<>();
        for (ResearchNode node : ResearchNode.values()) {
            int has = level(node);
            for (int level = 1; level <= has; level++) {
                ids.add(node.stepId(level));
            }
        }
        return ids;
    }

    /** Whether it has the project with all its levels. */
    public boolean has(ResearchNode node) {
        return node != null && level(node) >= node.levels();
    }

    /** The level it has of a project, 0 for none. */
    public int level(ResearchNode node) {
        return Math.max(0, bits.previousSetBit(node.place() + node.levels() - 1) - node.place() + 1);
    }

    /** The same with all levels of that project. */
    public ResearchSet with(ResearchNode node) {
        return with(node, node.levels());
    }

    /** The same with that project at that level, whatever it was at. */
    public ResearchSet with(ResearchNode node, int level) {
        BitSet other = (BitSet) bits.clone();
        other.clear(node.place(), node.place() + node.levels());
        other.set(node.place(), node.place() + Math.clamp(level, 0, node.levels()));
        return new ResearchSet(other);
    }

    public ResearchSet without(ResearchNode node) {
        return with(node, 0);
    }

    boolean has(int index) {
        return bits.get(index);
    }

    ResearchSet with(int index) {
        BitSet more = (BitSet) bits.clone();
        more.set(index);
        return new ResearchSet(more);
    }

    ResearchSet without(int index) {
        BitSet less = (BitSet) bits.clone();
        less.clear(index);
        return new ResearchSet(less);
    }

    /** How many levels it has, of all projects together. */
    public int size() {
        return bits.cardinality();
    }

    public boolean isEmpty() {
        return bits.isEmpty();
    }

    /** Whether it has a project, or a level of one, that {@code other} has not. */
    public boolean addsTo(ResearchSet other) {
        BitSet more = (BitSet) bits.clone();
        more.andNot(other.bits);
        return !more.isEmpty();
    }

    /** How many numbers that many levels travel in. */
    public static int parts(int levels) {
        return (levels + PART - 1) / PART;
    }

    /** One of those numbers. It fits in a short. */
    public int part(int index) {
        int part = 0;
        for (int i = 0; i < PART; i++) {
            part |= bits.get(index * PART + i) ? 1 << i : 0;
        }
        return part;
    }

    /** The set those numbers were made from. */
    public static ResearchSet ofParts(int count, IntUnaryOperator part) {
        BitSet bits = new BitSet();
        for (int index = 0; index < count; index++) {
            int value = part.applyAsInt(index);
            for (int i = 0; i < PART; i++) {
                if ((value & 1 << i) != 0) {
                    bits.set(index * PART + i);
                }
            }
        }
        return new ResearchSet(bits);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ResearchSet set && set.bits.equals(bits);
    }

    @Override
    public int hashCode() {
        return bits.hashCode();
    }

    @Override
    public String toString() {
        return bits.toString();
    }
}
