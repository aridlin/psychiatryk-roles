package pl.aridlin.evidence;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class GroundSigil extends RenderType {
    private static final int STEPS = 112;
    private static final double TURN = Math.PI * 2;
    private final Vec3[][] surface = new Vec3[4][STEPS];

    private static final TransparencyStateShard MULTIPLY = new TransparencyStateShard("chronicle_ground_multiply", () -> {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.ZERO,
            GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
    }, () -> {
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    });

    static final RenderType LAYER = RenderType.create("chronicle_ground", DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS, 32768, false, false, CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(MULTIPLY)
            .setWriteMaskState(COLOR_WRITE).setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
            .createCompositeState(false));

    private GroundSigil(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling, boolean sort,
                        Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    GroundSigil(ClientLevel level, Vec3 center, int radius) {
        this("ground_sigil_data", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        double[] distances = {radius * .94, radius * .94 + .21, radius * .80, radius * .80 + .085};
        for (int track = 0; track < distances.length; track++) {
            double distance = distances[track];
            for (int i = 0; i < STEPS; i++) {
                double angle = i * TURN / STEPS;
                double x = center.x + Math.cos(angle) * distance;
                double z = center.z + Math.sin(angle) * distance;
                var hit = level.clip(new ClipContext(new Vec3(x, center.y + Math.min(5, radius), z),
                    new Vec3(x, center.y - radius - 2, z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    net.minecraft.world.phys.shapes.CollisionContext.empty()));
                if (hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == net.minecraft.core.Direction.UP) {
                    surface[track][i] = hit.getLocation().add(0, .017 + track * .001, 0);
                }
            }
        }
    }

    void draw(VertexConsumer out, PoseStack.Pose pose, double age) {
        float active = (float)(Mth.clamp((age - .14) / .13, 0, 1) * (1 - Mth.clamp((age - .72) / .82, 0, 1)));
        if (active <= 0) return;
        for (int i = 0; i < STEPS; i++) {
            int next = (i + 1) % STEPS;
            if (i % 14 < 11) band(out, pose, surface[0][i], surface[0][next], surface[1][next], surface[1][i], active);
            if (i % 14 >= 4 && i % 14 < 12) band(out, pose, surface[2][i], surface[2][next], surface[3][next], surface[3][i], active * .72f);
            if (i % 14 == 5 || i % 14 == 8) {
                band(out, pose, surface[2][i], surface[0][i], surface[0][next], surface[2][next], active * .92f);
            }
        }
    }

    void dust(ClientLevel level, Vec3 center) {
        var random = level.random;
        for (int i = 0; i < STEPS; i += 3) {
            Vec3 surfacePoint = surface[0][i];
            if (surfacePoint == null) continue;
            Vec3 outward = new Vec3(surfacePoint.x - center.x, 0, surfacePoint.z - center.z).normalize();
            var type = (i % 9 == 0) ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.POOF;
            level.addParticle(type, surfacePoint.x, surfacePoint.y + .06, surfacePoint.z,
                outward.x * .19, .045 + random.nextDouble() * .095, outward.z * .19);
        }
    }

    private static void band(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float opacity) {
        if (a == null || b == null || c == null || d == null) return;
        double min = Math.min(Math.min(a.y, b.y), Math.min(c.y, d.y));
        double max = Math.max(Math.max(a.y, b.y), Math.max(c.y, d.y));
        if (max - min > .18) return;
        tint(out, pose, a, opacity);
        tint(out, pose, b, opacity);
        tint(out, pose, c, opacity);
        tint(out, pose, d, opacity);
    }

    private static void tint(VertexConsumer out, PoseStack.Pose pose, Vec3 point, float opacity) {
        out.addVertex(pose, (float)point.x, (float)point.y, (float)point.z)
            .setColor(1 - opacity * .17f, 1 - opacity * .63f, 1 - opacity * .86f, 1f);
    }
}
