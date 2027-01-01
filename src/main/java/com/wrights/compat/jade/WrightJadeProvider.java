package com.wrights.compat.jade;

import com.wrights.job.HandSlices;
import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.WrightsMod;
import com.wrights.entity.DroneEntity;
import com.wrights.job.BuildJob;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

import snownee.jade.api.EntityAccessor;
import snownee.jade.api.StreamServerDataProvider;

/** Tells players looking at a wright about its job. Apart from the {@link WrightJadeTooltip}, as newer versions of Jade demand. */
public enum WrightJadeProvider implements StreamServerDataProvider<EntityAccessor, WrightJadeProvider.WrightStatus> {
    INSTANCE;

    static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright");
    private static final StreamCodec<RegistryFriendlyByteBuf, WrightStatus> CODEC = StreamCodec.of(WrightStatus::write, WrightStatus::read);

    @Override
    public @Nullable WrightStatus streamData(EntityAccessor accessor) {
        if (!(accessor.getEntity() instanceof DroneEntity drone) || !(accessor.getLevel() instanceof ServerLevel level)) {
            return null;
        }
        SchematicLibrary library = SchematicLibrary.get(level.getServer());
        for (BuildJob job : library.jobs()) {
            if (job.ownsDrone(drone.getUUID())) {
                return WrightStatus.from(job, library, level);
            }
        }
        return null;
    }

    @Override
    public StreamCodec<RegistryFriendlyByteBuf, WrightStatus> streamCodec() {
        return CODEC;
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    public record WrightStatus(String name, Kind kind, int done, int total, int skipped, int held, int sizeX, int sizeY, int sizeZ) {
        enum Kind {
            BUILDING("jade.wrights.building"),
            PAUSED("jade.wrights.paused"),
            UNDOING("jade.wrights.undoing"),
            SAVING("jade.wrights.saving"),
            WAITING("jade.wrights.waiting"),
            STALLED("jade.wrights.stalled");

            private final String key;

            Kind(String key) {
                this.key = key;
            }

            String key() {
                return key;
            }

            static Kind byId(int id) {
                Kind[] values = values();
                if (id < 0 || id >= values.length) {
                    return BUILDING;
                }
                return values[id];
            }
        }

        static WrightStatus from(BuildJob job, SchematicLibrary library, ServerLevel level) {
            Kind kind;
            if (job.undoing()) {
                kind = Kind.UNDOING;
            } else if (job.paused()) {
                kind = Kind.PAUSED;
            } else if (job.kind() == BuildJob.Kind.COPY) {
                kind = Kind.SAVING;
            } else if (job.waitKind() == BuildJob.WAIT_ITEMS) {
                kind = Kind.STALLED;
            } else if (job.awaitingDrones()) {
                kind = Kind.WAITING;
            } else {
                kind = Kind.BUILDING;
            }
            int done = job.progressDone();
            int total = job.undoing() ? Math.max(1, job.undoTotal()) : job.total();
            int sizeX;
            int sizeY;
            int sizeZ;
            if (job.kind() == BuildJob.Kind.COPY || job.clipX() != Integer.MAX_VALUE) {
                sizeX = job.boxSizeX();
                sizeY = job.boxSizeY();
                sizeZ = job.boxSizeZ();
            } else {
                sizeX = job.spanX();
                sizeY = job.spanY();
                sizeZ = job.spanZ();
            }
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(job.owner());
            int held = player == null ? 0 : HandSlices.countHeld(player, library, job);
            return new WrightStatus(nameOf(job, library), kind, done, total, job.progressSkipped(), held, sizeX, sizeY, sizeZ);
        }

        private static String nameOf(BuildJob job, SchematicLibrary library) {
            String name = job.blueprintName();
            if (name == null || name.isBlank()) {
                name = job.kind() == BuildJob.Kind.COPY ? "Saving" : "Build";
                if (job.schematicId() != null) {
                    name = library.schematic(job.schematicId()).map(Schematic::name).orElse(name);
                }
            }
            if (name.length() > 48) {
                name = name.substring(0, 48);
            }
            return name;
        }

        static void write(RegistryFriendlyByteBuf buf, WrightStatus status) {
            buf.writeUtf(status.name, 48);
            buf.writeByte(status.kind.ordinal());
            buf.writeVarInt(status.done);
            buf.writeVarInt(status.total);
            buf.writeVarInt(status.skipped);
            buf.writeVarInt(status.held);
            buf.writeVarInt(status.sizeX);
            buf.writeVarInt(status.sizeY);
            buf.writeVarInt(status.sizeZ);
        }

        static WrightStatus read(RegistryFriendlyByteBuf buf) {
            return new WrightStatus(
                    buf.readUtf(48),
                    Kind.byId(buf.readUnsignedByte()),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt());
        }
    }
}
