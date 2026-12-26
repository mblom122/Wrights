package com.wrights.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;

/** What the crew pages and the server tell each other. */
public final class CrewPayloads {
    private CrewPayloads() {
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String id) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, id));
    }

    private static JobType readType(RegistryFriendlyByteBuf buf) {
        JobType type = JobType.byId(buf.readUtf(32));
        return type == null ? JobType.BUILD : type;
    }

    /** Who does this kind of job from now on. */
    public record SetCrew(JobType job, CrewChoice choice) implements CustomPacketPayload {
        public static final Type<SetCrew> TYPE = CrewPayloads.type("set_crew");
        public static final StreamCodec<RegistryFriendlyByteBuf, SetCrew> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeUtf(value.job.id(), 32);
            value.choice.write(buf);
        }, buf -> new SetCrew(readType(buf), CrewChoice.read(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Whether that wright always comes home to the port it lives in now. */
    public record Stay(UUID wright, boolean stays) implements CustomPacketPayload {
        public static final Type<Stay> TYPE = CrewPayloads.type("wright_stays");
        public static final StreamCodec<RegistryFriendlyByteBuf, Stay> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeUUID(value.wright);
            buf.writeBoolean(value.stays);
        }, buf -> new Stay(buf.readUUID(), buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void writeKinds(RegistryFriendlyByteBuf buf, Set<JobType> kinds) {
        buf.writeVarInt(kinds.size());
        kinds.forEach(kind -> buf.writeUtf(kind.id(), 32));
    }

    private static Set<JobType> readKinds(RegistryFriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > JobType.values().length) {
            throw new io.netty.handler.codec.DecoderException("Too many kinds of job: " + count);
        }
        Set<JobType> kinds = java.util.EnumSet.noneOf(JobType.class);
        for (int i = 0; i < count; i++) {
            JobType kind = JobType.byId(buf.readUtf(32));
            if (kind != null) {
                kinds.add(kind);
            }
        }
        return Set.copyOf(kinds);
    }

    /** Which kinds of job that wright takes. None is any. */
    public record Work(UUID wright, Set<JobType> kinds) implements CustomPacketPayload {
        public static final Type<Work> TYPE = CrewPayloads.type("wright_work");
        public static final StreamCodec<RegistryFriendlyByteBuf, Work> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeUUID(value.wright);
            writeKinds(buf, value.kinds);
        }, buf -> new Work(buf.readUUID(), readKinds(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Who does the job the player starts right after this. */
    public record NextCrew(JobType job, CrewChoice choice) implements CustomPacketPayload {
        public static final Type<NextCrew> TYPE = CrewPayloads.type("next_crew");
        public static final StreamCodec<RegistryFriendlyByteBuf, NextCrew> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeUtf(value.job.id(), 32);
            value.choice.write(buf);
        }, buf -> new NextCrew(readType(buf), CrewChoice.read(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Who does this one job. Null goes back to what holds for its kind. */
    public record SetJobCrew(UUID job, @Nullable CrewChoice choice) implements CustomPacketPayload {
        public static final Type<SetJobCrew> TYPE = CrewPayloads.type("set_job_crew");
        public static final StreamCodec<RegistryFriendlyByteBuf, SetJobCrew> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeUUID(value.job);
            writeMaybe(buf, value.choice);
        }, buf -> new SetJobCrew(buf.readUUID(), readMaybe(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void writeMaybe(RegistryFriendlyByteBuf buf, @Nullable CrewChoice choice) {
        buf.writeBoolean(choice != null);
        if (choice != null) {
            choice.write(buf);
        }
    }

    @Nullable
    private static CrewChoice readMaybe(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? CrewChoice.read(buf) : null;
    }

    /**
     * All of a player's choices, what their wrights are called, and which of them never move to another port.
     *
     * @param works the kinds of job a wright takes, for those that do not take any
     */
    public record CrewSync(Map<JobType, CrewChoice> choices, Map<UUID, String> names, Set<UUID> stays, Map<UUID, Set<JobType>> works) implements CustomPacketPayload {
        public static final Type<CrewSync> TYPE = CrewPayloads.type("crew_sync");
        public static final StreamCodec<RegistryFriendlyByteBuf, CrewSync> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeVarInt(value.choices.size());
            value.choices.forEach((job, choice) -> {
                buf.writeUtf(job.id(), 32);
                choice.write(buf);
            });
            buf.writeVarInt(value.names.size());
            value.names.forEach((id, name) -> {
                buf.writeUUID(id);
                buf.writeUtf(name, 64);
            });
            buf.writeCollection(value.stays, (out, wright) -> out.writeUUID(wright));
            buf.writeVarInt(value.works.size());
            value.works.forEach((wright, kinds) -> {
                buf.writeUUID(wright);
                writeKinds(buf, kinds);
            });
        }, buf -> {
            Map<JobType, CrewChoice> choices = new HashMap<>();
            for (int i = buf.readVarInt(); i > 0; i--) {
                choices.put(readType(buf), CrewChoice.read(buf));
            }
            Map<UUID, String> names = new HashMap<>();
            for (int i = buf.readVarInt(); i > 0; i--) {
                names.put(buf.readUUID(), buf.readUtf(64));
            }
            Set<UUID> stays = Set.copyOf(buf.readList(in -> in.readUUID()));
            Map<UUID, Set<JobType>> works = new HashMap<>();
            for (int i = buf.readVarInt(); i > 0; i--) {
                works.put(buf.readUUID(), readKinds(buf));
            }
            return new CrewSync(choices, names, stays, works);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * @param own     what the player chose for this one job, or null when its kind decides
     * @param waiting why no wright comes, when it is because of who may go
     */
    public record JobCrewLine(UUID job, JobType type, @Nullable CrewChoice own, @Nullable Component waiting, @Nullable Component note) {
    }

    /** Goes along with the list of jobs. */
    public record JobCrews(List<JobCrewLine> lines) implements CustomPacketPayload {
        public static final Type<JobCrews> TYPE = CrewPayloads.type("job_crews");
        public static final StreamCodec<RegistryFriendlyByteBuf, JobCrews> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeVarInt(value.lines.size());
            for (JobCrewLine line : value.lines) {
                buf.writeUUID(line.job);
                buf.writeUtf(line.type.id(), 32);
                writeMaybe(buf, line.own);
                ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buf, java.util.Optional.ofNullable(line.waiting));
                ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buf, java.util.Optional.ofNullable(line.note));
            }
        }, buf -> {
            List<JobCrewLine> lines = new ArrayList<>();
            for (int i = buf.readVarInt(); i > 0; i--) {
                lines.add(new JobCrewLine(buf.readUUID(), readType(buf), readMaybe(buf), ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buf).orElse(null),
                        ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buf).orElse(null)));
            }
            return new JobCrews(lines);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
