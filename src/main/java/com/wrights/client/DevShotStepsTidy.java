package com.wrights.client;

import static com.wrights.client.DevShotWalk.move;
import static com.wrights.client.DevShotWalk.over;
import static com.wrights.client.DevShotWalk.tap;

import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.WrightsMod;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.client.DevShotWalk.Move;

/** An item picked for a slot on the Tidy page in each way there is: from the inventory, searched for, and dragged from JEI. */
final class DevShotStepsTidy {
    private DevShotStepsTidy() {
    }

    /** After {@link DevShotStepsPorts}, whose scenes it uses. */
    static void add(Map<String, Step> steps) {
        Step room = steps.get("personal_tidy");
        Step full = steps.get("personal_tidy_full");
        for (int scale = 2; scale <= 4; scale++) {
            steps.put("tidy_scale" + scale, DevShotWalk.at(scale, "tidy_scale" + scale, 14, (player, pos) -> {
                room.setup().accept(player, pos);
                if (player.serverLevel().getBlockEntity(pos.offset(3, 0, 0)) instanceof net.minecraft.world.Container chest) {
                    chest.setItem(0, new ItemStack(Items.GLASS, 40));
                    chest.setItem(1, new ItemStack(Items.BREAD, 20));
                    chest.setItem(2, new ItemStack(Items.DIAMOND, 64));
                    chest.setItem(3, new ItemStack(Items.COOKED_BEEF, 64));
                }
            }, room.open(), DevShotStepsTidy::walk));
            steps.put("tidy_full_scale" + scale, DevShotWalk.at(scale, "tidy_full_scale" + scale, 14, full.setup(), full.open(), () -> List.of(
                    tap("the Tidy page", "tidy"),
                    tap("a slot with torches", "place_9"),
                    tap("another item for it", "other"),
                    tap("picked, with a full chest", "pick_1"),
                    tap("Tidy now", "tidy_now"),
                    over("the slot under the pointer", "place_9"))));
            steps.put("inventory_tidy_scale" + scale, DevShotWalk.at(scale, "inventory_tidy_scale" + scale, 14, room.setup(),
                    () -> Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(Minecraft.getInstance().player)), () -> List.of(
                            move("the button under the pointer", DevShotStepsTidy::pointAtButton),
                            move("the recipe book beside it", () -> {
                                if (Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen inventory) {
                                    inventory.getRecipeBookComponent().toggleVisibility();
                                    inventory.resize(Minecraft.getInstance(), inventory.width, inventory.height);
                                }
                            }),
                            move("a click on it", () -> button().ifPresent(TidyButton::onPress)))));
        }
    }

    private static java.util.Optional<TidyButton> button() {
        var screen = Minecraft.getInstance().screen;
        return screen == null ? java.util.Optional.empty() : screen.children().stream().filter(TidyButton.class::isInstance).map(TidyButton.class::cast).findFirst();
    }

    private static void pointAtButton() {
        button().ifPresent(button -> DevShotWalk.point(button.getX() + TidyButton.SIZE / 2.0, button.getY() + TidyButton.SIZE / 2.0));
    }

    private static List<Move> walk() {
        return List.of(
                tap("the Tidy page", "tidy"),
                over("Auto tidy under the pointer", "tidy_auto_tidy"),
                over("Auto fill under the pointer", "tidy_auto_fill"),
                tap("Auto tidy the other way", "tidy_auto_tidy"),
                tap("an empty slot", "place_10"),
                tap("Keep", "mode/2"),
                over("an item under the pointer", "pick_1"),
                tap("all items", "pick_all"),
                move("a search", () -> DevShotWalk.type("glass")),
                over("one found under the pointer", "pick_0"),
                tap("one found is picked", "pick_0"),
                tap("a slot with torches", "place_9"),
                over("Another item under the pointer", "other"),
                tap("another item for it", "other"),
                move("a search in JEI", () -> Jei.search("steak")),
                move("an item of JEI is grabbed", () -> {
                    double[] at = Jei.find("cooked_beef");
                    if (at != null) {
                        DevShotWalk.point(at[0], at[1]);
                        DevShotWalk.button(true);
                    }
                }),
                over("and dragged onto a slot", "place_12"),
                move("let go of there", () -> {
                    DevShotWalk.over("place_12");
                    DevShotWalk.button(false);
                    var rules = TidyState.rules();
                    WrightsMod.LOGGER.info("QA walk: {} the slot keeps {}", rules != null && rules.place(12).keeps() && rules.place(12).item().is(Items.COOKED_BEEF) ? "ok" : "FAULT",
                            rules == null ? null : rules.place(12));
                }),
                tap("Tidy now", "tidy_now"),
                move("a moment later", () -> Jei.search("")));
    }

    /** Only loaded when JEI is there. */
    private static final class Jei {
        /** Where JEI's list has that item, after a search for it, or null. */
        static double[] find(String item) {
            try {
                var runtime = (mezz.jei.api.runtime.IJeiRuntime) Class.forName("mezz.jei.common.Internal").getMethod("getJeiRuntime").invoke(null);
                var window = Minecraft.getInstance().getWindow();
                for (int y = 4; y < window.getGuiScaledHeight(); y += 8) {
                    for (int x = window.getGuiScaledWidth() / 2; x < window.getGuiScaledWidth(); x += 8) {
                        DevShotWalk.point(x, y);
                        ItemStack there = runtime.getIngredientListOverlay().getIngredientUnderMouse(mezz.jei.api.constants.VanillaTypes.ITEM_STACK);
                        if (there != null && there.is(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(item)))) {
                            return new double[] {x, y};
                        }
                    }
                }
                WrightsMod.LOGGER.error("QA walk: FAULT JEI does not show {}", item);
            } catch (ReflectiveOperationException e) {
                WrightsMod.LOGGER.error("QA walk: FAULT no JEI", e);
            }
            return null;
        }

        static void search(String text) {
            try {
                ((mezz.jei.api.runtime.IJeiRuntime) Class.forName("mezz.jei.common.Internal").getMethod("getJeiRuntime").invoke(null)).getIngredientFilter().setFilterText(text);
            } catch (ReflectiveOperationException e) {
                WrightsMod.LOGGER.error("QA walk: FAULT no JEI", e);
            }
        }
    }
}
