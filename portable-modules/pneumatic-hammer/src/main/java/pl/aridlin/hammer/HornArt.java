package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.common.NeoForge;

final class HornArt {
    private static final ResourceLocation GRAIN = HammerMod.id("textures/item/white.png");
    private static final RenderType SOLID = RenderType.entityCutoutNoCull(GRAIN);
    private static final RenderType GLASS = RenderType.entityTranslucent(GRAIN);
    private static final int SIDES = 24;
    private static final int BRASS = 0xffe6aa42;
    private static final int LIP = 0xffffcc65;
    private static final int DARK_BRASS = 0xff916020;

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> event.registerEntityRenderer(
            HammerMod.MOUNTED_HORN.get(), Renderer::new));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, HornArt::tap);
    }

    private static void tap(InteractionKeyMappingTriggered event) {
        var client = Minecraft.getInstance();
        if (!event.isAttack() || client.player == null || client.gameMode == null
            || !HammerMod.isHammer(client.player.getMainHandItem())
            || !(client.hitResult instanceof EntityHitResult hit)
            || !(hit.getEntity() instanceof HornOBoom.Mounted)) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        client.gameMode.attack(client.player, hit.getEntity());
        client.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    private static class Renderer extends EntityRenderer<HornOBoom.Mounted> {
        Renderer(EntityRendererProvider.Context context) { super(context); }

        @Override public ResourceLocation getTextureLocation(HornOBoom.Mounted entity) { return GRAIN; }

        @Override public void render(HornOBoom.Mounted horn, float yaw, float partialTick, PoseStack stack,
                                     MultiBufferSource buffers, int light) {
            stack.pushPose();
            try {
                stack.mulPose(Axis.YP.rotationDegrees(-horn.into().toYRot()));
                long gameTime = horn.level().getGameTime();
                float age = horn.blastAt() < 0 ? -1 : gameTime - horn.blastAt() + partialTick;
                if (age >= 0 && age < 15) {
                    float force = 1 - age / 15;
                    stack.translate(.10F * force * Mth.sin(age * 2.7F), .055F * force * Mth.cos(age * 3.2F), -.10F * force);
                    stack.mulPose(Axis.ZP.rotationDegrees(Mth.sin(age * 2.8F) * 9 * force));
                }
                stack.translate(0, .13F, -.20F);
                VertexConsumer metal = buffers.getBuffer(SOLID);
                bell(stack.last(), metal, light);
                if (horn.loadedAt() >= 0) {
                    float t = Mth.clamp((gameTime - horn.loadedAt() + partialTick) / HornOBoom.Mounted.LOAD_TICKS, 0, 1);
                    vial(stack, buffers, light, t);
                }
            } finally {
                stack.popPose();
            }
            super.render(horn, yaw, partialTick, stack, buffers, light);
        }
    }

    private static void bell(PoseStack.Pose pose, VertexConsumer out, int light) {
        float[] depth = {-.27F, -.22F, -.10F, .08F, .28F, .53F, .73F, .80F, .83F};
        float[] radius = {.066F, .072F, .070F, .083F, .13F, .25F, .48F, .53F, .53F};
        for (int i = 1; i < depth.length; i++) {
            sleeve(pose, out, depth[i - 1], radius[i - 1], depth[i], radius[i], i >= 7 ? LIP : BRASS, light);
        }
        sleeve(pose, out, .83F, .53F, .83F, .48F, LIP, light);
        sleeve(pose, out, .83F, .48F, .61F, .31F, DARK_BRASS, light);
        sleeve(pose, out, .61F, .31F, .32F, .13F, DARK_BRASS, light);
        sleeve(pose, out, .32F, .13F, .08F, .032F, DARK_BRASS, light);
        sleeve(pose, out, -.27F, .066F, -.27F, .045F, LIP, light);
    }

    private static void vial(PoseStack stack, MultiBufferSource buffers, int light, float t) {
        float push = smooth(Mth.clamp((t - .08F) / .77F, 0, 1));
        float press = (float)Math.exp(-Math.pow((t - .56F) / .16F, 2));
        float wobble = t > .63F ? Mth.sin((t - .63F) * 36) * (1 - t) : 0F;
        stack.pushPose();
        try {
            stack.translate(.26F * (1 - push) + .075F * press, -.12F * (1 - push) + .045F * press,
                -.76F + .44F * push);
            stack.mulPose(Axis.YP.rotationDegrees(-24 * (1 - push) - 18 * press));
            stack.mulPose(Axis.XP.rotationDegrees(13 * wobble));
            stack.scale(1 + .68F * press, 1 + .55F * press, 1 - .38F * press + .19F * wobble);
            var pose = stack.last();
            var solid = buffers.getBuffer(SOLID);
            sleeve(pose, solid, -.10F, .039F, -.056F, .037F, 0xffb67d45, light);
            sleeve(pose, solid, -.10F, 0, -.10F, .039F, 0xffd19b5c, light);
            sleeve(pose, solid, -.032F, .032F, .102F, .032F, 0xffc63425, light);
            var glass = buffers.getBuffer(GLASS);
            sleeve(pose, glass, -.064F, .047F, .116F, .047F, 0xa2bdeeff, light);
            sleeve(pose, glass, .116F, .046F, .135F, .013F, 0x9fe5faff, light);
            sleeve(pose, glass, -.064F, .046F, -.064F, .038F, 0xbff0fbff, light);
        } finally {
            stack.popPose();
        }
    }

    private static float smooth(float v) { return v * v * (3 - 2 * v); }

    private static void sleeve(PoseStack.Pose pose, VertexConsumer out, float z0, float r0, float z1, float r1,
                               int color, int light) {
        for (int i = 0; i < SIDES; i++) {
            float a = i * (Mth.TWO_PI / SIDES);
            float b = (i + 1) * (Mth.TWO_PI / SIDES);
            vertex(pose, out, a, r0, z0, i, 0, color, light);
            vertex(pose, out, b, r0, z0, i + 1, 0, color, light);
            vertex(pose, out, b, r1, z1, i + 1, 1, color, light);
            vertex(pose, out, a, r1, z1, i, 1, color, light);
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, float a, float radius, float z, int u, int v,
                               int color, int light) {
        float x = Mth.cos(a), y = Mth.sin(a);
        float glow = .76F + .24F * Math.max(0, y);
        int red = (int)(((color >> 16) & 255) * glow), green = (int)(((color >> 8) & 255) * glow);
        int blue = (int)((color & 255) * glow);
        out.addVertex(pose, x * radius, y * radius, z).setColor(red, green, blue, color >>> 24)
            .setUv(u / (float)SIDES, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, x, y, 0);
    }
}
