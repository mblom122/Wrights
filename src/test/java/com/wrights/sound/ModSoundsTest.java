package com.wrights.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

class ModSoundsTest {
    /** The names ModSounds registers, read from its compiled code: the registry itself needs a running game. */
    private static TreeSet<String> registered() throws Exception {
        TreeSet<String> names = new TreeSet<>();
        try (var in = ModSounds.class.getResourceAsStream("ModSounds.class")) {
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
                    return !method.equals("<clinit>") ? null : new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitLdcInsn(Object value) {
                            if (value instanceof String name && !name.equals("wrights")) {
                                names.add(name);
                            }
                        }
                    };
                }
            }, 0);
        }
        return names;
    }

    private static JsonObject json(String file) throws Exception {
        try (var in = new InputStreamReader(ModSoundsTest.class.getResourceAsStream("/assets/wrights/" + file), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    @Test
    void everyEventIsRegisteredAndNoOther() throws Exception {
        assertEquals(new TreeSet<>(json("sounds.json").keySet()), registered());
    }

    @Test
    void everySoundFileExists() throws Exception {
        for (var event : json("sounds.json").entrySet()) {
            var sounds = event.getValue().getAsJsonObject().getAsJsonArray("sounds");
            assertTrue(!sounds.isEmpty(), event.getKey());
            for (JsonElement sound : sounds) {
                String name = sound.isJsonObject() ? sound.getAsJsonObject().get("name").getAsString() : sound.getAsString();
                assertTrue(name.startsWith("wrights:"), name);
                assertNotNull(getClass().getResource("/assets/wrights/sounds/" + name.substring("wrights:".length()) + ".ogg"), name);
            }
        }
    }

    @Test
    void everySubtitleHasALine() throws Exception {
        JsonObject lang = json("lang/en_us.json");
        for (var event : json("sounds.json").entrySet()) {
            JsonElement subtitle = event.getValue().getAsJsonObject().get("subtitle");
            assertTrue(subtitle == null || lang.has(subtitle.getAsString()), event.getKey());
        }
    }
}
