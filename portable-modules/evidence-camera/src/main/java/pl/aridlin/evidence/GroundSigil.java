package pl.aridlin.evidence;

import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.RenderStateShard.TransparencyStateShard;
import net.minecraft.client.renderer.RenderType.CompositeState;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.shapes.CollisionContext;

final class GroundSigil extends RenderType {
   private static final int STEPS = 112;
   private static final double TURN = Math.PI * 2;
   private final Vec3[][] surface = new Vec3[4][112];
   private static final TransparencyStateShard MULTIPLY = new TransparencyStateShard("chronicle_ground_multiply", () -> {
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.DST_COLOR, DestFactor.ZERO, SourceFactor.ZERO, DestFactor.ONE);
   }, () -> {
      RenderSystem.disableBlend();
      RenderSystem.defaultBlendFunc();
   });
   static final RenderType LAYER = RenderType.create(
      "chronicle_ground",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.QUADS,
      32768,
      false,
      false,
      CompositeState.builder()
         .setShaderState(POSITION_COLOR_SHADER)
         .setTransparencyState(MULTIPLY)
         .setWriteMaskState(COLOR_WRITE)
         .setDepthTestState(LEQUAL_DEPTH_TEST)
         .setCullState(NO_CULL)
         .createCompositeState(false)
   );

   private GroundSigil(String var1, VertexFormat var2, Mode var3, int var4, boolean var5, boolean var6, Runnable var7, Runnable var8) {
      super(var1, var2, var3, var4, var5, var6, var7, var8);
   }

   GroundSigil(ClientLevel var1, Vec3 var2, int var3) {
      this("ground_sigil_data", DefaultVertexFormat.POSITION_COLOR, Mode.QUADS, 0, false, false, () -> {}, () -> {});
      double[] var4 = new double[]{var3 * 0.94, var3 * 0.94 + 0.21, var3 * 0.8, var3 * 0.8 + 0.085};

      for (int var5 = 0; var5 < var4.length; var5++) {
         double var6 = var4[var5];

         for (int var8 = 0; var8 < 112; var8++) {
            double var9 = var8 * (Math.PI * 2) / 112.0;
            double var11 = var2.x + Math.cos(var9) * var6;
            double var13 = var2.z + Math.sin(var9) * var6;
            BlockHitResult var15 = var1.clip(
               new ClipContext(
                  new Vec3(var11, var2.y + Math.min(5, var3), var13),
                  new Vec3(var11, var2.y - var3 - 2.0, var13),
                  Block.COLLIDER,
                  Fluid.NONE,
                  CollisionContext.empty()
               )
            );
            if (var15.getType() == Type.BLOCK && var15.getDirection() == Direction.UP) {
               this.surface[var5][var8] = var15.getLocation().add(0.0, 0.017 + var5 * 0.001, 0.0);
            }
         }
      }
   }

   void draw(VertexConsumer var1, Pose var2, double var3) {
      float var5 = (float)(Mth.clamp((var3 - 0.14) / 0.13, 0.0, 1.0) * (1.0 - Mth.clamp((var3 - 0.72) / 0.82, 0.0, 1.0)));
      if (!(var5 <= 0.0F)) {
         for (int var6 = 0; var6 < 112; var6++) {
            int var7 = (var6 + 1) % 112;
            if (var6 % 14 < 11) {
               band(var1, var2, this.surface[0][var6], this.surface[0][var7], this.surface[1][var7], this.surface[1][var6], var5);
            }

            if (var6 % 14 >= 4 && var6 % 14 < 12) {
               band(var1, var2, this.surface[2][var6], this.surface[2][var7], this.surface[3][var7], this.surface[3][var6], var5 * 0.72F);
            }

            if (var6 % 14 == 5 || var6 % 14 == 8) {
               band(var1, var2, this.surface[2][var6], this.surface[0][var6], this.surface[0][var7], this.surface[2][var7], var5 * 0.92F);
            }
         }
      }
   }

   void dust(ClientLevel var1, Vec3 var2) {
      RandomSource var3 = var1.random;

      for (byte var4 = 0; var4 < 112; var4 += 3) {
         Vec3 var5 = this.surface[0][var4];
         if (var5 != null) {
            Vec3 var6 = new Vec3(var5.x - var2.x, 0.0, var5.z - var2.z).normalize();
            SimpleParticleType var7 = var4 % 9 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.POOF;
            var1.addParticle(var7, var5.x, var5.y + 0.06, var5.z, var6.x * 0.19, 0.045 + var3.nextDouble() * 0.095, var6.z * 0.19);
         }
      }
   }

   private static void band(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, Vec3 var5, float var6) {
      if (var2 != null && var3 != null && var4 != null && var5 != null) {
         double var7 = Math.min(Math.min(var2.y, var3.y), Math.min(var4.y, var5.y));
         double var9 = Math.max(Math.max(var2.y, var3.y), Math.max(var4.y, var5.y));
         if (!(var9 - var7 > 0.18)) {
            tint(var0, var1, var2, var6);
            tint(var0, var1, var3, var6);
            tint(var0, var1, var4, var6);
            tint(var0, var1, var5, var6);
         }
      }
   }

   private static void tint(VertexConsumer var0, Pose var1, Vec3 var2, float var3) {
      var0.addVertex(var1, (float)var2.x, (float)var2.y, (float)var2.z).setColor(1.0F - var3 * 0.17F, 1.0F - var3 * 0.63F, 1.0F - var3 * 0.86F, 1.0F);
   }
}
