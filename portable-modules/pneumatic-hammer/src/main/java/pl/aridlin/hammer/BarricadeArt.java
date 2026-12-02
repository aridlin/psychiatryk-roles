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
    private static final int FRAME = 0xff323d3e, EDGE = 0xff728083, DARK = 0xff1d262a;
    private static final int BRASS = 0xffb79a5a, CHROME = 0xffa5bcc1, AMBER = 0xffe1ad34;
    private static final int STEEL_FACE = 0xff495957, STEEL_INSET = 0xff394a47;
    private static final float SECTION_HEIGHT = .456F;

    static void install(IEventBus bus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(BarricadeGlazing::composite);
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(HammerMod.BARRICADE.get(), Renderer::new);
            event.registerEntityRenderer(HammerMod.BARRICADE_DEBRIS.get(), DebrisRenderer::new);
        });
    }

    private static final class Renderer extends EntityRenderer<PocketBarricade.Barrier> {
        Renderer(EntityRendererProvider.Context context) { super(context); }

        @Override public ResourceLocation getTextureLocation(PocketBarricade.Barrier barrier) { return SURFACE; }

        @Override public boolean shouldRender(PocketBarricade.Barrier barrier, Frustum frustum, double x, double y, double z) {
            return barrier.shouldRender(x, y, z) && frustum.isVisible(barrier.getBoundingBox().inflate(1.7, 2.2, 1.7));
        }

        @Override public void render(PocketBarricade.Barrier barrier, float yaw, float partial, PoseStack stack,
                                     MultiBufferSource buffers, int light) {
            stack.pushPose();
            try {
                stack.mulPose(Axis.YP.rotationDegrees(180 - barrier.facing().toYRot()));
                float t = barrier.frame(partial);
                Mesh mesh = new Mesh(stack, buffers.getBuffer(STEEL), light);
                briefcase(mesh, t);
                drive(mesh, barrier, t);
                if (barrier.hasStool()) stool(mesh, t);
                for (int i = 0; i < 3; i++) {
                    if (barrier.hasPanel(i) && !barrier.panelDetached(i)) panel(mesh, barrier, i, t, false);
                }
                for (int i = 0; i < 3; i++) {
                    if (t>.58F && barrier.hasWindow(i) && !barrier.panelDetached(i)) {
                        panel(new Mesh(stack,BarricadeGlazing.vertices(),light),barrier,i,t,true);
                    }
                }
            } finally {
                stack.popPose();
            }
            super.render(barrier, yaw, partial, stack, buffers, light);
        }
    }

    private static final class DebrisRenderer extends EntityRenderer<BarricadeDebris> {
        DebrisRenderer(EntityRendererProvider.Context context) { super(context); }

        @Override public ResourceLocation getTextureLocation(BarricadeDebris debris) { return SURFACE; }

        @Override public boolean shouldRender(BarricadeDebris debris, Frustum frustum, double x, double y, double z) {
            return debris.shouldRender(x, y, z) && frustum.isVisible(debris.getBoundingBox().inflate(1.3));
        }

        @Override public void render(BarricadeDebris debris, float yaw, float partial, PoseStack stack,
                                     MultiBufferSource buffers, int light) {
            float spin = debris.spinTime(partial);
            float settle = ease(debris.restAge(partial), 0, 8);
            float pitch = debris.tumblePitch() * spin;
            float restingPitch = Math.copySign(90, debris.tumblePitch());
            pitch = Mth.rotLerp(settle, pitch, restingPitch);
            float roll = debris.tumbleRoll() * spin * (1 - settle);

            stack.pushPose();
            try {
                stack.translate(0, BarricadeDebris.PIVOT_ABOVE_BASE, 0);
                stack.mulPose(Axis.YP.rotationDegrees(180 - debris.facing().toYRot() + debris.tumbleYaw() * spin));
                stack.mulPose(Axis.ZP.rotationDegrees(roll));
                stack.mulPose(Axis.XP.rotationDegrees(pitch));
                stack.translate(0, -debris.midHeight(), 0);

                drawPanel(new Mesh(stack, buffers.getBuffer(STEEL), light), 1, debris.hasWindow(), false);
                if (debris.hasWindow()) drawPanel(new Mesh(stack, BarricadeGlazing.vertices(), light), 1, true, true);
            } finally {
                stack.popPose();
            }
            super.render(debris, yaw, partial, stack, buffers, light);
        }
    }

    private static float ease(float value, float start, float end) {
        float t = Mth.clamp((value - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void briefcase(Mesh mesh, float t) {
        mesh.box(-.179F, .008F, -.212F, .179F, .089F, .228F, DARK);
        mesh.box(-.171F, .015F, -.203F, .171F, .093F, .222F, FRAME);
        mesh.box(-.181F, .077F, -.214F, .181F, .099F, .230F, EDGE);
        mesh.box(-.149F, .064F, -.188F, .149F, .101F, .202F, DARK);
        for (int side : new int[]{-1, 1}) {
            float x = side * .139F;
            mesh.box(x - .025F, .012F, .174F, x + .025F, .071F, .233F, EDGE);
            mesh.box(x - .023F, .018F, -.219F, x + .023F, .061F, -.197F, EDGE);
            mesh.pin(x, .054F, .234F, .010F,.007F,BRASS);
            PoseStack stack = mesh.stack;
            stack.pushPose();
            stack.translate(x, .073F, .233F);
            stack.mulPose(Axis.XP.rotationDegrees((side > 0 ? 1 : .86F) * 112 * ease(t, side > 0 ? 1 : 0, 4)));
            mesh.box(-.016F, 0, -.006F, .016F, .046F, .009F, BRASS);
            mesh.box(-.014F, .032F, -.007F, .014F, .043F, .015F, AMBER);
            stack.popPose();
        }
        PoseStack stack = mesh.stack;
        stack.pushPose();
        stack.translate(0, .099F, -.205F);
        stack.mulPose(Axis.XP.rotationDegrees(-168 * ease(t, 3, 10)));
        mesh.box(-.177F, 0, 0, .177F, .028F, .435F, FRAME);
        mesh.box(-.165F, .028F, .013F, .165F, .034F, .421F, EDGE);
        mesh.box(-.145F, .034F, .038F, .145F, .039F, .397F, DARK);
        for (int rib=0;rib<3;rib++) {
            float z=.095F + .100F*rib;
            mesh.box(-.142F,.039F,z,.142F,.046F,z+.021F,FRAME);
        }
        stack.popPose();
        mesh.box(-.044F,.042F,.229F,-.030F,.062F,.264F,CHROME);
        mesh.box(.030F,.042F,.229F,.044F,.062F,.264F,CHROME);
        // Let the grip cover the ends of the posts with distinct exterior faces.
        mesh.box(-.046F,.036F,.257F,.046F,.065F,.278F,DARK);
    }

    private static void drive(Mesh mesh, PocketBarricade.Barrier barrier, float t) {
        float rise = ease(t, 4, 13);
        float stroke = .067F + .38F * rise;
        float spread = .134F - .069F * rise;
        float ram = .10F + .28F * rise;
        for (int facing : new int[] {-1, 1}) {
            float start = facing < 0 ? 5 : 6;
            float foot = ease(t, start, start + 7);
            float bar = .107F + .236F * foot;
            mesh.box(-.12F, .016F, -bar, .12F, .050F, bar, FRAME);
            float z=facing*bar;
            mesh.box(-.154F,.008F,z-.046F,.154F,.037F,z+.046F,DARK);
            mesh.box(-.136F,.037F,z-.035F,.136F,.048F,z+.034F,EDGE);

            int wing = facing < 0 ? PocketBarricade.LEFT : PocketBarricade.RIGHT;
            if (!barrier.hasPanel(wing)) continue;
            float outer = ease(t, PocketBarricade.panelStart(wing)-8, PocketBarricade.panelStart(wing)+4);
            for (int sleeve=0;sleeve<3;sleeve++) {
                float extend = ease(outer, sleeve*.13F, .64F+sleeve*.15F);
                float from = facing * (.09F + .37F * sleeve * extend);
                float to = from + facing * (.14F + .284F * extend);
                float thickness = .079F - .015F*sleeve;
                mesh.box(Math.min(from,to),.052F+sleeve*.011F,-thickness,
                    Math.max(from,to),.091F+sleeve*.009F,thickness,sleeve==1?CHROME:FRAME);
            }
            float tip=facing*(.12F+1.00F*outer);
            mesh.box(tip-.055F,.029F,-.19F,tip+.055F,.054F,.19F,DARK);
            mesh.box(tip-.042F,.052F,-.16F,tip+.042F,.065F,.16F,EDGE);
            mesh.pin(tip,.071F,.070F,.025F,.014F,BRASS);
        }
        for (int facing : new int[]{-1,1}) {
            float z=facing*.088F;
            // Each crossed arm is 0.024 blocks thick. Mount them on opposite sides of the pivot.
            mesh.link(-spread,.077F,spread,stroke,z-facing*.015F,.031F,FRAME);
            mesh.link(spread,.077F,-spread,stroke,z+facing*.015F,.027F,EDGE);
            mesh.pin(0, (.077F+stroke)*.50F, z+facing*.027F,.026F,.012F,BRASS);
        }
        mesh.box(-.043F, .070F, -.053F, .043F, ram, .053F, DARK);
        mesh.box(-.026F, ram-.035F, -.031F, .026F, stroke+.025F, .031F, CHROME);
        mesh.box(-.128F, stroke-.024F, -.100F, .128F, stroke+.017F, .100F, FRAME);
        mesh.box(-.09F, stroke+.016F, -.076F, .09F, stroke+.027F, .076F, BRASS);
    }

    private static void stool(Mesh mesh, float t) {
        for (int i=0;i<2;i++) {
            float reach=ease(t, 15+2*i, 24+2*i);
            if (reach <= 0) continue;
            float rise=ease(t, 19+2*i, 27+2*i);
            float z=(i==0?.43F:.68F)*reach;
            float h=(2-i)*PocketBarricade.STEP_HEIGHT*rise;
            float halfWidth=.14F+.14F*reach;
            for (float x : new float[]{-halfWidth+.025F,halfWidth-.025F}) {
                mesh.box(x-.023F,.021F,z-.15F,x+.023F,.054F,z+.14F,DARK);
                mesh.box(x-.018F,.034F,z+.072F,x+.018F,h+.042F,z+.113F,EDGE);
                mesh.box(x-.009F,.045F,z-.070F,x+.009F,h+.026F,z-.042F,CHROME);
                mesh.pin(x,h+.014F,z+.120F,.018F,.013F,BRASS);
            }
            mesh.box(-halfWidth,h-.020F,z-.124F,halfWidth,h,z+.124F,FRAME);
            for (int rib=0;rib<4;rib++) {
                float grip=z-.099F+.059F*rib;
                mesh.box(-halfWidth+.03F,h,grip,halfWidth-.03F,h+.002F,grip+.017F,rib==0?AMBER:DARK);
            }
        }
    }

    private static void panel(Mesh mesh, PocketBarricade.Barrier barrier, int index, float t, boolean glazing) {
        float start = PocketBarricade.panelStart(index);
        float time = Mth.clamp((t-start)/(PocketBarricade.panelReady(index)-start),0,1);
        if (time <= 0) return;
        float side = index - PocketBarricade.CENTER;
        float shunt = ease(time, 0, .41F);
        float fold = ease(time, .08F, .43F);
        PoseStack stack = mesh.stack;
        stack.pushPose();
        stack.translate(side * shunt, 0, side == 0 ? 0 : side * (1-shunt) * .075F);
        stack.mulPose(Axis.YP.rotationDegrees(side * 61 * (1-fold)));
        stack.mulPose(Axis.XP.rotationDegrees(-86 * (1-fold)));
        drawPanel(mesh, time, barrier.hasWindow(index), glazing);
        stack.popPose();
    }

    private static void drawPanel(Mesh mesh, float time, boolean hasWindow, boolean glazing) {
        if (!glazing) {
            for (int row=0;row<3;row++) {
                float up = ease(time,.23F+row*.055F,.67F+row*.044F);
                float y = .042F + row*.463F*up;
                for (int leaf=-1;leaf<=1;leaf++) {
                    float glide = ease(time, .30F + (leaf>0?.09F:0) + row*.023F,
                        .73F + (leaf>0?.04F:0) + row*.026F);
                    float x = leaf*(.025F+.307F*glide);
                    float z = row*.013F + leaf * .019F - row*.013F*up - leaf*.019F*glide;
                    drawLeaf(mesh,x,y,z,row,leaf);
                }
            }
        }
        if (hasWindow) window(mesh,time,glazing);
    }

    private static void drawLeaf(Mesh mesh,float x,float y,float z,int row,int leaf) {
        float lo=x-.167F,hi=x+.167F;
        mesh.box(lo,y,z-.063F,hi,y+SECTION_HEIGHT,z+.063F,STEEL_FACE);
        mesh.box(lo+.017F,y+.042F,z-.066F,hi-.017F,y+SECTION_HEIGHT-.028F,z+.066F,STEEL_INSET);
        mesh.box(lo,y,z-.083F,hi,y+.028F,z+.083F,EDGE);
        mesh.box(lo,y+SECTION_HEIGHT-.025F,z-.079F,hi,y+SECTION_HEIGHT,z+.079F,FRAME);
        if (leaf != 0) {
            float edge = leaf < 0 ? lo : hi-.027F;
            mesh.box(edge,y+.029F,z-.087F,edge+.027F,y+SECTION_HEIGHT-.025F,z+.087F,EDGE);
        }
        for (int rib=1;rib<=2;rib++) {
            float cy=y+rib*.122F;
            mesh.box(lo+.023F,cy,z-.082F,hi-.023F,cy+.026F,z+.082F,FRAME);
            mesh.box(lo+.023F,cy+.025F,z-.083F,hi-.023F,cy+.029F,z+.083F,EDGE);
        }
        if (row==2) {
            float band = y+.335F;
            mesh.box(lo+.013F,band,z-.085F,hi-.013F,band+.068F,z+.085F,AMBER);
            for (int stripe=0;stripe<3;stripe++) {
                float base=lo+.018F+stripe*.10F;
                for (int pixel=0;pixel<4;pixel++) {
                    float shift=pixel*.012F;
                    mesh.box(base+shift,band+pixel*.017F,z-.087F,
                        base+shift+.035F,band+(pixel+1)*.017F,z+.087F,DARK);
                }
            }
        }
        mesh.pin(lo+.047F,y+.068F,z+.093F,.013F,.010F,CHROME);
        mesh.pin(hi-.045F,y+SECTION_HEIGHT-.057F,z-.093F,.013F,.010F,CHROME);
    }

    private static void window(Mesh mesh,float time,boolean glazing) {
        float raise = ease(time,.58F,.94F);
        if (raise <= 0) return;
        float spread = ease(time,.66F,.98F);
        float y = .777F + .642F*raise;
        float top = y + .711F;
        PoseStack stack = mesh.stack;
        for (int side : new int[]{-1,1}) {
            stack.pushPose();
            stack.translate(side * .247F * spread, y, (1-spread) * .052F * side);
            stack.mulPose(Axis.YP.rotationDegrees(86 * side * (1-spread)));
            float half = .246F;
            if (glazing) {
                mesh.glass(-half+.026F, .034F, half-.026F, top-y-.035F);
            } else {
                mesh.box(-half,0,-.074F,half,.035F,.074F,FRAME);
                mesh.box(-half,top-y-.043F,-.074F,half,top-y,.074F,EDGE);
                for (float x : new float[]{-half,half-.028F}) {
                    mesh.box(x,.035F,-.062F,x+.028F,top-y-.038F,.062F,EDGE);
                    mesh.pin(x+.014F,.057F,.077F,.012F,.011F,BRASS);
                    mesh.pin(x+.014F,top-y-.058F,.077F,.012F,.011F,BRASS);
                }
            }
            stack.popPose();
        }
    }

    private record Mesh(PoseStack stack, VertexConsumer out, int light) {
        void link(float x0,float y0,float x1,float y1,float z,float width,int color) {
            stack.pushPose();
            stack.translate(x0,y0,z);
            stack.mulPose(Axis.ZP.rotation((float)Math.atan2(y1-y0,x1-x0)));
            box(0,-width/2,-.012F,(float)Math.hypot(x1-x0,y1-y0),width/2,.012F,color);
            stack.popPose();
        }

        void pin(float x,float y,float z,float radius,float thickness,int color) {
            boolean front = z > 0;
            float top = z + (front ? thickness : -thickness);
            for (int i=0;i<6;i++) {
                double a = i*Math.PI/3, b=(i+1)*Math.PI/3;
                float ux=(float)Math.cos(a), uy=(float)Math.sin(a);
                float vx=(float)Math.cos(b), vy=(float)Math.sin(b);
                float ax=x+radius*ux, ay=y+radius*uy, bx=x+radius*vx, by=y+radius*vy;
                quad(color,0,0,front?1:-1,x,y,top,ax,ay,top,bx,by,top,x,y,top);
                quad(EDGE,(ux+vx)*.5F,(uy+vy)*.5F,0,ax,ay,z,bx,by,z,bx,by,top,ax,ay,top);
            }
        }

        void glass(float left,float bottom,float right,float top) {
            float z=.004F;
            quad(0x56359ba7,0,0,1,left,bottom,z,right,bottom,z,right,top,z,left,top,z);
            float width = right-left;
            float h = top-bottom;
            quad(0x4abcecf0,0,0,1,left,bottom+h*.39F,z+.002F,left,bottom+h*.53F,z+.002F,
                left+width*.73F,top,z+.002F,left+width*.57F,top,z+.002F);
            quad(0x28bcecf0,0,0,1,left+width*.55F,bottom,z+.002F,left+width*.68F,bottom,z+.002F,
                right,bottom+h*.29F,z+.002F,right,bottom+h*.40F,z+.002F);
        }

        void box(float x0, float y0, float z0, float x1, float y1, float z1, int color) {
            quad(color, 0, 0, -1, x0,y0,z0, x0,y1,z0, x1,y1,z0, x1,y0,z0);
            quad(color, 0, 0, 1, x1,y0,z1, x1,y1,z1, x0,y1,z1, x0,y0,z1);
            quad(color, -1, 0, 0, x0,y0,z1, x0,y1,z1, x0,y1,z0, x0,y0,z0);
            quad(color, 1, 0, 0, x1,y0,z0, x1,y1,z0, x1,y1,z1, x1,y0,z1);
            quad(color, 0, -1, 0, x0,y0,z1, x0,y0,z0, x1,y0,z0, x1,y0,z1);
            quad(color, 0, 1, 0, x0,y1,z0, x0,y1,z1, x1,y1,z1, x1,y1,z0);
        }

        private void quad(int color, float nx, float ny, float nz, float... coordinates) {
            var pose = stack.last();
            for (int i = 0; i < coordinates.length; i += 3) {
                out.addVertex(pose, coordinates[i], coordinates[i + 1], coordinates[i + 2])
                    .setColor(color).setUv(.5F, .5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose, nx, ny, nz);
            }
        }
    }
}
