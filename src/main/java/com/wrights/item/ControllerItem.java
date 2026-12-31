package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintClientFlags;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.job.JobManager;
import com.wrights.platform.Players;
import com.wrights.util.Messages;

@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public class ControllerItem extends Item {
    public ControllerItem(Properties properties) {
        super(properties);
    }

    /** Whether this controller has module slots. The Creative Controller does not need them. */
    protected boolean modular() {
        return true;
    }

    public static boolean isHeld(Player player) {
        return player.getMainHandItem().getItem() instanceof ControllerItem
                || player.getOffhandItem().getItem() instanceof ControllerItem;
    }

    /** In a hand or on the hotbar. Enough for what is chosen in a menu and for settings; a click in the world needs {@link #isHeld}. */
    public static boolean isReady(Player player) {
        return isHeld(player) || hotbarSlot(player) >= 0;
    }

    /** The place on the hotbar that holds a controller, the one in the hand before the others, or -1. */
    public static int hotbarSlot(Player player) {
        return hotbarSlot(Players.slot(player.getInventory()), slot -> player.getInventory().getItem(slot).getItem() instanceof ControllerItem);
    }

    static int hotbarSlot(int selected, java.util.function.IntPredicate controller) {
        if (controller.test(selected)) {
            return selected;
        }
        return java.util.stream.IntStream.range(0, net.minecraft.world.entity.player.Inventory.getSelectionSize()).filter(controller).findFirst().orElse(-1);
    }

    /** In a hand or anywhere in the inventory. Enough for running jobs from the menu. What aims in the world needs {@link #isHeld}. */
    public static boolean isCarried(Player player) {
        return isHeld(player) || player.getInventory().contains(stack -> stack.getItem() instanceof ControllerItem);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide() || !(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }
        if (BlueprintSessions.suppressController(player)) {
            return InteractionResult.SUCCESS;
        }
        quietLegacy(player);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.success(stack);
        }
        if (BlueprintSessions.suppressController(serverPlayer)) {
            return InteractionResultHolder.success(stack);
        }
        quietLegacy(serverPlayer);
        if (serverPlayer.isShiftKeyDown()) {
            boolean stopped = JobManager.cancel(serverPlayer, true);
            if (!stopped) {
                Messages.actionBar(serverPlayer, "message.wrights.nothing_to_stop");
            }
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wrights.controller.hint.menu").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wrights.controller.hint.tool").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wrights.controller.hint.modes").withStyle(ChatFormatting.GRAY));
        GlobalPos linked = stack.get(ModDataComponents.AE_LINK.get());
        if (linked != null) {
            tooltip.add(Component.translatable(
                    "item.wrights.controller.linked",
                    linked.pos().getX(),
                    linked.pos().getY(),
                    linked.pos().getZ()).withStyle(ChatFormatting.AQUA));
        }
        ControllerData data = ControllerData.from(stack);
        if (data.hasSchematic()) {
            tooltip.add(Component.translatable(
                    "item.wrights.controller.stored",
                    data.sizeX(),
                    data.sizeY(),
                    data.sizeZ(),
                    (long) data.sizeX() * data.sizeY() * data.sizeZ(),
                    data.blockCount()).withStyle(ChatFormatting.GREEN));
        }
        if (!modular()) {
            return;
        }
        List<ItemStack> modules = ControllerModules.of(stack);
        if (modules.isEmpty()) {
            return;
        }
        tooltip.add(Component.translatable("item.wrights.controller.modules", modules.size(), ControllerModules.SLOTS)
                .withStyle(ChatFormatting.GRAY));
        for (ItemStack module : modules) {
            tooltip.add(Component.literal("  ").append(module.getHoverName()).withStyle(ChatFormatting.AQUA));
        }
        tooltip.add(Component.translatable("item.wrights.controller.modules_take").withStyle(ChatFormatting.DARK_GRAY));
    }

    /**
     * In the inventory: right-click the controller with an empty cursor to take out a module it still holds, the way a bundle gives up an item.
     */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
        if (!modular() || action != ClickAction.SECONDARY || !slot.allowModification(player)) {
            return false;
        }
        if (other.getItem() instanceof ControllerModuleItem) {
            if (player.level().isClientSide()) {
                Players.tell(player, Component.translatable("item.wrights.scanning_module.use"), true);
            }
            // The click is used up, so the module does not swap places with the controller.
            return true;
        }
        if (other.isEmpty()) {
            ItemStack out = ControllerModules.takeLast(stack);
            if (out.isEmpty()) {
                return false;
            }
            access.set(out);
            slot.setChanged();
            player.playSound(SoundEvents.ITEM_FRAME_REMOVE_ITEM, 0.8F, 1.2F);
            return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        // The tool of the controller has used this click, with the controller in either hand.
        if (event.getEntity() instanceof ServerPlayer player && com.wrights.network.ControllerClicks.taken(player, event.getPos()) && isHeld(player)) {
            event.setUseBlock(TriState.FALSE);
            event.setUseItem(TriState.FALSE);
            return;
        }
        if (!(event.getItemStack().getItem() instanceof ControllerItem)) {
            return;
        }
        // A wrightport opens its screen whatever tool or blueprint mode the controller is in.
        if (com.wrights.block.WrightportBlock.isPort(event.getLevel(), event.getPos())
                || event.getLevel().getBlockState(event.getPos()).getBlock() instanceof com.wrights.block.ResearchLabBlock) {
            event.setUseBlock(TriState.TRUE);
            event.setUseItem(TriState.FALSE);
            return;
        }
        // A plain right-click opens a chest or other block that holds items, as with any item in hand.
        // Sneaking, the click is the controller's. A click that a tool wants for itself never gets here: see ControllerClicks.
        if (!event.getEntity().isShiftKeyDown() && opens(event.getLevel(), event.getPos())) {
            event.setUseBlock(TriState.TRUE);
            event.setUseItem(TriState.FALSE);
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player && BlueprintSessions.suppressController(player)) {
            event.setUseBlock(TriState.FALSE);
            event.setUseItem(TriState.FALSE);
            return;
        }
        if (event.getLevel().isClientSide() && BlueprintClientFlags.suppressController) {
            event.setUseBlock(TriState.FALSE);
            event.setUseItem(TriState.FALSE);
            return;
        }
        event.setUseBlock(TriState.FALSE);
        event.setUseItem(TriState.TRUE);
    }

    /** True for a block that opens a screen of its own contents: a chest, a barrel, a furnace, one of the mod's chests. */
    public static boolean opens(Level level, net.minecraft.core.BlockPos pos) {
        return level.getBlockEntity(pos) instanceof net.minecraft.world.MenuProvider;
    }

    public static void quietLegacy(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof ControllerItem)) {
                continue;
            }
            ControllerData data = ControllerData.from(stack);
            ControllerData cleared = data.withoutSelection();
            if (cleared != data) {
                ControllerData.write(stack, cleared);
            }
        }
    }
}
