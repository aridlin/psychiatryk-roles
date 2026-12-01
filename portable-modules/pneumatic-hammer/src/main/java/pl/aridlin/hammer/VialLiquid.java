package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class VialLiquid extends RenderType {
    private static final float NECK = .119F, TIP = .462F, MIDDLE = (NECK + TIP) / 2;
    private static final int SIDES = 24, SLICES = 20;
    private static final float FILL = .56F;
    private static ShaderInstance shader;
    private static final RenderType LIQUID = create("pneumatic_tnt_liquid", DefaultVertexFormat.NEW_ENTITY,
        VertexFormat.Mode.QUADS, 8192, false, false, CompositeState.builder()
            .setShaderState(new ShaderStateShard(() -> shader))
            .setTextureState(new TextureStateShard(ResourceLocation.withDefaultNamespace("textures/block/tnt_side.png"), false, false))
            .setLightmapState(LIGHTMAP).setCullState(NO_CULL).createCompositeState(false));

    private VialLiquid(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling,
                       boolean sorted, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sorted, setup, clear);
    }

    static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), HammerMod.id("vial_liquid"),
                DefaultVertexFormat.NEW_ENTITY), instance -> shader = instance);
        } catch (IOException error) {
            throw new UncheckedIOException("Could not load vial liquid shader", error);
        }
    }

    static final class Motion {
        private final Vector3f up = new Vector3f();
        private final Vector3f speed = new Vector3f();
        private final Vector3f lastPosition = new Vector3f();
        private final Vector3f lastVelocity = new Vector3f();
        private long updatedAt;

        Vector3f update(Vector3f gravityUp, Vector3f position, Matrix4f inverseView, long now) {
            if (now == updatedAt) return up;
            float seconds = (now - updatedAt) / 1_000_000_000F;
            if (updatedAt == 0 || seconds > .20F || seconds < 0) {
                up.set(gravityUp);
                speed.zero();
                lastVelocity.zero();
                lastPosition.set(position);
                updatedAt = now;
                return up;
            }
            if (seconds < .007F) return up;
            // Velocity changes tilt the surface against the motion. A damped spring then lets it settle.
            float dt = Math.min(seconds, .05F);
            var velocity = new Vector3f(position).sub(lastPosition).div(seconds);
            var smoothed = new Vector3f(lastVelocity).lerp(velocity, 1F - (float)Math.exp(-18F * seconds));
            // In the accelerating vial frame, effective down is gravity minus acceleration.
            var impulse = new Vector3f(smoothed).sub(lastVelocity).mul(.022F / seconds);
            lastVelocity.set(smoothed);
            if (inverseView != null) inverseView.transformDirection(impulse);
            if (impulse.lengthSquared() > .36F) impulse.normalize(.60F);
            var target = new Vector3f(gravityUp).add(impulse).normalize();
            for (int step = 0; step < 3; step++) {
                float frame = dt / 3;
                speed.add(new Vector3f(target).sub(up).mul(76F * frame)).mul((float)Math.exp(-9F * frame));
                up.fma(frame, speed).normalize();
            }
            lastPosition.set(position);
            updatedAt = now;
            return up;
        }
    }

    static void draw(PoseStack.Pose pose, MultiBufferSource buffers, int light, float port, float pressure,
                     float cut, Vector3f up) {
        if (shader == null || cut <= NECK) return;
        float height = height(up);
        var out = buffers.getBuffer(LIQUID);
        for (int row = 0; row < SLICES; row++) {
            float low = Mth.lerp(row / (float)SLICES, NECK, TIP);
            if (low >= cut) break;
            float high = Math.min(cut, Mth.lerp((row + 1F) / SLICES, NECK, TIP));
            float lowRadius = radius(low, port, pressure), highRadius = radius(high, port, pressure);
            for (int i = 0; i < SIDES; i++) {
                side(pose, out, up, height, cut, low, lowRadius, i, light);
                side(pose, out, up, height, cut, low, lowRadius, i + 1, light);
                side(pose, out, up, height, cut, high, highRadius, i + 1, light);
                side(pose, out, up, height, cut, high, highRadius, i, light);
            }
        }
        surface(pose, out, up, height, port, pressure, cut, light);
    }

    private static void side(PoseStack.Pose pose, VertexConsumer out, Vector3f up, float height, float cut,
                             float z, float radius, int side, int light) {
        float angle = side * Mth.TWO_PI / SIDES;
        float x = Mth.cos(angle), y = Mth.sin(angle);
        emit(pose, out, x * radius, y * radius, z, x, y, 0,
            height - up.x * x * radius - up.y * y * radius - up.z * z, cut,
            false, side / (float)SIDES, (z - NECK) / (TIP - NECK), light);
    }

    private static float height(Vector3f up) {
        float radial = Mth.sqrt(up.x * up.x + up.y * up.y);
        float lo = Math.min(up.z * NECK, up.z * TIP) - .055F * radial;
        float hi = Math.max(up.z * NECK, up.z * TIP) + .055F * radial;
        for (int pass = 0; pass < 9; pass++) {
            float trial = (lo + hi) / 2;
            float volume = 0, capacity = 0;
            for (int slice = 0; slice < SLICES; slice++) {
                float z = Mth.lerp((slice + .5F) / SLICES, NECK, TIP);
                float r = radius(z, 0, 0);
                float depth = trial - up.z * z;
                float segment = Mth.clamp(depth / Math.max(.0001F, r * radial), -1, 1);
                float fraction = .5F + ((float)Math.asin(segment) + segment * Mth.sqrt(1 - segment * segment)) / Mth.PI;
                volume += r * r * fraction;
                capacity += r * r;
            }
            if (volume < capacity * FILL) lo = trial;
            else hi = trial;
        }
        return (lo + hi) / 2;
    }

    private static void surface(PoseStack.Pose pose, VertexConsumer out, Vector3f up, float height, float port,
                                float pressure, float cut, int light) {
        var center = new Vector3f(0, 0, MIDDLE).fma(height - up.z * MIDDLE, up);
        var across = new Vector3f(Math.abs(up.z) > .85F ? 0 : 1, 0, Math.abs(up.z) > .85F ? 1 : 0);
        across.cross(up).normalize();
        var along = new Vector3f(up).cross(across).normalize();
        Vector3f before = rim(center, across, port, pressure);
        for (int i = 1; i <= SIDES; i++) {
            float theta = i * Mth.TWO_PI / SIDES;
            var direction = new Vector3f(across).mul(Mth.cos(theta)).fma(Mth.sin(theta), along);
            var after = rim(center, direction, port, pressure);
            capVertex(pose, out, center, up, cut, light);
            capVertex(pose, out, before, up, cut, light);
            capVertex(pose, out, after, up, cut, light);
            capVertex(pose, out, after, up, cut, light);
            before = after;
        }
    }

    private static Vector3f rim(Vector3f center, Vector3f direction, float port, float pressure) {
        float a = 0, b = TIP - NECK;
        var point = new Vector3f();
        for (int step = 0; step < 11; step++) {
            float length = (a + b) / 2;
            point.set(center).fma(length, direction);
            float radius = radius(point.z, port, pressure);
            if (point.z >= NECK && point.z <= TIP && point.x * point.x + point.y * point.y <= radius * radius) a = length;
            else b = length;
        }
        return point.set(center).fma(a, direction);
    }

    private static void capVertex(PoseStack.Pose pose, VertexConsumer out, Vector3f point, Vector3f n, float cut, int light) {
        emit(pose, out, point.x, point.y, point.z, n.x, n.y, n.z, 1, cut, true,
            point.x * 5 + .5F, (point.z - NECK) / (TIP - NECK), light);
    }

    private static float radius(float z, float port, float pressure) {
        return HornArt.glassRadius(z) * (.79F - .34F * pressure * HornArt.inletPressure(z, port));
    }

    private static void emit(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, float nx, float ny,
                             float nz, float wet, float cut, boolean surface, float u, float v, int light) {
        // Encode signed distances per vertex, so different vials can share one deferred draw batch.
        int fluidDistance = Mth.clamp(Math.round(128 + wet * 280), 0, 255);
        int inletDistance = Mth.clamp(Math.round(128 + (cut - z) * 280), 0, 255);
        out.addVertex(pose, x, y, z).setColor(fluidDistance, inletDistance, surface ? 255 : 0, 255)
            .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
