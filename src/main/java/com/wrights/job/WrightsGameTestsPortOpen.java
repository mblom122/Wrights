package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.HangarOps;
import com.wrights.drone.PersonalHangars;
import com.wrights.drone.PlacedPortManage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightLedger;
import com.wrights.drone.WrightportOps;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.menu.WrightportMenu;
import com.wrights.platform.Chunks;
import com.wrights.platform.Players;

/** The screen of a port that is opened from the menu, by a player who does not stand by it. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPortOpen {
    /** Chunks around them that the players here see. */
    private static final int SIGHT = 4;

    private WrightsGameTestsPortOpen() {
    }

    /** Someone who can open screens and has a part of the world sent to them. */
    private static final class Visitor extends FakePlayer {
        private final List<Component> told = new ArrayList<>();

        Visitor(GameTestHelper helper, String name, BlockPos at) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
            stand(at);
        }

        void stand(BlockPos at) {
            setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        }

        @Override
        public ChunkTrackingView getChunkTrackingView() {
            return ChunkTrackingView.of(Chunks.at(blockPosition()), SIGHT);
        }

        @Override
        public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider menu, java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> extra) {
            containerMenu = menu.createMenu(1, getInventory(), this);
            return java.util.OptionalInt.of(1);
        }

        @Override
        //? if >=26.1 {
        /*public void sendSystemMessage(Component message, boolean bar) {
        *///?} else {
        public void displayClientMessage(Component message, boolean bar) {
        //?}
            told.add(message);
        }

        boolean open() {
            return containerMenu != inventoryMenu;
        }

        /** What the game does each tick to a player with a screen open. */
        void look() {
            if (!containerMenu.stillValid(this)) {
                closeContainer();
                containerMenu = inventoryMenu;
            }
        }

        int has(net.minecraft.world.item.Item item) {
            return getInventory().countItem(item);
        }
    }

    private static WrightportBlockEntity port(GameTestHelper helper, BlockPos pos, UUID owner) {
        var level = helper.getLevel();
        level.setBlockAndUpdate(pos, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(pos);
        port.assignOwner(owner, "Owner");
        port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(2), null).addWright(WrightItem.tierStack(3), null));
        port.modules().setItem(0, new ItemStack(ModItems.SOLAR_MODULE.get()));
        port.modules().setItem(PortItems.FUEL, new ItemStack(Items.COAL, 10));
        return port;
    }

    @GameTest(template = "test_empty")
    public static void onlyTheOwnerOpensAPortFromAfar(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var owner = new Visitor(helper, "Owner", pos.offset(40, 3, 0));
        var other = new Visitor(helper, "Other", pos.offset(1, 0, 0));
        port(helper, pos, owner.getUUID());
        PlacedPortManage.open(owner, pos);
        helper.assertTrue(owner.containerMenu instanceof WrightportMenu menu && menu.pos().equals(pos) && menu.stillValid(owner), "The owner could not open it");
        owner.look();
        helper.assertTrue(owner.open(), "It closed by itself");
        PlacedPortManage.open(other, pos);
        helper.assertTrue(!other.open(), "Someone else opened it from the menu");
        owner.closeContainer();
        owner.containerMenu = owner.inventoryMenu;
        owner.setGameMode(GameType.SPECTATOR);
        PlacedPortManage.open(owner, pos);
        helper.assertTrue(!owner.open(), "A spectator opened it");
        helper.succeed();
    }

    /** Asking for one far away again and again loads nothing, whether there is a port or not, and the player is told. */
    @GameTest(template = "test_empty")
    public static void aPortOutOfReachIsNotOpenedAndLoadsNoChunk(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var owner = new Visitor(helper, "Owner", pos);
        BlockPos far = pos.east(16 * 5120);
        var ledger = WrightLedger.get(level.getServer());
        ledger.remember(owner.getUUID(), level.dimension(), far, 2, "Far", 4, true);
        try {
            int before = level.getChunkSource().getLoadedChunksCount();
            for (int i = 0; i < 50; i++) {
                PlacedPortManage.open(owner, far.east(16 * i));
            }
            helper.assertTrue(level.getChunkSource().getLoadedChunksCount() == before && !level.isLoaded(far), "It loaded a chunk");
            helper.assertTrue(!owner.open() && !owner.told.isEmpty(), "It opened, or nobody said why not");
            helper.assertTrue(ledger.listed(owner.getUUID()).size() == 1, "The port was forgotten");
        } finally {
            ledger.forget(level.dimension(), far);
        }
        // Loaded by others, but not in the part of the world this player has.
        port(helper, pos, owner.getUUID());
        owner.stand(pos.offset(16 * (SIGHT + 4), 0, 0));
        PlacedPortManage.open(owner, pos);
        helper.assertTrue(!owner.open(), "It opened a port the player's game does not have");
        owner.stand(pos.offset(20, 0, 0));
        PlacedPortManage.open(owner, pos);
        helper.assertTrue(owner.open(), "It did not open when they came closer");
        owner.stand(pos.offset(16 * (SIGHT + 4), 0, 0));
        owner.look();
        helper.assertTrue(!owner.open(), "It stayed open when they went away");
        helper.succeed();
    }

    /** Everything of the port, in the hands and the bags of the players and on the ground. */
    private static int count(GameTestHelper helper, BlockPos pos, net.minecraft.world.item.Item item, Visitor... players) {
        int sum = 0;
        if (helper.getLevel().getBlockEntity(pos) instanceof WrightportBlockEntity port) {
            sum += in(port.moduleList(), item) + (item == ModItems.WRIGHT.get() ? port.swarm().units().size() : 0);
        }
        for (Visitor player : players) {
            sum += player.has(item) + (player.containerMenu.getCarried().is(item) ? player.containerMenu.getCarried().getCount() : 0);
        }
        for (ItemEntity drop : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(6))) {
            ItemStack stack = drop.getItem();
            sum += stack.is(item) ? stack.getCount() : 0;
            if (stack.is(ModBlocks.WRIGHTPORT_ITEM.get())) {
                sum += in(PortItems.read(stack), item) + (item == ModItems.WRIGHT.get() ? Swarm.from(stack).units().size() : 0);
            }
        }
        return sum;
    }

    private static int in(List<ItemStack> stacks, net.minecraft.world.item.Item item) {
        return stacks.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static void all(GameTestHelper helper, String when, BlockPos pos, Visitor... players) {
        int coal = count(helper, pos, Items.COAL, players);
        int solar = count(helper, pos, ModItems.SOLAR_MODULE.get(), players);
        int wrights = count(helper, pos, ModItems.WRIGHT.get(), players);
        helper.assertTrue(coal == 10 && solar == 1 && wrights == 2, when + ": " + coal + " coal, " + solar + " modules and " + wrights + " wrights");
    }

    /** Someone else breaks the port while its owner has it open from afar with some of its coal in the hand. */
    @GameTest(template = "test_empty")
    public static void aBrokenPortClosesAndNothingIsLostOrDoubled(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var owner = new Visitor(helper, "Owner", pos.offset(30, 3, 0));
        port(helper, pos, owner.getUUID());
        PlacedPortManage.open(owner, pos);
        var menu = (WrightportMenu) owner.containerMenu;
        menu.clicked(WrightportMenu.FUEL_SLOT, 1, ClickType.PICKUP, owner);
        helper.assertTrue(menu.getCarried().getCount() == 5, "Half of the coal should be in the hand: " + menu.getCarried());
        all(helper, "Before", pos, owner);
        level.destroyBlock(pos, true);
        // A new port on the same spot in the same moment is another port.
        level.setBlockAndUpdate(pos, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        ((WrightportBlockEntity) level.getBlockEntity(pos)).assignOwner(owner.getUUID(), "Owner");
        helper.assertTrue(!menu.stillValid(owner), "The screen of the old port works on the new one");
        owner.look();
        helper.assertTrue(!owner.open() && owner.has(Items.COAL) == 5, "It did not close, or the coal in the hand is gone: " + owner.has(Items.COAL));
        all(helper, "After", pos, owner);
        // A click that was on its way does nothing any more.
        WrightportOps.apply(owner, menu, HangarOps.TAKE, 0);
        all(helper, "After a late click", pos, owner);
        level.removeBlock(pos, false);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(6)).forEach(ItemEntity::discard);
        helper.succeed();
    }

    /** One has it open from afar and another stands at the block, and both go for the same things. */
    @GameTest(template = "test_empty")
    public static void twoPlayersWithTheSamePortOpenLoseAndDoubleNothing(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var owner = new Visitor(helper, "Owner", pos.offset(30, 3, 0));
        var other = new Visitor(helper, "Other", pos.offset(1, 0, 0));
        var port = port(helper, pos, owner.getUUID());
        PlacedPortManage.open(owner, pos);
        other.openMenu(port);
        var far = (WrightportMenu) owner.containerMenu;
        var near = (WrightportMenu) other.containerMenu;
        far.clicked(WrightportMenu.MODULE_START, 0, ClickType.QUICK_MOVE, owner);
        near.clicked(WrightportMenu.MODULE_START, 0, ClickType.QUICK_MOVE, other);
        all(helper, "The module", pos, owner, other);
        far.clicked(WrightportMenu.FUEL_SLOT, 1, ClickType.PICKUP, owner);
        near.clicked(WrightportMenu.FUEL_SLOT, 0, ClickType.PICKUP, other);
        all(helper, "The coal in their hands", pos, owner, other);
        far.clicked(WrightportMenu.FUEL_SLOT, 0, ClickType.PICKUP, owner);
        near.clicked(WrightportMenu.FUEL_SLOT, 0, ClickType.PICKUP, other);
        all(helper, "The coal put back", pos, owner, other);
        for (int i = 0; i < 3; i++) {
            WrightportOps.apply(owner, far, HangarOps.TAKE, 0);
            WrightportOps.apply(other, near, HangarOps.TAKE, 0);
            all(helper, "Wrights, round " + i, pos, owner, other);
        }
        helper.assertTrue(port.swarm().units().isEmpty(), "There are still wrights in the port");
        for (Visitor player : new Visitor[] {owner, other, owner, other}) {
            for (int slot = WrightportMenu.PLAYER_INV_START; slot < WrightportMenu.HOTBAR_END; slot++) {
                if (player.containerMenu.getSlot(slot).getItem().is(ModItems.WRIGHT.get())) {
                    player.containerMenu.clicked(slot, 0, ClickType.QUICK_MOVE, player);
                }
            }
            all(helper, "Wrights put back", pos, owner, other);
        }
        helper.assertTrue(port.swarm().units().size() == 2, "Not both are back: " + port.swarm().units().size());
        helper.getLevel().removeBlock(pos, false);
        helper.succeed();
    }

    /** The port the player carries opens from its place in the bag, and from no other place. */
    @GameTest(template = "test_empty")
    public static void thePersonalPortOpensFromTheMenu(GameTestHelper helper) {
        var owner = new Visitor(helper, "Owner", helper.absolutePos(new BlockPos(1, 1, 1)));
        owner.getInventory().setItem(12, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
        owner.getInventory().setItem(13, new ItemStack(Items.COAL));
        for (int[] place : new int[][] {{WrightportPlaces.BAG, 13}, {WrightportPlaces.BAG, -1}, {WrightportPlaces.BAG, 4000}, {99, 12}, {WrightportPlaces.CURIO, 7}}) {
            PersonalHangars.openFromMenu(owner, place[0], place[1]);
            helper.assertTrue(!owner.open(), "Place " + place[0] + ", " + place[1] + " opened");
        }
        PersonalHangars.openFromMenu(owner, WrightportPlaces.BAG, 12);
        helper.assertTrue(owner.containerMenu instanceof PersonalHangarMenu menu && menu.index() == 12, "It did not open");
        owner.look();
        helper.assertTrue(owner.open(), "It closed by itself");
        owner.getInventory().setItem(12, ItemStack.EMPTY);
        owner.look();
        helper.assertTrue(!owner.open(), "It stayed open without the port");
        helper.succeed();
    }

    /** Shift + B asks for the first port the player carries, and the server refuses what the menu may not open either. */
    @GameTest(template = "test_empty")
    public static void theKeyOpensThePortInTheHandBeforeTheOneInTheBag(GameTestHelper helper) {
        var owner = new Visitor(helper, "Owner", helper.absolutePos(new BlockPos(1, 1, 1)));
        helper.assertTrue(WrightportPlaces.list(owner).isEmpty(), "There is a port already");
        PersonalHangars.openFromMenu(owner, WrightportPlaces.MAIN, Players.slot(owner.getInventory()));
        helper.assertTrue(!owner.open(), "It opened with no port");
        owner.getInventory().setItem(30, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
        helper.assertTrue(WrightportPlaces.list(owner).get(0).equals(new WrightportPlaces.Spot(WrightportPlaces.BAG, 30)), "Not the one in the bag");
        owner.getInventory().setItem(Players.slot(owner.getInventory()), new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
        var first = WrightportPlaces.list(owner).get(0);
        helper.assertTrue(first.kind() == WrightportPlaces.MAIN, "Not the one in the hand");
        owner.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        PersonalHangars.openFromMenu(owner, first.kind(), first.index());
        helper.assertTrue(!owner.open(), "It opened in Spectator");
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        PersonalHangars.openFromMenu(owner, first.kind(), first.index());
        helper.assertTrue(owner.containerMenu instanceof PersonalHangarMenu menu && menu.index() == first.index(), "It did not open");
        helper.succeed();
    }
}
