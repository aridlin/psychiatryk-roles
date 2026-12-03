package pl.aridlin.hammer;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class HammerNet {
   static final int SWING = 0;
   static final int MOB = 1;
   static final int GROUND = 2;
   static final int GLASS = 3;
   static final int MISS = 4;
   static final int READY = 5;
   static final int MACE = 6;
   static final int RIVET_HIT = 7, RIVET_RELOAD = 8, RIVET_STROKE = 9, RIVET_PLANT = 10, RIVET_FINISH = 11;
   static final int SCOOTER_IMPACT = 12;
   static final int WINCH_LATCH = 13, WINCH_RELEASE = 14;
   static final int CHAIR_SWING = 15, CHAIR_HIT = 16;

   static final int PIPE_START = 17, PIPE_STOP = 18, PIPE_STREAK = 19, PIPE_CRIT = 20;
   static final int HORN_BLAST = 21;

   static void register(RegisterPayloadHandlersEvent var0) {
      PayloadRegistrar var1 = var0.registrar("12");
      var0.registrar("1").optional().playToServer(ZipperRelease.TYPE, StreamCodec.unit(ZipperRelease.INSTANCE),
         (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) ZipperPanel.Panel.release(player);
         });
      HandbrakePackets.register(var1);
      StickerNet.register(var1);
      StickerNet.confirmations(var0.registrar("1").optional());
      ThinkPadNet.register(var1);
      var1.playToServer(HammerNet.Attack.TYPE, HammerNet.Attack.CODEC, (var0x, var1x) -> {
         if (var1x.player() instanceof ServerPlayer var2) {
            HammerCombat.attack(var2);
         }
      });
      var1.playToClient(HammerNet.Action.TYPE, HammerNet.Action.CODEC, (var0x, var1x) -> HammerClient.receive(var0x));
      var1.playToClient(Rivets.TYPE, Rivets.CODEC, (payload, context) -> RivetArt.pins(payload));
      var1.playToClient(DrivenRivets.TYPE, DrivenRivets.CODEC, (payload, context) -> RivetArt.marks(payload));
      var1.playToServer(RivetTrigger.TYPE, RivetTrigger.CODEC, (payload, context) -> {
         if (context.player() instanceof ServerPlayer player) Riveter.trigger(player,payload.held());
      });
      var1.playToServer(CardFlick.TYPE, StreamCodec.unit(CardFlick.INSTANCE), (payload, context) -> {
         if (context.player() instanceof ServerPlayer player) ThrowingCards.flick(player);
      });
      var1.playToServer(ChairAttack.TYPE, StreamCodec.unit(ChairAttack.INSTANCE), (payload, context) -> {
         if (context.player() instanceof ServerPlayer player) ChairCombat.attack(player);
      });
      var1.playToServer(PipeAttack.TYPE, StreamCodec.unit(PipeAttack.INSTANCE), (payload, context) -> {
         if (context.player() instanceof ServerPlayer player) RhythmPipe.attack(player);
      });
      var1.playToClient(CardTrail.TYPE, CardTrail.CODEC, (payload, context) ->
         HammerShaders.cardTrail(payload.start(), payload.end(), System.nanoTime()));
   }

   record ZipperRelease() implements CustomPacketPayload {
      static final ZipperRelease INSTANCE = new ZipperRelease();
      static final Type<ZipperRelease> TYPE = new Type<>(HammerMod.id("zipper_release"));
      @Override public Type<ZipperRelease> type() { return TYPE; }
   }

   record PipeAttack() implements CustomPacketPayload {
      static final PipeAttack INSTANCE = new PipeAttack();
      static final Type<PipeAttack> TYPE = new Type<>(HammerMod.id("pipe_attack"));
      @Override public Type<PipeAttack> type() { return TYPE; }
   }

   record ChairAttack() implements CustomPacketPayload {
      static final ChairAttack INSTANCE = new ChairAttack();
      static final Type<ChairAttack> TYPE = new Type<>(HammerMod.id("chair_attack"));
      @Override public Type<ChairAttack> type() { return TYPE; }
   }

   static void cardTrail(ServerLevel level, Vec3 start, Vec3 end) {
      Vec3 axis = end.subtract(start);
      double squaredLength = axis.lengthSqr();
      if (squaredLength < 1e-6) return;
      var trail = new CardTrail(start, end);
      for (ServerPlayer player : level.players()) {
         double along = Math.clamp(player.position().subtract(start).dot(axis) / squaredLength, 0, 1);
         if (player.position().distanceToSqr(start.add(axis.scale(along))) <= 56 * 56) {
            PacketDistributor.sendToPlayer(player, trail);
         }
      }
   }

   record CardFlick() implements CustomPacketPayload {
      static final CardFlick INSTANCE = new CardFlick();
      static final Type<CardFlick> TYPE = new Type<>(HammerMod.id("card_flick"));
      @Override public Type<CardFlick> type() { return TYPE; }
   }

   record CardTrail(Vec3 start, Vec3 end) implements CustomPacketPayload {
      static final Type<CardTrail> TYPE = new Type<>(HammerMod.id("card_trail"));
      private static final StreamCodec<RegistryFriendlyByteBuf, Vec3> POINT = StreamCodec.composite(
         ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
      static final StreamCodec<RegistryFriendlyByteBuf, CardTrail> CODEC = StreamCodec.composite(
         POINT, CardTrail::start, POINT, CardTrail::end, CardTrail::new);
      @Override public Type<CardTrail> type() { return TYPE; }
   }

   public static void scooterImpact(ServerPlayer driver, net.minecraft.world.entity.LivingEntity target, Vec3 contact) {
      around(driver, SCOOTER_IMPACT, contact, target.getId());
   }

   static void around(ServerPlayer var0, int var1, Vec3 var2, int var3) {
      PacketDistributor.sendToPlayersNear(
         var0.serverLevel(),
         null,
         var2.x,
         var2.y,
         var2.z,
         48.0,
         new HammerNet.Action(var0.getUUID(), var1, var2.x, var2.y, var2.z, var3),
         new CustomPacketPayload[0]
      );
   }

   record Action(UUID player, int kind, double x, double y, double z, int entity) implements CustomPacketPayload {
      static final Type<HammerNet.Action> TYPE = new Type(HammerMod.id("action"));
      static final StreamCodec<RegistryFriendlyByteBuf, HammerNet.Action> CODEC = StreamCodec.composite(
         UUIDUtil.STREAM_CODEC,
         HammerNet.Action::player,
         ByteBufCodecs.VAR_INT,
         HammerNet.Action::kind,
         ByteBufCodecs.DOUBLE,
         HammerNet.Action::x,
         ByteBufCodecs.DOUBLE,
         HammerNet.Action::y,
         ByteBufCodecs.DOUBLE,
         HammerNet.Action::z,
         ByteBufCodecs.VAR_INT,
         HammerNet.Action::entity,
         HammerNet.Action::new
      );

      public Type<HammerNet.Action> type() {
         return TYPE;
      }

      Vec3 point() {
         return new Vec3(this.x, this.y, this.z);
      }
   }

   record Attack() implements CustomPacketPayload {
      static final Type<HammerNet.Attack> TYPE = new Type(HammerMod.id("attack"));
      static final StreamCodec<RegistryFriendlyByteBuf, HammerNet.Attack> CODEC = StreamCodec.unit(new HammerNet.Attack());

      public Type<HammerNet.Attack> type() {
         return TYPE;
      }
   }

   record Rivets(int entity, CompoundTag pins) implements CustomPacketPayload {
      static final Type<Rivets> TYPE = new Type<>(HammerMod.id("rivets"));
      static final StreamCodec<RegistryFriendlyByteBuf, Rivets> CODEC = StreamCodec.composite(
         ByteBufCodecs.VAR_INT, Rivets::entity,
         ByteBufCodecs.COMPOUND_TAG, Rivets::pins,
         Rivets::new
      );

      @Override public Type<Rivets> type() {
         return TYPE;
      }
   }

   record RivetTrigger(boolean held) implements CustomPacketPayload {
      static final Type<RivetTrigger> TYPE = new Type<>(HammerMod.id("rivet_trigger"));
      static final StreamCodec<RegistryFriendlyByteBuf, RivetTrigger> CODEC =
         ByteBufCodecs.BOOL.map(RivetTrigger::new,RivetTrigger::held).cast();

      @Override public Type<RivetTrigger> type() {
         return TYPE;
      }
   }

   record DrivenRivets(int entity, CompoundTag marks) implements CustomPacketPayload {
      static final Type<DrivenRivets> TYPE = new Type<>(HammerMod.id("driven_rivets"));
      static final StreamCodec<RegistryFriendlyByteBuf, DrivenRivets> CODEC = StreamCodec.composite(
         ByteBufCodecs.VAR_INT, DrivenRivets::entity,
         ByteBufCodecs.COMPOUND_TAG, DrivenRivets::marks,
         DrivenRivets::new);

      @Override public Type<DrivenRivets> type() {
         return TYPE;
      }
   }
}
