package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;

final class CardArt {
    private static final ResourceLocation FACES = HammerMod.id("textures/entity/playing_cards.png");
    private static final RenderType CARD = RenderType.entityCutoutNoCull(FACES);
    private static final int BACK = 53;

    static void install(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
            event.registerEntityRenderer(HammerMod.FLYING_CARD.get(), Renderer::new));
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() ->
            ItemProperties.register(HammerMod.CARDS.get(), HammerMod.id("next_card"),
                (deck, world, owner, seed) -> ThrowingCards.nextFace(deck) / (float)ThrowingCards.JP2)));
        NeoForge.EVENT_BUS.addListener(CardArt::input);
    }

    private static void input(InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (!event.isAttack() || player == null || !player.getMainHandItem().is(HammerMod.CARDS.get())) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (!player.isUsingItem() && !player.isSpectator() && !player.getCooldowns().isOnCooldown(HammerMod.CARDS.get())) {
            PacketDistributor.sendToServer(HammerNet.CardFlick.INSTANCE);
        }
    }

    private static void align(PoseStack stack, Vec3 direction) {
        if (direction.lengthSqr() > 1e-6) {
            stack.mulPose(new Quaternionf().rotationTo(0, 0, 1, (float)direction.x, (float)direction.y, (float)direction.z));
        }
    }

    private static void draw(PoseStack stack, VertexConsumer out, int face, int light) {
        side(stack.last(), out, Math.clamp(face, 0, ThrowingCards.JP2), light, false);
        side(stack.last(), out, BACK, light, true);
    }

    private static void side(PoseStack.Pose pose, VertexConsumer out, int index, int light, boolean back) {
        // The two surfaces share an atlas tile grid and are separated by a thin paper edge.
        float u0 = (index % 13 * 16 + 1) / 208F;
        float u1 = u0 + 14 / 208F;
        float v0 = (index / 13 * 24 + 1) / 120F;
        float v1 = v0 + 22 / 120F;
        float y = back ? -.002F : .002F;
        float side = back ? -1 : 1;
        vertex(pose, out, -.12F, y, -.18F, u0, v1, light, side);
        vertex(pose, out, -.12F, y, .18F, u0, v0, light, side);
        vertex(pose, out, .12F, y, .18F, u1, v0, light, side);
        vertex(pose, out, .12F, y, -.18F, u1, v1, light, side);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z,
                               float u, float v, int light, float side) {
        out.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, side, 0);
    }

    private static final class Renderer extends EntityRenderer<ThrowingCards.Card> {
        Renderer(EntityRendererProvider.Context context) { super(context); }
        @Override public ResourceLocation getTextureLocation(ThrowingCards.Card card) { return FACES; }

        @Override public void render(ThrowingCards.Card card, float yaw, float partial, PoseStack poses,
                                     MultiBufferSource buffers, int light) {
            poses.pushPose();
            if (card.embedded()) {
                Vec3 direction = card.embedDirection();
                if (card.level().getEntity(card.attachedId()) instanceof LivingEntity target) {
                    float bodyYaw = Mth.rotLerp(partial, target.yBodyRotO, target.yBodyRot) * Mth.DEG_TO_RAD;
                    Vec3 anchor = target.getPosition(partial).add(card.bodyOffset().yRot(-bodyYaw));
                    Vec3 relative = anchor.subtract(card.getPosition(partial));
                    poses.translate(relative.x, relative.y, relative.z);
                    direction = direction.yRot(-bodyYaw);
                }
                align(poses, direction);
                poses.translate(0, 0, -.13);
                poses.mulPose(Axis.ZP.rotationDegrees(25 + Math.floorMod(card.getId() * 37, 100)));
                poses.mulPose(Axis.XP.rotationDegrees(19));
            } else if (card.grounded()) {
                poses.mulPose(Axis.YP.rotationDegrees(Math.floorMod(card.getId() * 57, 360)));
            } else {
                align(poses, card.getDeltaMovement().normalize());
                float age = card.tickCount + partial;
                poses.mulPose(Axis.ZP.rotationDegrees(age * 45));
                poses.mulPose(Axis.XP.rotationDegrees((float)Math.sin(age * 1.4) * 11));
            }
            draw(poses, buffers.getBuffer(CARD), card.face(), light);
            poses.popPose();
            super.render(card, yaw, partial, poses, buffers, light);
        }
    }
}
