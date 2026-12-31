package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Screen portions of each demonstration. Outside these ranges the world renderer takes over. */
final class GuideSteps {
    private static final Map<String, List<GuideFocus>> STEPS = new HashMap<>();

    static boolean guided(String id) { return STEPS.containsKey(id); }

    static List<GuideFocus> frames(String id) { return STEPS.getOrDefault(id, List.of()); }

    static GuideFocus at(String id, int time) {
        var frames = STEPS.get(id);
        if (frames == null) return null;
        int t = Math.min(time, GuideRun.END - 1);
        for (var frame : frames) if (t >= frame.start() && t < frame.end()) return frame;
        return null;
    }

    private static void add(GuideFocus frame, String... ids) {
        for (var id : ids) STEPS.computeIfAbsent(id, unused -> new ArrayList<>()).add(frame);
    }

    private static void stairs(String id, String screen, boolean down) {
        add(new GuideFocus("tutfront", 218, 114, 0, 55, "show.tutfront_218_114", null), id);
        add(new GuideFocus("menu_place", 46, 59, 55, 90, "show.menu_place_46_59", null), id);
        add(new GuideFocus("menu_place", down ? 277 : 240, 69, 90, 120,
                down ? "show.menu_place_277_69" : "show.menu_place_240_69", null), id);
        add(new GuideFocus(screen, 317, 108, 120, 150, "show.stairs_height", null), id);
        add(new GuideFocus(screen, 310, 134, 150, 180, "show.stairs_width", null), id);
        add(new GuideFocus(screen, 377, 163, 180, 210,
                id.equals("modes") ? "show.stairs_brick" : "show.stairs_wood", null), id);
        add(new GuideFocus(screen, 338, 212, 210, 240, "show.stairs_confirm", null), id);
    }

    static {
        add(new GuideFocus("tuthome", 382, 20, 120, 151, "show.tuthome_382_20", null),
                "research", "item_research_sample");
        add(new GuideFocus("tutinsert", 256, 108, 151, 180, "show.tutinsert_256_108", null),
                "research", "item_research_sample");
        add(new GuideFocus("tutinsert", 256, 62, 180, 214, "show.tutinsert_256_62", "research_sample"),
                "research", "item_research_sample");
        add(new GuideFocus("tutloaded", 406, 45, 214, 240, "show.tutloaded_406_45", null),
                "research", "item_research_sample");
        add(new GuideFocus("tuthome", 102, 20, 240, 268, "show.tuthome_102_20", null),
                "research", "item_research_sample");
        add(new GuideFocus("tutmap", 279, 137, 268, 300, "show.tutmap_279_137", null),
                "research", "item_research_sample");
        add(new GuideFocus("tutproject", 330, 156, 300, 332, "show.tutproject_330_156", null),
                "research", "item_research_sample");
        add(new GuideFocus("tutprogress", 75, 223, 332, 360, "show.tutprogress_75_223", null),
                "research", "item_research_sample");
        add(new GuideFocus("tutfront", 216, 115, 0, 60, "show.tutfront_216_115", null),
                "build");
        add(new GuideFocus("showbox", 102, 59, 60, 93, "show.showbox_102_59", null),
                "build");
        add(new GuideFocus("showbox", 166, 71, 93, 120, "show.showbox_166_71", null),
                "build");
        add(new GuideFocus("showbox", 335, 189, 120, 133, "show.showbox_335_189", null),
                "build");
        add(new GuideFocus("tutwallsize", 131, 41, 133, 145, "show.tutwallsize_131_41", null),
                "build");
        add(new GuideFocus("tutwallsize", 280, 66, 145, 157, "show.tutwallsize_280_66", null),
                "build");
        add(new GuideFocus("tutwallsize", 128, 93, 157, 169, "show.tutwallsize_128_93", null),
                "build");
        add(new GuideFocus("tutwallsize", 280, 120, 169, 181, "show.tutwallsize_280_120", null),
                "build");
        add(new GuideFocus("tutwallsize", 62, 124, 181, 192, "show.tutwallsize_62_124", null),
                "build");
        add(new GuideFocus("menu_more_blocks", 205, 78, 192, 204, "show.menu_more_blocks_205_78", null),
                "build");
        add(new GuideFocus("menu_more_blocks", 69, 212, 204, 216, "show.menu_more_blocks_69_212", null),
                "build");
        add(new GuideFocus("showbox", 340, 212, 216, 226, "show.showbox_340_212", null),
                "build");
        add(new GuideFocus("tutpowerhome", 382, 20, 120, 180, "show.tutpowerhome_382_20", null),
                "item_research_lab", "item_research_sample_ranger", "item_research_sample_vector", "item_research_sample_tempest", "item_research_sample_apex", "queue", "ages");
        add(new GuideFocus("tutpowerinsert", 328, 62, 180, 240, "show.tutpowerinsert_328_62", "research_sample_vector"),
                "item_research_lab", "item_research_sample_vector");
        add(new GuideFocus("tutmap", 279, 137, 240, 300, "show.tutmap_279_137_item_research_lab", null),
                "item_research_lab", "item_research_sample_ranger", "item_research_sample_vector", "item_research_sample_tempest", "item_research_sample_apex");
        add(new GuideFocus("tutpowercard", 330, 156, 300, 360, "show.tutpowercard_330_156", null),
                "item_research_lab", "item_research_sample_ranger", "item_research_sample_vector", "item_research_sample_tempest", "item_research_sample_apex");
        add(new GuideFocus("tutpowerinsert", 292, 62, 180, 240, "show.tutpowerinsert_292_62", "research_sample_ranger"),
                "item_research_sample_ranger", "ages");
        add(new GuideFocus("tutpowerinsert", 364, 62, 180, 240, "show.tutpowerinsert_364_62", "research_sample_tempest"),
                "item_research_sample_tempest");
        add(new GuideFocus("tutpowerinsert", 400, 62, 180, 240, "show.tutpowerinsert_400_62", "research_sample_apex"),
                "item_research_sample_apex");
        add(new GuideFocus("tutpowerinsert", 256, 62, 180, 240, "show.tutpowerinsert_256_62", "research_sample"),
                "queue");
        add(new GuideFocus("tutmap", 278, 135, 240, 300, "show.tutmap_278_135", null),
                "queue");
        add(new GuideFocus("lab_queue", 276, 127, 300, 360, "show.lab_queue_276_127", null),
                "queue");
        add(new GuideFocus("tutpowerhome", 335, 217, 240, 300, "show.tutpowerhome_335_217", null),
                "ages");
        add(new GuideFocus("lab_ages", 174, 188, 300, 360, "show.lab_ages_174_188", null),
                "ages");
        add(new GuideFocus("tutfront", 216, 115, 0, 55, "show.tutfront_216_115_form_circle", null),
                "form_circle", "form_square", "form_rectangle", "form_ring", "form_box", "form_sphere", "form_cube", "form_cylinder", "dome", "form_pyramid", "swap_floor", "swap_wall", "swap_pillar", "swap_beam", "swap_circle", "exchange", "shape", "tome", "bridge");
        add(new GuideFocus("showbox", 102, 59, 55, 86, "show.showbox_102_59_form_circle", null),
                "form_circle", "form_square", "form_rectangle", "form_ring", "form_box", "form_sphere", "form_cube", "form_cylinder", "dome", "form_pyramid", "shape");
        add(new GuideFocus("showbox", 388, 70, 86, 120, "show.showbox_388_70", null),
                "form_circle", "form_square", "form_rectangle", "form_ring", "form_box", "form_sphere", "form_cube", "form_cylinder", "dome", "form_pyramid", "shape");
        add(new GuideFocus("menu_shapes", 58, 70, 120, 152, "show.menu_shapes_58_70", null),
                "form_circle");
        add(new GuideFocus("showcircle", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_circle");
        add(new GuideFocus("showcircle", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_circle");
        add(new GuideFocus("showcircle", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_circle");
        add(new GuideFocus("menu_shapes", 136, 70, 120, 152, "show.menu_shapes_136_70", null),
                "form_square");
        add(new GuideFocus("showsquare", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_square");
        add(new GuideFocus("showsquare", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_square");
        add(new GuideFocus("showsquare", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_square");
        add(new GuideFocus("menu_shapes", 214, 70, 120, 152, "show.menu_shapes_214_70", null),
                "form_rectangle");
        add(new GuideFocus("showrectangle", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_rectangle");
        add(new GuideFocus("showrectangle", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_rectangle");
        add(new GuideFocus("showrectangle", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_rectangle");
        add(new GuideFocus("menu_shapes", 292, 70, 120, 152, "show.menu_shapes_292_70", null),
                "form_ring");
        add(new GuideFocus("showring", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_ring");
        add(new GuideFocus("showring", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_ring");
        add(new GuideFocus("showring", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_ring");
        add(new GuideFocus("menu_shapes", 370, 70, 120, 152, "show.menu_shapes_370_70", null),
                "form_box", "shape");
        add(new GuideFocus("showbox", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_box", "shape");
        add(new GuideFocus("showbox", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_box", "shape");
        add(new GuideFocus("showbox", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_box", "shape");
        add(new GuideFocus("menu_shapes", 58, 150, 120, 152, "show.menu_shapes_58_150", null),
                "form_sphere");
        add(new GuideFocus("showsphere", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_sphere");
        add(new GuideFocus("showsphere", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_sphere");
        add(new GuideFocus("showsphere", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_sphere");
        add(new GuideFocus("menu_shapes", 136, 150, 120, 152, "show.menu_shapes_136_150", null),
                "form_cube");
        add(new GuideFocus("showcube", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_cube");
        add(new GuideFocus("showcube", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_cube");
        add(new GuideFocus("showcube", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_cube");
        add(new GuideFocus("menu_shapes", 214, 150, 120, 152, "show.menu_shapes_214_150", null),
                "form_cylinder");
        add(new GuideFocus("showcylinder", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_cylinder");
        add(new GuideFocus("showcylinder", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_cylinder");
        add(new GuideFocus("showcylinder", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_cylinder");
        add(new GuideFocus("menu_shapes", 292, 150, 120, 152, "show.menu_shapes_292_150", null),
                "dome");
        add(new GuideFocus("showdome", 308, 134, 152, 181, "show.hollow", null),
                "dome");
        add(new GuideFocus("showdome", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "dome");
        add(new GuideFocus("showdome", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "dome");
        add(new GuideFocus("menu_shapes", 370, 150, 120, 152, "show.menu_shapes_370_150", null),
                "form_pyramid");
        add(new GuideFocus("showpyramid", 342, 106, 152, 181, "show.showcircle_342_106", null),
                "form_pyramid");
        add(new GuideFocus("showpyramid", 376, 163, 181, 207, "show.showcircle_376_163", null),
                "form_pyramid");
        add(new GuideFocus("showpyramid", 340, 212, 207, 226, "show.showcircle_340_212", null),
                "form_pyramid");
        add(new GuideFocus("menu_swap", 103, 110, 55, 120, "show.menu_swap_103_110", null),
                "swap_floor", "swap_wall", "swap_pillar", "swap_beam", "swap_circle", "exchange");
        add(new GuideFocus("menu_swap", 165, 70, 120, 151, "show.menu_swap_165_70", null),
                "swap_floor");
        add(new GuideFocus("menu_swap", 296, 134, 151, 183, "show.menu_swap_296_134", null),
                "swap_floor", "swap_wall", "swap_pillar", "swap_beam", "swap_circle", "exchange");
        add(new GuideFocus("menu_swap", 378, 164, 183, 210, "show.menu_swap_378_164", null),
                "swap_floor", "swap_wall", "swap_pillar", "swap_beam", "swap_circle", "exchange");
        add(new GuideFocus("menu_swap", 340, 212, 210, 240, "show.menu_swap_340_212", null),
                "swap_floor", "swap_wall", "swap_pillar", "swap_beam", "swap_circle", "exchange");
        add(new GuideFocus("menu_swap", 202, 70, 120, 151, "show.menu_swap_202_70", null),
                "swap_wall", "exchange");
        add(new GuideFocus("menu_swap", 239, 70, 120, 151, "show.menu_swap_239_70", null),
                "swap_pillar");
        add(new GuideFocus("menu_swap", 276, 70, 120, 151, "show.menu_swap_276_70", null),
                "swap_beam");
        add(new GuideFocus("menu_swap", 313, 70, 120, 151, "show.menu_swap_313_70", null),
                "swap_circle");
        add(new GuideFocus("menu_place", 46, 59, 55, 120, "show.menu_place_46_59", null),
                "tome", "bridge");
        add(new GuideFocus("menu_place", 166, 69, 120, 161, "show.menu_place_166_69", null),
                "tome");
        add(new GuideFocus("menu_place", 377, 164, 161, 200, "show.menu_place_377_164", null),
                "tome", "bridge");
        add(new GuideFocus("menu_place", 338, 212, 200, 240, "show.menu_place_338_212", null),
                "tome", "bridge");
        add(new GuideFocus("menu_place", 203, 69, 120, 161, "show.menu_place_203_69", null),
                "bridge");
        stairs("stairs", "pathup", false);
        stairs("stairsdown", "pathdown", true);
        stairs("modes", "pathbrick", false);
        stairs("keys", "pathup", false);
        add(new GuideFocus("tutbench1", 223, 18, 0, 60, "show.tutbench1_223_18", null),
                "item_rotor_mk1", "item_fabricator_mk1", "item_core_mk1", "item_chassis_mk1");
        add(new GuideFocus("tutbench1", 136, 49, 60, 120, "show.tutbench1_136_49", null),
                "item_rotor_mk1", "item_fabricator_mk1", "item_core_mk1", "item_chassis_mk1");
        add(new GuideFocus("tutbench1", 175, 49, 120, 162, "show.tutbench1_175_49", "rotor_mk1"),
                "item_rotor_mk1");
        add(new GuideFocus("tutbench1", 213, 70, 162, 202, "show.tutbench1_213_70", null),
                "item_rotor_mk1", "item_fabricator_mk1", "item_core_mk1", "item_chassis_mk1");
        add(new GuideFocus("tutbench1", 213, 118, 202, 240, "show.tutbench1_213_118", null),
                "item_rotor_mk1", "item_fabricator_mk1", "item_core_mk1", "item_chassis_mk1");
        add(new GuideFocus("tutbench2", 223, 18, 0, 60, "show.tutbench1_223_18", null),
                "item_rotor_mk2", "item_fabricator_mk2", "item_core_mk2", "item_chassis_mk2");
        add(new GuideFocus("tutbench2", 136, 49, 60, 120, "show.tutbench2_136_49", null),
                "item_rotor_mk2", "item_fabricator_mk2", "item_core_mk2", "item_chassis_mk2");
        add(new GuideFocus("tutbench2", 175, 49, 120, 162, "show.tutbench1_175_49", "rotor_mk2"),
                "item_rotor_mk2");
        add(new GuideFocus("tutbench2", 213, 70, 162, 202, "show.tutbench1_213_70", null),
                "item_rotor_mk2", "item_fabricator_mk2", "item_core_mk2", "item_chassis_mk2");
        add(new GuideFocus("tutbench2", 213, 118, 202, 240, "show.tutbench1_213_118", null),
                "item_rotor_mk2", "item_fabricator_mk2", "item_core_mk2", "item_chassis_mk2");
        add(new GuideFocus("tutbench3", 223, 18, 0, 60, "show.tutbench1_223_18", null),
                "item_rotor_mk3", "item_fabricator_mk3", "item_core_mk3", "item_chassis_mk3");
        add(new GuideFocus("tutbench3", 136, 49, 60, 120, "show.tutbench3_136_49", null),
                "item_rotor_mk3", "item_fabricator_mk3", "item_core_mk3", "item_chassis_mk3");
        add(new GuideFocus("tutbench3", 175, 49, 120, 162, "show.tutbench1_175_49", "rotor_mk3"),
                "item_rotor_mk3");
        add(new GuideFocus("tutbench3", 213, 70, 162, 202, "show.tutbench1_213_70", null),
                "item_rotor_mk3", "item_fabricator_mk3", "item_core_mk3", "item_chassis_mk3");
        add(new GuideFocus("tutbench3", 213, 118, 202, 240, "show.tutbench1_213_118", null),
                "item_rotor_mk3", "item_fabricator_mk3", "item_core_mk3", "item_chassis_mk3");
        add(new GuideFocus("tutbench1", 200, 49, 120, 162, "show.tutbench1_200_49", "fabricator_mk1"),
                "item_fabricator_mk1");
        add(new GuideFocus("tutbench2", 200, 49, 120, 162, "show.tutbench1_200_49", "fabricator_mk2"),
                "item_fabricator_mk2");
        add(new GuideFocus("tutbench3", 200, 49, 120, 162, "show.tutbench1_200_49", "fabricator_mk3"),
                "item_fabricator_mk3");
        add(new GuideFocus("tutbench1", 225, 49, 120, 162, "show.tutbench1_225_49", "core_mk1"),
                "item_core_mk1");
        add(new GuideFocus("tutbench2", 225, 49, 120, 162, "show.tutbench1_225_49", "core_mk2"),
                "item_core_mk2");
        add(new GuideFocus("tutbench3", 225, 49, 120, 162, "show.tutbench1_225_49", "core_mk3"),
                "item_core_mk3");
        add(new GuideFocus("tutbench1", 250, 49, 120, 162, "show.tutbench1_250_49", "chassis_mk1"),
                "item_chassis_mk1");
        add(new GuideFocus("tutbench2", 250, 49, 120, 162, "show.tutbench2_250_49", "chassis_mk2"),
                "item_chassis_mk2");
        add(new GuideFocus("tutbench3", 250, 49, 120, 162, "show.tutbench2_250_49", "chassis_mk3"),
                "item_chassis_mk3");
        add(new GuideFocus("tutbench1", 175, 49, 120, 146, "show.tutbench1_175_49_parts", "rotor_mk1"),
                "parts", "start");
        add(new GuideFocus("tutbench1", 200, 49, 146, 170, "show.tutbench1_200_49_parts", "fabricator_mk1"),
                "parts", "start");
        add(new GuideFocus("tutbench1", 225, 49, 170, 193, "show.tutbench1_225_49_parts", "core_mk1"),
                "parts", "start");
        add(new GuideFocus("tutbench1", 250, 49, 193, 216, "show.tutbench1_250_49_parts", "chassis_mk1"),
                "parts", "start");
        add(new GuideFocus("tutbench1", 215, 118, 216, 240, "show.tutbench1_215_118", null),
                "parts", "start");
        add(new GuideFocus("tutbench1", 289, 49, 240, 360, "show.tutbench1_289_49", "wright"),
                "parts");
        add(new GuideFocus("tutbench1", 289, 49, 240, 284, "show.tutbench1_289_49_start", "wright"),
                "start");
        add(new GuideFocus("port_empty", 357, 195, 284, 360, "show.port_empty_357_195", null),
                "start");
        add(new GuideFocus("tutgrow", 141, 64, 120, 160, "show.tutgrow_141_64", "minecraft:amethyst_shard"),
                "crystal", "item_resonance_crystal");
        add(new GuideFocus("tutgrow", 162, 64, 160, 200, "show.tutgrow_162_64", "swarm_thread"),
                "crystal", "item_resonance_crystal");
        add(new GuideFocus("tutgrow", 285, 64, 200, 240, "show.tutgrow_285_64", "resonance_crystal"),
                "crystal", "item_resonance_crystal");
        add(new GuideFocus("tutcrystal", 141, 60, 240, 300, "show.tutcrystal_141_60", "resonance_crystal"),
                "crystal", "item_resonance_crystal");
        add(new GuideFocus("tutcoal", 141, 61, 50, 120, "show.tutcoal_141_61", "minecraft:coal"),
                "energy", "item_energy_cable");
        add(new GuideFocus("tutcrystal", 141, 61, 50, 120, "show.tutcrystal_141_61", "minecraft:amethyst_shard"),
                "item_crystal_generator");
        add(new GuideFocus("tutcrystal", 141, 61, 50, 120, "show.tutcrystal_141_61_item_resonance_cable", "resonance_crystal"),
                "item_resonance_cable");
        add(new GuideFocus("tutcrystal", 284, 61, 0, 120, "show.tutcrystal_284_61", null),
                "item_overdrive_core");
        add(new GuideFocus("tutcrystal", 285, 60, 120, 240, "show.tutcrystal_285_60", "overdrive_core"),
                "item_overdrive_core");
        add(new GuideFocus("tutcrystal", 141, 60, 240, 360, "show.tutcrystal_141_60_item_overdrive_core", "resonance_crystal"),
                "item_overdrive_core");
        add(new GuideFocus("port_empty", 64, 194, 0, 120, "show.port_empty_64_194", null),
                "item_wrightport");
        add(new GuideFocus("port_empty", 357, 195, 120, 240, "show.port_empty_357_195_item_wrightport", null),
                "item_wrightport");
        add(new GuideFocus("port_empty", 179, 18, 240, 360, "show.port_empty_179_18", null),
                "item_wrightport");
        add(new GuideFocus("personal", 215, 127, 0, 120, "show.personal_215_127", null),
                "item_personal_wrightport");
        add(new GuideFocus("personal", 268, 90, 120, 240, "show.personal_268_90", null),
                "item_personal_wrightport");
        add(new GuideFocus("personal", 36, 202, 240, 360, "show.personal_36_202", null),
                "item_personal_wrightport");
        add(new GuideFocus("port_ranger", 258, 141, 0, 60, "show.port_ranger_258_141", null),
                "item_solar_module", "item_fuel_module", "item_bay_upgrade", "item_energy_upgrade");
        add(new GuideFocus("port_bag", 144, 154, 60, 120, "show.port_bag_144_154", null),
                "item_solar_module");
        add(new GuideFocus("port_bag", 73, 73, 120, 240, "show.port_bag_73_73", "solar_module"),
                "item_solar_module");
        add(new GuideFocus("port_ranger", 180, 18, 240, 360, "show.port_ranger_180_18", null),
                "item_solar_module");
        add(new GuideFocus("port_bag", 144, 154, 60, 120, "show.port_bag_144_154_item_fuel_module", null),
                "item_fuel_module");
        add(new GuideFocus("port_bag", 73, 73, 120, 240, "show.port_bag_73_73", "fuel_module"),
                "item_fuel_module");
        add(new GuideFocus("port_bag", 103, 73, 240, 360, "show.port_bag_103_73", "minecraft:coal"),
                "item_fuel_module");
        add(new GuideFocus("personal", 203, 227, 0, 60, "show.personal_203_227", null),
                "item_kinetic_module", "item_fusion_core_module");
        add(new GuideFocus("personal_bag", 192, 219, 60, 120, "show.personal_bag_192_219", null),
                "item_kinetic_module");
        add(new GuideFocus("personal_bag", 128, 142, 120, 240, "show.port_bag_73_73", "kinetic_module"),
                "item_kinetic_module");
        add(new GuideFocus("personal", 43, 202, 240, 360, "show.personal_43_202", null),
                "item_kinetic_module");
        add(new GuideFocus("personal_bag", 192, 219, 60, 120, "show.personal_bag_192_219_item_fusion_core_module", null),
                "item_fusion_core_module");
        add(new GuideFocus("personal_bag", 128, 142, 120, 240, "show.port_bag_73_73", "fusion_core_module"),
                "item_fusion_core_module");
        add(new GuideFocus("personal_bag", 283, 142, 240, 360, "show.personal_bag_283_142", null),
                "item_fusion_core_module");
        add(new GuideFocus("port_bag", 144, 154, 60, 120, "show.port_bag_144_154_item_bay_upgrade", null),
                "item_bay_upgrade");
        add(new GuideFocus("port_bag", 137, 73, 120, 240, "show.port_bag_137_73", "bay_upgrade"),
                "item_bay_upgrade");
        add(new GuideFocus("port_ranger", 172, 195, 240, 360, "show.port_ranger_172_195", null),
                "item_bay_upgrade");
        add(new GuideFocus("port_bag", 144, 154, 60, 120, "show.port_bag_144_154_item_energy_upgrade", null),
                "item_energy_upgrade");
        add(new GuideFocus("port_bag", 158, 73, 120, 240, "show.port_bag_137_73", "energy_upgrade"),
                "item_energy_upgrade");
        add(new GuideFocus("port_bag", 227, 73, 240, 360, "show.port_bag_227_73", null),
                "item_energy_upgrade");
        add(new GuideFocus("port_ranger", 34, 196, 0, 60, "show.port_ranger_34_196", null),
                "hangar");
        add(new GuideFocus("port_ranger", 356, 117, 60, 120, "show.port_ranger_356_117", null),
                "hangar");
        add(new GuideFocus("port_ranger", 354, 208, 120, 240, "show.port_ranger_354_208", null),
                "hangar");
        add(new GuideFocus("advanced_menu_parts", 99, 35, 0, 50, "show.advanced_menu_parts_99_35", null),
                "item_rotor_mk4", "item_chassis_mk4", "item_core_mk4", "item_fabricator_mk4", "item_rotor_mk5", "item_chassis_mk5", "item_core_mk5", "item_fabricator_mk5");
        add(new GuideFocus("advanced_menu_parts", 66, 120, 50, 90, "show.advanced_menu_parts_66_120", null),
                "item_rotor_mk4");
        add(new GuideFocus("advanced_menu_parts", 39, 35, 90, 120, "show.advanced_menu_parts_39_35", null),
                "item_rotor_mk4", "item_chassis_mk4", "item_core_mk4", "item_fabricator_mk4", "item_rotor_mk5", "item_chassis_mk5", "item_core_mk5", "item_fabricator_mk5");
        add(new GuideFocus("pick_tier4", 65, 141, 120, 180, "show.pick_tier4_65_141", null),
                "item_rotor_mk4", "item_chassis_mk4", "item_core_mk4", "item_fabricator_mk4");
        add(new GuideFocus("pick_tier4", 356, 211, 180, 240, "show.pick_tier4_356_211", null),
                "item_rotor_mk4", "item_chassis_mk4", "item_core_mk4", "item_fabricator_mk4");
        add(new GuideFocus("advanced_menu_parts", 84, 120, 50, 90, "show.advanced_menu_parts_66_120", null),
                "item_chassis_mk4");
        add(new GuideFocus("advanced_menu_parts", 102, 120, 50, 90, "show.advanced_menu_parts_66_120", null),
                "item_core_mk4");
        add(new GuideFocus("advanced_menu_parts", 120, 120, 50, 90, "show.advanced_menu_parts_66_120", null),
                "item_fabricator_mk4");
        add(new GuideFocus("advanced_menu_parts", 66, 138, 50, 90, "show.advanced_menu_parts_66_138", null),
                "item_rotor_mk5");
        add(new GuideFocus("pick_tier5", 65, 165, 120, 180, "show.pick_tier5_65_165", null),
                "item_rotor_mk5", "item_chassis_mk5", "item_core_mk5", "item_fabricator_mk5");
        add(new GuideFocus("pick_tier5", 356, 211, 180, 240, "show.pick_tier4_356_211", null),
                "item_rotor_mk5", "item_chassis_mk5", "item_core_mk5", "item_fabricator_mk5");
        add(new GuideFocus("advanced_menu_parts", 84, 138, 50, 90, "show.advanced_menu_parts_66_138", null),
                "item_chassis_mk5");
        add(new GuideFocus("advanced_menu_parts", 102, 138, 50, 90, "show.advanced_menu_parts_66_138", null),
                "item_core_mk5");
        add(new GuideFocus("advanced_menu_parts", 120, 138, 50, 90, "show.advanced_menu_parts_66_138", null),
                "item_fabricator_mk5");
        add(new GuideFocus("advanced_menu_parts", 99, 35, 0, 60, "show.advanced_menu_parts_99_35_item_copper_plating", null),
                "item_copper_plating", "item_iron_plating", "item_gold_plating", "item_obsidian_plating", "item_netherite_plating", "item_lift_coil", "item_swarm_thread", "item_advanced_assembler");
        add(new GuideFocus("advanced_menu_parts", 39, 35, 60, 120, "show.advanced_menu_parts_39_35_item_copper_plating", null),
                "item_copper_plating", "item_iron_plating", "item_gold_plating", "item_lift_coil", "item_swarm_thread");
        add(new GuideFocus("pick_copper_plating", 65, 190, 120, 180, "show.pick_copper_plating_65_190", null),
                "item_copper_plating");
        add(new GuideFocus("pick_copper_plating", 359, 212, 180, 240, "show.pick_copper_plating_359_212", null),
                "item_copper_plating");
        add(new GuideFocus("pick_copper_plating", 355, 147, 240, 360, "show.pick_copper_plating_355_147", null),
                "item_copper_plating");
        add(new GuideFocus("pick_iron_plating", 90, 190, 120, 180, "show.pick_iron_plating_90_190", null),
                "item_iron_plating");
        add(new GuideFocus("pick_iron_plating", 359, 212, 180, 240, "show.pick_copper_plating_359_212", null),
                "item_iron_plating");
        add(new GuideFocus("pick_iron_plating", 355, 147, 240, 360, "show.pick_copper_plating_355_147", null),
                "item_iron_plating");
        add(new GuideFocus("pick_gold_plating", 115, 190, 120, 180, "show.pick_gold_plating_115_190", null),
                "item_gold_plating");
        add(new GuideFocus("pick_gold_plating", 359, 212, 180, 240, "show.pick_copper_plating_359_212", null),
                "item_gold_plating");
        add(new GuideFocus("pick_gold_plating", 355, 147, 240, 360, "show.pick_copper_plating_355_147", null),
                "item_gold_plating");
        add(new GuideFocus("advanced_menu_parts", 39, 35, 60, 120, "show.advanced_menu_parts_39_35_item_obsidian_plating", null),
                "item_obsidian_plating", "item_netherite_plating", "item_advanced_assembler");
        add(new GuideFocus("pick_obsidian_plating", 140, 190, 120, 180, "show.pick_obsidian_plating_140_190", null),
                "item_obsidian_plating");
        add(new GuideFocus("pick_obsidian_plating", 359, 212, 180, 240, "show.pick_copper_plating_359_212", null),
                "item_obsidian_plating");
        add(new GuideFocus("pick_obsidian_plating", 355, 147, 240, 360, "show.pick_copper_plating_355_147", null),
                "item_obsidian_plating");
        add(new GuideFocus("pick_netherite_plating", 165, 190, 120, 180, "show.pick_netherite_plating_165_190", null),
                "item_netherite_plating");
        add(new GuideFocus("pick_netherite_plating", 359, 212, 180, 240, "show.pick_copper_plating_359_212", null),
                "item_netherite_plating");
        add(new GuideFocus("pick_netherite_plating", 355, 147, 240, 360, "show.pick_copper_plating_355_147", null),
                "item_netherite_plating");
        add(new GuideFocus("pick_lift_coil", 65, 215, 120, 180, "show.pick_lift_coil_65_215", null),
                "item_lift_coil");
        add(new GuideFocus("pick_lift_coil", 359, 212, 180, 240, "show.pick_copper_plating_359_212", null),
                "item_lift_coil");
        add(new GuideFocus("pick_lift_coil", 355, 147, 240, 360, "show.pick_copper_plating_355_147", null),
                "item_lift_coil");
        add(new GuideFocus("pick_swarm_thread", 90, 215, 120, 180, "show.pick_swarm_thread_90_215", null),
                "item_swarm_thread");
        add(new GuideFocus("pick_swarm_thread", 359, 212, 180, 240, "show.pick_copper_plating_359_212", null),
                "item_swarm_thread");
        add(new GuideFocus("pick_swarm_thread", 355, 147, 240, 360, "show.pick_copper_plating_355_147", null),
                "item_swarm_thread");
        add(new GuideFocus("pick_chassis_mk5", 116, 165, 120, 180, "show.pick_chassis_mk5_116_165", null),
                "item_advanced_assembler");
        add(new GuideFocus("pick_chassis_mk5", 359, 212, 180, 240, "show.pick_copper_plating_359_212", null),
                "item_advanced_assembler");
        add(new GuideFocus("pick_chassis_mk5", 355, 147, 240, 360, "show.pick_copper_plating_355_147", null),
                "item_advanced_assembler");
        add(new GuideFocus("tutfront", 268, 113, 0, 55, "show.tutfront_268_113", null),
                "mining", "digup", "digdown", "tunnel", "voiddig");
        add(new GuideFocus("menu_quarry", 46, 41, 55, 120, "show.menu_quarry_46_41", null),
                "mining", "voiddig");
        add(new GuideFocus("menu_quarry", 71, 70, 120, 160, "show.menu_quarry_71_70", null),
                "mining", "voiddig");
        add(new GuideFocus("menu_quarry", 165, 115, 160, 197, "show.menu_quarry_165_115", null),
                "mining");
        add(new GuideFocus("menu_quarry", 338, 212, 197, 240, "show.menu_quarry_338_212", null),
                "mining", "voiddig");
        add(new GuideFocus("tutstairs_up", 214, 41, 55, 120, "show.tutstairs_up_214_41", null),
                "digup");
        add(new GuideFocus("tutstairs_up", 71, 70, 120, 160, "show.menu_quarry_71_70", null),
                "digup");
        add(new GuideFocus("tutstairs_up", 165, 115, 160, 197, "show.menu_quarry_165_115", null),
                "digup");
        add(new GuideFocus("tutstairs_up", 338, 212, 197, 240, "show.menu_quarry_338_212", null),
                "digup");
        add(new GuideFocus("menu_stairs_down", 159, 41, 55, 120, "show.menu_stairs_down_159_41", null),
                "digdown");
        add(new GuideFocus("menu_stairs_down", 71, 70, 120, 160, "show.menu_quarry_71_70", null),
                "digdown");
        add(new GuideFocus("menu_stairs_down", 165, 115, 160, 197, "show.menu_quarry_165_115", null),
                "digdown");
        add(new GuideFocus("menu_stairs_down", 338, 212, 197, 240, "show.menu_quarry_338_212", null),
                "digdown");
        add(new GuideFocus("tuttunnel", 102, 41, 55, 120, "show.tuttunnel_102_41", null),
                "tunnel");
        add(new GuideFocus("tuttunnel", 71, 70, 120, 160, "show.menu_quarry_71_70", null),
                "tunnel");
        add(new GuideFocus("tuttunnel", 165, 115, 160, 197, "show.menu_quarry_165_115", null),
                "tunnel");
        add(new GuideFocus("tuttunnel", 338, 212, 197, 240, "show.tuttunnel_338_212", null),
                "tunnel");
        add(new GuideFocus("menu_quarry", 68, 115, 160, 197, "show.menu_quarry_68_115", null),
                "voiddig");
        add(new GuideFocus("tutfront", 268, 113, 0, 55, "show.tutfront_268_113_vein", null),
                "vein", "goldscan");
        add(new GuideFocus("menu_mine_ores", 323, 41, 55, 120, "show.menu_mine_ores_323_41", null),
                "vein", "goldscan");
        add(new GuideFocus("menu_mine_ores", 48, 61, 120, 160, "show.menu_mine_ores_48_61", null),
                "vein", "goldscan");
        add(new GuideFocus("menu_mine_ores", 165, 115, 160, 197, "show.menu_quarry_165_115", null),
                "vein", "goldscan");
        add(new GuideFocus("menu_mine_ores", 338, 212, 197, 240, "show.menu_mine_ores_338_212", null),
                "vein", "goldscan");
        add(new GuideFocus("tutfront", 268, 114, 0, 60, "show.tutfront_268_114", null),
                "oreping", "modules");
        add(new GuideFocus("tutscan", 268, 40, 60, 120, "show.tutscan_268_40", null),
                "oreping", "modules");
        add(new GuideFocus("tutscan", 341, 213, 120, 240, "show.tutscan_341_213", null),
                "oreping", "modules");
        add(new GuideFocus("tutscan", 268, 40, 120, 180, "show.tutscan_268_40_item_metals_lens", null),
                "item_metals_lens", "item_minerals_lens", "item_gems_lens", "item_deep_lens");
        add(new GuideFocus("tutscan", 342, 212, 180, 240, "show.tutscan_342_212", null),
                "item_metals_lens", "item_minerals_lens", "item_gems_lens", "item_deep_lens");
        add(new GuideFocus("tutfront", 374, 111, 0, 60, "show.tutfront_374_111", null),
                "order");
        add(new GuideFocus("pageroutines", 360, 125, 60, 120, "show.pageroutines_360_125", null),
                "order");
        add(new GuideFocus("tutfront", 375, 113, 0, 60, "show.tutfront_375_113", null),
                "harvest", "geode");
        add(new GuideFocus("pageroutines", 356, 84, 60, 120, "show.pageroutines_356_84", null),
                "harvest", "geode");
        add(new GuideFocus("pageharvest_tool", 67, 71, 120, 175, "show.pageharvest_tool_67_71", null),
                "harvest");
        add(new GuideFocus("pageharvest_tool", 163, 116, 175, 209, "show.pageharvest_tool_163_116", null),
                "harvest", "geode");
        add(new GuideFocus("pageharvest_tool", 339, 211, 209, 240, "show.pageharvest_tool_339_211", null),
                "harvest");
        add(new GuideFocus("pageharvest_tool", 161, 71, 120, 175, "show.pageharvest_tool_161_71", null),
                "geode");
        add(new GuideFocus("pageharvest_tool", 339, 211, 209, 240, "show.pageharvest_tool_339_211_geode", null),
                "geode");
        add(new GuideFocus("tutstorage", 185, 46, 0, 120, "show.tutstorage_185_46", null),
                "item_stack_upgrade_1", "item_stack_upgrade_2", "item_stack_upgrade_3", "item_stack_upgrade_4");
        add(new GuideFocus("tutstorage", 315, 48, 120, 240, "show.tutstorage_315_48", "stack_upgrade_1"),
                "item_stack_upgrade_1");
        add(new GuideFocus("tutstorage", 315, 48, 120, 240, "show.tutstorage_315_48_item_stack_upgrade_2", "stack_upgrade_2"),
                "item_stack_upgrade_2");
        add(new GuideFocus("tutstorage", 315, 48, 120, 240, "show.tutstorage_315_48_item_stack_upgrade_3", "stack_upgrade_3"),
                "item_stack_upgrade_3");
        add(new GuideFocus("tutstorage", 315, 48, 120, 240, "show.tutstorage_315_48_item_stack_upgrade_4", "stack_upgrade_4"),
                "item_stack_upgrade_4");
        add(new GuideFocus("tutfront", 377, 115, 0, 60, "show.tutfront_377_115", null),
                "route");
        add(new GuideFocus("pageroutines", 356, 43, 60, 120, "show.pageroutines_356_43", null),
                "route");
        add(new GuideFocus("pagelogistics", 342, 212, 120, 136, "show.route_open", null),
                "route");
        add(new GuideFocus("route_setup", 134, 41, 136, 151, "show.route_from", null),
                "route");
        add(new GuideFocus("route_source", 136, 77, 151, 167, "show.route_source", null),
                "route");
        add(new GuideFocus("route_setup", 132, 63, 167, 182, "show.route_what", null),
                "route");
        add(new GuideFocus("route_search", 85, 39, 182, 197, "show.route_search", null),
                "route");
        add(new GuideFocus("route_setup", 130, 84, 197, 212, "show.route_to", null),
                "route");
        add(new GuideFocus("route_setup", 108, 130, 212, 226, "show.route_count", null),
                "route");
        add(new GuideFocus("route_setup", 340, 212, 226, 240, "show.route_save", null),
                "route");
        add(new GuideFocus("tutfront", 320, 113, 0, 60, "show.tutfront_320_113", null),
                "item_storage_chest", "filterorder", "priority");
        add(new GuideFocus("pagestorage", 95, 130, 60, 120, "show.pagestorage_95_130", null),
                "item_storage_chest", "filterorder", "priority");
        add(new GuideFocus("finalstorage_01", 361, 77, 120, 176, "show.finalstorage_01_361_77", null),
                "item_storage_chest");
        add(new GuideFocus("teachfilter_03", 210, 179, 176, 240, "show.teachfilter_03_210_179", null),
                "item_storage_chest");
        add(new GuideFocus("teachfilter_03", 337, 196, 120, 180, "show.teachfilter_03_337_196", null),
                "filterorder");
        add(new GuideFocus("teachfilter_03", 311, 161, 180, 240, "show.teachfilter_03_311_161", null),
                "filterorder");
        add(new GuideFocus("finalstorage_01", 339, 218, 120, 180, "show.finalstorage_01_339_218", null),
                "priority");
        add(new GuideFocus("finalstorage_01", 385, 218, 180, 240, "show.finalstorage_01_385_218", null),
                "priority");
        add(new GuideFocus("finalrequest_00", 270, 154, 0, 37, "show.finalrequest_00_270_154", null),
                "request");
        add(new GuideFocus("finalrequest_02", 196, 178, 37, 76, "show.finalrequest_02_196_178", null),
                "request");
        add(new GuideFocus("finalrequest_02", 356, 91, 76, 120, "show.finalrequest_02_356_91", null),
                "request");
        add(new GuideFocus("tutfront", 61, 211, 0, 120, "show.tutfront_61_211", null),
                "item_blueprint", "globalplan", "library", "turnplan", "editor", "exportplan");
        add(new GuideFocus("menu_plans_one", 339, 211, 120, 240, "show.menu_plans_one_339_211", null),
                "item_blueprint");
        add(new GuideFocus("menu_plans_one", 383, 20, 120, 240, "show.menu_plans_one_383_20", null),
                "globalplan");
        add(new GuideFocus("menu_plans_one", 246, 45, 120, 240, "show.menu_plans_one_246_45", null),
                "library");
        add(new GuideFocus("menu_plans_one", 339, 211, 120, 240, "show.menu_plans_one_339_211_turnplan", null),
                "turnplan");
        add(new GuideFocus("menu_plans_one", 331, 183, 120, 240, "show.menu_plans_one_331_183", null),
                "editor");
        add(new GuideFocus("menu_plans_one", 377, 183, 120, 240, "show.menu_plans_one_377_183", null),
                "exportplan");
        add(new GuideFocus("menu_plans", 233, 211, 240, 360, "show.menu_plans_233_211", null),
                "exportplan");
        add(new GuideFocus("tutfront", 216, 113, 0, 60, "show.tutfront_216_113", null),
                "corners", "copybox", "movebox", "new");
        add(new GuideFocus("menu_copy", 44, 110, 60, 120, "show.menu_copy_44_110", null),
                "corners", "copybox", "movebox", "new");
        add(new GuideFocus("menu_copy", 166, 70, 120, 180, "show.menu_copy_166_70", null),
                "corners", "new");
        add(new GuideFocus("menu_copy", 340, 215, 180, 240, "show.menu_copy_340_215", null),
                "corners", "copybox", "movebox", "new");
        add(new GuideFocus("menu_copy", 205, 70, 120, 180, "show.menu_copy_205_70", null),
                "copybox");
        add(new GuideFocus("menu_copy", 243, 70, 120, 180, "show.menu_copy_243_70", null),
                "movebox");
        add(new GuideFocus("tutfront", 216, 113, 0, 60, "show.tutfront_216_113_mirror", null),
                "mirror", "mirrorplan");
        add(new GuideFocus("menu_mirror", 46, 162, 60, 120, "show.menu_mirror_46_162", null),
                "mirror", "mirrorplan");
        add(new GuideFocus("menu_mirror", 165, 68, 120, 180, "show.menu_mirror_165_68", null),
                "mirror");
        add(new GuideFocus("menu_mirror", 339, 212, 180, 240, "show.menu_mirror_339_212", null),
                "mirror");
        add(new GuideFocus("menu_mirror", 204, 70, 120, 171, "show.menu_mirror_204_70", null),
                "mirrorplan");
        add(new GuideFocus("menu_mirror", 341, 212, 171, 240, "show.menu_mirror_341_212", null),
                "mirrorplan");
        add(new GuideFocus("pagecarry", 101, 166, 120, 180, "show.pagecarry_101_166", null),
                "carry", "movechest");
        add(new GuideFocus("pagecarry", 339, 210, 180, 240, "show.pagecarry_339_210", null),
                "carry", "movechest");
        add(new GuideFocus("tutfront", 216, 113, 0, 60, "show.tutfront_216_113_anchor", null),
                "anchor", "palette");
        add(new GuideFocus("showbox", 342, 189, 60, 120, "show.showbox_342_189", null),
                "anchor", "palette");
        add(new GuideFocus("menu_more_where", 62, 99, 120, 180, "show.menu_more_where_62_99", null),
                "anchor");
        add(new GuideFocus("menu_more_where", 243, 51, 180, 240, "show.menu_more_where_243_51", null),
                "anchor");
        add(new GuideFocus("menu_more_blocks", 207, 78, 120, 180, "show.menu_more_blocks_207_78", null),
                "palette");
        add(new GuideFocus("menu_more_blocks", 286, 107, 180, 240, "show.menu_more_blocks_286_107", null),
                "palette");
        add(new GuideFocus("tutfront", 218, 114, 0, 60, "show.tutfront_218_114", null),
                "place");
        add(new GuideFocus("menu_place", 46, 58, 60, 120, "show.menu_place_46_58", null),
                "place");
        add(new GuideFocus("menu_place", 340, 213, 180, 240, "show.menu_place_340_213", null),
                "place");
        add(new GuideFocus("menu_place", 204, 70, 120, 180, "show.menu_place_204_70", null),
                "place");
        add(new GuideFocus("tutfront", 387, 211, 0, 60, "show.tutfront_387_211", null),
                "bind", "link");
        add(new GuideFocus("menu_link", 341, 211, 60, 120, "show.menu_link_341_211", null),
                "bind", "link");
        add(new GuideFocus("tutfront", 386, 211, 0, 60, "show.tutfront_386_211", null),
                "aeconnect", "rsconnect", "digital");
        add(new GuideFocus("menu_link", 334, 44, 60, 120, "show.menu_link_334_44", null),
                "aeconnect", "rsconnect", "digital");
        add(new GuideFocus("menu_link", 338, 110, 120, 240, "show.menu_link_338_110", null),
                "aeconnect");
        add(new GuideFocus("menu_link", 342, 212, 120, 240, "show.menu_link_342_212", null),
                "rsconnect");
        add(new GuideFocus("tutfront", 164, 110, 0, 60, "show.tutfront_164_110", null),
                "jobs");
        add(new GuideFocus("menu_jobs", 108, 162, 60, 120, "show.menu_jobs_108_162", null),
                "jobs");
        add(new GuideFocus("tutfront", 161, 110, 0, 60, "show.tutfront_161_110", null),
                "undo", "redo");
        add(new GuideFocus("finished_jobs", 260, 135, 60, 120, "show.job_list", null),
                "undo", "redo");
        add(new GuideFocus("finished_details", 364, 58, 120, 240, "show.job_undo", null),
                "undo");
        add(new GuideFocus("finished_details", 364, 38, 120, 240, "show.job_repeat", null),
                "redo");
        add(new GuideFocus("menu_jobs", 269, 18, 0, 120, "show.menu_jobs_269_18", null),
                "credits");
        add(new GuideFocus("tutfront", 70, 111, 0, 60, "show.tutfront_70_111", null),
                "assign");
        add(new GuideFocus("menu_crew", 258, 19, 60, 120, "show.menu_crew_258_19", null),
                "assign");
        add(new GuideFocus("tutfront", 70, 110, 0, 60, "show.tutfront_70_110", null),
                "info");
        add(new GuideFocus("menu_crew", 353, 18, 60, 120, "show.menu_crew_353_18", null),
                "info");
        add(new GuideFocus("menu_stock", 390, 19, 120, 240, "show.menu_stock_390_19", null),
                "info");
        add(new GuideFocus("tutfront", 198, 210, 0, 60, "show.tutfront_198_210", null),
                "manage", "portslink");
        add(new GuideFocus("menu_hangar_placed", 97, 116, 60, 120, "show.menu_hangar_placed_97_116", null),
                "manage", "portslink");
        add(new GuideFocus("menu_hangar_placed", 266, 75, 120, 240, "show.menu_hangar_placed_266_75", null),
                "manage", "portslink");
        add(new GuideFocus("port_empty", 89, 195, 0, 60, "show.port_empty_89_195", null),
                "ports");
        add(new GuideFocus("port_empty", 257, 141, 60, 120, "show.port_empty_257_141", null),
                "ports");
        add(new GuideFocus("port_bag", 137, 73, 120, 240, "show.port_bag_137_73_ports", "bay_upgrade"),
                "ports");
        add(new GuideFocus("port_bag", 158, 73, 240, 360, "show.port_bag_158_73", "energy_upgrade"),
                "ports");
        add(new GuideFocus("tutsupply", 142, 49, 0, 120, "show.tutsupply_142_49", "minecraft:bricks"),
                "supply");
        add(new GuideFocus("port_ranger", 32, 194, 0, 54, "show.port_ranger_32_194", null),
                "silk", "item_fortune_module_1", "item_fortune_module_2", "item_fortune_module_3", "survey");
        add(new GuideFocus("port_ranger", 37, 75, 54, 120, "show.port_ranger_37_75", "silk_touch_module"),
                "silk");
        add(new GuideFocus("menu_quarry", 355, 112, 120, 180, "show.menu_quarry_355_112", null),
                "silk");
        add(new GuideFocus("menu_quarry", 337, 212, 180, 240, "show.menu_quarry_337_212", null),
                "silk", "item_fortune_module_1", "item_fortune_module_2", "item_fortune_module_3");
        add(new GuideFocus("port_ranger", 37, 75, 54, 120, "show.port_ranger_37_75_item_fortune_module_1", "fortune_module_1"),
                "item_fortune_module_1");
        add(new GuideFocus("menu_quarry", 263, 112, 120, 180, "show.menu_quarry_263_112", null),
                "item_fortune_module_1", "item_fortune_module_2", "item_fortune_module_3");
        add(new GuideFocus("port_ranger", 37, 75, 54, 120, "show.port_ranger_37_75_item_fortune_module_2", "fortune_module_2"),
                "item_fortune_module_2");
        add(new GuideFocus("port_ranger", 37, 75, 54, 120, "show.port_ranger_37_75_item_fortune_module_3", "fortune_module_3"),
                "item_fortune_module_3");
        add(new GuideFocus("port_ranger", 37, 75, 54, 120, "show.port_ranger_37_75_survey", "survey_module"),
                "survey");
        add(new GuideFocus("menu_quarry", 379, 42, 120, 169, "show.menu_quarry_379_42", null),
                "survey");
        add(new GuideFocus("pageore_map", 74, 113, 294, 360, "show.pageore_map_74_113", null),
                "survey");
        add(new GuideFocus("personal", 263, 228, 0, 58, "show.personal_263_228", null),
                "tidy", "keep", "lockslot", "autofill", "autotidy");
        add(new GuideFocus("tidy_scale3_01", 127, 114, 58, 120, "show.tidy_scale3_01_127_114", null),
                "tidy", "keep", "lockslot", "autofill", "autotidy");
        add(new GuideFocus("tidy_scale3_05", 282, 117, 120, 179, "show.tidy_scale3_05_282_117", null),
                "tidy");
        add(new GuideFocus("tidy_scale3_05", 146, 223, 179, 240, "show.tidy_scale3_05_146_223", null),
                "tidy");
        add(new GuideFocus("tidy_scale3_05", 382, 116, 120, 159, "show.tidy_scale3_05_382_116", null),
                "keep", "autofill");
        add(new GuideFocus("tidy_scale3_06", 185, 196, 159, 198, "show.tidy_scale3_06_185_196", null),
                "keep", "autofill");
        add(new GuideFocus("tidy_scale3_01", 147, 222, 198, 240, "show.tidy_scale3_01_147_222", null),
                "keep");
        add(new GuideFocus("tidy_scale3_05", 333, 116, 120, 179, "show.tidy_scale3_05_333_116", null),
                "lockslot");
        add(new GuideFocus("tidy_scale3_05", 146, 223, 179, 240, "show.tidy_scale3_05_146_223_lockslot", null),
                "lockslot");
        add(new GuideFocus("tidy_scale3_01", 343, 226, 198, 240, "show.tidy_scale3_01_343_226", null),
                "autofill");
        add(new GuideFocus("tidy_scale3_05", 282, 116, 120, 180, "show.tidy_scale3_05_282_116", null),
                "autotidy");
        add(new GuideFocus("tidy_scale3_01", 269, 226, 180, 240, "show.tidy_scale3_01_269_226", null),
                "autotidy");
        add(new GuideFocus("port_empty", 357, 195, 0, 56, "show.port_empty_357_195_work", null),
                "work");
        add(new GuideFocus("tutfront", 329, 212, 56, 120, "show.tutfront_329_212", null),
                "work");
        add(new GuideFocus("menu_set_building", 65, 71, 120, 170, "show.menu_set_building_65_71", null),
                "work");
        add(new GuideFocus("menu_set_building", 209, 51, 170, 240, "show.menu_set_building_209_51", null),
                "work");
        add(new GuideFocus("rules_scale3_00", 262, 62, 0, 55, "show.rules_scale3_00_262_62", null),
                "smelt");
        add(new GuideFocus("rules_scale3_36", 187, 92, 55, 93, "show.rules_scale3_36_187_92", null),
                "smelt");
        add(new GuideFocus("finalmachine_02", 207, 104, 93, 120, "show.finalmachine_02_207_104", null),
                "smelt");
        add(new GuideFocus("finalmachine_02", 243, 90, 120, 160, "show.finalmachine_02_243_90", null),
                "smelt");
        add(new GuideFocus("rules_scale3_06", 72, 121, 0, 50, "show.rules_scale3_06_72_121", null),
                "sides");
        add(new GuideFocus("rules_scale3_06", 256, 92, 50, 89, "show.rules_scale3_06_256_92", null),
                "sides");
        add(new GuideFocus("rules_scale3_07", 344, 180, 89, 120, "show.rules_scale3_07_344_180", null),
                "sides");
        add(new GuideFocus("rules_scale3_07", 55, 97, 120, 173, "show.rules_scale3_07_55_97", null),
                "sides");
        add(new GuideFocus("rules_scale3_13", 104, 151, 173, 240, "show.rules_scale3_13_104_151", null),
                "sides");
        add(new GuideFocus("rules_scale3_17", 73, 182, 240, 303, "show.rules_scale3_17_73_182", null),
                "sides");
        add(new GuideFocus("finalrequest_00", 264, 62, 0, 55, "show.finalrequest_00_264_62", null),
                "chests");
        add(new GuideFocus("finalrequest_00", 276, 90, 55, 87, "show.finalrequest_00_276_90", null),
                "chests");
        add(new GuideFocus("teachfilter_03", 368, 77, 87, 120, "show.teachfilter_03_368_77", null),
                "chests");
        add(new GuideFocus("tutfront", 218, 113, 0, 60, "show.tutfront_218_113", null),
                "item_creative_controller");
        add(new GuideFocus("showbox", 102, 57, 60, 120, "show.showbox_102_57", null),
                "item_creative_controller");
        add(new GuideFocus("showbox", 379, 163, 120, 180, "show.showbox_379_163", null),
                "item_creative_controller");
        add(new GuideFocus("showbox", 340, 212, 180, 240, "show.showbox_340_212_item_creative_controller", null),
                "item_creative_controller");
        add(new GuideFocus("tutpowerhome", 321, 20, 0, 60, "show.tutpowerhome_321_20", null),
                "rows");
        add(new GuideFocus("tutpowerhome", 42, 174, 60, 120, "show.tutpowerhome_42_174", null),
                "rows");
        add(new GuideFocus("tutstorage", 201, 102, 120, 240, "show.tutstorage_201_102", null),
                "rows");
        add(new GuideFocus("tutscan", 268, 39, 240, 360, "show.tutscan_268_39", null),
                "item_scanning_module");
        add(new GuideFocus("finallabel", 159, 63, 0, 120, "show.finallabel_159_63", null),
                "sort");
        add(new GuideFocus("finallabel", 257, 25, 120, 180, "show.finallabel_257_25", null),
                "sort");
        add(new GuideFocus("finallabel", 238, 25, 180, 240, "show.finallabel_238_25", null),
                "sort");
        add(new GuideFocus("finallabel", 186, 25, 0, 120, "show.finallabel_186_25", null),
                "label");
        add(new GuideFocus("finallabel", 275, 25, 120, 179, "show.finallabel_275_25", null),
                "label");
        add(new GuideFocus("finallabel", 294, 25, 179, 240, "show.finallabel_294_25", null),
                "label");
        add(new GuideFocus("finallabel", 135, 25, 240, 360, "show.finallabel_135_25", null),
                "label");
    }
}
