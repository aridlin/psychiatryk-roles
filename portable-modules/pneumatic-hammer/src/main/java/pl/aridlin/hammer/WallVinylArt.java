package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.WeakHashMap;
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

final class WallVinylArt extends EntityRenderer<WallVinyl.Panel> {
    private static final ResourceLocation SURFACE = HammerMod.id("textures/item/white.png");
    private static final RenderType LINER = RenderType.entityCutoutNoCull(SURFACE);
    private final WeakHashMap<WallVinyl.Panel,Unroll> animation = new WeakHashMap<>();

    private static final class Unroll {
        int band;
        float previous;
        long change;
        Unroll(int band) { this.band = band; previous = band; }

        float position(int latest, long now) {
            if (latest != band) {
                previous = band;
                band = latest;
                change = now;
            }
            return Mth.lerp(StickerPaper.ease((now-change)/190_000_000F), previous, band);
        }
    }

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
            event.registerEntityRenderer(HammerMod.WALL_VINYL.get(),WallVinylArt::new));
    }

    private WallVinylArt(EntityRendererProvider.Context context) { super(context); }

    @Override public ResourceLocation getTextureLocation(WallVinyl.Panel panel) { return SURFACE; }

    @Override public boolean shouldRender(WallVinyl.Panel panel,Frustum frustum,double x,double y,double z) {
        return panel.shouldRender(x,y,z) && frustum.isVisible(panel.getBoundingBox().inflate(.45));
    }

    @Override public void render(WallVinyl.Panel panel,float yaw,float partial,PoseStack pose,
                                 MultiBufferSource buffers,int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-panel.face().toYRot()));
        float width = WallVinyl.WIDTH, height = WallVinyl.HEIGHT;
        float left = -width/2, step = height/WallVinyl.BANDS;
        var paper = buffers.getBuffer(LINER);
        var mesh = new BarricadeArt.Mesh(pose,paper,light);
        int band = panel.band();
        float roll = animation.computeIfAbsent(panel,x->new Unroll(band)).position(band,System.nanoTime());
        float exposed = panel.tacked()?Math.min(WallVinyl.BANDS,roll+1):.16F;
        float tip = height-exposed*step;
        float tilt = panel.tilt();
        if (exposed<WallVinyl.BANDS-.001F || band<WallVinyl.BANDS) {
            float radius=.035F+(1-exposed/WallVinyl.BANDS)*.062F;
            float middle=.062F+radius;
            cylinder(pose,paper,left-.025F,-left+.025F,tip,middle,radius,tilt,0xffe6d6aa,light);
            cylinder(pose,paper,left-.052F,left-.025F,tip,middle,radius*.58F,0,0xff746344,light);
            cylinder(pose,paper,-left+.025F,-left+.052F,tip+tilt,middle,radius*.58F,0,0xff746344,light);
        }
        long stuck = panel.adhesion();
        for (int row=0; row<Math.ceil(exposed); row++) {
            float end = Math.min(row+1,exposed);
            for (int col=0; col<WallVinyl.COLUMNS; col++) {
                if (!stuck(stuck,row,col)) cell(pose,paper,panel.design(),row,end,col,false,true,false,tilt,0,light);
            }
        }
        if (band<WallVinyl.BANDS || panel.softened()) {
            float y=height-.11F;
            mesh.box(left+.036F,y,.087F,left+.19F,y+.073F,.102F,0xffddb34a);
            int second = panel.tacked()?0xffddb34a:0xffe6dcc0;
            mesh.box(-left-.19F,y+tilt,.087F,-left-.036F,y+tilt+.073F,.102F,second);
        }
        var print = buffers.getBuffer(StickerClient.printType(panel.design()));
        float viewAngle = StickerClient.finishAngle(pose,0,0,1);
        for (int row=0; row<Math.ceil(exposed); row++) {
            float end = Math.min(row+1,exposed);
            for (int col=0; col<WallVinyl.COLUMNS; col++)
                cell(pose,print,panel.design(),row,end,col,stuck(stuck,row,col),false,false,tilt,viewAngle,light);
        }
        if (StickerClient.reflective(StickerCatalog.finish(panel.design()))) {
            var reflection=buffers.getBuffer(StickerClient.reflectionType(panel.design()));
            for (int row=0; row<Math.ceil(exposed); row++) {
                float end=Math.min(row+1,exposed);
                for (int col=0; col<WallVinyl.COLUMNS; col++)
                    cell(pose,reflection,panel.design(),row,end,col,stuck(stuck,row,col),false,true,tilt,viewAngle,light);
            }
        }
        pose.popPose();
    }

    private static void cylinder(PoseStack pose,VertexConsumer out,float left,float right,float y,float z,
                                 float radius,float tilt,int color,int light) {
        for (int i=0;i<12;i++) {
            float a=i*Mth.TWO_PI/12, b=(i+1)*Mth.TWO_PI/12;
            float ay=Mth.cos(a), az=Mth.sin(a), by=Mth.cos(b), bz=Mth.sin(b);
            rollerVertex(pose,out,left,y+radius*ay,z+radius*az,0,ay,az,color,light);
            rollerVertex(pose,out,right,y+tilt+radius*ay,z+radius*az,0,ay,az,color,light);
            rollerVertex(pose,out,right,y+tilt+radius*by,z+radius*bz,0,by,bz,color,light);
            rollerVertex(pose,out,left,y+radius*by,z+radius*bz,0,by,bz,color,light);
            for (int side=-1;side<=1;side+=2) {
                float x=side<0?left:right, center=side<0?y:y+tilt;
                rollerVertex(pose,out,x,center,z,side,0,0,color,light);
                rollerVertex(pose,out,x,center+radius*ay,z+radius*az,side,0,0,color,light);
                rollerVertex(pose,out,x,center+radius*by,z+radius*bz,side,0,0,color,light);
                rollerVertex(pose,out,x,center,z,side,0,0,color,light);
            }
        }
    }

    private static void rollerVertex(PoseStack pose,VertexConsumer out,float x,float y,float z,
                                     float nx,float ny,float nz,int color,int light) {
        out.addVertex(pose.last(),x,y,z).setColor(color).setUv(.5F,.5F).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light).setNormal(pose.last(),nx,ny,nz);
    }

    private static boolean stuck(long adhesion,int row,int col) {
        return (adhesion & (1L << (row * WallVinyl.COLUMNS + col))) != 0;
    }

    private static void cell(PoseStack pose,VertexConsumer out,int id,int row,float end,int col,
                             boolean flat,boolean paper,boolean reflection,float tilt,float viewAngle,int light) {
        float du=1F/WallVinyl.COLUMNS, dv=1F/WallVinyl.BANDS;
        float atlasX=id%StickerClient.COLS*StickerClient.TW;
        float atlasY=(id%StickerClient.PAGE_SIZE)/StickerClient.COLS*StickerClient.TH;
        for (int corner=0; corner<4; corner++) {
            boolean right=corner==1||corner==2, bottom=corner<2;
            float u=(col+(right?1:0))*du, v=(bottom?end:row)*dv;
            float x=(u-.5F)*WallVinyl.WIDTH, y=(1-v)*WallVinyl.HEIGHT+u*tilt;
            float curl=flat?0:bottom?.108F:.021F;
            if (flat && col==WallVinyl.COLUMNS-1 && row==WallVinyl.BANDS-1) curl=.002F;
            float z=.003F+curl+(paper?0:reflection?.003F:.002F);
            float s=paper?.5F:(atlasX+.5F+u*(StickerClient.TW-1))/StickerClient.ATLAS_W;
            float t=paper?.5F:(atlasY+.5F+v*(StickerClient.TH-1))/StickerClient.ATLAS_H;
            int color=paper?(bottom?0xffc7ba95:0xffe8ddbd):
                reflection?StickerClient.reflectionTint(StickerCatalog.finish(id),u,v,viewAngle+(flat?0:.05F))
                :StickerClient.finishTint(StickerCatalog.finish(id),col,row,viewAngle+(flat?0:.05F));
            out.addVertex(pose.last(),x,y,z).setColor(color).setUv(s,t).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose.last(),0,0,1);
        }
    }
}
