package com.wrights.menu;

import com.wrights.WrightsMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, WrightsMod.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<WrightportMenu>> WRIGHTPORT = MENUS.register("wrightport",
            () -> IMenuTypeExtension.create(WrightportMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<PersonalHangarMenu>> PERSONAL_HANGAR = MENUS.register(
            "personal_hangar",
            () -> IMenuTypeExtension.create(PersonalHangarMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<ResearchLabMenu>> RESEARCH_LAB = MENUS.register(
            "research_lab",
            () -> IMenuTypeExtension.create(ResearchLabMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<BasicAssemblerMenu>> BASIC_ASSEMBLER = MENUS.register(
            "basic_assembler",
            () -> IMenuTypeExtension.create((id, inventory, buffer) -> new BasicAssemblerMenu(id, inventory)));

    public static final DeferredHolder<MenuType<?>, MenuType<AdvancedAssemblerMenu>> ADVANCED_ASSEMBLER = MENUS.register(
            "advanced_assembler",
            () -> IMenuTypeExtension.create((id, inventory, buffer) -> new AdvancedAssemblerMenu(id, inventory, buffer.readBlockPos())));

    public static final DeferredHolder<MenuType<?>, MenuType<CrystalGrowerMenu>> CRYSTAL_GROWER = MENUS.register(
            "crystal_grower",
            () -> IMenuTypeExtension.create((id, inventory, buffer) -> new CrystalGrowerMenu(id, inventory)));

    public static final DeferredHolder<MenuType<?>, MenuType<CrystalGeneratorMenu>> CRYSTAL_GENERATOR = MENUS.register(
            "crystal_generator",
            () -> IMenuTypeExtension.create((id, inventory, buffer) -> new CrystalGeneratorMenu(id, inventory)));

    public static final DeferredHolder<MenuType<?>, MenuType<CoalGeneratorMenu>> COAL_GENERATOR = MENUS.register(
            "coal_generator",
            () -> IMenuTypeExtension.create((id, inventory, buffer) -> new CoalGeneratorMenu(id, inventory)));

    public static final DeferredHolder<MenuType<?>, MenuType<SolarPanelMenu>> SOLAR_PANEL = MENUS.register(
            "solar_panel",
            () -> IMenuTypeExtension.create((id, inventory, buffer) -> new SolarPanelMenu(id, inventory)));

    public static final DeferredHolder<MenuType<?>, MenuType<RoleChestMenu>> ROLE_CHEST = MENUS.register(
            "role_chest",
            () -> IMenuTypeExtension.create(RoleChestMenu::new));

    private ModMenus() {
    }
}
