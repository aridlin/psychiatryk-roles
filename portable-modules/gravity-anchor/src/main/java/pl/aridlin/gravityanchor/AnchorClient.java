package pl.aridlin.gravityanchor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;

final class AnchorClient {
    private static final RenderType BRIDGE = RenderType.debugQuads();
    private static final RenderType LINES = RenderType.lines();
    private static final int LINK = 0xff48c3ec, LINK_HIGHLIGHT = 0xffd8f9ff;
    private static final int GUIDE = 0x3857d0ff;
    private static final double FULL_CIRCLE = Math.PI * 2;
    private static long impactTime;
    private static float impactStrength;

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> event.registerEntityRenderer(GravityAnchor.BOLT.get(), BoltRenderer::new));
        NeoForge.EVENT_BUS.addListener(AnchorClient::renderFields);
        NeoForge.EVENT_BUS.addListener(AnchorClient::shake);
    }

    static void rattle(Vec3 point) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        impactStrength = (float) Math.max(0, 1 - point.distanceTo(camera.getPosition()) / 15);
        impactTime = System.nanoTime();
    }

    private static void shake(ViewportEvent.ComputeCameraAngles event) {
        double ticks = (System.nanoTime() - impactTime) / 240_000_000.0;
        if (ticks >= 1) return;
        double amplitude = impactStrength * (1 - ticks) * (1 - ticks);
        event.setRoll(event.getRoll() + (float) (1.3 * Math.sin(ticks * 18) * amplitude));
        event.setPitch(event.getPitch() + (float) (1.1 * Math.sin(ticks * 23) * amplitude));
        event.setYaw(event.getYaw() + (float) (.55 * Math.sin(ticks * 15) * amplitude));
    }

    private static void renderFields(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var snapshot = AnchorFields.snapshot(mc.level);
        if (snapshot.domes().isEmpty() && snapshot.links().isEmpty()) return;
        var buffers = mc.renderBuffers().bufferSource();
        Vec3 camera = event.getCamera().getPosition();
        var stack = event.getPoseStack();
        stack.pushPose();
        try {
            stack.translate(-camera.x, -camera.y, -camera.z);
            PoseStack.Pose pose = stack.last();
            var bridge = buffers.getBuffer(BRIDGE);
            for (var link : snapshot.links()) {
                if (!link.complete() || !link.bounds().inflate(56).contains(camera)) continue;
                for (var tile : link.bridge().tiles()) {
                    if (!tile.exposed(mc.level)) continue;
                    int color = tile.rail() ? 0xaa71dfff : 0x6053bde8;
                    bridgeVertex(bridge, pose, tile.a(), color);
                    bridgeVertex(bridge, pose, tile.b(), color);
                    bridgeVertex(bridge, pose, tile.c(), color);
                    bridgeVertex(bridge, pose, tile.d(), color);
                }
            }
            buffers.endBatch(BRIDGE);
            VertexConsumer consumer = buffers.getBuffer(LINES);
            boolean guides = mc.player.isHolding(GravityAnchor.LAUNCHER.get());
            if (guides) for (var dome : snapshot.domes()) {
                if (camera.distanceToSqr(dome.point().position()) <= 48 * 48) drawDome(consumer, pose, dome.point());
            }
            for (var link : snapshot.links()) {
                if (link.curve().stream().noneMatch(point -> camera.distanceToSqr(point.position()) <= 56 * 56)) continue;
                drawLinks(consumer, pose, link.curve());
                if (guides && link.complete()) drawTube(consumer, pose, link.curve());
            }
            buffers.endBatch(LINES);
        } finally {
            stack.popPose();
        }
    }

    private static void bridgeVertex(VertexConsumer out, PoseStack.Pose pose, Vec3 point, int color) {
        out.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(color);
    }

    private static void drawDome(VertexConsumer out, PoseStack.Pose pose, AnchorFields.Point point) {
        Vec3 axis = point.outward(), basis = perpendicular(axis), second = axis.cross(basis);
        double radius = GravityAnchor.RADIUS;
        ring(out, pose, point.position(), basis.scale(radius), second.scale(radius), FULL_CIRCLE, 48, GUIDE);
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.PI / 3;
            Vec3 radial = basis.scale(Math.cos(angle)).add(second.scale(Math.sin(angle)));
            ring(out, pose, point.position(), radial.scale(radius), axis.scale(radius), Math.PI, 24, GUIDE);
        }
    }

    private static void drawTube(VertexConsumer out, PoseStack.Pose pose, List<AnchorFields.Point> curve) {
        Vec3 lastAxis = null;
        Vec3[] last = new Vec3[4];
        for (int i = 0; i < curve.size(); i += 4) {
            Vec3 center = curve.get(i).position();
            Vec3 tangent = curve.get(Math.min(curve.size() - 1, i + 1)).position()
                .subtract(curve.get(Math.max(0, i - 1)).position()).normalize();
            if (tangent.lengthSqr() == 0) continue;
            Vec3 side = lastAxis == null ? perpendicular(tangent) : lastAxis.subtract(tangent.scale(lastAxis.dot(tangent))).normalize();
            if (side.lengthSqr() == 0) side = perpendicular(tangent);
            lastAxis = side;
            Vec3 up = tangent.cross(side);
            double radius = GravityAnchor.TUNNEL_RADIUS;
            if (i % 8 == 0) ring(out, pose, center, side.scale(radius), up.scale(radius), FULL_CIRCLE, 32, GUIDE);
            Vec3[] points = {center.add(side.scale(radius)), center.add(up.scale(radius)),
                center.subtract(side.scale(radius)), center.subtract(up.scale(radius))};
            for (int rail = 0; rail < points.length; rail++) {
                if (last[rail] != null) line(out, pose, last[rail], points[rail], GUIDE);
            }
            last = points;
        }
    }

    private static void drawLinks(VertexConsumer out, PoseStack.Pose pose, List<AnchorFields.Point> curve) {
        double untilNext = .15;
        Vec3 lastSide = null;
        int link = 0;
        for (int i = 1; i < curve.size(); i++) {
            Vec3 start = curve.get(i - 1).position();
            Vec3 segment = curve.get(i).position().subtract(start);
            double length = segment.length();
            if (length < 1e-6) continue;
            Vec3 tangent = segment.scale(1 / length);
            Vec3 side = lastSide == null ? perpendicular(tangent) : lastSide.subtract(tangent.scale(lastSide.dot(tangent))).normalize();
            if (side.lengthSqr() == 0) side = perpendicular(tangent);
            lastSide = side;
            while (untilNext <= length) {
                Vec3 center = start.add(tangent.scale(untilNext));
                Vec3 width = (link % 2 == 0 ? side : tangent.cross(side)).scale(.09);
                ring(out, pose, center, tangent.scale(.215), width, FULL_CIRCLE, 10, LINK);
                ring(out, pose, center, tangent.scale(.175), width.scale(.72), FULL_CIRCLE, 8, LINK_HIGHLIGHT);
                link++;
                untilNext += .32;
            }
            untilNext -= length;
        }
    }

    private static Vec3 perpendicular(Vec3 axis) {
        return axis.cross(Math.abs(axis.y) > .85 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
    }

    private static void ring(VertexConsumer out, PoseStack.Pose pose, Vec3 center, Vec3 a, Vec3 b, double angle, int slices, int color) {
        Vec3 previous = center.add(a);
        for (int i = 1; i <= slices; i++) {
            double theta = i * angle / slices;
            Vec3 next = center.add(a.scale(Math.cos(theta))).add(b.scale(Math.sin(theta)));
            line(out, pose, previous, next, color);
            previous = next;
        }
    }

    private static void line(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, int color) {
        Vec3 direction = b.subtract(a).normalize();
        out.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(color)
            .setNormal(pose, (float) direction.x, (float) direction.y, (float) direction.z);
        out.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(color)
            .setNormal(pose, (float) direction.x, (float) direction.y, (float) direction.z);
    }

    private static final class BoltRenderer extends EntityRenderer<AnchorBolt> {
        BoltRenderer(EntityRendererProvider.Context context) { super(context); }

        @Override public void render(AnchorBolt bolt, float yaw, float partial, PoseStack pose,
                                     MultiBufferSource buffers, int light) {
            pose.pushPose();
            if (bolt.latched()) {
                pose.mulPose(bolt.face().getRotation());
                pose.translate(0, .105, 0);
            } else {
                pose.mulPose(Axis.YP.rotationDegrees(-bolt.getYRot()));
                pose.mulPose(Axis.XP.rotationDegrees(bolt.getXRot() - 90));
            }
            pose.scale(.58F, .58F, .58F);
            Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(GravityAnchor.BOLT_MODEL.get()),
                ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, bolt.level(), bolt.getId());
            pose.popPose();
            super.render(bolt, yaw, partial, pose, buffers, light);
        }

        @Override public ResourceLocation getTextureLocation(AnchorBolt bolt) {
            return ResourceLocation.withDefaultNamespace("textures/atlas/blocks.png");
        }
    }
}
