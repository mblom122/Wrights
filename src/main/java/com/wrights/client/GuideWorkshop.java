package com.wrights.client;

import java.util.Map;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.wrights.drone.Loadout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Renders into the menu's clipped viewport. Nothing is placed in the player's level. */
final class GuideWorkshop {
    private static final int LIGHT = LightTexture.FULL_BRIGHT;
    private static final int OVERLAY = OverlayTexture.NO_OVERLAY;
    private static final String WHEAT = "minecraft:wheat", CARROT = "minecraft:carrot";
    private final GuideScene scene;
    private final GuideOrbit camera;
    private final GuideRun run;
    private final Map<String, ItemStack> models;
    private final Minecraft client = Minecraft.getInstance();
    private final PoseStack pose;
    private final MultiBufferSource.BufferSource output;

    GuideWorkshop(GuideScene scene, GuideOrbit camera, GuideRun run, PoseStack pose, Map<String, ItemStack> cache) {
        this.scene = scene;
        this.camera = camera;
        this.run = run;
        this.pose = pose;
        this.output = client.renderBuffers().bufferSource();
        this.models = cache;
    }

    private ItemStack model(String id) {
        return models.computeIfAbsent(id, GuideScene::model);
    }

    void render(int active) {
        Lighting.setupForFlatItems();
        pose.pushPose();
        try {
            pose.translate(GuideOrbit.CX, GuideOrbit.CY, 220);
            float s = camera.scale();
            pose.scale(s, -s, s);
            pose.mulPose(Axis.XP.rotationDegrees(camera.pitch));
            pose.mulPose(Axis.YP.rotationDegrees(camera.yaw));
            pose.translate(0, -1, 0);
            if (GuideForms.stairs(scene.id())) {
                stairs();
                return;
            }
            // One plinth with short colored strips marking the three work stations.
            box(Blocks.DEEPSLATE_TILES.defaultBlockState(), 0, -0.31F, 0, 9, 0.32F, 3);
            for (int x = -4; x <= 4; x++) {
                for (int z = -1; z <= 1; z++) {
                    var tile = Math.abs(x) == 4 ? Blocks.POLISHED_DEEPSLATE : Blocks.SMOOTH_STONE;
                    box(tile.defaultBlockState(), x, -0.075F, z, 1, 0.15F, 1);
                }
            }
            for (int i = 0; i < 3; i++) {
                int x = 3 * (i - 1);
                var color = i == active ? Blocks.SEA_LANTERN : Blocks.CYAN_TERRACOTTA;
                box(color.defaultBlockState(), x, 0.015F, 0, 1.38F, 0.035F, 1.38F);
                box(color.defaultBlockState(), x, -0.21F, 1.51F, 1.4F, 0.13F, 0.04F);
            }
            if (scene.id().equals("crystal") || scene.id().equals("item_resonance_crystal")) {
                if (run.time() < 120) {
                    station("coal_generator", -3);
                    for (int i = -2; i <= 0; i++) item("energy_cable", i, 0.4F, 0, 0.95F);
                    item("crystal_grower", 0, 1.46F, 0, 1.35F);
                } else {
                    station("crystal_generator", -3);
                    station("wrightport", 3);
                    for (int i = -2; i <= 2; i++) item("energy_cable", i, 0.5F, 0, 0.95F);
                    box(Blocks.SEA_LANTERN.defaultBlockState(), -2.35F+4.7F*progress(300,360), 0.53F, 0, 0.28F, 0.42F, 0.42F);
                }
                return;
            }
            if (scene.id().equals("start")) {
                item("wrightport", 0, 0.84F + 1-progress(10,65), 0, 1.55F);
                return;
            }
            if (scene.id().equals("parts")) {
                String[] pieces = {"chassis_mk1", "core_mk1", "rotor_mk1", "fabricator_mk1"};
                for (int i=0; i<4; i++) badge(pieces[i], -3 + i*2, 1.08F, 1.25F);
                return;
            }
            if (scene.id().equals("research") || scene.motion() == GuideScene.Motion.LAB) {
                labPlacement();
                return;
            }
            if (scene.id().equals("shape") || scene.id().equals("dome") || scene.motion() == GuideScene.Motion.FORM) {
                shapePreview();
                return;
            }
            if (scene.id().equals("build")) {
                wall();
                return;
            }
            if (scene.motion() != GuideScene.Motion.ORIGINAL) {
                demonstrate();
                return;
            }
            switch (scene.id()) {
                case "harvest" -> harvest();
                case "beam" -> beam();
                case "survey" -> survey();
                case "order" -> order();
                case "tunnel" -> tunnel();
                case "dome" -> dome();
                case "chests" -> sorting();
                case "smelt" -> furnace();
                case "energy", "solar" -> power();
                case "crystal" -> crystal();
                case "request" -> request();
                case "parts", "start", "hangar" -> assembly();
                case "silk", "mining", "modules" -> quarry();
                case "place", "new", "build", "mirror", "shape", "exchange", "jobs", "work",
                        "library", "link", "supply" -> construction();
                default -> stations();
            }
        } finally {
            try {
                output.endBatch();
            } finally {
                pose.popPose();
                Lighting.setupFor3DItems();
            }
        }
    }

    private void box(BlockState state, float x, float y, float z, float w, float h, float depth) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(w, h, depth);
        pose.translate(-0.5, -0.5, -0.5);
        client.getBlockRenderer().renderSingleBlock(state, pose, output, LIGHT, OVERLAY,
                net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
        pose.popPose();
    }

    private void item(String name, float x, float y, float z, float size) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(size, size, size);
        if (name.equals("wright")) {
            pose.translate(-0.5, -0.5, -0.5);
            int tier = scene.tier();
            if (scene.motion() == GuideScene.Motion.PART && run.time() < 240) tier = Math.max(1, tier - 1);
            WrightModel.render(pose, output, tier == 1 ? Loadout.SCOUT : new Loadout(tier, tier, tier, tier),
                    new WrightModel.State(run.time() / 20.0, run.time() * 38F, 0, ItemStack.EMPTY, client.level, 0), LIGHT);
        } else {
            client.getItemRenderer().renderStatic(model(name), ItemDisplayContext.NONE, LIGHT, OVERLAY, pose, output, client.level, 0);
        }
        pose.popPose();
    }

    private void station(String name, float x) {
        if (name.equals("wright")) item(name, x, 1.25F, 0, 1.2F);
        else item(name, x, 0.56F, 0, 1.05F);
    }

    private void badge(String name, float x, float y, float size) {
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-camera.yaw));
        pose.mulPose(Axis.XP.rotationDegrees(-camera.pitch));
        item(name, 0, 0, 0, size);
        pose.popPose();
    }

    private float progress(int begin, int end) {
        return Math.clamp((run.time() - begin) / (float) (end - begin), 0F, 1F);
    }

    private void flight(float from, float to, float fraction, String cargo) {
        float t = fraction * fraction * (3 - 2 * fraction);
        float x = from + (to - from) * t;
        float y = 1.86F + 0.58F * (float) Math.sin(t * Math.PI);
        item("wright", x, y, 0, 1.08F);
        if (cargo != null) badge(cargo, x, y - 0.55F, 0.56F);
    }

    private void harvest() {
        station(scene.first(), -3);
        station(scene.last(), 3);
        box(Blocks.BUDDING_AMETHYST.defaultBlockState(), 0, 0.59F, 0, 1.12F, 1.12F, 1.12F);
        int t = run.time();
        if (t < 258 || t >= 332) {
            var bud = t < 113 || t >= 332 ? Blocks.SMALL_AMETHYST_BUD
                    : t < 156 ? Blocks.MEDIUM_AMETHYST_BUD : t < 202 ? Blocks.LARGE_AMETHYST_BUD : Blocks.AMETHYST_CLUSTER;
            box(bud.defaultBlockState(), 0, 1.71F, 0, 1.12F, 1.12F, 1.12F);
        }
        if (t < 258) item("wright", 3 * (1 - progress(208, 258)), 2.29F, 0, 1);
        else if (t < 330) flight(0, 3, progress(258, 330), scene.cargo());
        else badge(scene.cargo(), 3, 1.55F, 0.76F);
    }

    private void beam() {
        station(scene.first(), -3);
        station(scene.last(), 3);
        if (run.time() < 30) return;
        item("beam_link", -2.22F, 0.73F, 0, 0.73F);
        if (run.time() < 130) return;
        item("beam_link", 2.22F, 0.73F, 0, 0.73F);
        if (run.time() < 240 || !run.connected()) return;
        box(Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState(), 0, 0.73F, 0, 4.44F, 0.09F, 0.09F);
        for (int i = 0; i < 3; i++) {
            float x = -2.16F + ((run.local() + i * 20) % 60) * 0.072F;
            box(Blocks.SEA_LANTERN.defaultBlockState(), x, 0.73F, 0, 0.21F, 0.17F, 0.17F);
        }
    }

    private void survey() {
        station("wrightport", -3);
        badge("survey_module", -3, 1.97F, 0.66F);
        station("minecraft:map", 3);
        float scan = progress(120, 240);
        float x = -1.65F + scan * 3.3F;
        for (int i = 0; i < 5; i++) {
            float at = (i - 2) * 0.79F;
            for (int j = -1; j <= 1; j++) {
                boolean found = x >= at && ((i == 1 && j == 1) || (i == 3 && j == -1) || (i == 4 && j == 0));
                var block = found ? (i == 1 ? Blocks.GOLD_ORE : Blocks.COPPER_ORE) : Blocks.STONE;
                float h = found ? 0.9F : 0.42F;
                box(block.defaultBlockState(), at, h / 2, j * 0.79F, 0.78F, h, 0.78F);
            }
        }
        if (run.step() == 1) {
            box(Blocks.SEA_LANTERN.defaultBlockState(), x, 1.16F, 0, 0.075F, 1.4F, 0.075F);
            box(Blocks.CYAN_CONCRETE.defaultBlockState(), x, 0.46F, 0, 0.08F, 0.08F, 2.4F);
        }
        item("wright", x, 2.08F, 0, 1.13F);
        if (run.step() == 2) badge("minecraft:raw_gold", 3, 1.48F, 0.66F);
    }

    private void order() {
        station(scene.middle(), 0);
        station(scene.last(), 3);
        int mined = (run.local() + 6) / 30;
        for (int i = 0; i < 4; i++) {
            if (run.step() < 2 || i >= mined) item(scene.first(), -3.36F + i % 2 * 0.74F, 0.42F + i / 2 * 0.74F, 0, 0.73F);
        }
        for (int i = 0; i < run.iron(); i++) {
            item(scene.cargo(), 2.53F + i % 3 * 0.46F, 0.28F + i / 3 * 0.4F, 1, 0.5F);
        }
        if (run.step() == 2 && !run.blocked() && run.time() < GuideRun.END) {
            int t = run.local() % 30;
            if (t < 24) flight(-3, 3, t / 24F, scene.cargo());
            else flight(3, -3, (t - 24) / 6F, null);
        }
    }

    private void tunnel() {
        station(scene.first(), -3);
        station(scene.last(), 3);
        // A cutaway side lets the player see the floor and the two-block headroom.
        for (int i = 0; i < 6; i++) {
            float x = -1.65F + i * 0.66F;
            for (int y = 0; y < 3; y++) {
                item("minecraft:deepslate_tiles", x, 0.33F + y * 0.66F, -0.66F, 0.66F);
                if (y == 2 || i * 2 + 1 - y >= run.blocks()) {
                    item("minecraft:stone", x, 0.33F + y * 0.66F, 0, 0.66F);
                }
            }
        }
        // A dark back wall makes cleared cells visible even from the front.
        // The rails mark the floor of the cutaway and stay in place throughout the dig.
        for (int side : new int[]{-1, 1}) {
            box(Blocks.SPRUCE_PLANKS.defaultBlockState(), 0, 0.06F, side * 0.29F, 3.96F, 0.12F, 0.1F);
        }
        float at = -1.95F + run.blocks() * 0.33F;
        item("wright", at, 0.85F, 0.68F, 0.83F);
        if (run.blocks() > 0) {
            float t = (run.local() % 36) / 36F;
            if (run.blocks() < 12) badge(scene.cargo(), at + (3 - at) * t, 2.27F, 0.48F);
            else badge(scene.cargo(), 3, 1.5F, 0.6F);
        }
    }

    private void dome() {
        station(scene.first(), -3);
        station("storage_chest", 3);
        float size = 0.45F;
        for (int i = 0; i < GuideRun.DOME.size(); i++) {
            var cell = GuideRun.DOME.get(i);
            float x = cell.x() * size, y = (cell.y() + 0.5F) * size, z = cell.z() * size;
            if (i < run.domeBlocks()) {
                item(scene.last(), x, y, z, size);
            } else if (run.step() == 1 && cell.y() == 0) {
                box(Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState(), x, 0.05F, z, size, 0.1F, size);
            } else if (i == run.domeBlocks() && run.step() == 2 && !run.blocked()) {
                item("wright", x, y + 0.78F, z, 0.92F);
            }
        }
    }

    private void stairs() {
        boolean up = !scene.id().equals("stairsdown");
        var material = scene.id().equals("modes") ? Blocks.BRICKS : Blocks.OAK_PLANKS;
        var ghost = Blocks.CYAN_STAINED_GLASS.defaultBlockState();
        var path = GuideForms.cells(scene);
        int placed = GuideForms.changed(scene, run.time());
        float size = 0.61F;
        // The two landings already exist. Only the twelve blocks between them belong to the job.
        for (int side = -1; side <= 1; side += 2) {
            float level = (side > 0) == up ? 4 : 0;
            for (int z = -1; z <= 1; z++) {
                for (int dx = 0; dx < 2; dx++) {
                    var floor = dx == 1 ? Blocks.POLISHED_DEEPSLATE : Blocks.SMOOTH_STONE;
                    box(floor.defaultBlockState(), side*(2.5F+dx)*size, (level-0.5F)*size, z*size, size, size, size);
                }
            }
        }
        for (int i = 0; i < path.size(); i++) {
            var cell = path.get(i);
            float x = (cell.x()-2.5F)*size, y = (cell.y()+0.5F)*size, z = cell.z()*size;
            box(i < placed ? material.defaultBlockState() : ghost, x, y, z, size, size, size);
            if (i == placed) item("wright", x, y+0.62F, z, 0.75F);
        }
    }

    private void sorting() {
        station(scene.first(), -3);
        station(scene.middle(), 0);
        station(scene.last(), 3);
        for (int i = 0; i < 3; i++) {
            int n = run.stock(i);
            for (int j = 0; j < n; j++) {
                String crop = i == 0 || i == 1 && j >= 6 ? WHEAT : CARROT;
                item(crop, (i - 1) * 3 + (j % 3 - 1) * 0.38F, 0.26F + j / 3 * 0.32F, 1, 0.42F);
            }
        }
        if (!run.connected()) {
            for (int x : new int[]{-3, 3}) badge("minecraft:barrier", x, 1.54F, 0.63F);
        }
        if (run.step() == 0) {
            float t = progress(0, 90);
            badge(WHEAT, -0.35F, 2.3F - t, 0.68F);
            badge(CARROT, 0.35F, 2.3F - t, 0.68F);
        } else {
            if (run.blocked() || run.waiting()) return;
            int t = run.local() % 20;
            int side = run.step() == 1 ? -3 : 3;
            if (t < 16) flight(0, side, t / 16F, t == 0 ? null : side < 0 ? WHEAT : CARROT);
            else flight(side, 0, (t - 16) / 4F, null);
        }
    }

    private void furnace() {
        station(scene.first(), -3);
        station(scene.last(), 3);
        box(Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.SOUTH)
                .setValue(FurnaceBlock.LIT, run.lit()), 0, 0.57F, 0, 1.08F, 1.08F, 1.08F);
        int t = run.time();
        if (t < 90) flight(-3, 0, progress(15, 90), "minecraft:raw_iron");
        if (t >= 90 && t < 155 && run.connected()) flight(-3, 0, progress(104, 155), "minecraft:coal");
        if (run.oreLoaded()) badge("minecraft:raw_iron", 0, 1.49F, 0.58F);
        if (run.ingotReady()) badge(scene.cargo(), 0, 1.49F, 0.58F);
        if (t >= 265 && t < 341) flight(0, 3, progress(265, 341), scene.cargo());
        if (t >= 341) badge(scene.cargo(), 3, 1.38F, 0.74F);
        if (run.lit()) box(Blocks.ORANGE_CONCRETE.defaultBlockState(), 0, 0.18F, 0.57F, 0.5F, 0.07F, 0.05F);
    }

    private void power() {
        station(scene.first(), -3);
        station(scene.last(), 3);
        if (!scene.first().endsWith("solar_panel")) {
            if (run.time() < 50) badge(scene.cargo(), -3, 2.1F, 0.62F);
        }
        else box(Blocks.GLOWSTONE.defaultBlockState(), -3, 2.12F, 0, 0.55F, 0.55F, 0.55F);
        int cables = (int) (5 * progress(120, 208));
        for (int i = 0; i < cables; i++) {
            if (i == 2 && !run.connected()) continue;
            box(Blocks.GRAY_CONCRETE.defaultBlockState(), i - 2, 0.51F, 0, 1, 0.32F, 0.32F);
            item(scene.middle(), i - 2, 0.51F, 0, 0.86F);
        }
        if (cables == 5 && run.connected()) {
            float x = -2.38F + (run.time() - 208) % 36 / 36F * 4.76F;
            box(Blocks.SEA_LANTERN.defaultBlockState(), x, 0.51F, 0, 0.21F, 0.42F, 0.42F);
        }
        for (int i = 0; i < run.charge() / 10; i++) {
            box(Blocks.LIME_CONCRETE.defaultBlockState(), 2.55F + 0.1F * i, 0.14F, 0.91F, 0.08F, 0.22F, 0.16F);
        }
    }

    private void crystal() {
        station("storage_chest", -3);
        station(scene.middle(), 0);
        station(scene.last(), 3);
        if (run.time() < 120) flight(-3, 0, progress(15, 98), scene.first());
        else if (run.time() < 163) flight(-3, 0, progress(120, 163), "swarm_thread");
        else if (run.time() < 252) badge(scene.cargo(), 0, 1.6F, 0.15F + progress(163, 230) * 0.82F);
        else if (run.time() < 317) flight(0, 3, progress(252, 317), scene.cargo());
        else badge(scene.cargo(), 3, 1.58F, 0.77F);
        for (int i = 0; i < 4 * progress(163, 230); i++) {
            box(Blocks.AMETHYST_BLOCK.defaultBlockState(), -0.45F + i * 0.3F, 0.12F, 0.94F, 0.2F, 0.2F, 0.2F);
        }
    }

    private void request() {
        station(scene.first(), -3);
        station(scene.last(), 3);
        if (run.step() == 1 && run.local() < 104) {
            flight(-3, 3, (run.local() % 26) / 26F, scene.cargo());
        } else if (run.step() == 2 && !run.blocked() && run.time() < 326) {
            flight(-3, 3, progress(242, 326), scene.cargo());
        }
        for (int i = 0; i < run.torches() / 4; i++) item(scene.cargo(), 2.55F + i * 0.3F, 0.29F, 1, 0.45F);
    }

    private void assembly() {
        boolean upgrade = scene.id().equals("hangar");
        station(upgrade ? "wrightport" : scene.first(), -3);
        station(upgrade ? "advanced_assembler" : "basic_assembler", 0);
        String[] pieces = {"chassis_mk1", "rotor_mk1", "core_mk1", "fabricator_mk1"};
        for (int i = 0; i < pieces.length; i++) {
            float f = progress(88 + i * 31, 125 + i * 31);
            if (f < 1) item(pieces[i], (-3.6F + i * 0.43F) * (1 - f), 1.45F + 0.65F * (float)Math.sin(Math.PI * f), 0.65F, 0.59F);
        }
        if (run.time() >= 220) flight(0, scene.id().equals("start") ? -3 : 3, progress(235, 320), null);
        if (!scene.id().equals("start")) station("wrightport", 3);
    }

    private void quarry() {
        station(scene.first(), -3);
        station("storage_chest", 3);
        int dug = run.blocks();
        for (int i = 0; i < 12 - dug; i++) {
            item(scene.id().equals("modules") ? scene.last() : scene.middle(), i % 3 - 1, 0.46F + i / 6 * 0.9F, i / 3 % 2 - 0.5F, 0.9F);
        }
        if (run.step() == 2 && !run.blocked() && dug < 12) {
            float t = Math.min(1, run.local() % 36 / 30F);
            float h = 2.44F - Math.min(dug, 6) * 0.09F;
            item("wright", t * 3, h, 0, 1.05F);
            badge(scene.cargo(), t * 3, h - 0.47F, 0.5F);
        }
        if (dug > 0) badge(scene.cargo(), 3, 1.5F, 0.72F);
        if (scene.id().startsWith("item_fortune_") && dug >= 6) {
            for (int i = 1; i < scene.tier(); i++) badge(scene.cargo(), 2.45F+i*0.34F, 2.15F, 0.42F);
        }
    }

    private void construction() {
        String id = scene.id();
        boolean copy = id.equals("new") || id.equals("mirror");
        boolean bridge = id.equals("place");
        if (!copy) station(scene.first(), -3);
        if (!bridge) station(scene.middle(), 0);
        int n = run.blocks();
        for (int i = 0; i < 12; i++) {
            float x = 2.1F + (i % 4) * 0.59F;
            float y = 0.31F + (i / 4) * 0.59F;
            float z = 0;
            if (bridge) {
                x = -1.6F + (i / 2) * 0.94F;
                y = 0.47F;
                z = (i % 2 - 0.5F) * 0.94F;
            }
            if (copy) item(scene.first(), -x, y, z, 0.59F);
            if (i < n) item(scene.last(), x, y, z, bridge ? 0.94F : 0.59F);
            else if (id.equals("exchange")) item(scene.first(), x, y, z, 0.59F);
            else if (i == n && run.step() == 2 && !run.blocked()) {
                float percent = run.local() % 9 / 9F;
                float height = y + (1 - percent) * 0.61F;
                item("wright", x, height + 0.73F, z, 0.96F);
                item(scene.last(), x, height, z, 0.56F);
            }
        }
        if (run.step() < 2) {
            float f = run.local() / 120F;
            flight(-3, bridge ? 0 : 2.75F, f, scene.cargo());
        }
    }

    private void labPlacement() {
        String lab = scene.id().equals("research") ? scene.first() : scene.middle();
        float f = progress(10, 45);
        // The player places one lab. Samples appear only in the inventory view.
        item(lab, 0, 1.02F + 1.1F*(1-f), 0, 1.95F);
        if (lab.equals("research_lab") && run.time() > 52) {
            station("coal_generator", -3);
            for (int i = 0; i < 2; i++) item("energy_cable", -2+i, 0.44F, 0, 0.98F);
        }
    }

    private void shapePreview() {
        var cells = GuideForms.cells(scene);
        int n = GuideForms.changed(scene, run.time());
        station("supply_chest", -3);
        badge("controller", 3, 1.2F, 1.2F);
        for (int i = 0; i < cells.size(); i++) {
            var cell = cells.get(i);
            float x = cell.x()*0.53F, y = (cell.y()+0.5F)*0.53F, z = cell.z()*0.53F;
            if (i < n) item("minecraft:stone_bricks", x, y, z, 0.53F);
            else box(Blocks.CYAN_STAINED_GLASS.defaultBlockState(), x, y, z, 0.51F, 0.51F, 0.51F);
            if (i == n && run.time() >= 240 && !run.blocked()) item("wright", x, y+0.68F, z, 0.89F);
        }
    }

    private void wall() {
        station("supply_chest", -3);
        int placed = Math.clamp((run.time()-240)/7, 0, 15);
        for (int i = 0; i < 15; i++) {
            float x = (i%5-2)*0.75F, y = (i/5+0.5F)*0.75F;
            if (i < placed) item("minecraft:stone_bricks", x, y, 0, 0.75F);
            else box(Blocks.CYAN_STAINED_GLASS.defaultBlockState(), x, y, 0, 0.72F, 0.72F, 0.72F);
        }
        if (run.time() < 240) {
            badge("controller", 3, 1.36F, 1.38F);
        } else if (!run.blocked() && placed < 15) {
            float x = (placed%5-2)*0.75F;
            float y = (placed/5+0.5F)*0.75F;
            float t = run.local()%7/7F;
            item("wright", x, y+1.04F-0.25F*t, 0, 1.08F);
            item("minecraft:stone_bricks", x, y+(1-t)*0.45F, 0, 0.72F);
        } else if (placed == 15) flight(1.5F, 3, progress(345,360), null);
    }

    private void demonstrate() {
        switch (scene.motion()) {
            case COPY -> copyPreview();
            case NETWORK, LOCK -> network();
            case RELAY -> relay();
            case GROW -> {
                harvest();
                for (int side : new int[]{-1, 1}) {
                    float x = side*1.15F;
                    box(Blocks.BUDDING_AMETHYST.defaultBlockState(), x, 0.5F, 0, 1, 1, 1);
                    box(Blocks.MEDIUM_AMETHYST_BUD.defaultBlockState(), x, 1.5F, 0, 1, 1, 1);
                    if (run.step() == 1)
                        box(Blocks.YELLOW_CONCRETE.defaultBlockState(), x + side*0.5F, 0.85F, 0.52F, 0.08F, 1.7F, 0.08F);
                }
            }
            case GRID -> power();
            case QUARRY -> quarry();
            case FORM, BUILD, SWAP, DIG -> miniature();
            case PART -> assembleTier();
            case STACK, SORT -> chest();
            case FLOW, ROUTE, PORT -> delivery();
            case SCAN, RECYCLE, MAKE, FIT, LAB -> process();
            case ORIGINAL -> throw new IllegalStateException(scene.id());
        }
    }

    private void copyPreview() {
        String id = scene.id();
        if (id.equals("exportplan") || id.equals("globalplan")) {
            station(scene.first(), -3);
            station(scene.middle(), 0);
            badge("blueprint", -3 + 3*progress(60, 155) + 3*progress(230, 320), 1.61F, 0.74F);
            if (run.step() == 2) station(scene.last(), 3);
            return;
        }
        float f = progress(120, 225);
        boolean turn = id.equals("turnplan"), move = id.equals("movebox");
        boolean edit = id.equals("editor");
        badge(scene.middle(), 0, 1.97F, 0.68F);
        float edge = move ? -3 + 3*f : -3;
        float width = id.equals("copybox") ? 0.5F + 1.5F*f : 2F;
        for (int i = 0; i < 12; i++) {
            float x = (i%4 - 1.5F)*0.49F, y = i/4*0.49F + 0.26F;
            item(scene.first(), x - 3, y, 0, 0.49F);
            if (move) item("minecraft:bricks", x, y, 0, 0.49F);
            if (edit && (i == 1 || i == 5)) continue;
            float angle = turn ? f * 1.5707963F : 0;
            float px = 3 + x*(float)Math.cos(angle), pz = x*(float)Math.sin(angle);
            if (i < run.blocks()) item(move ? "minecraft:bricks" : scene.first(), px, y, pz, 0.49F);
            else if (run.step() > 0) box(Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState(), px, y, pz, 0.48F, 0.48F, 0.48F);
        }
        for (int side : new int[]{-1, 1}) {
            box(Blocks.YELLOW_CONCRETE.defaultBlockState(), edge + side*width/2, 0.78F, 0.28F, 0.05F, 1.56F, 0.05F);
            box(Blocks.YELLOW_CONCRETE.defaultBlockState(), edge, 0.8F+side*0.76F, 0.28F, width, 0.05F, 0.05F);
        }
    }

    private void network() {
        station(scene.first(), -3);
        station(scene.middle(), 0);
        station(scene.last(), 3);
        boolean lock = scene.motion() == GuideScene.Motion.LOCK;
        if (lock) {
            if (run.step() > 0) badge("minecraft:tripwire_hook", 0, 1.44F, 0.58F);
        } else {
            badge(scene.first(), -3+3*progress(118, 217), 1.46F, 0.57F);
        }
        if (run.step() < 2 || run.blocked()) badge(scene.cargo(), lock ? -3 : 0, 1.98F, 0.62F);
        else if (run.time() < 333) flight(lock ? -3 : 0, 3, progress(240, 333), scene.cargo());
        else badge(scene.cargo(), 3, 1.49F, 0.69F);
    }

    private void relay() {
        boolean split = scene.id().equals("splitbeam");
        station(scene.first(), -3);
        station(scene.middle(), 0);
        station(scene.last(), 3);
        for (int i = -1; i <= 1; i++) {
            if (i+1 > run.step()) continue;
            if (i == 0 && split || i == -1 && !split) continue;
            item("beam_link", i*3, 1.54F, 0, 0.75F);
        }
        if (!run.connected()) return;
        for (int side : new int[]{-1, 1}) {
            if (run.time() < (split || side == 1 ? 240 : 120)) continue;
            box(Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState(), side*1.5F, 1.55F, 0, 3, 0.09F, 0.09F);
            float f = run.local()%40/40F;
            float x = side == -1 && !split ? -3 + 3*f : side*3*f;
            box(Blocks.SEA_LANTERN.defaultBlockState(), x, 1.55F, 0, 0.22F, 0.19F, 0.19F);
        }
    }

    private void miniature() {
        var cells = GuideForms.cells(scene);
        int count = GuideForms.changed(scene, run.time());
        boolean dig = scene.motion() == GuideScene.Motion.DIG;
        boolean remove = dig || scene.id().equals("undo");
        boolean swap = scene.motion() == GuideScene.Motion.SWAP;
        boolean history = scene.id().equals("undo") || scene.id().equals("redo");
        if (!history) station(scene.first(), -3);
        if (dig) {
            if (run.connected()) station(scene.last(), 3);
        } else if (!history) badge(scene.last(), 3, 1.1F, 0.92F);
        if (run.step() == 1) badge(scene.middle(), -1.98F, 1.85F, 0.68F);
        if (scene.id().equals("anchor")) item(scene.middle(), -1.61F, 0.2F, 0, 0.4F);
        for (int i = 0; i < cells.size(); i++) {
            var p = cells.get(i);
            boolean changed = i < count;
            if (run.step() == 1 && !remove && !swap && i % 2 == 0)
                box(Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState(), p.x()*0.4F, p.y()*0.4F+0.2F, p.z()*0.4F, 0.39F, 0.39F, 0.39F);
            String block = scene.last();
            if (swap && !changed || dig) block = scene.middle();
            if (scene.id().equals("palette") && i % 2 == 0) block = scene.middle();
            float x = p.x() * 0.4F, y = p.y() * 0.4F + 0.2F, z = p.z() * 0.4F;
            if (swap || remove != changed) item(block, x, y, z, 0.4F);
            if (i == count && !run.blocked() && run.step() == 2 && !scene.id().equals("voiddig"))
                item("wright", x, y + 0.59F, z, 0.71F);
        }
        if (dig && !scene.id().equals("voiddig")) {
            for (int x = -3; x <= 3; x++) {
                int h = 3 + (scene.id().equals("digdown") ? -x : x);
                for (int y = 0; y <= h; y++) item(scene.middle(), x * 0.4F, y * 0.4F + 0.2F, 0, 0.4F);
            }
            if (count > 0) badge(scene.cargo(), 3, 1.49F, 0.58F);
        }
    }

    private void assembleTier() {
        if (run.time() < 120) station(scene.first(), -3);
        station(scene.middle(), 0);
        if (scene.tier() > 1 && run.time() < 120) flight(-3, 0, progress(10, 110), null);
        String[] parts = {"chassis", "fabricator", "core", "rotor", "rotor", "rotor", "rotor"};
        for (int i = 0; i < parts.length; i++) {
            float t = progress(102 + i * 14, 148 + i * 14);
            if (t < 1) badge(parts[i] + "_mk" + scene.tier(), (-3.56F + i % 4 * 0.51F) * (1-t),
                    1.12F + i / 4 * 0.51F + 0.44F * (float)Math.sin(Math.PI*t), 0.5F);
        }
        if (run.time() >= 240) flight(0, 3, progress(240, 326), null);
    }

    private void chest() {
        if (scene.motion() != GuideScene.Motion.STACK) station(scene.first(), -3);
        station(scene.middle(), 0);
        float f = progress(120, 218);
        if (scene.motion() == GuideScene.Motion.STACK) {
            badge(scene.first(), 0, 1.48F, 0.61F);
            int n = run.stacks(scene.tier());
            for (int i = 0; i < n; i++)
                item(scene.last(), 2.3F + i%4*0.46F, 0.32F + i/4*0.49F, 0, 0.46F);
        } else if (scene.id().equals("rows")) {
            for (int y = 0; y < 3 + (int)(3*progress(120, 350)); y++)
                for (int x = -4; x <= 4; x++)
                    box(Blocks.CYAN_CONCRETE.defaultBlockState(), 3+x*0.23F, 0.22F+y*0.3F, 0, 0.21F, 0.26F, 0.15F);
        } else if (scene.id().equals("label")) {
            badge(scene.last(), 3, 0.88F, 0.85F);
            if (run.time() > 222) item(scene.first(), 0, 0.65F, 0.65F, 0.53F * progress(222, 315));
        } else {
            badge(scene.first(), -0.48F, 1.5F, 0.56F + 0.18F*f);
            if (f < 1) badge(scene.first(), 0.7F - 1.18F*f, 1.5F+f*(1-f)*2, 0.56F);
            badge(scene.last(), 0.62F*f, 1.5F, 0.6F);
        }
    }

    private void delivery() {
        String id = scene.id();
        if (id.equals("sides")) {
            furnace();
            return;
        }
        boolean moving = id.equals("movechest");
        if (!moving || run.time() < 240) station(scene.first(), -3);
        if (!moving || run.time() >= 338) station(scene.last(), 3);
        if (scene.motion() == GuideScene.Motion.PORT) {
            float f = progress(116, 326);
            if (id.endsWith("portal")) {
                for (int x : new int[]{-2, 2})
                    box(Blocks.PURPLE_STAINED_GLASS.defaultBlockState(), x, 1.25F, 0, 0.12F, 2.5F, 1.4F);
                f = (f < 0.5F ? f : f+2) / 3;
                item("wright", -3+6*f, 1.72F, 0, 1.12F);
            } else flight(-3, 3, f, null);
            return;
        }
        boolean middle = scene.middle().equals("storage_chest");
        if (middle) {
            station(scene.middle(), 0);
            if (run.step() > 0) badge(id.equals("priority") ? "minecraft:apple" : "minecraft:iron_ingot", 0, 1.38F, 0.52F);
        }
        if (run.time() < 240 || run.blocked()) {
            if (!moving) badge(scene.cargo(), -3, 1.48F, 0.62F);
            if (!middle) flight(0, -3, progress(130, 239), null);
        } else if (moving) {
            if (run.time() < 338) flight(-3, 3, progress(240, 338), scene.cargo());
        } else {
            for (int i = 0; i < run.delivered(2); i++)
                item(scene.cargo(), 2.48F+i%3*0.51F, 1.38F+i/3*0.48F, 0, 0.46F);
            if (run.local() < 120 && run.local()%20 < 16)
                flight(-3, 3, run.local()%20/16F, scene.cargo());
        }
    }

    private void process() {
        station(scene.first(), -3);
        station(scene.middle(), 0);
        float in = progress(55, 152), out = progress(240, 330);
        if (scene.motion() == GuideScene.Motion.SCAN) {
            station(scene.last(), 3);
            box(Blocks.CYAN_STAINED_GLASS.defaultBlockState(), 3*progress(120, 250), 0.85F, 0, 0.09F, 1.7F, 1.7F);
            if (run.step() == 2) badge(scene.last(), 3, 1.71F, 0.78F);
            return;
        }
        if (scene.motion() == GuideScene.Motion.RECYCLE) {
            String[] refunds = {"spyglass", "ender_pearl", "redstone", "iron_ingot", "copper_ingot"};
            for (int i = 0; i < refunds.length; i++) {
                float t = progress(120+i*23, 218+i*23);
                if (t > 0) badge("minecraft:"+refunds[i], -3+(3+i*0.79F)*t, 1.66F, 0.63F);
            }
            return;
        }
        boolean fit = scene.motion() == GuideScene.Motion.FIT;
        boolean ingredient = scene.middle().equals(scene.cargo());
        if ((in < 1 || fit) && !ingredient)
            badge(scene.first(), -3+3*in, 1.66F-in*0.34F, 0.64F);
        if (ingredient && in < 1) badge(scene.cargo(), -3+3*in, 1.63F, 0.61F);
        if (!fit) {
            for (int i = 0; i < (int)(10*progress(120, 240)); i++)
                box(Blocks.LIME_CONCRETE.defaultBlockState(), -0.54F+i*0.12F, 0.15F, 0.83F, 0.1F, 0.17F, 0.12F);
        }
        if (run.time() >= 240) {
            if (scene.id().equals("item_bay_upgrade")) flight(3, 0, out, null);
            else if (fit && scene.last().equals("wright")) flight(0, 3, out, null);
            else if (fit) badge(scene.last(), 3 - 2.22F*out, 1.08F, 0.7F);
            else if (ingredient) {
                station(scene.last(), 3);
                badge(scene.cargo(), 3*out, 1.64F, 0.7F);
            } else badge(scene.last(), 3*out, 1.45F, 0.87F);
        }
    }

    private void stations() {
        station(scene.first(), -3);
        station(scene.middle(), 0);
        if (!scene.id().equals("carry") || run.step() < 2) station(scene.last(), 3);
        if (scene.id().equals("carry") && run.step() == 2) {
            flight(3, -3, progress(240, 355), scene.cargo());
        } else {
            float dest = (run.step() - 1) * 3F;
            flight(Math.max(-3, dest - 3), dest, progress(run.step() * 120, run.step() * 120 + 96), scene.cargo());
        }
    }
}
