package com.wrights.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class DroneAssetsTest {
    private static JsonObject read(String name) throws IOException {
        try (var stream = DroneAssetsTest.class.getResourceAsStream("/assets/wrights/drone/" + name + ".json")) {
            assertNotNull(stream, name);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @TestFactory
    Stream<DynamicTest> packagedMeshes() {
        return DroneMeshes.names().stream().map(name -> DynamicTest.dynamicTest(name, () -> {
            JsonObject json = read(name);
            DroneMesh mesh = DroneMesh.parse(json);
            assertNotNull(mesh.bounds(mesh.pose()));
            for (var element : json.getAsJsonArray("textures")) {
                var texture = element.getAsJsonObject();
                String file = texture.get("name").getAsString();
                String image = "/assets/wrights/textures/" + (file.contains("/") ? "" : "drone/") + file + ".png";
                int frames = texture.get("frames").getAsInt();
                try (var stream = getClass().getResourceAsStream(image)) {
                    assertNotNull(stream, image);
                    var bitmap = ImageIO.read(stream);
                    assertNotNull(bitmap, image);
                    assertTrue(frames > 0 && bitmap.getHeight() % frames == 0, image);
                }
            }
            for (String animation : json.getAsJsonObject("animations").keySet()) {
                double length = mesh.animationLength(animation);
                for (double time : new double[] {0, length / 2, length, length * 1.5}) {
                    var pose = mesh.pose();
                    mesh.animate(pose, animation, time, 1);
                    float[] bounds = mesh.bounds(pose);
                    assertNotNull(bounds, animation);
                    for (float value : bounds) {
                        assertTrue(Float.isFinite(value), animation);
                    }
                }
            }
            if (name.equals("apex_fabricator")) {
                assertTrue(mesh.bone("beam") >= 0);
            }
            if (name.equals("apex_rotor")) {
                assertTrue(mesh.bone("blades") >= 0);
            }
        }));
    }

    @Test
    void basicAssemblerHasItsArmAndStaysInsideTheBlock() throws IOException {
        DroneMesh mesh = DroneMesh.parse(read(DroneMeshes.ASSEMBLER_BASIC));
        for (String bone : new String[] {"arm", "arm_upper", "arm_fore", "arm_hand", "crank", "lamp", "lamp_lit", "lamp_unlit"}) {
            assertTrue(mesh.bone(BasicAssemblerRenderer.BONE + bone) >= 0, bone);
        }
        assertEquals(-1, mesh.bone(BasicAssemblerRenderer.BONE + "drone"), "The stand-in wright was exported");
        assertTrue(mesh.hasAnimation("work"));
        float[] box = mesh.bounds(mesh.pose());
        assertTrue(box[0] >= -0.7F && box[2] >= -0.7F && box[3] <= 16.7F && box[5] <= 16.7F, java.util.Arrays.toString(box));
    }

    @Test
    void parentsMayFollowTheirChildrenButCannotFormCycles() throws IOException {
        JsonObject json = read("apex_rotor");
        var bones = json.getAsJsonArray("bones");
        bones.get(0).getAsJsonObject().addProperty("parent", 1);
        bones.get(1).getAsJsonObject().addProperty("parent", -1);
        var mesh = DroneMesh.parse(json);
        assertNotNull(mesh.bounds(mesh.pose()));

        bones.get(1).getAsJsonObject().addProperty("parent", 0);
        assertThrows(IllegalArgumentException.class, () -> DroneMesh.parse(json));
    }

    @Test
    void brokenReferencesFailDuringReloadBeforeRendering() throws IOException {
        JsonObject json = read("apex_rotor");
        var bone = json.getAsJsonArray("bones").get(0).getAsJsonObject();
        bone.addProperty("parent", 0);
        assertThrows(IllegalArgumentException.class, () -> DroneMesh.parse(json));
        bone.addProperty("parent", -1);

        var channel = json.getAsJsonObject("animations").getAsJsonObject("spin")
                .getAsJsonArray("channels").get(0).getAsJsonObject();
        channel.addProperty("bone", -1);
        assertThrows(IllegalArgumentException.class, () -> DroneMesh.parse(json));
        channel.addProperty("bone", 0);
        channel.getAsJsonArray("keys").asList().clear();
        assertThrows(IllegalArgumentException.class, () -> DroneMesh.parse(json));
    }
}
