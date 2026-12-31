package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.crew.JobType;
import com.wrights.platform.Ids;
import com.wrights.research.ResearchNode;

/**
 * The page that was open last in words, so that the menu also opens there after leaving the world or the game:
 * the world, and then the page after the front page and those behind it, as each says in {@link MenuPage#place}.
 */
final class MenuPlaces {
    private static final String NEXT = "|";

    private MenuPlaces() {
    }

    /** @param pages from the one after the front page to the one that shows. The way ends before the first that has no words. */
    static String write(String world, List<MenuPage> pages) {
        StringBuilder text = new StringBuilder();
        for (MenuPage page : pages) {
            String place = page.place();
            if (place == null) {
                break;
            }
            text.append(NEXT).append(place);
        }
        return text.isEmpty() ? "" : world + text;
    }

    /** The pages of that text, as far as they can be made. Empty when it was written in another world. */
    static List<MenuPage> read(String text, String world) {
        String[] parts = text.split("\\" + NEXT);
        List<MenuPage> pages = new ArrayList<>();
        if (parts.length < 2 || !parts[0].equals(world)) {
            return pages;
        }
        for (int i = 1; i < parts.length; i++) {
            MenuPage page = page(parts[i], pages.isEmpty() ? null : pages.getLast());
            if (page == null) {
                break;
            }
            pages.add(page);
        }
        return pages;
    }

    /** What tells this world or server from others. */
    static String world() {
        Minecraft game = Minecraft.getInstance();
        if (game == null) {
            return "none";
        }
        String name = game.getSingleplayerServer() != null ? "world " + game.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                : game.getCurrentServer() != null ? "server " + game.getCurrentServer().ip : "none";
        return Integer.toHexString(name.hashCode());
    }

    /** @param behind the page it was opened from, or null */
    @Nullable
    static MenuPage page(String place, @Nullable MenuPage behind) {
        String[] words = place.split(" ");
        return switch (words[0]) {
            case "tool" -> words.length < 3 ? null : new ToolPage(words[1], words[2], HoldMenuTree::build, MainMenu::open);
            case "more" -> behind instanceof ToolPage tool ? tool.more(one(words, ToolView.Category::valueOf)) : null;
            case "levels" -> new DigLevelsPage();
            case "shapes" -> new ShapesPage(() -> {
                if (Minecraft.getInstance().screen instanceof MenuFrame frame) {
                    frame.back();
                }
            });
            case "crew" -> {
                CrewPage.View view = one(words, CrewPage.View::valueOf);
                JobType kind = words.length < 3 ? null : JobType.byId(words[2]);
                yield view == null ? null : kind == null ? CrewPage.live(view) : CrewPage.live(view).on(view, kind);
            }
            case "job" -> {
                UUID id = one(words, UUID::fromString);
                yield id == null ? null : JobsPage.live().page(id);
            }
            case "harvest" -> {
                UUID id = one(words, UUID::fromString);
                yield id == null ? null : HarvestPage.live(id);
            }
            case "who" -> {
                UUID id = one(words, UUID::fromString);
                yield id == null ? null : new JobChoicePage(id, PacketDistributor::sendToServer, PlanActions::carries);
            }
            case "history" -> new HistoryPage();
            case "help" -> new HelpPage(key -> Component.translatable(key).getString()).at(words.length < 2 ? "" : words[1]);
            case "settings" -> MainMenu.settings(one(words, SettingsViews.Category::valueOf));
            case "storage" -> StoragePage.live(port(words, 2)).on(one(words, StoragePage.Tab::valueOf));
            case "ore_map" -> OreMapPage.live(port(words, 1));
            case "ore_order" -> new OreOrderPage(new OreMapPage.Live(), port(words, 1));
            case "hangar" -> PortTabs.LIST.page(chosen(port(words, 1)));
            case "port_map" -> PortTabs.MAP.page(chosen(port(words, 1)));
            case "research" -> {
                ResearchPage page = new ResearchPage(ResearchPage::found);
                ResearchNode node = one(words, ResearchNode::valueOf);
                if (node != null) {
                    page.showFirst(node);
                }
                yield page;
            }
            default -> MainMenu.page(place);
        };
    }

    /** What the second word names, or null without one or when this version does not know it. */
    @Nullable
    private static <T> T one(String[] words, Function<String, T> read) {
        try {
            return words.length < 2 ? null : read.apply(words[1]);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    /** A place after the other words of a page, or nothing. {@link #port(String[], int)} reads it. */
    static String at(@Nullable GlobalPos port) {
        return port == null ? "" : " " + Ids.of(port.dimension()) + " " + port.pos().getX() + " " + port.pos().getY() + " " + port.pos().getZ();
    }

    static String at(@Nullable PortTabs.Chosen port) {
        return port == null ? "" : " " + port.dimension() + " " + port.pos().getX() + " " + port.pos().getY() + " " + port.pos().getZ();
    }

    @Nullable
    private static GlobalPos port(String[] words, int from) {
        ResourceLocation world = words.length < from + 4 ? null : ResourceLocation.tryParse(words[from]);
        if (world == null) {
            return null;
        }
        try {
            return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, world),
                    new BlockPos(Integer.parseInt(words[from + 1]), Integer.parseInt(words[from + 2]), Integer.parseInt(words[from + 3])));
        } catch (NumberFormatException broken) {
            return null;
        }
    }

    @Nullable
    private static PortTabs.Chosen chosen(@Nullable GlobalPos port) {
        return port == null ? null : new PortTabs.Chosen(Ids.of(port.dimension()).toString(), port.pos());
    }
}
