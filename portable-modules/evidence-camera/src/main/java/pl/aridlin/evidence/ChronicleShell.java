package pl.aridlin.evidence;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;

final class ChronicleShell extends RenderType {
    private static final int READ_FRAMEBUFFER = 0x8CA8, DRAW_FRAMEBUFFER = 0x8CA9;
    private static final int COLOR_BUFFER_BIT = 0x00004000, NEAREST = 0x2600;
    private static final Vec3 SUN = new Vec3(-.39, .77, -.51).normalize();
    private static final int RINGS = 24, SLICES = 48;
    private static final Vec3[][] NORMALS = new Vec3[RINGS + 1][SLICES + 1];
    private static ShaderInstance shader;
    private static ShaderInstance airShader;
    private static TextureTarget snapshot;
    static final RenderType LAYER = RenderType.create("chronicle_shell", DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.TRIANGLES, 65536, false, false, CompositeState.builder()
            .setShaderState(new ShaderStateShard(() -> shader))
            .setTransparencyState(NO_TRANSPARENCY)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(CULL)
            .createCompositeState(false));

    static final RenderType AIR = RenderType.create("chronicle_air", DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.TRIANGLES, 65536, false, false, CompositeState.builder()
            .setShaderState(new ShaderStateShard(() -> airShader))
            .setTransparencyState(NO_TRANSPARENCY)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(CULL)
            .createCompositeState(false));

    static {
        for (int ring = 0; ring <= RINGS; ring++) {
            double latitude = -Math.PI * .5 + ring * Math.PI / RINGS;
            for (int slice = 0; slice <= SLICES; slice++) {
                double longitude = slice * Math.PI * 2 / SLICES;
                NORMALS[ring][slice] = new Vec3(Math.cos(latitude) * Math.cos(longitude),
                    Math.sin(latitude), Math.cos(latitude) * Math.sin(longitude));
            }
        }
    }

    private ChronicleShell(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean affectsCrumbling,
                           boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, size, affectsCrumbling, sortOnUpload, setup, clear);
    }

    static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), EvidenceCamera.id("chronicle_shell"),
                DefaultVertexFormat.POSITION_COLOR), instance -> shader = instance);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), EvidenceCamera.id("chronicle_air"),
                DefaultVertexFormat.POSITION_COLOR), instance -> airShader = instance);
        } catch (IOException error) {
            throw new java.io.UncheckedIOException("Could not load Chronicle shell shader", error);
        }
    }

    static boolean copyScene(Minecraft mc) {
        if (shader == null) return false;
        var target = mc.getMainRenderTarget();
        int width = target.width;
        int height = target.height;
        if (width < 1 || height < 1 || target.frameBufferId < 0) return false;
        if (snapshot == null) {
            snapshot = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            snapshot.setFilterMode(0x2601);
        } else if (snapshot.width != width || snapshot.height != height) {
            snapshot.resize(width, height, Minecraft.ON_OSX);
            snapshot.setFilterMode(0x2601);
        }
        GlStateManager._glBindFramebuffer(READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._glBindFramebuffer(DRAW_FRAMEBUFFER, snapshot.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height,
            COLOR_BUFFER_BIT, NEAREST);
        // The shell uses the original target's depth buffer. The snapshot is color only.
        target.bindWrite(false);
        shader.setSampler("SceneColor", snapshot.getColorTextureId());
        if (airShader != null) airShader.setSampler("SceneColor", snapshot.getColorTextureId());
        shader.setSampler("PressAtlas", mc.getTextureManager().getTexture(EvidenceCamera.id("textures/effects/press_atlas.png")).getId());
        return true;
    }

    static void draw(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, Vec3 center, double radius,
                     float charge, float frost, double age) {
        Vec3 viewer = eye.subtract(center);
        boolean inside = viewer.lengthSqr() < radius * radius;
        for (int ring = 0; ring < RINGS; ring++) {
            for (int slice = 0; slice < SLICES; slice++) {
                var a = NORMALS[ring][slice];
                var b = NORMALS[ring + 1][slice];
                var c = NORMALS[ring + 1][slice + 1];
                var d = NORMALS[ring][slice + 1];
                vertex(out, pose, center, viewer, radius, a, charge, frost, age);
                vertex(out, pose, center, viewer, radius, inside ? c : b, charge, frost, age);
                vertex(out, pose, center, viewer, radius, inside ? b : c, charge, frost, age);
                vertex(out, pose, center, viewer, radius, a, charge, frost, age);
                vertex(out, pose, center, viewer, radius, inside ? d : c, charge, frost, age);
                vertex(out, pose, center, viewer, radius, inside ? c : d, charge, frost, age);
            }
        }
    }

    static void drawAir(VertexConsumer out, PoseStack.Pose pose, net.minecraft.client.Camera camera,
                        Vec3 center, double radius, float strength) {
        Vec3 eye = camera.getPosition().subtract(center);
        var upVector = camera.getUpVector();
        var left = camera.getLeftVector();
        Vec3 up = new Vec3(upVector.x, upVector.y, upVector.z);
        Vec3 right = new Vec3(-left.x, -left.y, -left.z);
        boolean inside = eye.lengthSqr() < radius * radius;
        for (int ring = 0; ring < RINGS; ring += 2) {
            for (int slice = 0; slice < SLICES; slice += 2) {
                var a = NORMALS[ring][slice];
                var b = NORMALS[ring + 2][slice];
                var c = NORMALS[ring + 2][slice + 2];
                var d = NORMALS[ring][slice + 2];
                airVertex(out, pose, center, eye, right, up, a, radius, strength);
                airVertex(out, pose, center, eye, right, up, inside ? c : b, radius, strength);
                airVertex(out, pose, center, eye, right, up, inside ? b : c, radius, strength);
                airVertex(out, pose, center, eye, right, up, a, radius, strength);
                airVertex(out, pose, center, eye, right, up, inside ? d : c, radius, strength);
                airVertex(out, pose, center, eye, right, up, inside ? c : d, radius, strength);
            }
        }
    }

    private static void airVertex(VertexConsumer out, PoseStack.Pose pose, Vec3 center, Vec3 eye, Vec3 right,
                                  Vec3 up, Vec3 normal, double radius, float strength) {
        Vec3 offset = normal.scale(radius);
        float facing = (float)Math.abs(normal.dot(eye.subtract(offset).normalize()));
        out.addVertex(pose, (float)(center.x + offset.x), (float)(center.y + offset.y), (float)(center.z + offset.z))
            .setColor((float)(.5 + normal.dot(right) * .5), (float)(.5 + normal.dot(up) * .5), facing, strength);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 center, Vec3 viewer, double radius,
                               Vec3 n, float charge, float frost, double age) {
        Vec3 view = viewer.subtract(n.scale(radius)).normalize();
        float edge = (float)Math.pow(1 - Math.abs(n.dot(view)), 2.7);
        Vec3 half = SUN.add(view).normalize();
        float reflection = (float)Math.pow(Math.max(0, n.dot(half)), 27);
        float veins = (float)Math.pow(Math.max(0, Math.sin(n.x * 37 + n.y * 26 + Math.sin(n.z * 24) * 2)), 13);
        float scan = (float)Math.pow(.5 + .5 * Math.cos(n.y * 34 + n.x * 4 - age * 10), 15);
        // The pattern follows broad facing areas and changes direction around the sphere's slopes.
        float pattern = Math.abs((float)n.y) > .72f ? 1f : n.x * n.y >= 0 ? 3f : 4f;
        if (Math.abs(n.y) < .16) pattern = 2f;
        float glint = frost > .5f
            ? Mth.clamp(.18f * edge + .79f * reflection + .38f * veins, 0, 1)
            : Mth.clamp(.58f * charge + .31f * charge * scan, 0, 1);
        out.addVertex(pose, (float)(center.x + n.x * radius), (float)(center.y + n.y * radius), (float)(center.z + n.z * radius))
            .setColor(pattern / 5f, glint, 0f, frost);
    }
}
