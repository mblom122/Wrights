package com.wrights.client;

import java.util.Map;

import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.Wrightports;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.platform.Entities;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;
import com.wrights.platform.Levels;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import top.theillusivec4.curios.api.CuriosApi;

/** The pictures of the Fusion Core. Development only, see {@link DevShots}. */
final class DevShotStepsFusion {
    private static final Runnable NOTHING = () -> {
    };
    /** Round the wearer: degrees from straight in front, and degrees up. Eight around the front, then the sides and the back. */
    private static final int[][] ANGLES = {{-60, 0}, {-40, 20}, {-20, -10}, {0, 0}, {20, 20}, {40, -10}, {60, 0}, {0, 35}, {90, 0}, {-90, 0}, {180, 10}, {140, 25}};

    private DevShotStepsFusion() {
    }

    static void add(Map<String, Step> steps) {
        steps.put("fusion_bare", worn(true, null, false, false));
        steps.put("fusion_dark", worn(false, null, false, false));
        steps.put("fusion_armor", worn(true, Items.NETHERITE_CHESTPLATE, false, false));
        steps.put("fusion_sneak", worn(true, null, true, false));
        steps.put("fusion_armor_sneak", worn(true, Items.NETHERITE_CHESTPLATE, true, false));
        steps.put("fusion_night", worn(true, null, false, true));
        steps.put("fusion_night_dark", worn(false, null, false, true));
        steps.put("fusion_elytra", worn(true, Items.ELYTRA, false, false));
        steps.put("fusion_crawl", new Step((player, pos) -> {
            wear(player, pos, true, null, false);
            BlockPos at = player.blockPosition();
            for (BlockPos over : BlockPos.betweenClosed(at.offset(-1, 1, -1), at.offset(1, 1, 1))) {
                Players.level(player).setBlockAndUpdate(over, Blocks.BARRIER.defaultBlockState());
            }
        }, () -> stand(false), () -> around(0.2D)));
        steps.put("fusion_screen_wait", new Step((player, pos) -> screen(player, pos, 8, false), DevShotSteps::openPersonal, NOTHING));
        steps.put("fusion_screen_run", new Step((player, pos) -> screen(player, pos, 0, true), DevShotSteps::openPersonal, NOTHING));
        steps.put("fusion_icons", new Step(DevShotStepsFusion::items, () -> {
            hand(CameraType.FIRST_PERSON);
            var minecraft = Minecraft.getInstance();
            minecraft.setScreen(new InventoryScreen(minecraft.player));
        }, NOTHING));
        steps.put("fusion_menu", new Step((player, pos) -> wear(player, pos, true, null, false),
                () -> Minecraft.getInstance().setScreen(MainMenu.at("hangar")), NOTHING));
        steps.put("fusion_card", new Step(DevShotSteps::lab, DevShots::use, () -> DevShotSteps.labScreen(ResearchNode.FUSION_CORE, null, false, false, false)));
        for (int notches : new int[] {4, 8, 12}) {
            steps.put("fusion_map_" + notches, new Step(DevShotSteps::lab, DevShots::use, () -> {
                DevShotSteps.labScreen(null, null, false, false, false);
                if (Minecraft.getInstance().screen instanceof ResearchLabScreen screen) {
                    // Zooms in where the project lies.
                    screen.mouseScrolled(screen.width * 0.32D, screen.height * 0.715D, 0, notches);
                }
            }));
        }
        steps.put("fusion_world", new Step(DevShotStepsFusion::world, () -> hand(CameraType.FIRST_PERSON), NOTHING));
        steps.put("fusion_hand", new Step(DevShotStepsFusion::items, () -> hand(CameraType.FIRST_PERSON), NOTHING));
        steps.put("fusion_hand_third", new Step(DevShotStepsFusion::items, () -> hand(CameraType.THIRD_PERSON_FRONT), NOTHING));
    }

    /** Fills a world with what is needed to try the core by hand: a port that holds a little less than the core needs, the core, an assembler that can make more, and something to build with. */
    private static void world(ServerPlayer player, BlockPos pos) {
        ready();
        BlockPos at = Players.level(player).getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                Players.level(player).getSharedSpawnPos().offset(24, 0, 24));
        // Facing the player, with stock for all it makes.
        DevShotAssembler.supply(DevShotAssembler.place(player, at.north(4), 5, false, 1000L, net.minecraft.core.Direction.SOUTH), 64);
        ItemStack port = port(player, pos, 9, false).copy();
        NonNullList<ItemStack> items = PortItems.read(port);
        items.set(2, ItemStack.EMPTY);
        PortItems.write(port, items);
        DevShotSteps.research(player, true, ResearchNode.values());
        player.getInventory().clearContent();
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.setEquippedCurio(Wrightports.SLOT, 0, ItemStack.EMPTY));
        int slot = 0;
        for (ItemStack stack : new ItemStack[] {port, new ItemStack(ModItems.FUSION_CORE_MODULE.get()), new ItemStack(ModItems.CONTROLLER.get()),
                new ItemStack(Items.NETHERITE_CHESTPLATE), new ItemStack(Items.ELYTRA), new ItemStack(Items.CHEST), new ItemStack(Items.STONE, 64),
                new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(ModItems.SOLAR_MODULE.get())}) {
            player.getInventory().setItem(slot++, stack);
        }
        Players.teleport(player, Players.level(player), at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 180.0F, 10.0F);
        Levels.setTime(Players.level(player), 1000L);
        player.level().getServer().saveEverything(true, true, true);
    }

    private static Step worn(boolean lit, Item chest, boolean sneak, boolean night) {
        return new Step((player, pos) -> wear(player, pos, lit, chest, night), () -> stand(sneak), () -> around(1.25D));
    }

    private static ItemStack port(ServerPlayer player, BlockPos pos, int percent, boolean lit) {
        DevShotSteps.personal(player, pos);
        DevShotSteps.research(player, true, ResearchNode.PERSONAL_PORT, ResearchNode.SOLAR, ResearchNode.KINETIC, ResearchNode.ENERGY_UPGRADE_3, ResearchNode.CORE_APEX, ResearchNode.FUSION_CORE);
        ItemStack port = player.getItemInHand(InteractionHand.MAIN_HAND);
        PortEnergy.writeItem(port, 0);
        NonNullList<ItemStack> items = PortItems.read(port);
        items.set(2, new ItemStack(ModItems.FUSION_CORE_MODULE.get()));
        PortItems.write(port, items);
        if (lit) {
            PortEnergy.writeItem(port, PortEnergy.itemCapacity(port));
        }
        PortEnergy.writeItem(port, (int) (PortEnergy.itemCapacity(port) * (long) percent / 100L));
        return port;
    }

    private static void screen(ServerPlayer player, BlockPos pos, int percent, boolean lit) {
        ready();
        port(player, pos, percent, lit);
    }

    private static void wear(ServerPlayer player, BlockPos pos, boolean lit, Item chest, boolean night) {
        DevShotSteps.wear(player, pos);
        ItemStack port = port(player, pos, lit ? 30 : 8, lit).copy();
        player.getInventory().clearContent();
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.setEquippedCurio(Wrightports.SLOT, 0, port));
        player.setItemSlot(EquipmentSlot.CHEST, chest == null ? ItemStack.EMPTY : new ItemStack(chest));
        Levels.setTime(Players.level(player), night ? 18000L : 6000L);
        ready();
    }

    /** Back to the player's own eyes after a picture from the side. */
    private static void ready() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> {
            minecraft.setCameraEntity(minecraft.player);
            minecraft.options.hideGui = false;
            minecraft.options.keyShift.setDown(false);
        });
    }

    private static void items(ServerPlayer player, BlockPos pos) {
        DevShotSteps.wear(player, pos);
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.setEquippedCurio(Wrightports.SLOT, 0, ItemStack.EMPTY));
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        player.getInventory().clearContent();
        Item[] all = {ModItems.FUSION_CORE_MODULE.get(), ModItems.SOLAR_MODULE.get(), ModItems.FUEL_MODULE.get(), ModItems.KINETIC_MODULE.get(),
                com.wrights.drone.PartSlot.CORE.item(5)};
        for (int i = 0; i < all.length; i++) {
            player.getInventory().setItem(i, new ItemStack(all[i]));
        }
        ready();
    }

    private static void hand(CameraType type) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.options.setCameraType(type);
        minecraft.options.fov().set(70);
        minecraft.options.hideGui = false;
        Players.select(minecraft.player.getInventory(), 0);
        minecraft.player.setXRot(10.0F);
    }

    private static void stand(boolean sneak) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.options.setCameraType(CameraType.FIRST_PERSON);
        minecraft.options.fov().set(30);
        minecraft.options.hideGui = true;
        minecraft.options.keyShift.setDown(sneak);
    }

    /** One picture from each of {@link #ANGLES}, with a look at the chest {@code height} above the feet. */
    private static void around(double height) {
        aim(0, height);
        DevShots.burst(ANGLES.length, 4, shot -> aim(shot, height));
    }

    private static void aim(int shot, double height) {
        Minecraft minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        player.setYRot(180.0F);
        player.setXRot(0.0F);
        player.yRotO = 180.0F;
        player.yBodyRot = 180.0F;
        player.yBodyRotO = 180.0F;
        player.yHeadRot = 180.0F;
        player.yHeadRotO = 180.0F;
        double side = Math.toRadians(ANGLES[shot][0]);
        double up = Math.toRadians(ANGLES[shot][1]);
        Vec3 look = player.position().add(0.0D, height, 0.0D);
        Vec3 at = look.add(3.0D * Math.sin(side) * Math.cos(up), 3.0D * Math.sin(up), -3.0D * Math.cos(side) * Math.cos(up));
        ArmorStand camera = new ArmorStand(EntityType.ARMOR_STAND, minecraft.level);
        float yaw = (float) Math.toDegrees(Math.atan2(-(look.x - at.x), look.z - at.z));
        Entities.put(camera, at.x, at.y - camera.getEyeHeight(), at.z, yaw, ANGLES[shot][1]);
        camera.yHeadRot = yaw;
        camera.yHeadRotO = yaw;
        minecraft.setCameraEntity(camera);
    }
}
