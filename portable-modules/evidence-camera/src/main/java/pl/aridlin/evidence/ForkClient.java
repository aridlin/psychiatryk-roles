package pl.aridlin.evidence;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import org.joml.Quaternionf;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

final class ForkClient {
    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> event.registerEntityRenderer(ForkItem.THROWN.get(), ForkRenderer::new));
        NeoForge.EVENT_BUS.addListener(ForkClient::draw);
        NeoForge.EVENT_BUS.addListener(ForkClient::recall);
    }

    private static void recall(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
        var player = Minecraft.getInstance().player;
        if (player != null && player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
            PacketDistributor.sendToServer(CameraPackets.RecallFork.INSTANCE);
        }
    }

    static void receive(ForkFields.Packet msg) {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return;
        ForkFields.receive(client.level, msg);
        if ((msg.flags() & 2) != 0 && net.neoforged.fml.ModList.get().isLoaded("pneumatic_hammer")) {
            pl.aridlin.hammer.HammerShaders.forkImpact(msg.anchor().contact(), client.player.getId() == msg.victim()
                || client.player.position().distanceToSqr(msg.anchor().contact()) < 150);
        }
    }

    private static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var client = Minecraft.getInstance();
        if (client.level == null) return;
        var fields = ForkFields.active(client.level);
        if (fields.isEmpty()) return;
        var buffers = client.renderBuffers().bufferSource();
        var eye = event.getCamera().getPosition();
        var poses = event.getPoseStack();
        poses.pushPose();
        try {
            poses.translate(-eye.x, -eye.y, -eye.z);
            boolean refraction = ChronicleShell.copyScene(client);
            var layer = refraction ? ChronicleShell.LAYER : ChronicleShell.FALLBACK;
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            for (var field : fields) {
                double age = Math.max(0, client.level.getGameTime() - field.start() + partial);
                double t = Math.clamp(age / 9, 0, 1);
                double radius = ForkItem.RADIUS * (.12 + .88 * (1 - Math.pow(1 - t, 3)));
                ChronicleShell.drawFork(buffers.getBuffer(layer), poses.last(), eye, field.center(), radius, field.dome(), (float)(1 - t), refraction);
            }
            buffers.endBatch(layer);
            for (var field : fields) {
                var anchor = field.anchor();
                if (field.dome()) crack(buffers.getBuffer(RenderType.lines()), poses.last(), anchor.contact());
                if (field.victim() < 0) {
                    embedded(client, buffers, poses, anchor.contact(), anchor.outward());
                } else if (client.level.getEntity(field.victim()) instanceof net.minecraft.world.entity.LivingEntity target && target.isAlive()) {
                    float yaw = Mth.rotLerp(partial, target.yBodyRotO, target.yBodyRot);
                    float rotation = (anchor.impactYaw() - yaw) * Mth.DEG_TO_RAD;
                    Vec3 contact = target.getPosition(partial).add(anchor.offset().yRot(rotation));
                    embedded(client, buffers, poses, contact, anchor.outward().yRot(rotation));
                }
            }
            buffers.endBatch();
        } finally { poses.popPose(); }
    }

    private static void embedded(Minecraft client, MultiBufferSource buffers, PoseStack pose, Vec3 contact, Vec3 outward) {
        BlockPos sample = BlockPos.containing(contact.add(outward.scale(.25)));
        int light = LightTexture.pack(client.level.getBrightness(LightLayer.BLOCK, sample),
            client.level.getBrightness(LightLayer.SKY, sample));
        pose.pushPose();
        pose.translate(contact.x, contact.y, contact.z);
        pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float)-outward.x, (float)-outward.y, (float)-outward.z));
        // The middle tine reaches y=16 in the model. Leave its tip slightly inside the surface.
        pose.translate(0, -.46, 0);
        client.getItemRenderer().renderStatic(ForkItem.ITEM.get().getDefaultInstance(), ItemDisplayContext.NONE,
            light, OverlayTexture.NO_OVERLAY, pose, buffers, client.level, 0);
        pose.popPose();
    }

    private static void crack(VertexConsumer out, PoseStack.Pose pose, Vec3 hit) {
        for (int branch = 0; branch < 6; branch++) {
            double direction = branch * Math.PI / 3 + .14;
            Vec3 previous = hit;
            for (int step = 1; step <= 4; step++) {
                double bend = direction + .29 * Math.sin(step * 2.8 + branch * 1.63);
                double length = step * (.09 + .012 * (branch % 3));
                Vec3 next = hit.add(Math.cos(bend) * length, Math.sin(bend) * length, Math.sin(branch) * length * .38);
                Vec3 normal = next.subtract(previous).normalize();
                int color = step % 2 == 0 ? 0xff7dfa64 : 0xffe3ffb7;
                line(out, pose, previous, normal, color);
                line(out, pose, next, normal, color);
                previous = next;
            }
        }
    }

    private static void line(VertexConsumer out, PoseStack.Pose pose, Vec3 point, Vec3 normal, int color) {
        out.addVertex(pose, (float)point.x, (float)point.y, (float)point.z).setColor(color)
            .setNormal(pose, (float)normal.x, (float)normal.y, (float)normal.z);
    }

    private static final class ForkRenderer extends EntityRenderer<ForkItem.Projectile> {
        ForkRenderer(EntityRendererProvider.Context context) { super(context); }
        @Override public ResourceLocation getTextureLocation(ForkItem.Projectile item) { return TextureAtlas.LOCATION_BLOCKS; }
        @Override public void render(ForkItem.Projectile item, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            pose.mulPose(Axis.XP.rotationDegrees(item.getViewXRot(partial) + 65));
            pose.mulPose(Axis.YP.rotationDegrees((item.tickCount + partial) * 31));
            Minecraft.getInstance().getItemRenderer().renderStatic(item.getItem(), ItemDisplayContext.NONE, light,
                OverlayTexture.NO_OVERLAY, pose, buffers, item.level(), item.getId());
            pose.popPose();
            super.render(item, yaw, partial, pose, buffers, light);
        }
    }
}
