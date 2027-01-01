package com.wrights.compat.rs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ObjLongConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import com.refinedmods.refinedstorage.api.autocrafting.Pattern;
import com.refinedmods.refinedstorage.api.autocrafting.PatternRepository;
import com.refinedmods.refinedstorage.api.autocrafting.calculation.CancellationToken;
import com.refinedmods.refinedstorage.api.autocrafting.calculation.CraftingCalculatorImpl;
import com.refinedmods.refinedstorage.api.autocrafting.task.TaskPlanCraftingCalculatorListener;
import com.refinedmods.refinedstorage.api.network.Network;
import com.refinedmods.refinedstorage.api.network.autocrafting.AutocraftingNetworkComponent;
import com.refinedmods.refinedstorage.api.network.autocrafting.PatternProvider;
import com.refinedmods.refinedstorage.api.network.energy.EnergyNetworkComponent;
import com.refinedmods.refinedstorage.api.network.impl.node.patternprovider.PatternProviderNetworkNode;
import com.refinedmods.refinedstorage.api.network.storage.StorageNetworkComponent;
import com.refinedmods.refinedstorage.api.core.Action;
import com.refinedmods.refinedstorage.api.resource.ResourceAmount;
import com.refinedmods.refinedstorage.api.resource.ResourceKey;
import com.refinedmods.refinedstorage.api.storage.Actor;
import com.refinedmods.refinedstorage.common.api.storage.PlayerActor;
import com.refinedmods.refinedstorage.common.Platform;
import com.refinedmods.refinedstorage.common.api.support.network.item.NetworkItemTargetBlockEntity;
import com.refinedmods.refinedstorage.common.controller.ControllerBlockEntity;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;

import com.wrights.drone.CraftDeliveries;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.storage.DigitalAccess;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

public final class RsDigitalAccess implements DigitalAccess {
    private static final ResourceLocation CONTROLLER = ResourceLocation.fromNamespaceAndPath("refinedstorage", "controller");
    private static final ResourceLocation CREATIVE = ResourceLocation.fromNamespaceAndPath("refinedstorage", "creative_controller");
    private static final int QUIET_TICKS = 100;
    private static final Map<CraftKey, Long> QUIET_UNTIL = new HashMap<>();

    @Override
    public DigitalLink.Kind kind() {
        return DigitalLink.Kind.RS;
    }

    @Override
    public void disconnect(UUID player) {
        QUIET_UNTIL.keySet().removeIf(key -> key.player.equals(player));
    }

    @Override
    public void reset() {
        QUIET_UNTIL.clear();
    }

    @Override
    public boolean isBindTarget(Level level, BlockPos pos) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock());
        if (CONTROLLER.equals(id) || CREATIVE.equals(id)) {
            return true;
        }
        return level.getBlockEntity(pos) instanceof ControllerBlockEntity;
    }

    @Override
    public boolean online(ServerLevel level, GlobalPos pos) {
        return network(level, pos) != null;
    }

    @Override
    public void forEachStored(ServerLevel level, GlobalPos pos, ObjLongConsumer<Item> visitor) {
        Network network = network(level, pos);
        if (network == null) {
            return;
        }
        StorageNetworkComponent storage = network.getComponent(StorageNetworkComponent.class);
        for (ResourceAmount amount : storage.getAll()) {
            if (amount.resource() instanceof ItemResource resource) {
                visitor.accept(resource.item(), amount.amount());
            }
        }
    }

    @Override
    public void forEachVariant(ServerLevel level, GlobalPos pos, java.util.function.Predicate<Item> wanted, ObjLongConsumer<ItemStack> visitor) {
        Network network = network(level, pos);
        if (network == null) {
            return;
        }
        for (ResourceAmount amount : network.getComponent(StorageNetworkComponent.class).getAll()) {
            if (amount.resource() instanceof ItemResource resource && wanted.test(resource.item())) {
                visitor.accept(resource.toItemStack(), amount.amount());
            }
        }
    }

    @Override
    public long extract(ServerPlayer player, ServerLevel level, GlobalPos pos, Item item, long amount) {
        Network network = network(level, pos);
        if (network == null || amount <= 0L) {
            return 0L;
        }
        StorageNetworkComponent storage = network.getComponent(StorageNetworkComponent.class);
        Actor actor = new PlayerActor(player);
        long left = amount;
        left -= storage.extract(new ItemResource(item), left, Action.EXECUTE, actor);
        if (left > 0L) {
            for (ResourceAmount entry : List.copyOf(storage.getAll())) {
                if (!(entry.resource() instanceof ItemResource resource) || resource.item() != item) {
                    continue;
                }
                left -= storage.extract(resource, left, Action.EXECUTE, actor);
                if (left <= 0L) {
                    break;
                }
            }
        }
        return amount - Math.max(0L, left);
    }

    @Override
    public int extractExact(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack variant, int count) {
        return extract(player, level, pos, variant, count, Action.EXECUTE);
    }

    @Override
    public int extractableExact(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack variant, int count) {
        return extract(player, level, pos, variant, count, Action.SIMULATE);
    }

    private int extract(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack variant, int count, Action how) {
        Network network = network(level, pos);
        if (network == null || count <= 0) {
            return 0;
        }
        var storage = network.getComponent(StorageNetworkComponent.class);
        return (int) storage.extract(ItemResource.ofItemStack(variant), count, how, new PlayerActor(player));
    }

    @Override
    public long insert(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack stack) {
        Network network = network(level, pos);
        if (network == null || stack.isEmpty()) {
            return 0L;
        }
        StorageNetworkComponent storage = network.getComponent(StorageNetworkComponent.class);
        ItemResource resource = ItemResource.ofItemStack(stack);
        Actor actor = new PlayerActor(player);
        // An insert can go straight to an autocrafting task without increasing the stored total.
        return storage.insert(resource, stack.getCount(), Action.EXECUTE, actor);
    }

    @Override
    public long insertable(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack stack) {
        Network network = network(level, pos);
        if (network == null || stack.isEmpty()) {
            return 0L;
        }
        return network.getComponent(StorageNetworkComponent.class).insert(ItemResource.ofItemStack(stack), stack.getCount(), Action.SIMULATE, new PlayerActor(player));
    }

    /**
     * An external storage, importer or exporter of this network that points at the chest, or a device of another
     * mod on this network beside it, whose doings are not known. Cables, controllers, storage blocks and the
     * rest of Refined Storage's own blocks reach into nothing.
     */
    @Override
    public boolean reaches(ServerLevel level, GlobalPos pos, BlockPos chest) {
        Network network = networkAt(level, pos);
        if (network == null) {
            return false;
        }
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
            BlockPos beside = chest.relative(side);
            if (!level.isLoaded(beside)
                    || !(level.getBlockEntity(beside) instanceof com.refinedmods.refinedstorage.common.api.support.network.AbstractNetworkNodeContainerBlockEntity<?> device)) {
                continue;
            }
            boolean joined = false;
            for (var container : device.getContainerProvider().getContainers()) {
                joined |= container.getNode() != null && container.getNode().getNetwork() == network;
            }
            if (!joined) {
                continue;
            }
            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(beside);
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (!id.getNamespace().equals("refinedstorage")) {
                return true;
            }
            if (!(device instanceof com.refinedmods.refinedstorage.common.storage.externalstorage.AbstractExternalStorageBlockEntity)
                    && !(device instanceof com.refinedmods.refinedstorage.common.importer.AbstractImporterBlockEntity)
                    && !(device instanceof com.refinedmods.refinedstorage.common.exporter.AbstractExporterBlockEntity)) {
                continue;
            }
            // It points one way. When that cannot be read, it counts as pointing here.
            Object points = null;
            for (var property : state.getProperties()) {
                if (property.getName().equals("direction")) {
                    points = state.getValue(property);
                }
            }
            if (!(points instanceof net.minecraft.core.Direction way) || way == side.getOpposite()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean craftable(ServerLevel level, GlobalPos pos, Item item) {
        Network network = network(level, pos);
        return network != null && craftKey(network.getComponent(AutocraftingNetworkComponent.class), item) != null;
    }

    @Override
    public boolean crafting(ServerLevel level, GlobalPos pos, Item item) {
        Network network = network(level, pos);
        return network != null && network.getComponent(AutocraftingNetworkComponent.class).getStatuses().stream()
                .anyMatch(task -> task.info().resource() instanceof ItemResource resource && resource.item() == item);
    }

    @Override
    public boolean requestCraft(ServerPlayer player, ServerLevel level, GlobalPos pos, Item item, long amount) {
        Network network = network(level, pos);
        if (network == null || amount <= 0L) {
            return false;
        }
        AutocraftingNetworkComponent crafting = network.getComponent(AutocraftingNetworkComponent.class);
        ItemResource key = craftKey(crafting, item);
        if (key == null) {
            return false;
        }
        CraftKey craftKey = new CraftKey(player.getUUID(), pos, item);
        long now = level.getServer().getTickCount();
        QUIET_UNTIL.values().removeIf(until -> now >= until);
        Long quiet = QUIET_UNTIL.get(craftKey);
        if (quiet != null && now < quiet) {
            DigitalNetworks.keepCraftFailure();
            return false;
        }
        if (quiet != null) {
            QUIET_UNTIL.remove(craftKey);
        }
        ItemStack named = new ItemStack(item);
        boolean crafter = crafterActive(crafting, key);
        if (!crafter) {
            boolean missing = !canPlan(network, crafting, key, amount);
            quiet(level, craftKey);
            if (missing) {
                DigitalNetworks.explainCraftFailure(player, "message.wrights.digital_craft_blocked_crafter", named.getHoverName());
            } else {
                DigitalNetworks.explainCraftFailure(player, "message.wrights.digital_craft_crafter", named.getHoverName());
            }
            return false;
        }
        Actor actor = new PlayerActor(player);
        Order result;
        try {
            result = order(network, crafting, key, amount, actor);
        } catch (RuntimeException ex) {
            quiet(level, craftKey);
            DigitalNetworks.explainCraftFailure(player, "message.wrights.digital_craft_failed");
            return false;
        }
        if (result == Order.RUNNING) {
            return true;
        }
        if (result == Order.STARTED) {
            CraftDeliveries.accepted(player, item, amount, amount);
            return true;
        }
        quiet(level, craftKey);
        if (result == Order.MISSING) {
            DigitalNetworks.explainCraftFailure(player, "message.wrights.digital_craft_materials", named.getHoverName());
        } else {
            DigitalNetworks.explainCraftFailure(player, "message.wrights.digital_craft_failed");
        }
        return false;
    }

    private enum Order {
        RUNNING, STARTED, MISSING
    }

    /** Starts that much, or as much as there is for, unless it is already being made. */
    //? if >=26.1 {
    /*private static Order order(Network network, AutocraftingNetworkComponent crafting, ItemResource key, long amount, Actor actor) {
        // Refined Storage 3.7 took away the one call for this, so it is put together from what 3.6 has too.
        long running = crafting.getStatuses().stream().filter(task -> key.equals(task.info().resource())).mapToLong(task -> task.info().amount()).sum();
        if (running >= amount) {
            return Order.RUNNING;
        }
        if (crafting.startTask(key, amount, actor, false, CancellationToken.NONE).isPresent()) {
            return Order.STARTED;
        }
        CraftingCalculatorImpl calculator = new CraftingCalculatorImpl(new PatternView(crafting), network.getComponent(StorageNetworkComponent.class));
        long most = Math.min(amount, com.refinedmods.refinedstorage.api.autocrafting.craftability.IsCraftableCraftingCalculatorListener.binarySearchMaxAmount(calculator, key, CancellationToken.NONE));
        return most > 0 && crafting.startTask(key, most, actor, false, CancellationToken.NONE).isPresent() ? Order.STARTED : Order.MISSING;
    }
    *///?} else {
    private static Order order(Network network, AutocraftingNetworkComponent crafting, ItemResource key, long amount, Actor actor) {
        return switch (crafting.ensureTask(key, amount, actor, CancellationToken.NONE)) {
            case TASK_ALREADY_RUNNING -> Order.RUNNING;
            case TASK_CREATED -> Order.STARTED;
            case MISSING_RESOURCES -> Order.MISSING;
        };
    }
    //?}

    /** An autocrafter holds the pattern. It can take the job only while that block is active. */
    private static boolean crafterActive(AutocraftingNetworkComponent crafting, ResourceKey key) {
        List<Pattern> patterns = crafting.getPatternsByOutput(key);
        if (patterns.isEmpty()) {
            return false;
        }
        for (Pattern pattern : patterns) {
            PatternProvider provider = crafting.getProviderByPattern(pattern);
            if (provider instanceof PatternProviderNetworkNode node) {
                if (node.isActive()) {
                    return true;
                }
            } else if (provider != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Plans on this thread and does not start a task. An empty plan means the network
     * cannot supply the ingredients.
     */
    private static boolean canPlan(Network network, AutocraftingNetworkComponent crafting, ResourceKey key, long amount) {
        StorageNetworkComponent storage = network.getComponent(StorageNetworkComponent.class);
        CraftingCalculatorImpl calculator = new CraftingCalculatorImpl(new PatternView(crafting), storage);
        try {
            return TaskPlanCraftingCalculatorListener.calculatePlan(calculator, key, amount, CancellationToken.NONE).isPresent();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static final class PatternView implements PatternRepository {
        private final AutocraftingNetworkComponent crafting;

        private PatternView(AutocraftingNetworkComponent crafting) {
            this.crafting = crafting;
        }

        @Override
        public void add(Pattern pattern, int priority) {
        }

        @Override
        public void update(Pattern pattern, int priority) {
        }

        @Override
        public void remove(Pattern pattern) {
        }

        @Override
        public Collection<Pattern> getByOutput(ResourceKey resource) {
            return crafting.getPatternsByOutput(resource);
        }

        @Override
        public Set<ResourceKey> getOutputs() {
            return crafting.getOutputs();
        }

        @Override
        public Set<Pattern> getAll() {
            return crafting.getPatterns();
        }
    }

    private static void quiet(ServerLevel level, CraftKey key) {
        QUIET_UNTIL.put(key, level.getServer().getTickCount() + (long) QUIET_TICKS);
    }

    private record CraftKey(UUID player, GlobalPos pos, Item item) {
    }

    @Override
    public List<ItemStack> extractStacks(ServerPlayer player, ServerLevel level, GlobalPos pos, Item item, int count) {
        List<ItemStack> stacks = new ArrayList<>();
        Network network = network(level, pos);
        if (network == null || count <= 0) {
            return stacks;
        }
        StorageNetworkComponent storage = network.getComponent(StorageNetworkComponent.class);
        Actor actor = new PlayerActor(player);
        if (item != ModItems.WRIGHT.get()) {
            ItemResource plain = new ItemResource(item);
            long taken = storage.extract(plain, count, Action.EXECUTE, actor);
            for (int i = 0; i < taken; i++) {
                stacks.add(plain.toItemStack());
            }
        }
        while (stacks.size() < count) {
            ItemResource found = null;
            for (ResourceAmount entry : storage.getAll()) {
                if (entry.resource() instanceof ItemResource resource
                        && resource.item() == item
                        && entry.amount() > 0L) {
                    found = resource;
                    break;
                }
            }
            if (found == null) {
                break;
            }
            if (storage.extract(found, 1L, Action.EXECUTE, actor) <= 0L) {
                break;
            }
            stacks.add(found.toItemStack());
        }
        return stacks;
    }

    private static boolean matchesCraft(AutocraftingNetworkComponent crafting, ResourceKey resource) {
        return !crafting.getPatternsByOutput(resource).isEmpty() || crafting.getOutputs().contains(resource);
    }

    private static final class WrightKeys {
        static final List<ItemResource> ALL = WrightItem.variants().stream()
                .map(ItemResource::ofItemStack).distinct().toList();
    }

    private static ItemResource craftKey(AutocraftingNetworkComponent crafting, Item item) {
        ItemResource plain = new ItemResource(item);
        if (matchesCraft(crafting, plain)) {
            return plain;
        }
        if (item == ModItems.WRIGHT.get()) {
            for (ItemResource keyed : WrightKeys.ALL) {
                if (matchesCraft(crafting, keyed)) {
                    return keyed;
                }
            }
        }
        return null;
    }

    /** The network there while it works, or null. */
    private static Network network(ServerLevel level, GlobalPos pos) {
        Network network = networkAt(level, pos);
        return network == null || !powered(network) ? null : network;
    }

    /** Without energy every storage of the network is shut, unless the server has turned that off. */
    private static boolean powered(Network network) {
        return !Platform.INSTANCE.getConfig().isRequireEnergy() || network.getComponent(EnergyNetworkComponent.class).getStored() > 0L;
    }

    @Override
    public Trouble trouble(ServerLevel level, GlobalPos pos) {
        Network network = networkAt(level, pos);
        return network == null || powered(network) ? Trouble.NONE : Trouble.UNPOWERED;
    }

    private static Network networkAt(ServerLevel level, GlobalPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        ServerLevel stored = level.getServer().getLevel(pos.dimension());
        if (stored == null) {
            return null;
        }
        BlockEntity be = stored.getBlockEntity(pos.pos());
        if (be instanceof NetworkItemTargetBlockEntity target) {
            return target.getNetworkForItem();
        }
        if (be instanceof ControllerBlockEntity controller) {
            return controller.getNetworkForItem();
        }
        return null;
    }
}
