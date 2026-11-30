package pl.aridlin.gravityanchor;

import gravitychanger.api.GravityChangerAPI;
import gravitychanger.api.GravityUpdateEvent;
import gravitychanger.api.RotationParameters;
import gravitychanger.util.RotationUtil;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent.Post;

public final class AnchorGravity {
   private static final RotationParameters ROTATION = new RotationParameters(false, false, 360);
   private static final RotationParameters SCOOTER_ROTATION = new RotationParameters(true, false, 360);
   private static final ResourceLocation SCOOTER = ResourceLocation.fromNamespaceAndPath("goplanska_kukirin", "scooter");
   private static final Map<Entity, AnchorGravity.FieldState> FIELDS = new WeakHashMap<>();

   public static boolean isScooter(Entity var0) {
      return BuiltInRegistries.ENTITY_TYPE.getKey(var0.getType()).equals(SCOOTER);
   }

   static boolean eligible(Entity var0) {
      return var0 != null && !(var0 instanceof AnchorBolt) && !(var0 instanceof Player var1 && (var1.isSpectator() || var1.getAbilities().flying));
   }

   static synchronized void update(GravityUpdateEvent var0) {
      Entity var1 = var0.getEntity();
      AnchorGravity.FieldState var2 = FIELDS.get(var1);
      AnchorFields.Sample var3 = eligible(var1) ? AnchorFields.sample(var1.level(), var1.position(), var2 == null ? null : var2.field.group()) : null;
      if (var3 == null) {
         if (FIELDS.remove(var1) != null) {
            var0.getGravity().applyGravityDirectionEffect(GravityChangerAPI.getBaseGravityDirection(var1), rotation(var1), 1.0E-4);
         }
      } else {
         Direction var4 = Direction.getNearest(var3.down());
         if (var3.tunnel() && var2 != null && var2.field.group().equals(var3.group())) {
            double var5 = var3.down().dot(axis(var4).subtract(axis(var2.footing)));
            if (var5 < 0.06) {
               var4 = var2.footing;
            }
         }

         FIELDS.put(var1, new AnchorGravity.FieldState(var3, var4));
         var0.getGravity().applyGravityDirectionEffect(var4, rotation(var1), 700.0);
      }
   }

   private static RotationParameters rotation(Entity var0) {
      return isScooter(var0) ? SCOOTER_ROTATION : ROTATION;
   }

   static synchronized void applyTunnelPull(Post var0) {
      Entity var1 = var0.getEntity();
      AnchorGravity.FieldState var2 = FIELDS.get(var1);
      if (var2 != null
         && var2.field.tunnel()
         && var1 instanceof LivingEntity var3
         && !var3.isInWaterOrBubble()
         && !var3.isInLava()
         && !var3.isFallFlying()
         && (!var1.level().isClientSide || var1.isControlledByLocalInstance())) {
         Direction var4 = GravityChangerAPI.getGravityDirection(var1);
         if (var4 == var2.footing) {
            Vec3 var5 = var2.field.down();
            double var6 = Math.clamp((var2.field.edge() + 0.8) / 1.65, 0.0, 1.0);
            double var8 = var6 * var6 * (3.0 - 2.0 * var6);
            Vec3 var10 = axis(GravityChangerAPI.getBaseGravityDirection(var1)).lerp(var5, var8);
            Vec3 var11 = var10.subtract(axis(var4)).scale(var1.getGravity());
            Vec3 var12 = RotationUtil.vecWorldToPlayer(var11, var4);
            if (!var1.onGround()) {
               var1.addDeltaMovement(var12);
            }
         }
      }
   }

   private static Vec3 axis(Direction var0) {
      return Vec3.atLowerCornerOf(var0.getNormal());
   }

   private record FieldState(AnchorFields.Sample field, Direction footing) {
   }
}
