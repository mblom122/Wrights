package com.wrights.sound;

import com.wrights.WrightsMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, WrightsMod.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> DRONE_LOOP = SOUNDS.register(
            "entity.drone.loop",
            () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "entity.drone.loop")));

    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHT_TAKEOFF = register("entity.wright.takeoff");
    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHT_DOCK = register("entity.wright.dock");
    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHT_PLACE = register("entity.wright.place");
    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHT_DIG = register("entity.wright.dig");
    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHT_LOW_POWER = register("entity.wright.low_power");
    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHT_DEPLOY = register("entity.wright.deploy");
    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHT_RECALL = register("entity.wright.recall");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_ASSEMBLER_LOOP = register("block.basic_assembler.loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_ASSEMBLER_ARM = register("block.basic_assembler.arm");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_ASSEMBLER_ATTACH = register("block.basic_assembler.attach");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_ASSEMBLER_SOLDER = register("block.basic_assembler.solder");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_ASSEMBLER_TURN = register("block.basic_assembler.turn");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_ASSEMBLER_DONE = register("block.basic_assembler.done");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_ASSEMBLER_LAMP = register("block.basic_assembler.lamp");
    public static final DeferredHolder<SoundEvent, SoundEvent> ADVANCED_ASSEMBLER_ARM = register("block.advanced_assembler.arm");
    public static final DeferredHolder<SoundEvent, SoundEvent> ADVANCED_ASSEMBLER_WELD = register("block.advanced_assembler.weld");
    public static final DeferredHolder<SoundEvent, SoundEvent> ADVANCED_ASSEMBLER_TELEPORT = register("block.advanced_assembler.teleport");
    public static final DeferredHolder<SoundEvent, SoundEvent> ADVANCED_ASSEMBLER_DONE = register("block.advanced_assembler.done");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_RESEARCH_LAB_LOOP = register("block.basic_research_lab.loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> BASIC_RESEARCH_LAB_CHALK = register("block.basic_research_lab.chalk");
    public static final DeferredHolder<SoundEvent, SoundEvent> RESEARCH_LAB_LOOP = register("block.research_lab.loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> RESEARCH_START = register("research.start");
    public static final DeferredHolder<SoundEvent, SoundEvent> RESEARCH_QUEUE_ADD = register("research.queue_add");
    public static final DeferredHolder<SoundEvent, SoundEvent> RESEARCH_COMPLETE = register("research.complete");
    public static final DeferredHolder<SoundEvent, SoundEvent> RESEARCH_BREAKTHROUGH = register("research.breakthrough");
    public static final DeferredHolder<SoundEvent, SoundEvent> CRYSTAL_GROWER_LOOP = register("block.crystal_grower.loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> CRYSTAL_GROWER_GROW = register("block.crystal_grower.grow");
    public static final DeferredHolder<SoundEvent, SoundEvent> CRYSTAL_GROWER_DONE = register("block.crystal_grower.done");
    public static final DeferredHolder<SoundEvent, SoundEvent> CRYSTAL_GROWER_INSERT = register("block.crystal_grower.insert");
    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHTPORT_DOCK = register("block.wrightport.dock");
    public static final DeferredHolder<SoundEvent, SoundEvent> WRIGHTPORT_LAUNCH = register("block.wrightport.launch");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_CLICK = register("ui.click");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_HOVER = register("ui.hover");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_OPEN = register("ui.open");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_CLOSE = register("ui.close");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_LEVEL_IN = register("ui.level_in");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_LEVEL_OUT = register("ui.level_out");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_SELECT = register("ui.select");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_DENY = register("ui.deny");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_TOGGLE_ON = register("ui.toggle_on");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_TOGGLE_OFF = register("ui.toggle_off");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLUEPRINT_POINT_A = register("blueprint.point_a");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLUEPRINT_POINT_B = register("blueprint.point_b");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLUEPRINT_CONFIRM = register("blueprint.confirm");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLUEPRINT_CANCEL = register("blueprint.cancel");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLUEPRINT_ORE_SCAN = register("blueprint.ore_scan");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLUEPRINT_ORE_FOUND = register("blueprint.ore_found");

    private ModSounds() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> register(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, id)));
    }
}
