package pl.aridlin.hammer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

final class HammerShaders extends RenderType {
    private static final int SLICES = 64, RINGS = 12;
    private static final int READ_FRAMEBUFFER = 0x8ca8, DRAW_FRAMEBUFFER = 0x8ca9;
    private static final int COLOR_BUFFER_BIT = 0x4000, NEAREST = 0x2600;
    private static final Vec3[][] NORMALS = new Vec3[RINGS + 1][SLICES + 1];
    private static final ArrayList<Wave> WAVES = new ArrayList<>();
    private static ShaderInstance airShader;
    private static ShaderInstance inkShader;
    private static TextureTarget scene;
    private static long hitAt;
    private static Vec3 hitPoint;
    private static final long TICK_NS = 50_000_000L;
    private static final long WAVE_NS = 700_000_000L;
    private static final long INK_FULL_NS = 40_000_000L;
    private static final long INK_TOTAL_NS = 68_000_000L;
    private static long inkStart;
    static boolean inkDrawn;
    private record Wave(Vec3 center, long start) {}

    private static final RenderType AIR = create("pneumatic_air", DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.TRIANGLES, 65536, false, false, CompositeState.builder()
            .setShaderState(new ShaderStateShard(() -> airShader)).setDepthTestState(LEQUAL_DEPTH_TEST)
            .setCullState(CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    private static final RenderType INK = create("pneumatic_ink", DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.TRIANGLES, 512, false, false, CompositeState.builder()
            .setShaderState(new ShaderStateShard(() -> inkShader)).setDepthTestState(NO_DEPTH_TEST)
            .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    static {
        for (int ring = 0; ring <= RINGS; ring++) {
            double pitch = -Math.PI / 2 + ring * Math.PI / RINGS;
            for (int slice = 0; slice <= SLICES; slice++) {
                double yaw = 2 * Math.PI * slice / SLICES;
                NORMALS[ring][slice] = new Vec3(Math.cos(pitch) * Math.cos(yaw), Math.sin(pitch), Math.cos(pitch) * Math.sin(yaw));
            }
        }
    }

    private HammerShaders(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                          boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, size, affectsCrumbling, sortOnUpload, setup, clear);
    }

    static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), HammerMod.id("air"),
                DefaultVertexFormat.POSITION_COLOR), value -> airShader = value);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), HammerMod.id("ink"),
                DefaultVertexFormat.POSITION_COLOR), value -> inkShader = value);
        } catch (IOException error) {
            throw new UncheckedIOException("Could not load pneumatic hammer shaders", error);
        }
    }

    static void wave(Vec3 position) {
        if (WAVES.size() >= 12) WAVES.removeFirst();
        WAVES.add(new Wave(position.add(0, .30, 0), System.nanoTime() + HammerCombat.HIT_STOP * TICK_NS));
    }

    static void hit(Vec3 point) {
        hitPoint = point;
        hitAt = System.nanoTime();
        inkStart = 0;
    }

    static void clear() {
        hitAt = 0;
        inkStart = 0;
        inkDrawn = false;
        WAVES.clear();
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        inkDrawn = false;
        if (WAVES.isEmpty() && hitAt == 0) return;
        long now = System.nanoTime();
        if (hitAt != 0 && (now - hitAt > 330_000_000L || inkStart != 0 && now - inkStart >= INK_TOTAL_NS)) {
            hitAt = 0;
        }
        WAVES.removeIf(wave -> now - wave.start() >= WAVE_NS);
        if (WAVES.isEmpty() && hitAt == 0) return;
        var mc = Minecraft.getInstance();
        if (!snapshot(mc)) return;
        var buffers = mc.renderBuffers().bufferSource();
        if (!WAVES.isEmpty()) {
            var pose = event.getPoseStack();
            var camera = event.getCamera();
            Vec3 eye = camera.getPosition();
            pose.pushPose();
            pose.translate(-eye.x, -eye.y, -eye.z);
            for (var wave : WAVES) {
                long elapsed = now - wave.start();
                if (elapsed < 0) continue;
                float age = (float)elapsed / WAVE_NS;
                double radius = elapsed * (HammerCombat.WAVE_STEP / TICK_NS);
                drawWave(buffers.getBuffer(AIR), pose.last(), camera, wave.center(), Math.max(.35, radius),
                    1.48f * (float)Math.pow(1 - age, .50));
            }
            buffers.endBatch(AIR);
            pose.popPose();
        }
        if (hitAt != 0) {
            int phase;
            if (inkStart == 0) {
                inkStart = now;
                phase = 3;
            } else {
                phase = now - inkStart < INK_FULL_NS ? 2 : 1;
            }
            inkDrawn = true;
            projectHit(event, hitPoint);
            drawInk(buffers.getBuffer(INK), phase);
            buffers.endBatch(INK);
        }
    }

    private static void projectHit(RenderLevelStageEvent event, Vec3 point) {
        Vec3 offset = point.subtract(event.getCamera().getPosition());
        var clip = new org.joml.Vector4f((float)offset.x, (float)offset.y, (float)offset.z, 1);
        event.getModelViewMatrix().transform(clip);
        event.getProjectionMatrix().transform(clip);
        var focus = inkShader.getUniform("HitFocus");
        if (clip.w > .001f) {
            focus.set(.5f + .5f * clip.x / clip.w, .5f + .5f * clip.y / clip.w, 1f);
        } else {
            focus.set(0f, 0f, 0f);
        }
    }

    private static boolean snapshot(Minecraft mc) {
        if (airShader == null || inkShader == null) return false;
        var target = mc.getMainRenderTarget();
        if (target.frameBufferId < 0 || target.width < 1 || target.height < 1) return false;
        if (scene == null) {
            scene = new TextureTarget(target.width, target.height, false, Minecraft.ON_OSX);
            scene.setFilterMode(0x2601);
        } else if (scene.width != target.width || scene.height != target.height) {
            scene.resize(target.width, target.height, Minecraft.ON_OSX);
            scene.setFilterMode(0x2601);
        }
        GlStateManager._glBindFramebuffer(READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._glBindFramebuffer(DRAW_FRAMEBUFFER, scene.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, target.width, target.height, 0, 0,
            scene.width, scene.height, COLOR_BUFFER_BIT, NEAREST);
        target.bindWrite(false);
        airShader.setSampler("SceneColor", scene.getColorTextureId());
        inkShader.setSampler("SceneColor", scene.getColorTextureId());
        return true;
    }

    private static void drawInk(VertexConsumer out, int phase) {
        int red = phase == 3 ? 0 : phase == 2 ? 255 : 128;
        out.addVertex(-1, -1, 0).setColor(red, 0, 0, 255);
        out.addVertex(1, -1, 0).setColor(red, 0, 0, 255);
        out.addVertex(1, 1, 0).setColor(red, 0, 0, 255);
        out.addVertex(-1, -1, 0).setColor(red, 0, 0, 255);
        out.addVertex(1, 1, 0).setColor(red, 0, 0, 255);
        out.addVertex(-1, 1, 0).setColor(red, 0, 0, 255);
    }

    private static void drawWave(VertexConsumer out, PoseStack.Pose pose, Camera camera, Vec3 center,
                                 double radius, float strength) {
        Vec3 eye = camera.getPosition().subtract(center);
        double height = .28 + radius * .15;
        boolean inside = new Vec3(eye.x / radius, eye.y / height, eye.z / radius).lengthSqr() < 1;
        var left = camera.getLeftVector();
        var up = camera.getUpVector();
        Vec3 right = new Vec3(-left.x, -left.y, -left.z);
        Vec3 vertical = new Vec3(up.x, up.y, up.z);
        for (int ring = 0; ring < RINGS; ring++) {
            for (int slice = 0; slice < SLICES; slice++) {
                Vec3 a = NORMALS[ring][slice], b = NORMALS[ring + 1][slice];
                Vec3 c = NORMALS[ring + 1][slice + 1], d = NORMALS[ring][slice + 1];
                vertex(out, pose, center, eye, right, vertical, a, radius, height, strength);
                vertex(out, pose, center, eye, right, vertical, inside ? c : b, radius, height, strength);
                vertex(out, pose, center, eye, right, vertical, inside ? b : c, radius, height, strength);
                vertex(out, pose, center, eye, right, vertical, a, radius, height, strength);
                vertex(out, pose, center, eye, right, vertical, inside ? d : c, radius, height, strength);
                vertex(out, pose, center, eye, right, vertical, inside ? c : d, radius, height, strength);
            }
        }
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 center, Vec3 eye, Vec3 right, Vec3 up,
                               Vec3 n, double radius, double height, float strength) {
        Vec3 offset = new Vec3(n.x * radius, n.y * height, n.z * radius);
        Vec3 normal = new Vec3(n.x, n.y * .5, n.z).normalize();
        float facing = (float)Math.abs(normal.dot(eye.subtract(offset).normalize()));
        out.addVertex(pose, (float)(center.x + offset.x), (float)(center.y + offset.y), (float)(center.z + offset.z))
            .setColor((float)(.5 + normal.dot(right) * .5), (float)(.5 + normal.dot(up) * .5), facing, Math.min(1, strength));
    }
}
