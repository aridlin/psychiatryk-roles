package pl.aridlin.evidence;

import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

final class CameraPackets {
   static void prompt(ServerPlayer var0, UUID var1, String var2, boolean var3, int var4) {
      PacketDistributor.sendToPlayer(var0, new CameraPackets.VotePrompt(var1, var2, var3, var4), new CustomPacketPayload[0]);
   }

   static void tally(ServerPlayer var0, UUID var1, int var2) {
      PacketDistributor.sendToPlayer(var0, new CameraPackets.VoteTally(var1, var2), new CustomPacketPayload[0]);
   }

   static void register(RegisterPayloadHandlersEvent var0) {
      PayloadRegistrar var1 = var0.registrar("8");
      var1.playToClient(ForkFields.Packet.TYPE, ForkFields.Packet.CODEC, (packet, context) -> ForkClient.receive(packet));
      var1.playToServer(RecallFork.TYPE, StreamCodec.unit(RecallFork.INSTANCE), (packet, context) -> {
         if (context.player() instanceof ServerPlayer owner) ForkReturns.get(owner.server).recall(owner);
      });
      var1.playToClient(CameraPackets.PlayerTrack.TYPE, CameraPackets.PlayerTrack.CODEC, (var0x, var1x) -> ReplayPlayers.apply(var0x.data()));
      var1.playToClient(CameraPackets.VotePrompt.TYPE, CameraPackets.VotePrompt.CODEC, (var0x, var1x) -> CameraClient.votePrompt(var0x));
      var1.playToClient(CameraPackets.VoteTally.TYPE, CameraPackets.VoteTally.CODEC, (var0x, var1x) -> CameraClient.voteTally(var0x));
      var1.playToServer(CameraPackets.Vote.TYPE, CameraPackets.Vote.CODEC, (var0x, var1x) -> {
         if (var1x.player() instanceof ServerPlayer var2) {
            CaptureSessions.vote(var2, var0x.ballot(), var0x.choice());
         }
      });
      var1.playToClient(CameraPackets.MountImpact.TYPE, CameraPackets.MountImpact.CODEC, (var0x, var1x) -> CameraClient.mount(var0x));
      var1.playToClient(CameraPackets.Effect.TYPE, CameraPackets.Effect.CODEC, (var0x, var1x) -> CameraClient.effect(var0x));
      var1.playToServer(CameraPackets.Decision.TYPE, CameraPackets.Decision.CODEC, (var0x, var1x) -> {
         if (var1x.player() instanceof ServerPlayer var2) {
            CaptureSessions.decide(var2, var0x.option());
         }
      });
   }

   static void showDecision(ServerPlayer var0, boolean var1, boolean var2) {
      direct(var0, var2 ? 10 : (var1 ? 9 : 3));
   }

   static void direct(ServerPlayer var0, int var1) {
      PacketDistributor.sendToPlayer(var0, new CameraPackets.Effect(var0.getX(), var0.getY(), var0.getZ(), var1, 0, var0.getUUID()), new CustomPacketPayload[0]);
   }

   static void effect(ServerLevel var0, Vec3 var1, int var2, int var3, UUID var4) {
      PacketDistributor.sendToPlayersNear(
         var0, null, var1.x, var1.y, var1.z, 42.0, new CameraPackets.Effect(var1.x, var1.y, var1.z, var2, var3, var4), new CustomPacketPayload[0]
      );
   }

   record RecallFork() implements CustomPacketPayload {
      static final RecallFork INSTANCE = new RecallFork();
      static final Type<RecallFork> TYPE = new Type<>(EvidenceCamera.id("recall_fork"));

      @Override public Type<RecallFork> type() { return TYPE; }
   }

   record Decision(int option) implements CustomPacketPayload {
      static final Type<CameraPackets.Decision> TYPE = new Type(EvidenceCamera.id("decision"));
      static final StreamCodec<RegistryFriendlyByteBuf, CameraPackets.Decision> CODEC = ByteBufCodecs.VAR_INT
         .map(CameraPackets.Decision::new, CameraPackets.Decision::option)
         .cast();

      public Type<CameraPackets.Decision> type() {
         return TYPE;
      }
   }

   record Effect(double x, double y, double z, int kind, int radius, UUID owner) implements CustomPacketPayload {
      static final Type<CameraPackets.Effect> TYPE = new Type(EvidenceCamera.id("effect"));
      static final StreamCodec<RegistryFriendlyByteBuf, CameraPackets.Effect> CODEC = StreamCodec.composite(
         ByteBufCodecs.DOUBLE,
         CameraPackets.Effect::x,
         ByteBufCodecs.DOUBLE,
         CameraPackets.Effect::y,
         ByteBufCodecs.DOUBLE,
         CameraPackets.Effect::z,
         ByteBufCodecs.VAR_INT,
         CameraPackets.Effect::kind,
         ByteBufCodecs.VAR_INT,
         CameraPackets.Effect::radius,
         UUIDUtil.STREAM_CODEC,
         CameraPackets.Effect::owner,
         CameraPackets.Effect::new
      );

      public Type<CameraPackets.Effect> type() {
         return TYPE;
      }

      Vec3 position() {
         return new Vec3(this.x, this.y, this.z);
      }
   }

   record MountImpact(Vec3 contact, Direction face, float yaw, boolean enchanted, UUID owner) implements CustomPacketPayload {
      static final Type<CameraPackets.MountImpact> TYPE = new Type(EvidenceCamera.id("mount_impact"));
      private static final StreamCodec<RegistryFriendlyByteBuf, Vec3> POSITION = StreamCodec.composite(
         ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new
      );
      static final StreamCodec<RegistryFriendlyByteBuf, CameraPackets.MountImpact> CODEC = StreamCodec.composite(
         POSITION,
         CameraPackets.MountImpact::contact,
         Direction.STREAM_CODEC,
         CameraPackets.MountImpact::face,
         ByteBufCodecs.FLOAT,
         CameraPackets.MountImpact::yaw,
         ByteBufCodecs.BOOL,
         CameraPackets.MountImpact::enchanted,
         UUIDUtil.STREAM_CODEC,
         CameraPackets.MountImpact::owner,
         CameraPackets.MountImpact::new
      );

      public Type<CameraPackets.MountImpact> type() {
         return TYPE;
      }
   }

   record PlayerTrack(CompoundTag data) implements CustomPacketPayload {
      static final Type<CameraPackets.PlayerTrack> TYPE = new Type(EvidenceCamera.id("player_track"));
      static final StreamCodec<RegistryFriendlyByteBuf, CameraPackets.PlayerTrack> CODEC = ByteBufCodecs.COMPOUND_TAG
         .map(CameraPackets.PlayerTrack::new, CameraPackets.PlayerTrack::data)
         .cast();

      public Type<CameraPackets.PlayerTrack> type() {
         return TYPE;
      }
   }

   record Vote(UUID ballot, int choice) implements CustomPacketPayload {
      static final Type<CameraPackets.Vote> TYPE = new Type(EvidenceCamera.id("vote"));
      static final StreamCodec<RegistryFriendlyByteBuf, CameraPackets.Vote> CODEC = StreamCodec.composite(
         UUIDUtil.STREAM_CODEC, CameraPackets.Vote::ballot, ByteBufCodecs.VAR_INT, CameraPackets.Vote::choice, CameraPackets.Vote::new
      );

      public Type<CameraPackets.Vote> type() {
         return TYPE;
      }
   }

   record VotePrompt(UUID ballot, String operator, boolean swapped, int ticks) implements CustomPacketPayload {
      static final Type<CameraPackets.VotePrompt> TYPE = new Type(EvidenceCamera.id("vote_prompt"));
      static final StreamCodec<RegistryFriendlyByteBuf, CameraPackets.VotePrompt> CODEC = StreamCodec.composite(
         UUIDUtil.STREAM_CODEC,
         CameraPackets.VotePrompt::ballot,
         ByteBufCodecs.stringUtf8(16),
         CameraPackets.VotePrompt::operator,
         ByteBufCodecs.BOOL,
         CameraPackets.VotePrompt::swapped,
         ByteBufCodecs.VAR_INT,
         CameraPackets.VotePrompt::ticks,
         CameraPackets.VotePrompt::new
      );

      public Type<CameraPackets.VotePrompt> type() {
         return TYPE;
      }
   }

   record VoteTally(UUID ballot, int no) implements CustomPacketPayload {
      static final Type<CameraPackets.VoteTally> TYPE = new Type(EvidenceCamera.id("vote_tally"));
      static final StreamCodec<RegistryFriendlyByteBuf, CameraPackets.VoteTally> CODEC = StreamCodec.composite(
         UUIDUtil.STREAM_CODEC, CameraPackets.VoteTally::ballot, ByteBufCodecs.VAR_INT, CameraPackets.VoteTally::no, CameraPackets.VoteTally::new
      );

      public Type<CameraPackets.VoteTally> type() {
         return TYPE;
      }
   }
}
