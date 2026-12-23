package com.wrights.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Cuts a wright's body into the three pieces the assembler puts it on in: the hood, and a side panel with two booms on
 * each side. The body of every tier has the same quads in the same order (art/tools/upgrade_kit.py cuts the kits alike).
 */
final class WrightSkin {
    static final String HOOD = "hood";
    static final String LEFT = "left";
    static final String RIGHT = "right";

    private static final String BODY = "Chassis";
    private static final String OPTICS = "Optics";
    /** Quads before this one are the booms and what sits on them. */
    private static final int BOOMS = 180;
    private static final int MIDDLE = 8;

    private WrightSkin() {
    }

    /** The body as a mesh with one bone for each piece. */
    static JsonObject cut(JsonObject body) {
        JsonArray hood = new JsonArray();
        JsonArray left = new JsonArray();
        JsonArray right = new JsonArray();
        for (JsonElement element : body.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            JsonArray quads = bone.getAsJsonArray("quads");
            for (int i = 0; i < quads.size(); i++) {
                JsonArray quad = quads.get(i).getAsJsonArray();
                switch (piece(bone.get("name").getAsString(), i, middle(quad, 5), middle(quad, 6))) {
                    case HOOD -> hood.add(quad);
                    case LEFT -> left.add(quad);
                    default -> right.add(quad);
                }
            }
        }
        JsonArray bones = new JsonArray();
        bones.add(bone(HOOD, hood));
        bones.add(bone(LEFT, left));
        bones.add(bone(RIGHT, right));
        JsonObject out = new JsonObject();
        out.add("textures", body.get("textures"));
        out.add("bones", bones);
        out.add("animations", new JsonObject());
        return out;
    }

    private static float middle(JsonArray quad, int first) {
        float sum = 0.0F;
        for (int corner = 0; corner < 4; corner++) {
            sum += quad.get(first + corner * 5).getAsFloat();
        }
        return sum / 4.0F;
    }

    /** The piece that quad {@code i} of a bone, with its middle at x, y, belongs to. */
    static String piece(String bone, int i, float x, float y) {
        if (bone.equals(OPTICS)) {
            return HOOD;
        }
        if (!bone.equals(BODY)) {
            throw new IllegalArgumentException("A wright's body has a new bone: " + bone);
        }
        String side = x < MIDDLE ? LEFT : RIGHT;
        if (i < BOOMS) {
            return side;
        }
        if (i >= 195 && i <= 197) {
            return LEFT;
        }
        boolean top = i >= 209 || y > 7.45F || i == 182 || i == 183 || i == 187 || i == 188 || i == 207 || i == 208;
        return top ? HOOD : side;
    }

    private static JsonObject bone(String name, JsonArray quads) {
        JsonObject bone = new JsonObject();
        bone.addProperty("name", name);
        bone.addProperty("parent", -1);
        bone.add("pivot", numbers(8, 7, 8));
        bone.add("rotation", numbers(0, 0, 0));
        bone.add("quads", quads);
        return bone;
    }

    private static JsonArray numbers(int... values) {
        JsonArray out = new JsonArray();
        for (int value : values) {
            out.add(value);
        }
        return out;
    }
}
