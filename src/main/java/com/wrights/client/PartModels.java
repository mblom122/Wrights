package com.wrights.client;

import java.util.List;

import com.wrights.WrightsMod;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import com.wrights.platform.client.Part;

/**
 * Standalone JSON models under {@code models/part}, drawn by the block entity renderers.
 * They come from the build scripts in tools and can be edited in Blockbench as Java block models.
 */
public final class PartModels {
    public static final Part PORT_LAMPS = id("wrightport_lamps");
    /** Wrightport roof iris, closed (0) to open (last), one model per animation frame. */
    public static final List<Part> PORT_IRIS = frames("wrightport_iris_", 14);
    /** Index is the number of lit charge bars, 0..6. */
    public static final List<Part> PORT_BARS = gauge("wrightport_bars_");
    /** Research Lab light cone from the projector lens up to the hologram. */
    public static final Part LAB_BEAM = id("research_lab_beam");
    /** Research Lab scan ring around the hologram, centred on the projector. */
    public static final Part LAB_SCAN = id("research_lab_scan");
    /** The three small hologram blocks in the Research Lab's side window, front to back. */
    public static final List<Part> LAB_CELLS = frames("research_lab_cell_", 3);

    /** The Resonance Crystal on a Crystal Grower, one model for each stage, where it stands on the block. */
    public static final List<Part> GROWER_CRYSTAL = frames("crystal_grower_stage_", com.wrights.block.CrystalDisplay.STAGES);
    /** The four lit lamps on its front, from left to right. */
    public static final List<Part> GROWER_LAMPS = frames("crystal_grower_lamp_", com.wrights.block.CrystalDisplay.FINISHED);

    /** The crystal that floats in a Crystal Generator's ring, where it stands over the block. */
    public static final Part CRYSTAL_GENERATOR_CRYSTAL = id("crystal_generator_crystal");
    /** What stands there instead while it burns amethyst: a cluster of shards, and a small Amethyst Block. */
    public static final Part CRYSTAL_GENERATOR_SHARDS = id("crystal_generator_shards");
    public static final Part CRYSTAL_GENERATOR_AMETHYST_BLOCK = id("crystal_generator_amethyst_block");
    /** The ring that turns round it, and the lit faces of that ring while it burns and under Resonance Overdrive. */
    public static final Part CRYSTAL_GENERATOR_RING = id("crystal_generator_ring");
    public static final Part CRYSTAL_GENERATOR_RING_ON = id("crystal_generator_ring_on");
    public static final Part CRYSTAL_GENERATOR_RING_OVER = id("crystal_generator_ring_over");
    /** What stands on it while an Overdrive Core is fitted: the capsules in its claws and the halo that turns, each with its violet light by itself. */
    public static final Part CRYSTAL_GENERATOR_DRIVE = id("crystal_generator_drive");
    public static final Part CRYSTAL_GENERATOR_DRIVE_LIT = id("crystal_generator_drive_lit");
    public static final Part CRYSTAL_GENERATOR_HALO = id("crystal_generator_halo");
    public static final Part CRYSTAL_GENERATOR_HALO_LIT = id("crystal_generator_halo_lit");

    /** One arm of a Beam Link, straight up, to the east of the crystal. */
    public static final Part BEAM_LINK_ARM = id("beam_link_arm");

    public static final List<Part> ALL = all();

    /** Full bright, for lamps and glowing parts drawn outside the chunk mesh. */
    public static final int FULL_BRIGHT = 0xF000F0;

    private PartModels() {
    }

    private static List<Part> gauge(String prefix) {
        List<Part> ids = new java.util.ArrayList<>();
        for (int lit = 0; lit <= com.wrights.energy.EnergyBars.BARS; lit++) {
            ids.add(id(prefix + lit));
        }
        return List.copyOf(ids);
    }

    private static List<Part> frames(String prefix, int count) {
        List<Part> ids = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(id(prefix + i));
        }
        return List.copyOf(ids);
    }

    /** The frame of {@code frames} for {@code open} in 0..1. */
    public static Part frame(List<Part> frames, float open) {
        return frames.get(Mth.clamp(Math.round(Mth.clamp(open, 0.0F, 1.0F) * (frames.size() - 1)), 0, frames.size() - 1));
    }

    /** The charge gauge for {@code lit} bars, from {@link #PORT_BARS}. */
    public static void renderGauge(PoseStack pose, MultiBufferSource buffers, List<Part> gauge, int lit) {
        render(pose, buffers, gauge.get(Mth.clamp(lit, 0, gauge.size() - 1)), FULL_BRIGHT, 0xFFFFFFFF);
    }

    private static List<Part> all() {
        List<Part> ids = new java.util.ArrayList<>(List.of(PORT_LAMPS, LAB_BEAM, LAB_SCAN, CRYSTAL_GENERATOR_CRYSTAL, CRYSTAL_GENERATOR_SHARDS, CRYSTAL_GENERATOR_AMETHYST_BLOCK,
                CRYSTAL_GENERATOR_RING, CRYSTAL_GENERATOR_RING_ON, CRYSTAL_GENERATOR_RING_OVER, CRYSTAL_GENERATOR_DRIVE, CRYSTAL_GENERATOR_DRIVE_LIT, CRYSTAL_GENERATOR_HALO,
                CRYSTAL_GENERATOR_HALO_LIT, BEAM_LINK_ARM));
        ids.addAll(PORT_BARS);
        ids.addAll(PORT_IRIS);
        ids.addAll(LAB_CELLS);
        ids.addAll(GROWER_CRYSTAL);
        ids.addAll(GROWER_LAMPS);
        return List.copyOf(ids);
    }

    private static Part id(String name) {
        return new Part(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "part/" + name));
    }

    /** Draws a part in block units with its own 0..16 model space at the pose origin. Tinted faces take {@code color}. */
    public static void render(PoseStack pose, MultiBufferSource buffers, Part part, int light, int color) {
        part.draw(pose, buffers, light, color);
    }
}
