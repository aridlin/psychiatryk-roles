package pl.aridlin.evidence.mixin;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.evidence.CaptureSessions;
import pl.aridlin.evidence.ForkFields;

@Mixin({ServerGamePacketListenerImpl.class})
abstract class SpherePlayerPackets {
   @Shadow
   public ServerPlayer player;

   @Inject(method = "noBlocksAround", at = @At("RETURN"), cancellable = true)
   private void evidence$checkForkSupport(Entity actor, CallbackInfoReturnable<Boolean> result) {
      if (result.getReturnValueZ() && ForkFields.supportsActor(actor)) {
         result.setReturnValue(false);
      }
   }

   @ModifyVariable(
      method = {"handleMovePlayer"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
         shift = Shift.AFTER
      ),
      argsOnly = true
   )
   private ServerboundMovePlayerPacket evidence$clampPosition(ServerboundMovePlayerPacket var1) {
      if (!var1.hasPosition()) {
         return var1;
      } else {
         Vec3 var2 = this.player.position();
         Vec3 var3 = new Vec3(var1.getX(var2.x), var1.getY(var2.y), var1.getZ(var2.z));
         Vec3 var4 = ForkFields.constrain(this.player,var2,var3);
         var4 = CaptureSessions.limitMovement(this.player,var2,var4);
         if (var4 == var3) {
            return var1;
         } else {
            return (ServerboundMovePlayerPacket)(!var1.hasRotation()
               ? new Pos(var4.x, var4.y, var4.z, var1.isOnGround())
               : new PosRot(var4.x, var4.y, var4.z, var1.getYRot(this.player.getYRot()), var1.getXRot(this.player.getXRot()), var1.isOnGround()));
         }
      }
   }
}
