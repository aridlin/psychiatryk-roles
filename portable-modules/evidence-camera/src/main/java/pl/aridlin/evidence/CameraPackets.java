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

    record VotePrompt(UUID ballot, String operator, boolean swapped, int ticks) implements CustomPacketPayload {
        static final Type<VotePrompt> TYPE = new Type<>(EvidenceCamera.id("vote_prompt"));
        static final StreamCodec<RegistryFriendlyByteBuf, VotePrompt> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, VotePrompt::ballot, ByteBufCodecs.stringUtf8(16), VotePrompt::operator,
            ByteBufCodecs.BOOL, VotePrompt::swapped, ByteBufCodecs.VAR_INT, VotePrompt::ticks, VotePrompt::new);
        @Override public Type<VotePrompt> type() { return TYPE; }
    }

    record VoteTally(UUID ballot, int no) implements CustomPacketPayload {
        static final Type<VoteTally> TYPE = new Type<>(EvidenceCamera.id("vote_tally"));
        static final StreamCodec<RegistryFriendlyByteBuf, VoteTally> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, VoteTally::ballot, ByteBufCodecs.VAR_INT, VoteTally::no, VoteTally::new);
        @Override public Type<VoteTally> type() { return TYPE; }
    }

    record Vote(UUID ballot, int choice) implements CustomPacketPayload {
        static final Type<Vote> TYPE = new Type<>(EvidenceCamera.id("vote"));
        static final StreamCodec<RegistryFriendlyByteBuf, Vote> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Vote::ballot, ByteBufCodecs.VAR_INT, Vote::choice, Vote::new);
        @Override public Type<Vote> type() { return TYPE; }
    }

    static void prompt(ServerPlayer player, UUID ballot, String operator, boolean swapped, int ticks) {
        PacketDistributor.sendToPlayer(player, new VotePrompt(ballot, operator, swapped, ticks));
    }

    static void tally(ServerPlayer player, UUID ballot, int no) {
        PacketDistributor.sendToPlayer(player, new VoteTally(ballot, no));
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("4");
        registrar.playToClient(PlayerTrack.TYPE, PlayerTrack.CODEC, (payload, ctx) -> ReplayPlayers.apply(payload.data()));
        registrar.playToClient(VotePrompt.TYPE, VotePrompt.CODEC, (payload, ctx) -> CameraClient.votePrompt(payload));
        registrar.playToClient(VoteTally.TYPE, VoteTally.CODEC, (payload, ctx) -> CameraClient.voteTally(payload));
        registrar.playToServer(Vote.TYPE, Vote.CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) CaptureSessions.vote(player, payload.ballot(), payload.choice());
        });
        registrar.playToClient(Effect.TYPE, Effect.CODEC, (payload, ctx) -> CameraClient.effect(payload));
        registrar.playToServer(Decision.TYPE, Decision.CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) CaptureSessions.decide(player, payload.option());
        });
    }
    static void showDecision(ServerPlayer player, boolean canRewind, boolean waiting) {
        direct(player, waiting ? 10 : canRewind ? 9 : 3);
    }
    static void direct(ServerPlayer player, int kind) {
        PacketDistributor.sendToPlayer(player, new Effect(player.getX(), player.getY(), player.getZ(), kind, 0, player.getUUID()));
    }
    static void effect(ServerLevel level, Vec3 center, int kind, int radius, UUID owner) {
        PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, 42,
            new Effect(center.x, center.y, center.z, kind, radius, owner));
    }
}
