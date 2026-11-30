package pl.aridlin.hammer;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

final class HandbrakePackets {
    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Use.TYPE, Use.CODEC, (payload, context) -> {
            if (!(context.player() instanceof ServerPlayer driver)) return;
            switch (payload.control()) {
                case 0 -> Handbrake.handheld(driver, InteractionHand.MAIN_HAND);
                case 1 -> Handbrake.handheld(driver, InteractionHand.OFF_HAND);
                case 2 -> Handbrake.vehicle(driver);
            }
        });
        registrar.playToClient(State.TYPE, State.CODEC, (payload, context) -> HandbrakeArt.receive(payload));
    }

    record Use(int control) implements CustomPacketPayload {
        static final Type<Use> TYPE = new Type<>(HammerMod.id("use_handbrake"));
        static final StreamCodec<RegistryFriendlyByteBuf, Use> CODEC =
            ByteBufCodecs.VAR_INT.map(Use::new, Use::control).cast();
        @Override public Type<Use> type() { return TYPE; }
    }

    record State(int entity, int flags, Vec3 pos, float yaw, float pitch) implements CustomPacketPayload {
        static final Type<State> TYPE = new Type<>(HammerMod.id("handbrake_state"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Vec3> POINT = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
        static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, State::entity, ByteBufCodecs.VAR_INT, State::flags, POINT, State::pos,
            ByteBufCodecs.FLOAT, State::yaw, ByteBufCodecs.FLOAT, State::pitch, State::new);
        boolean engaged() { return (flags & 1) != 0; }
        boolean animate() { return (flags & 2) != 0; }
        @Override public Type<State> type() { return TYPE; }
    }
}
