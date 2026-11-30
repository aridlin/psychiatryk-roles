package pl.aridlin.bass;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collection;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

final class BassRefraction extends RenderType {
    private static final int LINEAR = 0x2601;
    private static final int READ_FRAMEBUFFER = 0x8CA8;
    private static final int DRAW_FRAMEBUFFER = 0x8CA9;
    private static final int READ_BINDING = 0x8CAA;
    private static final int DRAW_BINDING = 0x8CA6;
    private static final int COLOR_BUFFER = 0x4000;
    private static ShaderInstance shader;
    private static TextureTarget screenshot;
    private static final RenderType PRESSURE = create("bass_pressure", DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.TRIANGLES, 32768, false, false,
        CompositeState.builder().setShaderState(new ShaderStateShard(() -> shader))
            .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    private BassRefraction() {
        super("bass_pressure_factory", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES,
            32768, false, false, () -> {}, () -> {});
    }

    static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), BassMod.id("pressure"), DefaultVertexFormat.POSITION_COLOR),
                loaded -> shader = loaded);
        } catch (IOException error) {
            throw new UncheckedIOException("Could not load Bass Cannon pressure shader", error);
        }
    }

    private static boolean copyScene(Minecraft game) {
        RenderTarget target = game.getMainRenderTarget();
        if (shader == null || target.frameBufferId < 0 || target.width < 1 || target.height < 1) return false;
        // A shader pack can draw this event into an intermediate target. Restore both
        // framebuffer bindings before submitting the transparent pressure ring.
        int previousRead = GlStateManager._getInteger(READ_BINDING);
        int previousDraw = GlStateManager._getInteger(DRAW_BINDING);
        if (previousDraw == 0) return false;
        try {
            if (screenshot == null) {
                screenshot = new TextureTarget(target.width,target.height,false,Minecraft.ON_OSX);
                screenshot.setFilterMode(LINEAR);
            } else if (screenshot.width != target.width || screenshot.height != target.height) {
                screenshot.resize(target.width,target.height,Minecraft.ON_OSX);
                screenshot.setFilterMode(LINEAR);
            }
            GlStateManager._glBindFramebuffer(READ_FRAMEBUFFER,previousDraw);
            GlStateManager._glBindFramebuffer(DRAW_FRAMEBUFFER,screenshot.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0,0,target.width,target.height,0,0,screenshot.width,screenshot.height,
                COLOR_BUFFER,LINEAR);
        } finally {
            GlStateManager._glBindFramebuffer(READ_FRAMEBUFFER,previousRead);
            GlStateManager._glBindFramebuffer(DRAW_FRAMEBUFFER,previousDraw);
        }
        shader.setSampler("SceneColor",screenshot.getColorTextureId());
        return true;
    }

    static void render(RenderLevelStageEvent event, Collection<BassClient.Wave> waves) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || waves.isEmpty()) return;
        var game = Minecraft.getInstance();
        if (game.level == null) return;
        double tick = game.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (waves.stream().noneMatch(wave -> visible(event,wave,tick)) || !copyScene(game)) return;
        var buffers = game.renderBuffers().bufferSource();
        var pose = event.getPoseStack();
        var camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        pose.pushPose();
        try {
            pose.translate(-eye.x,-eye.y,-eye.z);
            var out = buffers.getBuffer(PRESSURE);
            for (var wave : waves) {
                if (!visible(event,wave,tick)) continue;
                double age = (tick - wave.tick()) / BassClient.WAVE_TICKS;
                ring(out,pose.last(),camera,wave.shot(),age,1,0);
                if (age > .12) ring(out,pose.last(),camera,wave.shot(),age-.12,.28,1);
            }
            buffers.endBatch(PRESSURE);
        } finally {
            pose.popPose();
        }
    }

    private static boolean visible(RenderLevelStageEvent event,BassClient.Wave wave,double tick) {
        return tick >= wave.tick() && tick - wave.tick() < BassClient.WAVE_TICKS
            && (event.getFrustum() == null || event.getFrustum().isVisible(wave.bounds()));
    }

    private static void ring(VertexConsumer out, PoseStack.Pose pose, Camera camera, BassNet.Shot shot,
                             double age,double gain,int index) {
        Vec3 dir = shot.direction();
        Vec3 tangent = new Vec3(-dir.z,0,dir.x);
        double progress = BassBlast.progress(age);
        Vec3 center = shot.origin().add(dir.scale(.18 + shot.reach()*progress));
        double radius = BassBlast.radius(progress,shot.width()) - index*.19*progress;
        double width = .14 + age*.31;
        float strength = (float)Math.clamp(gain * Math.min(age*17,1) * Math.pow(1 - age,1.21),0,1);
        for (int i=0;i<48;i++) {
            double a = i*Math.PI/24, b = (i+1)*Math.PI/24;
            Vec3 normalA = tangent.scale(Math.cos(a)).add(0,.75*Math.sin(a),0);
            Vec3 normalB = tangent.scale(Math.cos(b)).add(0,.75*Math.sin(b),0);
            emit(out,pose,camera,center,dir,normalA,radius,width,-1,strength);
            emit(out,pose,camera,center,dir,normalB,radius,width,-1,strength);
            emit(out,pose,camera,center,dir,normalB,radius,width,1,strength);
            emit(out,pose,camera,center,dir,normalA,radius,width,-1,strength);
            emit(out,pose,camera,center,dir,normalB,radius,width,1,strength);
            emit(out,pose,camera,center,dir,normalA,radius,width,1,strength);
        }
    }

    private static void emit(VertexConsumer out,PoseStack.Pose pose,Camera camera,Vec3 center,Vec3 direction,Vec3 normal,
                             double radius,double width,int edge,float intensity) {
        Vec3 point = center.add(normal.scale(radius+width*edge)).subtract(direction.scale(.17*edge));
        var up = camera.getUpVector();
        var left = camera.getLeftVector();
        double sx = -(normal.x*left.x() + normal.y*left.y() + normal.z*left.z());
        double sy = normal.x*up.x() + normal.y*up.y() + normal.z*up.z();
        out.addVertex(pose,(float)point.x,(float)point.y,(float)point.z)
            .setColor((float)(.5 + .47*sx),(float)(.5 + .47*sy),edge < 0 ? 0f : 1f,intensity);
    }
}
