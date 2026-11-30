package pl.aridlin.train;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

final class TrainNet {
   static void register(RegisterPayloadHandlersEvent var0) {
      PayloadRegistrar var1 = var0.registrar("2");
      var1.playToServer(TrainNet.Action.TYPE, TrainNet.Action.CODEC, (var0x, var1x) -> {
         if (var1x.player() instanceof ServerPlayer var2) {
            if (var0x.kind == 0) {
               HornStrike.fire(var2);
            }

            if (var0x.kind == 1 && var2.getVehicle() instanceof TrainCar var5) {
               var5.toggleBrake(var2);
            }
         }
      });
      var1.playToClient(TrainNet.Mark.TYPE, TrainNet.Mark.CODEC, (var0x, var1x) -> TrainClient.mark(var0x.entity));
      var1.playToClient(TrainNet.Effect.TYPE, TrainNet.Effect.CODEC, (var0x, var1x) -> TrainClient.effect(var0x));
      var1.playToClient(TrainNet.Route.TYPE, TrainNet.Route.CODEC, (var0x, var1x) -> TrainClient.route(var0x));
   }

   private static void vector(RegistryFriendlyByteBuf var0, Vec3 var1) {
      var0.writeDouble(var1.x).writeDouble(var1.y).writeDouble(var1.z);
   }

   private static Vec3 vector(RegistryFriendlyByteBuf var0) {
      return new Vec3(var0.readDouble(), var0.readDouble(), var0.readDouble());
   }

   static void mark(ServerPlayer var0, int var1) {
      PacketDistributor.sendToPlayer(var0, new TrainNet.Mark(var1), new CustomPacketPayload[0]);
   }

   static void portal(ServerLevel var0, Vec3 var1, Vec3 var2, float var3, int var4) {
      near(var0, var1, new TrainNet.Effect(0, var1, var2, var3, 0, var4, false));
   }

   static void bullet(ServerLevel var0, Vec3 var1, Vec3 var2, int var3, int var4, boolean var5) {
      near(var0, var1, new TrainNet.Effect(1, var1, var2, 1.0F, var3, var4, var5));
   }

   static void impact(ServerLevel var0, Vec3 var1) {
      near(var0, var1, new TrainNet.Effect(2, var1, Vec3.ZERO, 1.0F, 0, 0, false));
   }

   static void route(TrainCar var0) {
      if (var0.level() instanceof ServerLevel var1 && var0.path() != null) {
         Vec3 var3 = var0.position();
         route(var1, var3, var0.getUUID(), var0.path().points);
      }
   }

   static void route(ServerLevel var0, Vec3 var1, UUID var2, List<Vec3> var3) {
      PacketDistributor.sendToPlayersNear(var0, null, var1.x, var1.y, var1.z, 108.0, new TrainNet.Route(var2, var3), new CustomPacketPayload[0]);
   }

   private static void near(ServerLevel var0, Vec3 var1, TrainNet.Effect var2) {
      PacketDistributor.sendToPlayersNear(var0, null, var1.x, var1.y, var1.z, 96.0, var2, new CustomPacketPayload[0]);
   }

   record Action(int kind) implements CustomPacketPayload {
      static final Type<TrainNet.Action> TYPE = new Type(TrainMod.id("action"));
      static final StreamCodec<RegistryFriendlyByteBuf, TrainNet.Action> CODEC = StreamCodec.of(
         (var0, var1) -> var0.writeVarInt(var1.kind), var0 -> new TrainNet.Action(var0.readVarInt())
      );

      public Type<TrainNet.Action> type() {
         return TYPE;
      }
   }

   record Effect(int kind, Vec3 center, Vec3 axis, float scale, int delay, int ticks, boolean recorded) implements CustomPacketPayload {
      static final Type<TrainNet.Effect> TYPE = new Type(TrainMod.id("effect"));
      static final StreamCodec<RegistryFriendlyByteBuf, TrainNet.Effect> CODEC = StreamCodec.of(
         (var0, var1) -> {
            var0.writeVarInt(var1.kind);
            TrainNet.vector(var0, var1.center);
            TrainNet.vector(var0, var1.axis);
            var0.writeFloat(var1.scale).writeVarInt(var1.delay).writeVarInt(var1.ticks).writeBoolean(var1.recorded);
         },
         var0 -> new TrainNet.Effect(
            var0.readVarInt(), TrainNet.vector(var0), TrainNet.vector(var0), var0.readFloat(), var0.readVarInt(), var0.readVarInt(), var0.readBoolean()
         )
      );

      public Type<TrainNet.Effect> type() {
         return TYPE;
      }
   }

   record Mark(int entity) implements CustomPacketPayload {
      static final Type<TrainNet.Mark> TYPE = new Type(TrainMod.id("mark"));
      static final StreamCodec<RegistryFriendlyByteBuf, TrainNet.Mark> CODEC = StreamCodec.of(
         (var0, var1) -> var0.writeVarInt(var1.entity), var0 -> new TrainNet.Mark(var0.readVarInt())
      );

      public Type<TrainNet.Mark> type() {
         return TYPE;
      }
   }

   record Route(UUID engine, List<Vec3> points) implements CustomPacketPayload {
      static final Type<TrainNet.Route> TYPE = new Type(TrainMod.id("route"));
      static final StreamCodec<RegistryFriendlyByteBuf, TrainNet.Route> CODEC = StreamCodec.of((var0, var1) -> {
         var0.writeUUID(var1.engine).writeVarInt(var1.points.size());

         for (Vec3 var3 : var1.points) {
            TrainNet.vector(var0, var3);
         }
      }, var0 -> {
         UUID var1 = var0.readUUID();
         int var2 = var0.readVarInt();
         if (var2 != 1 && var2 >= 0 && var2 <= 20) {
            ArrayList var3 = new ArrayList(var2);

            for (int var4 = 0; var4 < var2; var4++) {
               var3.add(TrainNet.vector(var0));
            }

            return new TrainNet.Route(var1, List.copyOf(var3));
         } else {
            throw new IllegalArgumentException("Invalid train route size");
         }
      });

      public Type<TrainNet.Route> type() {
         return TYPE;
      }
   }
}
