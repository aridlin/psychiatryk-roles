package pl.aridlin.hammer;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

final class HammerNet {
   static final int SWING = 0;
   static final int MOB = 1;
   static final int GROUND = 2;
   static final int GLASS = 3;
   static final int MISS = 4;
   static final int READY = 5;
   static final int MACE = 6;

   static void register(RegisterPayloadHandlersEvent var0) {
      PayloadRegistrar var1 = var0.registrar("1");
      var1.playToServer(HammerNet.Attack.TYPE, HammerNet.Attack.CODEC, (var0x, var1x) -> {
         if (var1x.player() instanceof ServerPlayer var2) {
            HammerCombat.attack(var2);
         }
      });
      var1.playToClient(HammerNet.Action.TYPE, HammerNet.Action.CODEC, (var0x, var1x) -> HammerClient.receive(var0x));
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
}
