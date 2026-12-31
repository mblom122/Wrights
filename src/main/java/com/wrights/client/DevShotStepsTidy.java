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
import com.wrights.platform.Players;
import com.wrights.platform.Levels;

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
                if (Players.level(player).getBlockEntity(pos.offset(3, 0, 0)) instanceof net.minecraft.world.Container chest) {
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
            steps.put("inventory_more_scale" + scale, DevShotWalk.at(scale, "inventory_more_scale" + scale, 14, room.setup(),
                    () -> Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(Minecraft.getInstance().player)), DevShotStepsTidy::more));
        }
        flights(steps, room);
    }

    /** Wrights at work for the Tidy page as the player sees them, with no screen open: from the port they wear, and from a placed one. */
    private static void flights(Map<String, Step> steps, Step room) {
        for (String kind : new String[] {"worn", "behind", "placed", "apex", "wall"}) {
            boolean worn = !kind.equals("placed");
            boolean behind = kind.equals("behind");
            String name = "tidy_flight_" + kind;
            steps.put(name, new Step((player, pos) -> {
                room.setup().accept(player, pos);
                var level = Players.level(player);
                Levels.setTime(level, 6000L);
                level.setWeatherParameters(20000, 0, false, false);
                var far = pos.offset(1, 0, 5);
                for (var at : net.minecraft.core.BlockPos.betweenClosed(pos.offset(-6, -1, -4), pos.offset(6, 5, 9))) {
                    level.setBlockAndUpdate(at, (at.getY() < pos.getY() ? net.minecraft.world.level.block.Blocks.SMOOTH_STONE : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState());
                }
                level.setBlockAndUpdate(far, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
                if (level.getBlockEntity(far) instanceof net.minecraft.world.Container chest) {
                    chest.setItem(0, new ItemStack(Items.BREAD, 64));
                }
                var bound = net.minecraft.core.GlobalPos.of(level.dimension(), far);
                com.wrights.blueprint.BlueprintSessions.get(player).setSupply(far, bound.dimension());
                com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), bound);
                com.wrights.logistics.StorageNets.playerChestBound(player, bound);
                if (worn && !kind.equals("apex")) {
                    // Those of the first tiers fly all the way. An Apex goes through a portal.
                    ItemStack pack = new ItemStack(com.wrights.item.ModItems.PERSONAL_WRIGHTPORT.get());
                    com.wrights.drone.Swarm.write(pack, com.wrights.drone.Swarm.EMPTY.addUnit(com.wrights.drone.Loadout.SCOUT, "").addUnit(new com.wrights.drone.Loadout(3, 3, 3, 3), ""));
                    top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, pack));
                }
                if (kind.equals("wall")) {
                    for (var at : net.minecraft.core.BlockPos.betweenClosed(pos.offset(-3, 0, 0), pos.offset(3, 3, 0))) {
                        level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
                    }
                }
                if (!worn) {
                    // The worn one has no wrights, so those of the placed one go.
                    top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, new ItemStack(com.wrights.item.ModItems.PERSONAL_WRIGHTPORT.get())));
                    var home = pos.offset(-3, 0, 3);
                    level.setBlockAndUpdate(home, com.wrights.block.ModBlocks.WRIGHTPORT.get().defaultBlockState());
                    if (level.getBlockEntity(home) instanceof com.wrights.block.WrightportBlockEntity port) {
                        port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
                        port.setSwarm(com.wrights.drone.Swarm.EMPTY.addUnit(com.wrights.drone.Loadout.SCOUT, "").addUnit(new com.wrights.drone.Loadout(3, 3, 3, 3), ""));
                        port.energyStorage().loadAmount(port.energyCapacity());
                    }
                }
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                Players.teleport(player, level, pos.getX() + 0.5, pos.getY(), pos.getZ() - 1.5, 0F, 8F);
                level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
            }, () -> {
                Minecraft game = Minecraft.getInstance();
                game.setScreen(null);
                game.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                game.getToasts().clear();
                game.options.setCameraType(behind ? net.minecraft.client.CameraType.THIRD_PERSON_BACK : net.minecraft.client.CameraType.FIRST_PERSON);
            }, () -> DevShots.burst(60, 4, shot -> {
                if (shot == 1) {
                    // By themselves, as Tidy now asks for its page to be open.
                    DevShots.server((player, pos) -> {
                        var book = com.wrights.tidy.TidyBook.get(player.level().getServer());
                        book.put(player.getUUID(), book.open(player).with(com.wrights.tidy.TidyRules.Switch.AUTO_TIDY, true).with(com.wrights.tidy.TidyRules.Switch.AUTO_FILL, true));
                    });
                }
                DevShots.server((player, pos) -> Players.level(player).getEntitiesOfClass(com.wrights.entity.DroneEntity.class, player.getBoundingBox().inflate(24)).forEach(drone -> {
                    var from = drone.position().subtract(player.getEyePosition());
                    WrightsMod.LOGGER.info("QA flight: {} shot {} wright {} at {}, {}, {} from the eyes, {}", name, shot, drone.getId(), String.format("%.1f", from.x), String.format("%.1f", from.y),
                            String.format("%.1f", from.z), drone.carried());
                }));
                if (shot == 59) {
                    Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                }
            })));
        }
    }

    /** The button with potion effects beside the inventory, on the Creative screen, and its switch in the settings. */
    private static List<Move> more() {
        Minecraft game = Minecraft.getInstance();
        return List.of(
                move("potion effects beside it", () -> DevShots.server((player, pos) -> {
                    for (var effect : List.of(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, net.minecraft.world.effect.MobEffects.DIG_SPEED, net.minecraft.world.effect.MobEffects.NIGHT_VISION)) {
                        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(effect, 2000));
                    }
                })),
                move("the button under the pointer with them", DevShotStepsTidy::pointAtButton),
                move("a Creative player", () -> {
                    game.setScreen(null);
                    DevShots.server((player, pos) -> {
                        player.removeAllEffects();
                        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                    });
                }),
                move("the Creative screen, the first tab", () -> game.setScreen(new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(game.player, game.player.connection.enabledFeatures(), false))),
                move("its inventory", () -> {
                    if (game.screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen screen) {
                        try {
                            var select = screen.getClass().getDeclaredMethod("selectTab", net.minecraft.world.item.CreativeModeTab.class);
                            select.setAccessible(true);
                            select.invoke(screen, net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.get(net.minecraft.world.item.CreativeModeTabs.INVENTORY));
                        } catch (ReflectiveOperationException e) {
                            WrightsMod.LOGGER.error("QA walk: FAULT no inventory tab", e);
                        }
                    }
                }),
                move("the button under the pointer there", DevShotStepsTidy::pointAtButton),
                move("a click on it there", () -> button().ifPresent(TidyButton::onPress)),
                move("Settings, Screen", () -> {
                    SettingsPage page = MainMenu.settings(SettingsViews.Category.SCREEN);
                    game.setScreen(new MenuFrame(page, page));
                }),
                move("closed", () -> {
                    game.setScreen(null);
                    DevShots.server((player, pos) -> player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL));
                }));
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
    static final class Jei {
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

        /** Opens the pages of how that is made. */
        static void recipes(ItemStack stack) {
            try {
                var runtime = (mezz.jei.api.runtime.IJeiRuntime) Class.forName("mezz.jei.common.Internal").getMethod("getJeiRuntime").invoke(null);
                runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory().createFocus(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, mezz.jei.api.constants.VanillaTypes.ITEM_STACK, stack));
            } catch (ReflectiveOperationException e) {
                WrightsMod.LOGGER.error("QA walk: FAULT no JEI", e);
            }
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
