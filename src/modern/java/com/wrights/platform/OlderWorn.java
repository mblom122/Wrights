package com.wrights.platform;

import com.wrights.WrightsMod;

import java.util.Locale;

import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

/**
 * What a player wore in the Curios slots when an older game version saved them, a wrightport among it. Curios saves
 * it another way now and does not read its old way: it takes the words of that for names of slots, so that what was
 * worn in one slot takes the place of what was worn in the one before. This reads it for Curios, all the slots, and
 * before Curios goes through them. If Curios learns to do so itself, this does nothing.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class OlderWorn {
    private static final String OLD = "StacksHandler";

    private OlderWorn() {
    }

    @SubscribeEvent
    static void onLoad(PlayerEvent.LoadFromFile event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ICuriosItemHandler worn = CuriosApi.getCuriosInventory(player).orElse(null);
        if (worn == null || !misread(worn)) {
            return;
        }
        player.level().getServer().getPlayerList().loadPlayerData(player.nameAndId()).ifPresent(saved ->
                read(worn, saved.getCompoundOrEmpty("neoforge:attachments").getCompoundOrEmpty("curios:inventory"), NbtUtils.getDataVersion(saved)));
        if (misread(worn)) {
            WrightsMod.LOGGER.error("Could not read what {} wore in the older game version", player.getPlainTextName());
        } else {
            WrightsMod.LOGGER.info("Brought what {} wore from the older game version", player.getPlainTextName());
        }
    }

    private static boolean misread(ICuriosItemHandler worn) {
        return worn.getCurios().containsKey(OLD);
    }

    /** Has Curios read what that version of the game saved of it. */
    public static void read(ICuriosItemHandler worn, CompoundTag saved, int version) {
        ListTag slots = new ListTag();
        for (Tag each : saved.getListOrEmpty("Curios")) {
            if (each instanceof CompoundTag slot && slot.get(OLD) instanceof CompoundTag old) {
                CompoundTag named = new CompoundTag();
                named.put(slot.getStringOr("Identifier", ""), slot(old, version));
                slots.add(named);
            }
        }
        if (!slots.isEmpty()) {
            CompoundTag now = new CompoundTag();
            now.put("Curios", slots);
            worn.readTag(now);
        }
    }

    private static CompoundTag slot(CompoundTag old, int version) {
        CompoundTag slot = new CompoundTag();
        slot.putInt("BaseSize", old.getIntOr("SavedBaseSize", 1));
        slot.putInt("Size", old.getCompoundOrEmpty("Stacks").getIntOr("Size", 1));
        slot.put("Stacks", items(old.getCompoundOrEmpty("Stacks"), version));
        slot.put("Cosmetics", items(old.getCompoundOrEmpty("Cosmetics"), version));
        slot.put("Renders", switches(old, "Renders", "Render"));
        slot.put("ActiveStates", switches(old, "ActiveStates", "ActiveState"));
        slot.putBoolean("Cosmetic", old.getBooleanOr("HasCosmetic", false));
        slot.putBoolean("Visible", old.getBooleanOr("Visible", true));
        slot.putBoolean("ToggleRender", old.getBooleanOr("RenderToggle", true));
        slot.putString("DropRule", old.getStringOr("DropRule", "DEFAULT").toLowerCase(Locale.ROOT));
        slot.put("PermanentModifiers", old.getListOrEmpty("PersistentModifiers"));
        return slot;
    }

    private static CompoundTag items(CompoundTag old, int version) {
        CompoundTag items = old.copy();
        ListTag upgraded = new ListTag();
        for (Tag item : old.getListOrEmpty("Items")) {
            upgraded.add(Older.item(item, version));
        }
        items.put("Items", upgraded);
        return items;
    }

    private static ListTag switches(CompoundTag old, String name, String each) {
        ListTag switches = new ListTag();
        for (Tag saved : old.getCompoundOrEmpty(name).getListOrEmpty(name)) {
            switches.add(ByteTag.valueOf(!(saved instanceof CompoundTag one) || one.getBooleanOr(each, true)));
        }
        return switches;
    }
}
