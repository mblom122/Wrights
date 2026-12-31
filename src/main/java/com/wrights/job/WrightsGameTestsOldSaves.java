package com.wrights.job;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.item.RoleChestItem;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.StorageLedger;
import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;

/**
 * What older versions of the mod saved is read by this one with nothing lost. The files under
 * {@code data/wrights/old_saves} were written by those versions themselves, each run with one more test that tagged
 * chests, gave them rules, lines, a name and a label, filled a Wrights chest, and wrote out, while a wright was
 * carrying a load: the storage ledger as it goes into the world's save, the chest as it goes into its chunk, and
 * the chest as the item it is carried as. They hold everything else that version's tests had tagged as well.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOldSaves {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");

    private WrightsGameTestsOldSaves() {
    }

    private static CompoundTag read(String version) {
        try (var in = WrightsGameTestsOldSaves.class.getResourceAsStream("/data/wrights/old_saves/" + version + ".nbt")) {
            if (in == null) {
                throw new IllegalStateException("No old save of " + version);
            }
            return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @param packed the version carried a filled chest as one item with everything in it
     */
    private static void loads(GameTestHelper helper, String version, boolean packed) {
        ServerLevel level = helper.getLevel();
        var registries = level.registryAccess();
        CompoundTag save = read(version);
        CompoundTag saved = Nbt.getCompound(save, "ledger");
        StorageLedger ledger = StorageLedger.load(saved, registries);
        int chests = Nbt.getList(saved, "chests", Tag.TAG_COMPOUND).size();
        int trips = Nbt.getList(saved, "trips", Tag.TAG_COMPOUND).size();
        helper.assertTrue(chests > 3 && ledger.all().size() == chests, version + ": " + ledger.all().size() + " of " + chests + " tagged chests were read");
        helper.assertTrue(trips > 0 && ledger.trips().size() == trips, version + ": " + ledger.trips().size() + " of " + trips + " hauls were read");

        // The chests the old version set up for this, by where they stood.
        BlockPos origin = BlockPos.of(Nbt.getLong(save, "origin"));
        UUID owner = Nbt.getUUID(save, "owner");
        ChestTag dump = ledger.tag(GlobalPos.of(level.dimension(), origin.offset(2, 1, 0)));
        ChestTag store = ledger.tag(GlobalPos.of(level.dimension(), origin.offset(0, 1, 2)));
        ChestTag request = ledger.tag(GlobalPos.of(level.dimension(), origin.offset(2, 1, 2)));
        helper.assertTrue(dump != null && store != null && request != null, version + ": a chest is gone: " + dump + " " + store + " " + request);
        helper.assertTrue(dump.role() == ChestRole.DUMP && dump.owner().equals(owner) && dump.port() != null, version + ": the dump chest is " + dump);
        helper.assertTrue(store.role() == ChestRole.STORAGE && store.name().equals("Stone room") && store.priority() == 3, version + ": the storage chest is " + store);
        helper.assertTrue(store.filter().rules().equals(List.of(new ChestFilter.Rule(false, false, DIRT), new ChestFilter.Rule(true, false, COBBLE),
                new ChestFilter.Rule(true, true, ResourceLocation.parse("c:ores")))), version + ": its rules are " + store.filter().rules());
        helper.assertTrue(!store.label().glow() && store.label().color() == 4 && ResourceLocation.parse("minecraft:diamond").equals(store.label().icon()),
                version + ": its label is " + store.label());
        helper.assertTrue(request.role() == ChestRole.REQUEST && request.filter().wanted().equals(Map.of(DIRT, 12, ResourceLocation.parse("minecraft:torch"), 64)),
                version + ": the request chest asks for " + request.filter().wanted());
        // What no old version knew of is as if never set.
        helper.assertTrue(store.restRules() == null && store.restLines() == null && store.fuel() == null, version + ": the storage chest has " + store);

        // The load a wright was carrying: every item of the 40 is in the dump chest, in the storage chest or on a wright.
        HaulTrip flying = ledger.trip(Nbt.getUUID(save, "trip"));
        helper.assertTrue(flying != null && flying.item() == Items.COBBLESTONE && flying.carried() == Nbt.getInt(save, "carried") && flying.carried() > 0,
                version + ": the haul in flight is " + (flying == null ? null : flying.carried() + " " + flying.item()));
        helper.assertTrue(flying.source().equals(dump.pos()) && flying.target().equals(store.pos()) && flying.port().equals(dump.port()), version + ": it flies from " + flying.source());
        int carried = 0;
        for (HaulTrip trip : ledger.trips()) {
            if (trip.port().equals(dump.port())) {
                for (ItemStack stack : trip.cargo()) {
                    helper.assertTrue(stack.is(Items.COBBLESTONE), version + ": a wright carries " + stack);
                    carried += stack.getCount();
                }
            }
        }
        int all = Nbt.getInt(save, "in_dump") + Nbt.getInt(save, "in_store") + carried;
        helper.assertTrue(all == 40, version + ": " + all + " of 40 cobblestone are accounted for");

        // Saved again by this version and read once more, it is the same.
        StorageLedger again = StorageLedger.load(ledger.save(new CompoundTag(), registries), registries);
        helper.assertTrue(again.all().size() == chests && again.trips().size() == trips, version + ": saved again it has " + again.all().size() + " chests");
        helper.assertTrue(store.equals(again.tag(store.pos())) && request.equals(again.tag(request.pos())), version + ": saved again the chests differ");
        helper.assertTrue(again.trip(flying.id()).carried() == flying.carried(), version + ": saved again the haul carries " + again.trip(flying.id()).carried());

        // The Wrights chest as its chunk held it, put where this test stands.
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(at, ModBlocks.roleChest(ChestRole.STORAGE).get().defaultBlockState());
        CompoundTag block = Nbt.getCompound(save, "chest").copy();
        block.putInt("x", at.getX());
        block.putInt("y", at.getY());
        block.putInt("z", at.getZ());
        BlockEntity loaded = BlockEntity.loadStatic(at, level.getBlockState(at), block, registries);
        helper.assertTrue(loaded instanceof RoleChestBlockEntity, version + ": the chest was read as " + loaded);
        RoleChestBlockEntity chest = (RoleChestBlockEntity) loaded;
        ItemStack pick = chest.inside().getItem(5);
        helper.assertTrue(chest.inside().getItem(0).is(Items.IRON_INGOT) && chest.inside().getItem(0).getCount() == 64, version + ": slot 0 holds " + chest.inside().getItem(0));
        helper.assertTrue(pick.is(Items.DIAMOND_PICKAXE) && pick.get(DataComponents.CUSTOM_NAME) != null && pick.get(DataComponents.CUSTOM_NAME).getString().equals("Old pick"),
                version + ": slot 5 holds " + pick);
        helper.assertTrue(owner.equals(chest.owner()), version + ": the chest belongs to " + chest.owner());
        int held = 0;
        for (int slot = 0; slot < chest.inside().getContainerSize(); slot++) {
            held += chest.inside().getItem(slot).getCount();
        }
        helper.assertTrue(held == 65, version + ": the chest holds " + held + " items, not 65");

        // The chest as an item.
        ListTag drops = Nbt.getList(save, "drops", Tag.TAG_COMPOUND);
        helper.assertTrue(!drops.isEmpty(), version + ": no chest item was saved");
        for (int i = 0; i < drops.size(); i++) {
            ItemStack drop = Stacks.parse(registries, Nbt.getCompound(drops, i)).orElse(ItemStack.EMPTY);
            helper.assertTrue(!drop.isEmpty(), version + ": a chest item could not be read: " + Nbt.getCompound(drops, i));
            if (!packed) {
                continue;
            }
            helper.assertTrue(RoleChestItem.filled(drop) && RoleChestItem.unknown(drop) == 0, version + ": the chest item is not filled, or holds what cannot be read");
            long iron = 0;
            long picks = 0;
            for (RoleChestItem.Held inside : RoleChestItem.held(drop, registries)) {
                iron += inside.item().is(Items.IRON_INGOT) ? inside.count() : 0;
                picks += inside.item().is(Items.DIAMOND_PICKAXE) && inside.item().get(DataComponents.CUSTOM_NAME) != null ? inside.count() : 0;
            }
            helper.assertTrue(iron == 64 && picks == 1, version + ": the chest item holds " + iron + " iron and " + picks + " named picks");
            ChestTag bare = new ChestTag(GlobalPos.of(level.dimension(), at), null, owner, null, ChestRole.STORAGE, ChestFilter.any(), 0, "", false);
            ChestTag restored = RoleChestItem.restore(drop, bare);
            helper.assertTrue(restored.name().equals("Packed") && restored.filter().rules().equals(List.of(new ChestFilter.Rule(true, false, ResourceLocation.parse("minecraft:iron_ingot")))),
                    version + ": the chest item's set-up is " + restored);
        }
        WrightsMod.LOGGER.info("Old save of {}: {} tagged chests and {} hauls read, {} items on wrights, the chest and its item whole", version, chests, trips, carried);
        helper.succeed();
    }

    /** The version that was pushed as the branch's tip: network version 10. */
    @GameTest(template = "test_empty")
    public static void whatThePushedVersionSavedIsReadWithNothingLost(GameTestHelper helper) {
        loads(helper, "a69bef8", true);
    }

    /** The version that brought Stack Upgrades: network version 7, before a filled chest was carried as one item. */
    @GameTest(template = "test_empty")
    public static void whatTheStackUpgradeVersionSavedIsReadWithNothingLost(GameTestHelper helper) {
        loads(helper, "9e03d39", false);
    }
}
