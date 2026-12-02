package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

final class BarricadeArt {
    private static final ResourceLocation SURFACE = HammerMod.id("textures/item/white.png");
    private static final RenderType STEEL = RenderType.entityCutoutNoCull(SURFACE);
    private static final int FRAME = 0xff343b40, EDGE = 0xff636e73, DARK = 0xff20282b, AMBER = 0xffd49d36;

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
            event.registerEntityRenderer(HammerMod.BARRICADE.get(), Renderer::new));
    }

    private static final class Renderer extends EntityRenderer<PocketBarricade.Barrier> {
        Renderer(EntityRendererProvider.Context context) { super(context); }

        @Override public ResourceLocation getTextureLocation(PocketBarricade.Barrier barrier) { return SURFACE; }

        @Override public boolean shouldRender(PocketBarricade.Barrier barrier, Frustum frustum, double x, double y, double z) {
            return barrier.shouldRender(x, y, z) && frustum.isVisible(barrier.getBoundingBox().inflate(1.7, 1.5, 1.7));
        }

        @Override public void render(PocketBarricade.Barrier barrier, float yaw, float partial, PoseStack stack,
                                     MultiBufferSource buffers, int light) {
            stack.pushPose();
            try {
                stack.mulPose(Axis.YP.rotationDegrees(180 - barrier.facing().toYRot()));
                var out = buffers.getBuffer(STEEL);
                float t = barrier.frame(partial);
                Mesh mesh = new Mesh(stack, out, light);
                briefcase(mesh, t);
                float rise = ease(t, 3, 11);
                float feet = ease(t, 1, 5);
                for (int i = 0; i < 3; i++) {
                    if (!barrier.hasPanel(i)) continue;
                    float open = i == PocketBarricade.CENTER ? rise
                        : ease(t, i == PocketBarricade.LEFT ? 9 : 15, i == PocketBarricade.LEFT ? 17 : 23);
                    if (open <= 0) continue;
                    long at = barrier.buckleAt(i);
                    float buckle = at < 0 ? 0 : ease(barrier.level().getGameTime() - at + partial, 0, 7);
                    drawPanel(mesh, i, open, buckle);
                    if (buckle < 1) drawFoot(mesh, i, feet * open);
                }
            } finally {
                stack.popPose();
            }
            super.render(barrier, yaw, partial, stack, buffers, light);
        }
    }

    private static float ease(float value, float start, float end) {
        float t = Mth.clamp((value - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void briefcase(Mesh mesh, float t) {
        mesh.box(-.12F, 0, .13F, .12F, .045F, .27F, DARK);
        mesh.box(-.13F, .025F, .128F, .13F, .073F, .276F, FRAME);
        mesh.turnLid(ease(t, 0, 5));
        mesh.box(-.033F, .04F, .116F, .035F, .054F, .139F, EDGE);
        mesh.box(-.089F, .041F, .121F, -.07F, .069F, .138F, AMBER);
        mesh.box(.07F, .041F, .121F, .089F, .069F, .138F, AMBER);
    }

    private static void drawFoot(Mesh mesh, int index, float extend) {
        if (extend <= 0) return;
        float x = index - PocketBarricade.CENTER;
        float foot = .09F + .29F * extend;
        mesh.box(x - .061F, .004F, -foot, x + .061F, .043F, foot, DARK);
        mesh.box(x - .044F, .033F, -foot, x + .044F, .061F, foot, EDGE);
        mesh.box(x - .039F, .056F, foot - .035F, x + .039F, .067F, foot, AMBER);
    }

    private static void drawPanel(Mesh mesh, int index, float open, float buckle) {
        PoseStack stack = mesh.stack;
        float side = index - PocketBarricade.CENTER;
        stack.pushPose();
        if (side == 0) {
            stack.mulPose(Axis.XP.rotationDegrees(-88 * (1 - open)));
            stack.scale(.22F + .78F * open, .16F + .84F * open, .6F + .4F * open);
        } else {
            stack.translate(side * .5, 0, 0);
            stack.mulPose(Axis.YP.rotationDegrees(side * 142 * (1 - open)));
            stack.translate(side * .5, 0, 0);
            stack.scale(.35F + .65F * open, .58F + .42F * open, 1);
        }
        stack.mulPose(Axis.YP.rotationDegrees(buckle * (side == 0 ? 9 : side * 13)));
        stack.mulPose(Axis.XP.rotationDegrees(buckle * 87));
        stack.scale(1 - .20F * buckle, 1 - .26F * buckle, 1);
        drawSteel(mesh, index);
        stack.popPose();
    }

    private static void drawSteel(Mesh mesh, int index) {
        float top = (float)PocketBarricade.HEIGHT;
        mesh.box(-.488F, .018F, -.09F, .488F, top, .09F, FRAME);
        mesh.box(-.445F, .09F, -.094F, .445F, 1.345F, .094F, 0xff515d63);
        mesh.box(-.498F, 1.347F, -.105F, .498F, top, .105F, EDGE);
        mesh.box(-.498F, .03F, -.105F, -.432F, top, .105F, EDGE);
        mesh.box(.432F, .03F, -.105F, .498F, top, .105F, EDGE);
        for (int rib = 0; rib < 5; rib++) {
            float y = .17F + rib * .223F;
            mesh.box(-.432F, y, -.105F, .432F, y + .048F, .105F, rib % 2 == 0 ? EDGE : FRAME);
        }
        mesh.box(-.43F, 1.177F, -.099F, .43F, 1.276F, .099F, AMBER);
        for (int stripe = 0; stripe < 7; stripe++) {
            float x = -.428F + stripe * .124F + .01F * index;
            mesh.box(x, 1.177F, -.101F, x + .054F, 1.224F, .101F, DARK);
            mesh.box(x + .026F, 1.224F, -.101F, x + .08F, 1.276F, .101F, DARK);
        }
        for (float x : new float[] {-.465F, .448F}) {
            mesh.box(x, .18F, -.106F, x + .024F, .215F, .106F, 0xff9aa0a0);
            mesh.box(x, 1.31F, -.106F, x + .024F, 1.344F, .106F, 0xff9aa0a0);
        }
    }

    private record Mesh(PoseStack stack, VertexConsumer out, int light) {
        void turnLid(float open) {
            stack.pushPose();
            stack.translate(0, .073F, .273F);
            stack.mulPose(Axis.XP.rotationDegrees(-168 * open));
            box(-.13F, 0, -.146F, .13F, .022F, 0, EDGE);
            box(-.12F, .022F, -.132F, .12F, .027F, -.012F, FRAME);
            stack.popPose();
        }

        void box(float x0, float y0, float z0, float x1, float y1, float z1, int color) {
            quad(color, 0, 0, -1, x0,y0,z0, x0,y1,z0, x1,y1,z0, x1,y0,z0);
            quad(color, 0, 0, 1, x1,y0,z1, x1,y1,z1, x0,y1,z1, x0,y0,z1);
            quad(color, -1, 0, 0, x0,y0,z1, x0,y1,z1, x0,y1,z0, x0,y0,z0);
            quad(color, 1, 0, 0, x1,y0,z0, x1,y1,z0, x1,y1,z1, x1,y0,z1);
            quad(color, 0, -1, 0, x0,y0,z1, x0,y0,z0, x1,y0,z0, x1,y0,z1);
            quad(color, 0, 1, 0, x0,y1,z0, x0,y1,z1, x1,y1,z1, x1,y1,z0);
        }

        private void quad(int color, int nx, int ny, int nz, float... coordinates) {
            var pose = stack.last();
            for (int i = 0; i < coordinates.length; i += 3) {
                out.addVertex(pose, coordinates[i], coordinates[i + 1], coordinates[i + 2])
                    .setColor(color).setUv(.5F, .5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose, nx, ny, nz);
            }
        }
    }
}
