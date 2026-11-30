package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Quaternionf;

final class WinchArt {
    private static final ResourceLocation METAL = ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");
    private static final RenderType WIRES = RenderType.entityCutoutNoCull(METAL);
    private static final double[][] LINK = {
        {-.48, -.18}, {-.29, -.56}, {.29, -.56}, {.48, -.18},
        {.48, .18}, {.29, .56}, {-.29, .56}, {-.48, .18}
    };

    static void install(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
            event.registerEntityRenderer(HammerMod.WINCH_HOOK.get(), Renderer::new));
    }

    private static final class Renderer extends EntityRenderer<HandWinch.Hook> {
        Renderer(EntityRendererProvider.Context context) { super(context); }

        @Override public ResourceLocation getTextureLocation(HandWinch.Hook hook) { return METAL; }

        @Override public void render(HandWinch.Hook hook, float yaw, float partial, PoseStack poses, MultiBufferSource buffers, int light) {
            Vec3 position = hook.getPosition(partial);
            Vec3 tip = position;
            if (hook.level().getEntity(hook.targetId()) instanceof LivingEntity target) {
                tip = HandWinch.chest(target, target.getPosition(partial));
            }
            Vec3 direction = hook.getDeltaMovement().normalize();
            VertexConsumer wires = buffers.getBuffer(WIRES);
            if (hook.getOwner() instanceof LivingEntity owner) {
                Vec3 grip = owner.getRopeHoldPosition(partial);
                Vec3 from = grip.subtract(position);
                Vec3 to = tip.subtract(position);
                chain(wires, poses.last(), from, to, light);
                if (hook.targetId() >= 0 || hook.isNoGravity()) direction = tip.subtract(grip).normalize();
            }
            poses.pushPose();
            Vec3 offset = tip.subtract(position);
            poses.translate(offset.x, offset.y, offset.z);
            if (direction.lengthSqr() > 1e-6) {
                poses.mulPose(new Quaternionf().rotationTo(0, 0, 1, (float)direction.x, (float)direction.y, (float)direction.z));
            }
            PoseStack.Pose pose = poses.last();
            rod(wires, pose, new Vec3(0, 0, -.22), new Vec3(0, 0, .15), .025, 0xff646b76, light);
            for (int sign : new int[]{-1, 1}) {
                Vec3 bend = new Vec3(sign * .12, 0, .10);
                rod(wires, pose, new Vec3(0, 0, .15), bend, .021, 0xffa5b0b6, light);
                rod(wires, pose, bend, new Vec3(sign * .16, 0, -.07), .019, 0xffa5b0b6, light);
            }
            poses.popPose();
            super.render(hook, yaw, partial, poses, buffers, light);
        }
    }

    private static void chain(VertexConsumer out, PoseStack.Pose pose, Vec3 from, Vec3 to, int light) {
        Vec3 travel = to.subtract(from);
        double length = travel.length();
        if (length < .025) return;
        Vec3 forward = travel.scale(1 / length);
        Vec3 reference = Math.abs(forward.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 side = forward.cross(reference).normalize();
        Vec3 across = forward.cross(side);
        int links = Math.min(72, Math.max(1, (int)Math.ceil(length / .255)));
        double spacing = length / links;
        for (int i = 0; i < links; i++) {
            Vec3 center = from.add(forward.scale((i + .5) * spacing));
            Vec3 plane = (i & 1) == 0 ? side : across;
            int steel = (i & 1) == 0 ? 0xff777f8a : 0xffa3aab2;
            Vec3 previous = linkPoint(center, plane, forward, spacing, LINK[LINK.length - 1]);
            for (double[] vertex : LINK) {
                Vec3 point = linkPoint(center, plane, forward, spacing, vertex);
                rod(out, pose, previous, point, Math.min(.017, spacing * .12), steel, light);
                previous = point;
            }
        }
    }

    private static Vec3 linkPoint(Vec3 center, Vec3 plane, Vec3 axis, double spacing, double[] corner) {
        return center.add(plane.scale(spacing * .76 * corner[0])).add(axis.scale(spacing * corner[1]));
    }

    private static void rod(VertexConsumer out, PoseStack.Pose pose, Vec3 from, Vec3 to, double width, int color, int light) {
        Vec3 axis = to.subtract(from).normalize();
        if (axis.lengthSqr() < 1e-6) return;
        Vec3 reference = Math.abs(axis.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 side = axis.cross(reference).normalize();
        Vec3 up = axis.cross(side);
        strip(out, pose, from, to, side.scale(width), up, color, light);
        strip(out, pose, from, to, up.scale(width), side, color, light);
    }

    private static void strip(VertexConsumer out, PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 edge, Vec3 normal, int color, int light) {
        vertex(out, pose, from.subtract(edge), 0, 0, normal, color, light);
        vertex(out, pose, to.subtract(edge), 0, 1, normal, color, light);
        vertex(out, pose, to.add(edge), 1, 1, normal, color, light);
        vertex(out, pose, from.add(edge), 1, 0, normal, color, light);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, float u, float v, Vec3 normal, int color, int light) {
        out.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(color).setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(pose, (float)normal.x, (float)normal.y, (float)normal.z);
    }
}
