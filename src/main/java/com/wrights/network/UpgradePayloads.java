package com.wrights.network;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

import com.wrights.WrightsMod;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Loadout;
import com.wrights.drone.UpgradeCheck;

/** A port asks what the wright shown in it lacks for its next tier. The answer is about the asking player's own assemblers and storage. */
public final class UpgradePayloads {
    private UpgradePayloads() {
    }

    public record Ask(UUID unit, Loadout parts) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Ask::unit, Loadout.STREAM_CODEC, Ask::parts, Ask::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Answer(UUID unit, UpgradeCheck check) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Answer> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Answer::unit, UpgradeCheck.STREAM_CODEC, Answer::check, Answer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** A screen asks which wrights of that port are in assemblers. Here and below the port's owner is taken to be the sender. */
    public record AwayAsk(Hangar home) implements CustomPacketPayload {
        public static final Type<AwayAsk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_away_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AwayAsk> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, AwayAsk::home, AwayAsk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The answer to {@link AwayAsk} and {@link RecallAsk}. */
    public record AwayAnswer(Hangar home, AssemblyTransfers.AwayList list) implements CustomPacketPayload {
        public static final Type<AwayAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_away_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AwayAnswer> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, AwayAnswer::home, AssemblyTransfers.AwayList.STREAM_CODEC, AwayAnswer::list, AwayAnswer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Calls a wright of that port back from the assembler. */
    public record RecallAsk(Hangar home, UUID id) implements CustomPacketPayload {
        public static final Type<RecallAsk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_recall"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RecallAsk> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, RecallAsk::home, UUIDUtil.STREAM_CODEC, RecallAsk::id, RecallAsk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Does one of the {@link com.wrights.drone.WrightActions} with a wright, wherever in that port it is now. */
    public record WrightAct(Hangar home, UUID wright, int action) implements CustomPacketPayload {
        public static final Type<WrightAct> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightAct> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightAct::home, UUIDUtil.STREAM_CODEC, WrightAct::wright, ByteBufCodecs.VAR_INT, WrightAct::action, WrightAct::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record WrightName(Hangar home, UUID wright, String name) implements CustomPacketPayload {
        public static final Type<WrightName> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright_name"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightName> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightName::home, UUIDUtil.STREAM_CODEC, WrightName::wright, ByteBufCodecs.stringUtf8(256), WrightName::name, WrightName::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Puts an item in a module slot of a wright. @param from a slot of the player's inventory, or {@link com.wrights.drone.WrightActions#CURSOR} */
    public record WrightModulePut(Hangar home, UUID wright, ModuleSlot slot, int from) implements CustomPacketPayload {
        public static final Type<WrightModulePut> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright_module_put"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightModulePut> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightModulePut::home, UUIDUtil.STREAM_CODEC, WrightModulePut::wright, NeoForgeStreamCodecs.enumCodec(ModuleSlot.class), WrightModulePut::slot,
                ByteBufCodecs.VAR_INT, WrightModulePut::from, WrightModulePut::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Puts one like {@code one} in a module slot of a wright, from wherever the player has it. */
    public record WrightModuleFetch(Hangar home, UUID wright, ModuleSlot slot, net.minecraft.world.item.ItemStack one) implements CustomPacketPayload {
        public static final Type<WrightModuleFetch> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright_module_fetch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightModuleFetch> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightModuleFetch::home, UUIDUtil.STREAM_CODEC, WrightModuleFetch::wright, NeoForgeStreamCodecs.enumCodec(ModuleSlot.class), WrightModuleFetch::slot,
                net.minecraft.world.item.ItemStack.STREAM_CODEC, WrightModuleFetch::one, WrightModuleFetch::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Asks what modules the player has for the wrights of that port. */
    public record ModulesAsk(Hangar home) implements CustomPacketPayload {
        public static final Type<ModulesAsk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "modules_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ModulesAsk> STREAM_CODEC = StreamCodec.composite(Hangar.STREAM_CODEC, ModulesAsk::home, ModulesAsk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The answer to {@link ModulesAsk}, sent after every change of a module too. */
    public record ModulesAnswer(Hangar home, List<com.wrights.drone.ModuleStore.Found> found) implements CustomPacketPayload {
        public static final Type<ModulesAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "modules_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ModulesAnswer> STREAM_CODEC = StreamCodec.composite(Hangar.STREAM_CODEC, ModulesAnswer::home,
                com.wrights.drone.ModuleStore.Found.STREAM_CODEC.apply(ByteBufCodecs.list(com.wrights.drone.ModuleStore.MAX)), ModulesAnswer::found, ModulesAnswer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Asks which wrights the player can put into that port. */
    public record WrightsAsk(Hangar home) implements CustomPacketPayload {
        public static final Type<WrightsAsk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wrights_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightsAsk> STREAM_CODEC = StreamCodec.composite(Hangar.STREAM_CODEC, WrightsAsk::home, WrightsAsk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The answer to {@link WrightsAsk}. @param left how many more wrights the owner of the port may have, @param most how many that is in all */
    public record WrightsAnswer(Hangar home, List<com.wrights.drone.WrightStore.Found> found, int left, int most) implements CustomPacketPayload {
        public static final Type<WrightsAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wrights_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightsAnswer> STREAM_CODEC = StreamCodec.composite(Hangar.STREAM_CODEC, WrightsAnswer::home,
                com.wrights.drone.WrightStore.Found.STREAM_CODEC.apply(ByteBufCodecs.list(com.wrights.drone.WrightStore.MAX)), WrightsAnswer::found,
                ByteBufCodecs.VAR_INT, WrightsAnswer::left, ByteBufCodecs.VAR_INT, WrightsAnswer::most, WrightsAnswer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Puts one wright like {@code one} into that port, from wherever the player has it. */
    public record WrightPut(Hangar home, net.minecraft.world.item.ItemStack one) implements CustomPacketPayload {
        public static final Type<WrightPut> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright_put"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightPut> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightPut::home, net.minecraft.world.item.ItemStack.STREAM_CODEC, WrightPut::one, WrightPut::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record WrightModuleTake(Hangar home, UUID wright, ModuleSlot slot) implements CustomPacketPayload {
        public static final Type<WrightModuleTake> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright_module_take"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightModuleTake> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightModuleTake::home, UUIDUtil.STREAM_CODEC, WrightModuleTake::wright, NeoForgeStreamCodecs.enumCodec(ModuleSlot.class), WrightModuleTake::slot,
                WrightModuleTake::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record WrightsTake(Hangar home, List<UUID> wrights) implements CustomPacketPayload {
        public static final Type<WrightsTake> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wrights_take"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightsTake> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightsTake::home, UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(1024)), WrightsTake::wrights, WrightsTake::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
