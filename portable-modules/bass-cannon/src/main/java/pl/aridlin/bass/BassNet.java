package pl.aridlin.bass;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class BassNet {
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("2")
            .playToClient(Shot.TYPE, Shot.CODEC, (shot, context) -> BassClient.shot(shot))
            .playToClient(Motion.TYPE, Motion.CODEC, (motion, context) -> BassClient.motion(motion));
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, Vec3> VECTOR = StreamCodec.composite(
        ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);

    record Shot(Vec3 origin, Vec3 direction, ResourceLocation sound, float pitch, float reach, float width, boolean audio, int scooter)
        implements CustomPacketPayload {
        static final Type<Shot> TYPE = new Type<>(BassMod.id("shot"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Shot> CODEC = StreamCodec.of((buffer, shot) -> {
            VECTOR.encode(buffer, shot.origin);
            VECTOR.encode(buffer, shot.direction);
            ResourceLocation.STREAM_CODEC.encode(buffer, shot.sound);
            buffer.writeFloat(shot.pitch);
            buffer.writeFloat(shot.reach);
            buffer.writeFloat(shot.width);
            buffer.writeBoolean(shot.audio);
            buffer.writeVarInt(shot.scooter);
        }, buffer -> new Shot(VECTOR.decode(buffer), VECTOR.decode(buffer), ResourceLocation.STREAM_CODEC.decode(buffer),
            buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readBoolean(), buffer.readVarInt()));

        @Override public Type<Shot> type() { return TYPE; }
    }

    record Motion(int kind, int actor, Vec3 origin, Vec3 end, int ticks) implements CustomPacketPayload {
        static final int SNIP = 0, ARM = 1;
        static final Type<Motion> TYPE = new Type<>(BassMod.id("motion"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Motion> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Motion::kind, ByteBufCodecs.VAR_INT, Motion::actor,
            VECTOR, Motion::origin, VECTOR, Motion::end, ByteBufCodecs.VAR_INT, Motion::ticks, Motion::new);

        @Override public Type<Motion> type() { return TYPE; }
    }
}
