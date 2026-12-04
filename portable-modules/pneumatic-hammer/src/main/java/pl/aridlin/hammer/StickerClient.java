package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.awt.Color;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.joml.Vector3f;

public final class StickerClient {
    static final int COLS=16, TW=128, TH=96, PAGE_ROWS=32, PAGE_SIZE=COLS*PAGE_ROWS;
    static final int ATLAS_W=COLS*TW, ATLAS_H=PAGE_ROWS*TH;
    private static final RenderType[] PRINTS=new RenderType[(StickerCatalog.COUNT+PAGE_SIZE-1)/PAGE_SIZE];
    private static final RenderType[] REFLECT = new RenderType[PRINTS.length];
    static {
        for (int page=0;page<PRINTS.length;page++) {
            PRINTS[page]=RenderType.entityCutoutNoCull(HammerMod.id("textures/stickers/atlas_"+page+".png"));
            REFLECT[page]=RenderType.entityTranslucent(HammerMod.id("textures/stickers/reflection_"+page+".png"));
        }
    }

    private static final RenderType FLAGS=RenderType.entityCutoutNoCull(HammerMod.id("textures/stickers/flags_atlas.png"));
    static RenderType printType(int id) { return StickerCatalog.isFlag(id)?FLAGS:PRINTS[id/PAGE_SIZE]; }
    static RenderType reflectionType(int id) { return REFLECT[id/PAGE_SIZE]; }

    static final ModelResourceLocation UNCAPPED=model("lessa_remover_uncapped");
    static final ModelResourceLocation READY=model("lessa_remover_open");
    static final ModelResourceLocation CAP=model("lessa_remover_cap");
    private static final Map<Long, Map<BlockPos,StickerWorld.Entry>> TRACKED=new HashMap<>();
    private static ResourceLocation dimension;
    private static final Map<BakedModel,StickerMesh> SURFACES=new java.util.IdentityHashMap<>();
    private static StickerMesh horn, vial, scooter;
    private static final StickerMesh SHIELD=StickerMesh.shield();
    private static final int[] SCUFF={0,2,4,7,10,14,18,21,24};

    private StickerClient() {}

    static void install(IEventBus mod) {
        StickerHandling.install();
        mod.addListener((ModelEvent.RegisterAdditional event)->{
            event.register(UNCAPPED); event.register(READY); event.register(CAP);
        });
        mod.addListener((ModelEvent.BakingCompleted event)->{ SURFACES.clear(); horn=null; vial=null; scooter=null; ScooterStickerArt.invalidate(); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderHighlightEvent.Block event) -> {
            var level = Minecraft.getInstance().level;
            if (level != null && level.getBlockState(event.getTarget().getBlockPos()).getBlock()
                instanceof FunctionalStickers.CrossingLine) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(StickerClient::world);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event)->{ TRACKED.clear(); dimension=null; });
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event)->{
            if (event.getLevel().isClientSide()) TRACKED.remove(event.getChunk().getPos().toLong());
        });
    }

    private static ModelResourceLocation model(String name) { return ModelResourceLocation.standalone(HammerMod.id("item/"+name)); }

    public static BakedModel remover(ItemStack stack,BakedModel original) {
        if (!stack.is(StickerItems.REMOVER.get())) return original;
        return switch (StickerData.prep(stack)) {
            case StickerData.UNCAPPED->Minecraft.getInstance().getModelManager().getModel(UNCAPPED);
            case StickerData.STRAW->Minecraft.getInstance().getModelManager().getModel(READY);
            default->original;
        };
    }

    static void faces(StickerNet.Faces packet) {
        var client=Minecraft.getInstance();
        if (client.level==null || !packet.dimension().equals(client.level.dimension().location())) return;
        if (!packet.dimension().equals(dimension)) {
            TRACKED.clear();
            dimension=packet.dimension();
        }
        long key=packet.chunk();
        if (packet.full()) {
            var entries=packet.tags().getList("Entries",Tag.TAG_COMPOUND);
            Map<BlockPos,StickerWorld.Entry> chunk=new HashMap<>();
            for (int i=0;i<entries.size();i++) {
                var entry=StickerWorld.Entry.from(entries.getCompound(i));
                if (entry!=null) chunk.put(entry.pos(),entry);
            }
            TRACKED.put(key,chunk);
        } else {
            var chunk=TRACKED.computeIfAbsent(key,k->new HashMap<>());
            var entry=StickerWorld.Entry.from(packet.tags().getCompound("Entry"));
            if (entry==null) chunk.remove(BlockPos.of(packet.tags().getLong("Pos")));
            else chunk.put(entry.pos(),entry);
        }
        if (TRACKED.getOrDefault(key,Map.of()).isEmpty()) TRACKED.remove(key);
    }

    private static void world(RenderLevelStageEvent event) {
        var client=Minecraft.getInstance();
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || client.level==null) return;
        var preview = client.screen instanceof StickerConfirmScreen screen ? screen : null;
        boolean hasPreview = preview != null && preview.block != null;
        boolean hasDecals = !TRACKED.isEmpty() && client.level.dimension().location().equals(dimension);
        if (!hasPreview && !hasDecals) return;
        var camera=event.getCamera().getPosition();
        PoseStack pose=event.getPoseStack();
        var buffers=client.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-camera.x,-camera.y,-camera.z);
        int cx=event.getCamera().getBlockPosition().getX()>>4, cz=event.getCamera().getBlockPosition().getZ()>>4;
        if (hasDecals) for (int x=cx-3;x<=cx+3;x++) for (int z=cz-3;z<=cz+3;z++) {
            for (var entry : TRACKED.getOrDefault(ChunkPos.asLong(x,z),Map.of()).values()) {
                var at=entry.pos();
                if (at.distToCenterSqr(camera.x,camera.y,camera.z)>48*48 || !event.getFrustum().isVisible(new AABB(at))) continue;
                var state=client.level.getBlockState(at);
                if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(entry.block())) continue;
                List<AABB> shapes=state.getShape(client.level,at).toAabbs();
                if (shapes.isEmpty()) continue;
                pose.pushPose();
                pose.translate(at.getX(),at.getY(),at.getZ());
                for (var decal:entry.decals()) printBlock(pose,buffers,client.level,at,shapes,decal);
                pose.popPose();
            }
        }
        if (hasPreview) {
            var at = preview.block;
            var decal = preview.decal;
            var shapes = client.level.getBlockState(at).getShape(client.level,at).toAabbs();
            pose.pushPose();
            pose.translate(at.getX(),at.getY(),at.getZ());
            printBlock(pose,buffers,client.level,at,shapes,decal);
            pose.popPose();
        }
        pose.popPose();
        for (var type : PRINTS) buffers.endBatch(type);
        buffers.endBatch(FLAGS);
        for (var type : REFLECT) buffers.endBatch(type);
    }

    private static void printBlock(PoseStack pose,MultiBufferSource buffers,ClientLevel level,BlockPos at,
                                   List<AABB> shapes,StickerData.Decal decal) {
        Direction face=decal.face();
        Depth surface=(u,v)->shapeDepth(shapes,face,u,v);
        float depth=surface.at(decal.u()/255F,decal.v()/255F);
        // Full faces receive light from outside the block. Inset faces sit in the host light cell.
        BlockPos lightPos=depth<1F-1e-4F?at:at.relative(face);
        int light=LevelRenderer.getLightColor(level,lightPos);
        print(pose,buffers,decal,.24F,1,1,light,surface,level.getGameTime());
    }

    public static void onItem(ItemStack stack,PoseStack pose,MultiBufferSource buffers,int light,BakedModel model) {
        if (!StickerData.present(stack)) return;
        var loose=stack.is(StickerItems.STICKER.get()) ? StickerData.loose(stack) : null;
        if (loose!=null) {
            var front=loose.at(Direction.SOUTH,127,127,0);
            print(pose,buffers,front,.81F,1,1,LightTexture.FULL_BRIGHT,(u,v)->.549F,0);
            return;
        }
        if (FoldingChair.isChair(stack) && ChairArt.isOpenModel(model)) {
            ChairArt.drawOpenStickers(stack,pose,buffers,light);
            return;
        }
        var decals=StickerData.list(stack);
        if (decals.isEmpty()) return;
        if (isHornSurface(stack)) return;
        var mesh=ScooterStickerArt.isScooter(stack)?SURFACES.computeIfAbsent(model,StickerMesh::baked):surface(stack,model);
        drawMesh(pose,buffers,stack,mesh,light,-1);
    }

    static boolean isHornSurface(ItemStack stack) {
        return stack.is(HammerMod.HORN_O_BOOM.get()) || stack.is(HammerMod.TNT_VIAL.get());
    }

    static StickerMesh surface(ItemStack stack,BakedModel model) {
        if (stack.is(net.minecraft.world.item.Items.SHIELD)) return SHIELD;
        if (stack.is(HammerMod.HORN_O_BOOM.get())) {
            if (horn==null) horn=HornArt.stickerMesh(false);
            return horn;
        }
        if (stack.is(HammerMod.TNT_VIAL.get())) {
            if (vial==null) vial=HornArt.stickerMesh(true);
            return vial;
        }
        if (ScooterStickerArt.isScooter(stack)) {
            StickerMesh mesh=scooterMesh();
            if (mesh!=null) return mesh;
        }
        return SURFACES.computeIfAbsent(model, key->FoldingChair.isChair(stack)
            ? StickerMesh.baked(key,ChairArt::stickerPart) : StickerMesh.baked(key));
    }

    static StickerMesh scooterMesh() {
        if (scooter==null) scooter=ScooterStickerArt.mesh();
        return scooter;
    }

    private record Preview(ItemStack stack,int index,float pressed) {}
    private static Preview preview;

    static void preview(ItemStack stack,int index,float pressed,Runnable render) {
        var previous=preview;
        preview=new Preview(stack,index,pressed);
        try {
            render.run();
        } finally {
            preview=previous;
        }
    }

    static void drawMesh(PoseStack pose,MultiBufferSource buffers,ItemStack item,StickerMesh mesh,int light,int part) {
        var decals=StickerData.list(item);
        if (decals.isEmpty()) return;
        for (int i=0;i<decals.size();i++) {
            var decal=decals.get(i);
            int surfacePart=part;
            if (part>=0 || FoldingChair.isChair(item)) {
                var attachment=mesh.hit(decal.face(),decal.u()/255F,decal.v()/255F,-1);
                if (attachment==null || part>=0 && attachment.part()!=part) continue;
                surfacePart=attachment.part();
            }
            float pressed=preview!=null && preview.stack==item && preview.index==i?preview.pressed:1;
            drawMeshDecal(pose,buffers,mesh,decal,light,surfacePart,pressed);
        }
    }

    static void drawMeshDecal(PoseStack pose,MultiBufferSource buffers,StickerMesh mesh,
                              StickerData.Decal decal,int light,int part) {
        drawMeshDecal(pose,buffers,mesh,decal,light,part,1);
    }

    private static void drawMeshDecal(PoseStack pose,MultiBufferSource buffers,StickerMesh mesh,
                                      StickerData.Decal decal,int light,int part,float pressed) {
        long now=Minecraft.getInstance().level==null?0:Minecraft.getInstance().level.getGameTime();
        Vec3 start=mesh.bounds().min(), span=mesh.bounds().span();
        var frame=mesh.bounds().frame(decal.face());
        pose.pushPose();
        pose.translate(start.x,start.y,start.z);
        pose.scale((float)span.x,(float)span.y,(float)span.z);
        print(pose,buffers,decal,.23F,frame.width(),frame.height(),light,
            (u,v)->mesh.empty?.51F:mesh.depth(decal.face(),u,v,part),now,pressed,
            (float)span.get(decal.face().getAxis()));
        pose.popPose();
    }

    static boolean opaque(BakedQuad quad,int triangle,float a,float b,float c) {
        int[] data=quad.getVertices();
        int stride=data.length/4;
        var sprite=quad.getSprite();
        float u=a*Float.intBitsToFloat(data[4])+b*Float.intBitsToFloat(data[triangle*stride+4])+c*Float.intBitsToFloat(data[(triangle+1)*stride+4]);
        float v=a*Float.intBitsToFloat(data[5])+b*Float.intBitsToFloat(data[triangle*stride+5])+c*Float.intBitsToFloat(data[(triangle+1)*stride+5]);
        var pixels=sprite.contents();
        int x=Math.clamp((int)((u-sprite.getU0())/(sprite.getU1()-sprite.getU0())*pixels.width()),0,pixels.width()-1);
        int y=Math.clamp((int)((v-sprite.getV0())/(sprite.getV1()-sprite.getV0())*pixels.height()),0,pixels.height()-1);
        return !pixels.isTransparent(0,x,y);
    }

    private static Vec3 point(Direction face,float u,float v,float d) {
        return switch(face) {
            case SOUTH->new Vec3(u,1-v,d); case NORTH->new Vec3(1-u,1-v,1-d);
            case EAST->new Vec3(d,1-v,1-u); case WEST->new Vec3(1-d,1-v,u);
            case UP->new Vec3(u,d,v); case DOWN->new Vec3(u,1-d,1-v);
        };
    }

    private static float shapeDepth(List<AABB> boxes,Direction face,float u,float v) {
        Vec3 at=point(face,u,v,1.05F), end=point(face,u,v,-.05F);
        float best=Float.NaN;
        for (var box:boxes) {
            var hit=box.clip(at,end);
            if (hit.isEmpty()) continue;
            Vec3 p=hit.get();
            float d=1.05F-(float)p.distanceTo(at);
            if (Float.isNaN(best)||d>best) best=d;
        }
        return best;
    }

    @FunctionalInterface private interface Depth { float at(float u,float v); }

    static float finishAngle(PoseStack pose,float x,float y,float z) {
        var normal=pose.last().transformNormal(x,y,z,new Vector3f());
        return normal.x*.58F+normal.y*.29F+normal.z*.09F;
    }

    static int finishTint(int finish,int x,int y,float angle) {
        if (finish!=3) return -1;
        float shimmer=(float)Math.sin((x+y*.6F)*.81F+angle*7F)*.5F+.5F;
        return 0xff000000|(Color.HSBtoRGB(angle+(x+y)*.105F,.40F,.90F+.10F*shimmer)&0xffffff);
    }

    static boolean reflective(int finish) {
        return finish==1 || finish==2;
    }

    static int reflectionTint(int finish, float u, float v, float angle) {
        float center=.46F+angle*.83F;
        float across=u*.86F+v*.14F-center;
        float broad=1/(1+38*across*across);
        float highlight=1/(1+155*across*across);
        if (finish==1) return ((int)(15+62*broad+56*highlight)<<24)|0xffffff;
        float facets=(float)Math.sin((u*6.8F+v*2.7F+angle*11)*2.9F)*.5F+.5F;
        return ((int)(12+172*broad*facets*facets)<<24)|0xffffff;
    }

    private static void print(PoseStack pose,MultiBufferSource buffers,StickerData.Decal decal,float size,float surfaceWidth,
                              float surfaceHeight,int light,Depth faceDepth,long time) {
        print(pose,buffers,decal,size,surfaceWidth,surfaceHeight,light,faceDepth,time,1,1);
    }

    private static void print(PoseStack pose,MultiBufferSource buffers,StickerData.Decal decal,float size,float surfaceWidth,
                              float surfaceHeight,int light,Depth faceDepth,long time,float pressed,float surfaceDepth) {
        drawLayer(pose,buffers.getBuffer(printType(decal.id())),decal,size,surfaceWidth,surfaceHeight,
            light,faceDepth,time,pressed,surfaceDepth,false);
        if (reflective(StickerCatalog.finish(decal.id()))) {
            drawLayer(pose,buffers.getBuffer(reflectionType(decal.id())),decal,size,surfaceWidth,surfaceHeight,
                Math.max(light,LightTexture.pack(8,8)),faceDepth,time,pressed,surfaceDepth,true);
        }
    }

    private static void drawLayer(PoseStack pose,VertexConsumer out,StickerData.Decal decal,float size,float surfaceWidth,
                              float surfaceHeight,int light,Depth faceDepth,long time,float pressed,float surfaceDepth,boolean reflection) {
        float midU=decal.u()/255F, midV=decal.v()/255F;
        float angle=(float)Math.toRadians(decal.angle());
        float sn=(float)Math.sin(angle), cs=(float)Math.cos(angle);
        int scale=size>.5?6:5;
        int rows=scale-1;
        float aspect=(float)TH/TW;
        float projectedWidth=Math.abs(cs)+aspect*Math.abs(sn);
        float projectedHeight=Math.abs(sn)+aspect*Math.abs(cs);
        float width=Math.min(size*Math.max(surfaceWidth,surfaceHeight),
            .9F*Math.min(surfaceWidth/projectedWidth,surfaceHeight/projectedHeight));
        float h=width*aspect;
        int id=decal.id();
        float atlasX=id%COLS*TW,atlasY=(id%PAGE_SIZE)/COLS*TH;
        int finish=StickerCatalog.finish(id);
        var normal=decal.face().step();
        float tilt=finishAngle(pose,normal.x(),normal.y(),normal.z());
        for (int r=0;r<rows;r++) for (int k=0;k<scale;k++) {
            float s0=k/(float)scale, t0=r/(float)rows, s1=(k+1)/(float)scale, t1=(r+1)/(float)rows;
            int wear=(r*17+k*13+(id*3))%29;
            if (wear<SCUFF[decal.wear()] && (k!=0||r!=rows-1)) continue;
            float acr=((s0+s1)*.5F-.5F)*width, bcr=((t0+t1)*.5F-.5F)*h;
            float u=midU+(acr*cs-bcr*sn)/surfaceWidth, v=midV+(acr*sn+bcr*cs)/surfaceHeight;
            float depth=faceDepth.at(u,v);
            if (Float.isNaN(depth)) continue;
            int tint=finishTint(finish,k,r,tilt);
            for (int corner=0;corner<4;corner++) {
                float s=corner==0||corner==3?s0:s1, t=corner<2?t0:t1;
                float dx=(s-.5F)*width,dy=(t-.5F)*h;
                float pu=midU+(dx*cs-dy*sn)/surfaceWidth,pv=midV+(dx*sn+dy*cs)/surfaceHeight;
                float dd=faceDepth.at(pu,pv);
                if (Float.isNaN(dd)) {
                    float lo=0,hi=1;
                    for (int step=0;step<4;step++) {
                        float f=(lo+hi)*.5F;
                        float z=faceDepth.at(u+(pu-u)*f,v+(pv-v)*f);
                        if (Float.isNaN(z)) hi=f; else { lo=f; dd=z; }
                    }
                    pu=u+(pu-u)*lo;
                    pv=v+(pv-v)*lo;
                    float centerS=(s0+s1)*.5F, centerT=(t0+t1)*.5F;
                    s=centerS+(s-centerS)*lo;
                    t=centerT+(t-centerT)*lo;
                }
                float lift=decal.loosenedAt()>0&&time>=decal.loosenedAt()?s*s*t*.02F:0;
                float looseEdge=Math.max(0,s-pressed);
                lift+=looseEdge*looseEdge*width*.43F/surfaceDepth;
                float offset=reflection?.0038F:.0031F;
                Vec3 p=point(decal.face(),pu,pv,(Float.isNaN(dd)?depth:dd)+offset+lift);
                out.addVertex(pose.last(),(float)p.x,(float)p.y,(float)p.z)
                    .setColor(reflection?reflectionTint(finish,s,t,tilt):tint).setUv((atlasX+s*(TW-1)+.5F)/ATLAS_W,(atlasY+t*(TH-1)+.5F)/ATLAS_H)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose.last(),normal.x(),normal.y(),normal.z());
            }
        }
    }

    public static void onArmor(net.minecraft.world.entity.LivingEntity entity,net.minecraft.world.entity.EquipmentSlot slot,
                               net.minecraft.client.model.HumanoidModel<?> model,PoseStack pose,MultiBufferSource buffers,int light) {
        ItemStack item=entity.getItemBySlot(slot);
        if (!StickerData.present(item) || !(item.getItem() instanceof net.minecraft.world.item.ArmorItem armor)
            || armor.getEquipmentSlot()!=slot) return;
        var decals=StickerData.list(item);
        if (decals.isEmpty()) return;
        var part=switch(slot) {
            case HEAD->model.head;
            case CHEST,LEGS->model.body;
            case FEET->model.rightLeg;
            default->null;
        };
        if (part==null || !part.visible) return;
        float expand=slot==net.minecraft.world.entity.EquipmentSlot.LEGS?.5F:1F;
        float halfX=(slot==net.minecraft.world.entity.EquipmentSlot.FEET?2:4)+expand;
        float halfZ=(slot==net.minecraft.world.entity.EquipmentSlot.HEAD?4:2)+expand;
        float bottom=slot==net.minecraft.world.entity.EquipmentSlot.HEAD?expand:12+expand;
        float top=slot==net.minecraft.world.entity.EquipmentSlot.HEAD?-8-expand:
            slot==net.minecraft.world.entity.EquipmentSlot.FEET?6:-expand;
        if (slot==net.minecraft.world.entity.EquipmentSlot.LEGS) { top=7; bottom=12.5F; }
        pose.pushPose();
        part.translateAndRotate(pose);
        pose.translate(halfX/16F,bottom/16F,halfZ/16F);
        pose.scale(-halfX/8F,(top-bottom)/16F,-halfZ/8F);
        for (var decal:decals) {
            var axis=decal.face().getAxis();
            float surfaceWidth=(axis==Direction.Axis.X?halfZ:halfX)/8F;
            float surfaceHeight=axis==Direction.Axis.Y?halfZ/8F:(bottom-top)/16F;
            print(pose,buffers,decal,.28F,surfaceWidth,surfaceHeight,light,
                (u,v)->u>=0&&u<=1&&v>=0&&v<=1?1.011F:Float.NaN,entity.level().getGameTime());
        }
        pose.popPose();
    }

    static void orient(PoseStack pose,Direction face) {
        switch(face) {
            case NORTH->pose.mulPose(Axis.YP.rotationDegrees(180));
            case EAST->pose.mulPose(Axis.YP.rotationDegrees(-90));
            case WEST->pose.mulPose(Axis.YP.rotationDegrees(90));
            case UP->pose.mulPose(Axis.XP.rotationDegrees(90));
            case DOWN->pose.mulPose(Axis.XP.rotationDegrees(-90));
            default->{}
        }
    }
}
