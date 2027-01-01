package com.wrights.job;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.AdventureModePredicate;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.Connection;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.minecraft.advancements.critereon.BlockPredicate;
//? if >=26.1 {
/*import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.network.ConfigSync;

import java.lang.reflect.Proxy;
import java.util.Optional;
*///?}

import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

/** What the tests ask of the game in another way in each version. */
public final class WrightsGameTestsHelp {
    private WrightsGameTestsHelp() {
    }

    /** The block's contents, in the test's own coordinates. */
    @SuppressWarnings("unchecked")
    public static <T extends BlockEntity> T blockEntity(GameTestHelper helper, BlockPos pos) {
        return (T) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }

    /** Sends the player to another dimension, as a portal does. */
    public static Entity send(ServerPlayer player, ServerLevel level, Vec3 to) {
        var trip = new DimensionTransition(level, to, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING);
        //? if >=26.1 {
        /*return player.teleport(trip);
        *///?} else {
        return player.changeDimension(trip);
        //?}
    }

    /** Every enchantment there is. */
    public static HolderLookup.RegistryLookup<Enchantment> enchantments(ServerLevel level) {
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    }

    /**
     * A number from 0 to 8 that no other test near this one has, for a height of its own. It follows from where the test stands. A
     * count of the tests that have begun would not do: from 26.1 each waits for its own chunks, so on a slow machine they begin in any order.
     */
    public static int height(GameTestHelper helper) {
        BlockPos corner = helper.absolutePos(BlockPos.ZERO);
        // An empty test is 3 wide, with 5 to the next one and 6 to the next row.
        return Math.floorMod(Math.floorDiv(corner.getX(), 8) + 3 * Math.floorDiv(corner.getZ(), 9), 9);
    }

    /** Moves the border so that nothing near the test may be used. What it gives back puts the border back. */
    public static Runnable shutOut(ServerLevel level, BlockPos pos) {
        WorldBorder border = level.getWorldBorder();
        double x = border.getCenterX(), z = border.getCenterZ(), size = border.getSize();
        border.setCenter(pos.getX() + 5000.0D, pos.getZ());
        border.setSize(16.0D);
        return () -> {
            border.setCenter(x, z);
            border.setSize(size);
        };
    }

    //? if >=26.1 {
    /*public static ServerPlayer join(GameTestHelper helper, GameProfile profile, Connection connection) {
        connect(connection);
        var server = helper.getLevel().getServer();
        var list = server.getPlayerList();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        // The game reads what was saved before it lets the player in.
        Optional<ValueInput> saved = list.loadPlayerData(new NameAndId(profile)).map(tag -> TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), tag));
        ServerLevel level = saved.flatMap(in -> in.read(ServerPlayer.SavedPosition.MAP_CODEC)).flatMap(ServerPlayer.SavedPosition::dimension).map(server::getLevel).orElse(helper.getLevel());
        ServerPlayer player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        saved.ifPresent(player::load);
        EventHooks.firePlayerLoadingEvent(player, list, player.getStringUUID());
        list.placeNewPlayer(connection, player, cookie);
        saved.ifPresent(in -> {
            player.loadAndSpawnEnderPearls(in);
            player.loadAndSpawnParentVehicle(in);
        });
        // Nothing can hurt a player whose own game has not said that it is ready.
        player.connection.markClientLoaded();
        return player;
    }

    public static final String COOKED = "cooking_time_spent";
    public static final boolean LEAVES_CHUNKS_OUT = false;
    public static final boolean NETWORKS_CUT = true;

    private static void connect(Connection connection) {
        NetworkRegistry.configureMockConnection(connection);
        // The game wants to know which configs were sent when the player came. Nobody is there to get them.
        ConfigSync.syncAllConfigs((ServerConfigurationPacketListener) Proxy.newProxyInstance(WrightsGameTestsHelp.class.getClassLoader(), new Class<?>[] {ServerConfigurationPacketListener.class},
                (self, method, values) -> method.getName().equals("getConnection") ? connection : null));
    }

    public static final SlotAccess NO_SLOT = SlotAccess.of(() -> ItemStack.EMPTY, stack -> { });

    public static GameTestAssertException wrong(String message) { return new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0); }

    public static void replaceRecipes(ServerLevel level, Collection<RecipeHolder<?>> recipes) {
        ObfuscationReflectionHelper.setPrivateValue(RecipeManager.class, level.recipeAccess(), RecipeMap.create(recipes), "recipes");
    }

    public static void kill(ServerPlayer player) { player.kill(player.level()); }
    public static boolean hurt(Entity entity, DamageSource source, float amount) { return entity.hurtServer((ServerLevel) entity.level(), source, amount); }

    public static boolean keepsInventory(ServerLevel level) { return level.getGameRules().get(GameRules.KEEP_INVENTORY); }
    public static void growth(ServerLevel level, int speed) { level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, speed, level.getServer()); }
    public static void keepInventory(ServerLevel level, boolean keep) { level.getGameRules().set(GameRules.KEEP_INVENTORY, keep, level.getServer()); }

    public static CompoundTag save(Entity entity) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(output);
        return output.buildResult();
    }

    public static void load(Entity entity, CompoundTag tag) { entity.load(TagValueInput.create(ProblemReporter.DISCARDING, entity.registryAccess(), tag)); }

    public static boolean saveWithKind(Entity entity, CompoundTag into) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        boolean saved = entity.saveAsPassenger(output);
        into.merge(output.buildResult());
        return saved;
    }

    public static Entity loadWithKind(CompoundTag tag, ServerLevel level) { return EntityType.loadEntityRecursive(tag, level, EntitySpawnReason.LOAD, EntityProcessor.NOP); }

    public static Tag save(Inventory bag) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, bag.player.registryAccess());
        bag.save(output.list("Items", ItemStackWithSlot.CODEC));
        return output.buildResult();
    }

    public static void load(Inventory bag, Tag saved) {
        bag.load(TagValueInput.create(ProblemReporter.DISCARDING, bag.player.registryAccess(), (CompoundTag) saved).listOrEmpty("Items", ItemStackWithSlot.CODEC));
    }

    public static Codec<PalettedContainer<BlockState>> chunkBlocks(RegistryAccess registries) { return PalettedContainerFactory.create(registries).blockStatesContainerCodec(); }
    public static void cook(CampfireBlockEntity fire, ServerPlayer player, ItemStack food) { fire.placeFood(player.level(), player, food); }
    public static CommandSourceStack withRights(CommandSourceStack source, int level) { return source.withPermission(LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level))); }
    public static Stream<TagKey<Item>> itemTags() { return BuiltInRegistries.ITEM.getTags().map(each -> each.key()); }
    public static BundleContents bundle(ItemStack stack) { return new BundleContents(List.of(ItemStackTemplate.fromNonEmptyStack(stack))); }
    public static boolean standsFire(Item item) { return item.components().has(DataComponents.DAMAGE_RESISTANT); }
    public static AdventureModePredicate only(Block... blocks) { return new AdventureModePredicate(List.of(BlockPredicate.Builder.block().of(BuiltInRegistries.BLOCK, blocks).build())); }
    *///?} else {
    /** Lets a player in as the game does, with what was saved for them the last time. */
    public static ServerPlayer join(GameTestHelper helper, GameProfile profile, Connection connection) {
        NetworkRegistry.configureMockConnection(connection);
        var server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, cookie.clientInformation());
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    /** Where a furnace saves how far it has come. */
    public static final String COOKED = "CookTime";
    /** Whether an ordinary save leaves out the chunks that were saved in the last ten seconds. */
    public static final boolean LEAVES_CHUNKS_OUT = true;
    /** Whether a network that looks into a barrel cuts a slot that holds too many, by itself and without any wright. */
    public static final boolean NETWORKS_CUT = false;

    /** For when there is no mouse that holds something. */
    public static final SlotAccess NO_SLOT = SlotAccess.NULL;

    /** To throw when a test has failed. */
    public static GameTestAssertException wrong(String message) { return new GameTestAssertException(message); }

    public static void replaceRecipes(ServerLevel level, Collection<RecipeHolder<?>> recipes) { level.getRecipeManager().replaceRecipes(recipes); }

    public static void kill(ServerPlayer player) { player.kill(); }
    /** Whether it did any harm. */
    public static boolean hurt(Entity entity, DamageSource source, float amount) { return entity.hurt(source, amount); }

    /** How often plants and crystals get a chance to grow by themselves. 0 is never. */
    public static void growth(ServerLevel level, int speed) { level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(speed, level.getServer()); }

    public static boolean keepsInventory(ServerLevel level) { return level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY); }
    /** Whether players keep what they carry when they die. */
    public static void keepInventory(ServerLevel level, boolean keep) { level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(keep, null); }

    /** As its chunk saves it, but for its kind. */
    public static CompoundTag save(Entity entity) { return entity.saveWithoutId(new CompoundTag()); }
    public static void load(Entity entity, CompoundTag tag) { entity.load(tag); }
    /** As its chunk saves it. False when it is not to be saved. */
    public static boolean saveWithKind(Entity entity, CompoundTag into) { return entity.saveAsPassenger(into); }
    public static Entity loadWithKind(CompoundTag tag, ServerLevel level) { return EntityType.loadEntityRecursive(tag, level, entity -> entity); }

    public static Tag save(Inventory bag) { return bag.save(new ListTag()); }
    public static void load(Inventory bag, Tag saved) { bag.load((ListTag) saved); }

    /** How a saved chunk holds its blocks. */
    public static Codec<PalettedContainer<BlockState>> chunkBlocks(RegistryAccess registries) {
        return PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, BlockState.CODEC, PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());
    }

    public static void cook(CampfireBlockEntity fire, ServerPlayer player, ItemStack food) { fire.placeFood(player, food, 100); }
    public static CommandSourceStack withRights(CommandSourceStack source, int level) { return source.withPermission(level); }
    public static Stream<TagKey<Item>> itemTags() { return BuiltInRegistries.ITEM.getTagNames(); }
    public static BundleContents bundle(ItemStack stack) { return new BundleContents(List.of(stack)); }
    public static boolean standsFire(Item item) { return item.components().has(DataComponents.FIRE_RESISTANT); }
    /** What a tool in Adventure can break. */
    public static AdventureModePredicate only(Block... blocks) { return new AdventureModePredicate(List.of(BlockPredicate.Builder.block().of(blocks).build()), true); }
    //?}
}
