package pl.aridlin.evidence;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class CameraPackets {
    record Effect(double x, double y, double z, int kind, int radius, UUID owner) implements CustomPacketPayload {
        static final Type<Effect> TYPE = new Type<>(EvidenceCamera.id("effect"));
        static final StreamCodec<RegistryFriendlyByteBuf, Effect> CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Effect::x, ByteBufCodecs.DOUBLE, Effect::y, ByteBufCodecs.DOUBLE, Effect::z,
            ByteBufCodecs.VAR_INT, Effect::kind, ByteBufCodecs.VAR_INT, Effect::radius, UUIDUtil.STREAM_CODEC, Effect::owner, Effect::new);
        @Override public Type<Effect> type() { return TYPE; }
        Vec3 position() { return new Vec3(x, y, z); }
    }
    record Decision(int option) implements CustomPacketPayload {
        static final Type<Decision> TYPE = new Type<>(EvidenceCamera.id("decision"));
        static final StreamCodec<RegistryFriendlyByteBuf, Decision> CODEC =
            ByteBufCodecs.VAR_INT.map(Decision::new, Decision::option).cast();
        @Override public Type<Decision> type() { return TYPE; }
    }
    record PlayerTrack(net.minecraft.nbt.CompoundTag data) implements CustomPacketPayload {
        static final Type<PlayerTrack> TYPE = new Type<>(EvidenceCamera.id("player_track"));
        static final StreamCodec<RegistryFriendlyByteBuf, PlayerTrack> CODEC = ByteBufCodecs.COMPOUND_TAG
            .map(PlayerTrack::new, PlayerTrack::data).cast();
        @Override public Type<PlayerTrack> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("2");
        registrar.playToClient(PlayerTrack.TYPE, PlayerTrack.CODEC, (payload, ctx) -> ReplayPlayers.apply(payload.data()));
        registrar.playToClient(Effect.TYPE, Effect.CODEC, (payload, ctx) -> CameraClient.effect(payload));
        registrar.playToServer(Decision.TYPE, Decision.CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) CaptureSessions.decide(player, payload.option());
        });
    }
    static void showDecision(ServerPlayer player, boolean canRewind) { direct(player, canRewind ? 9 : 3); }
    static void direct(ServerPlayer player, int kind) {
        PacketDistributor.sendToPlayer(player, new Effect(player.getX(), player.getY(), player.getZ(), kind, 0, player.getUUID()));
    }
    static void effect(ServerLevel level, Vec3 center, int kind, int radius, UUID owner) {
        PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, 42,
            new Effect(center.x, center.y, center.z, kind, radius, owner));
    }
}
