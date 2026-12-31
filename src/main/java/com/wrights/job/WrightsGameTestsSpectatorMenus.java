package com.wrights.job;

import static com.wrights.job.WrightsGameTestsAssembler.*;

import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.drone.CraftDeliveries;
import com.wrights.drone.PartSlot;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.AdvancedAssemblerMenu;
import com.wrights.menu.BasicAssemblerMenu;
import com.wrights.recipe.AssemblerRecipe;

/** A Spectator may look into both assemblers, also into their own, but changes nothing. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSpectatorMenus {
    private static final BlockPos AT = new BlockPos(2, 1, 2);
    private static final int MOVE = AdvancedAssemblerBlockEntity.MOVE_TICKS;

    private WrightsGameTestsSpectatorMenus() {
    }

    /** All that the block, the player and the mouse hold. */
    private static String state(BlockEntity block, ServerPlayer player, AbstractContainerMenu menu) {
        return block.saveWithoutMetadata(player.registryAccess()) + " " + player.getInventory().save(new ListTag()) + " " + menu.getCarried();
    }

    /** The button does nothing for a Spectator, and what it is for in Survival. */
    private static void button(GameTestHelper helper, BlockEntity block, ServerPlayer player, AbstractContainerMenu menu, int id, String what) {
        String before = state(block, player, menu);
        player.setGameMode(GameType.SPECTATOR);
        boolean did = menu.clickMenuButton(player, id);
        player.setGameMode(GameType.SURVIVAL);
        helper.assertTrue(!did && before.equals(state(block, player, menu)), "A Spectator could " + what);
        helper.assertTrue(menu.clickMenuButton(player, id) && !before.equals(state(block, player, menu)), "In Survival one cannot " + what);
    }

    /** Every kind of click on every slot, with an empty hand and with something in it. */
    private static void slots(GameTestHelper helper, BlockEntity block, ServerPlayer player, AbstractContainerMenu menu) {
        for (ItemStack held : new ItemStack[] {ItemStack.EMPTY, WrightItem.tierStack(1), new ItemStack(PartSlot.CORE.item(1), 2)}) {
            menu.setCarried(held.copy());
            String before = state(block, player, menu);
            player.setGameMode(GameType.SPECTATOR);
            for (int slot = 0; slot < menu.slots.size(); slot++) {
                for (ClickType click : new ClickType[] {ClickType.PICKUP, ClickType.QUICK_MOVE, ClickType.SWAP, ClickType.THROW, ClickType.PICKUP_ALL}) {
                    menu.clicked(slot, 0, click, player);
                    helper.assertTrue(before.equals(state(block, player, menu)), "A Spectator changed slot " + slot + " with " + click + " and " + held);
                }
                menu.quickMoveStack(player, slot);
                helper.assertTrue(before.equals(state(block, player, menu)), "A Spectator moved slot " + slot);
            }
            menu.clicked(AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, 0, ClickType.PICKUP, player);
            helper.assertTrue(before.equals(state(block, player, menu)), "A Spectator threw " + held);
            player.setGameMode(GameType.SURVIVAL);
        }
        menu.setCarried(ItemStack.EMPTY);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorPressesNothingInTheAdvancedAssembler(GameTestHelper helper) {
        emptied(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, assembler.energy().getMaxEnergyStored());
            load(assembler, 1, 4);
            load(assembler, 3, 1);
            var menu = assembler.createMenu(1, player.getInventory(), player);
            var recipes = AssemblerRecipe.all(helper.getLevel());
            int component = recipes.indexOf(AssemblerRecipe.making(recipes, ModItems.LIFT_COIL.get()));
            button(helper, assembler, player, menu, AdvancedAssemblerMenu.keep(component, true, false), "keep something in stock");
            button(helper, assembler, player, menu, AdvancedAssemblerMenu.component(component, 1), "order a component");
            button(helper, assembler, player, menu, AdvancedAssemblerMenu.order(1, 2), "order wrights");
            helper.assertTrue(assembler.orders().size() == 3, "In line are " + assembler.orders());
            button(helper, assembler, player, menu, AdvancedAssemblerMenu.cancel(2), "cancel an order");
            player.getInventory().setItem(12, new ItemStack(PartSlot.CORE.item(2), 3));
            button(helper, assembler, player, menu, AdvancedAssemblerMenu.putAllIn(), "put everything in");
            player.getInventory().setItem(13, WrightItem.tierStack(1));
            button(helper, assembler, player, menu, AdvancedAssemblerMenu.putWright(2), "put a wright in");
            run(assembler, MOVE + 10);
            helper.assertTrue(assembler.job() != null, "Nothing is being built");
            button(helper, assembler, player, menu, AdvancedAssemblerMenu.cancelJob(), "cancel the job");
            assembler.homeward().add(new AdvancedAssemblerBlockEntity.Homeward(UUID.randomUUID(), WrightItem.tierStack(2),
                    CraftDeliveries.Hangar.placed(player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(new BlockPos(0, 1, 0)))));
            button(helper, assembler, player, menu, AdvancedAssemblerMenu.take(0), "take a waiting wright");
            player.getInventory().clearContent();
        });
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorMovesNothingInTheAdvancedAssembler(GameTestHelper helper) {
        emptied(helper, player -> {
            var assembler = assembler(helper, player);
            load(assembler, 1, 1);
            assembler.supplies().insertItem(0, new ItemStack(assembler.supplies().belongs(0), 5), false);
            for (int slot : new int[] {0, AdvancedAssemblerBlockEntity.OUT}) {
                assembler.wrights().setStackInSlot(slot, WrightItem.tierStack(2));
            }
            assembler.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.GOODS, new ItemStack(ModItems.CARRY_MODULE.get()));
            player.getInventory().setItem(0, new ItemStack(PartSlot.CORE.item(1), 3));
            player.getInventory().setItem(12, new ItemStack(PartSlot.ROTOR.item(1), 3));
            var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, player.getInventory(), player);
            for (AdvancedAssemblerMenu.Shown shown : AdvancedAssemblerMenu.Shown.values()) {
                menu.show(shown);
                slots(helper, assembler, player, menu);
            }
            player.getInventory().clearContent();
        });
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorPressesNothingInTheBasicAssembler(GameTestHelper helper) {
        emptied(helper, player -> {
            var bench = bench(helper);
            var menu = bench.createMenu(1, player.getInventory(), player);
            var recipes = ((BasicAssemblerMenu) menu).recipes();
            var recipe = AssemblerRecipe.making(recipes, ModItems.LIFT_COIL.get());
            button(helper, bench, player, menu, BasicAssemblerMenu.choose(recipes.indexOf(recipe)), "choose what is made");
            for (int i = 0; i < recipe.takes().size(); i++) {
                bench.make().boxes().setStackInSlot(i, recipe.takes().get(i).copy());
            }
            button(helper, bench, player, menu, BasicAssemblerMenu.MAKE, "make something");
            for (int i = 0; i < BasicAssemblerBlockEntity.ticks(recipe, node -> true) + 2; i++) {
                BasicAssemblerBlockEntity.serverTick(bench.getLevel(), bench.getBlockPos(), bench.getBlockState(), bench);
            }
            button(helper, bench, player, menu, BasicAssemblerMenu.TAKE, "take what was made");
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.tierStack(1));
            for (PartSlot part : PartSlot.values()) {
                for (int slot = BasicAssemblerBlockEntity.PARTS; slot < BasicAssemblerBlockEntity.RESULT; slot++) {
                    if (bench.items().insertItem(slot, new ItemStack(part.item(2), part.perWright()), false).isEmpty()) {
                        break;
                    }
                }
            }
            button(helper, bench, player, menu, BasicAssemblerMenu.START, "start a wright");
            button(helper, bench, player, menu, BasicAssemblerMenu.STOP, "stop the work");
            player.getInventory().clearContent();
        });
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorMovesNothingInTheBasicAssembler(GameTestHelper helper) {
        emptied(helper, player -> {
            var bench = bench(helper);
            var menu = (BasicAssemblerMenu) bench.createMenu(1, player.getInventory(), player);
            var recipe = AssemblerRecipe.making(menu.recipes(), PartSlot.CORE.item(2));
            bench.make().choose(recipe);
            for (int i = 0; i < recipe.takes().size(); i++) {
                bench.make().boxes().setStackInSlot(i, recipe.takes().get(i).copy());
            }
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.RESULT, WrightItem.tierStack(2));
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.RETURNED, new ItemStack(PartSlot.CORE.item(1)));
            player.getInventory().setItem(0, new ItemStack(PartSlot.CORE.item(1), 3));
            player.getInventory().setItem(12, WrightItem.tierStack(1));
            for (int page : new int[] {BasicAssemblerMenu.BUILD_PAGE, BasicAssemblerMenu.MAKE_PAGE}) {
                player.setGameMode(GameType.SPECTATOR);
                helper.assertTrue(menu.clickMenuButton(player, page) && menu.makePage() == (page == BasicAssemblerMenu.MAKE_PAGE), "A Spectator cannot look at page " + page);
                player.setGameMode(GameType.SURVIVAL);
                slots(helper, bench, player, menu);
            }
            player.getInventory().clearContent();
        });
    }

    /** Whatever happens, no block is left with things in it, which a test beside this one could find on the ground. */
    private static void emptied(GameTestHelper helper, Consumer<ServerPlayer> body) {
        online(helper, player -> {
            try {
                body.accept(player);
            } finally {
                helper.forEveryBlockInStructure(at -> {
                    var pos = helper.absolutePos(at);
                    if (helper.getLevel().getBlockEntity(pos) instanceof AdvancedAssemblerBlockEntity || helper.getLevel().getBlockEntity(pos) instanceof BasicAssemblerBlockEntity) {
                        helper.getLevel().removeBlockEntity(pos);
                        helper.getLevel().removeBlock(pos, false);
                    }
                });
            }
        });
    }

    private static BasicAssemblerBlockEntity bench(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.BASIC_ASSEMBLER.get());
        return WrightsGameTestsHelp.blockEntity(helper, AT);
    }
}
