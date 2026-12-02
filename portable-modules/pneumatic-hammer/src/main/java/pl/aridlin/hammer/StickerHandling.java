package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public final class StickerHandling {
    // GLFW input codes reported by NeoForge mouse events.
    private static final int LEFT_BUTTON=0, RIGHT_BUTTON=1, RELEASE=0, PRESS=1;
    private static final float SHEET_WIDTH=.76F, SHEET_HEIGHT=SHEET_WIDTH*StickerCatalog.SHEET_HEIGHT/StickerCatalog.SHEET_WIDTH;
    private static final float TOP=.175F, LEFT=-SHEET_WIDTH/2, Z=-.88F;
    private static final float BENCH_X=-.075F, BENCH_Y=-.095F, CAN_SCALE=1.02F, NOZZLE_Y=BENCH_Y+.189F*CAN_SCALE;
    // Model-space dimensions of the red tube and the outside lip of the side socket.
    private static final float SOCKET_X=BENCH_X+.0317F, STRAW_LENGTH=.119F, STRAW_REST_X=.27F;
    private static final RenderType PAPER=RenderType.entityCutoutNoCull(HammerMod.id("textures/item/white.png"));
    private static final Direction[] VIEWS={Direction.SOUTH,Direction.EAST,Direction.NORTH,Direction.WEST,Direction.UP,Direction.DOWN};
    private static int selected=-1, view, rotation, drag=-1;
    private static float x,y,grabX,grabY,renderX,renderY;
    private static long fittedUntil;
    private static long seed;
    private static int pool;
    private static List<StickerCatalog.Print> sheet=List.of();
    private static CameraType previousCamera;

    private StickerHandling() {}

    static void install() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH,StickerHandling::hand);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH,StickerHandling::button);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH,StickerHandling::scroll);
        NeoForge.EVENT_BUS.addListener((InputEvent.InteractionKeyMappingTriggered event)->{
            if (active()) { event.setCanceled(true); event.setSwingHand(false); }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event)->tick());
    }

    private static Minecraft game() { return Minecraft.getInstance(); }

    static void begin(int slot) {
        Minecraft client=game();
        if (selected==slot || client.player==null) return;
        ItemStack tool=client.player.getMainHandItem();
        if (!isTool(tool)) return;
        if (!tool.is(StickerItems.SHEET.get()) && !(tool.is(StickerItems.REMOVER.get())&&StickerData.prep(tool)<StickerData.STRAW)
            && client.player.getOffhandItem().isEmpty()) {
            hint("Hold the item you want to decorate in your offhand.");
            return;
        }
        selected=slot;
        previousCamera=client.options.getCameraType();
        client.options.setCameraType(CameraType.FIRST_PERSON);
        x=renderX=0; y=renderY=-.06F; drag=-1; fittedUntil=0;
        ItemStack target=client.player.getOffhandItem();
        view=ThinkPad.isLaptop(target)?2:ScooterStickerArt.isScooter(target)||StickerClient.isHornSurface(target)?1:0;
        rotation=0;
        showHint(tool);
    }

    private static void hint(String text) {
        if (game().player!=null) game().player.displayClientMessage(Component.literal(text),true);
    }

    private static void showHint(ItemStack tool) {
        if (tool.is(StickerItems.SHEET.get())) hint("Drag a sticker off the sheet  ·  Right-click to put it away");
        else if (tool.is(StickerItems.REMOVER.get()) && StickerData.prep(tool)==0) hint("Grip the cap and pull upward");
        else if (tool.is(StickerItems.REMOVER.get()) && StickerData.prep(tool)==1) hint("Drag the red straw into the nozzle");
        else if (tool.is(StickerItems.STICKER.get())) hint("Drag the sticker onto the item  ·  Scroll to turn it");
        else hint("Scroll to turn the offhand item  ·  Right-click to finish");
    }

    private static boolean isTool(ItemStack item) {
        return item.is(StickerItems.SHEET.get())||item.is(StickerItems.STICKER.get())||
            item.is(StickerItems.SCRAPER.get())||item.is(StickerItems.REMOVER.get());
    }

    private static boolean active() {
        var client=game();
        return selected>=0&&client.player!=null&&client.level!=null&&client.screen==null
            &&client.player.getInventory().selected==selected&&isTool(client.player.getMainHandItem());
    }

    public static boolean move(double dx,double dy) {
        if (!active()) return false;
        float speed=.00155F;
        x=Math.clamp(x+(float)dx*speed,-.57F,.57F);
        y=Math.clamp(y-(float)dy*speed,-.40F,.42F);
        return true;
    }

    private static void stop() {
        if (selected<0) return;
        selected=-1;
        drag=-1;
        if (previousCamera!=null && game().options.getCameraType().isFirstPerson()) game().options.setCameraType(previousCamera);
        previousCamera=null;
        game().options.keyUse.setDown(false);
    }

    private static void tick() {
        if (!active()) { stop(); return; }
        ItemStack tool=game().player.getMainHandItem();
        if (tool.is(StickerItems.SHEET.get())) {
            var data=StickerData.read(tool);
            int newPool = StickerData.sheetPool(data);
            if (data.contains("Seed") && (sheet.isEmpty() || seed != data.getLong("Seed") || pool != newPool)) {
                seed = data.getLong("Seed");
                pool = newPool;
                sheet = StickerCatalog.roll(seed, pool);
            }
        }
        if (tool.is(StickerItems.REMOVER.get()) && StickerData.prep(tool)==2 && !showFitted()
            && game().player.getOffhandItem().isEmpty()) stop();
    }

    private static void scroll(InputEvent.MouseScrollingEvent event) {
        if (!active()) return;
        event.setCanceled(true);
        int delta=event.getScrollDeltaY()>0?1:-1;
        if (game().options.keyShift.isDown()) rotation=Math.floorMod(rotation+15*delta,360);
        else if (drag<0) view=Math.floorMod(view+delta,VIEWS.length);
    }

    private static void button(InputEvent.MouseButton.Pre event) {
        if (!active()) return;
        if (event.getButton()==RIGHT_BUTTON) {
            if (event.getAction()==PRESS) {
                event.setCanceled(true);
                stop();
            }
            return;
        }
        if (event.getButton()!=LEFT_BUTTON) return;
        event.setCanceled(true);
        ItemStack tool=game().player.getMainHandItem();
        if (event.getAction()==PRESS) press(tool);
        else if (event.getAction()==RELEASE) release(tool);
    }

    private static long sprayStart;

    private static void press(ItemStack tool) {
        grabX=x; grabY=y; drag=-1;
        if (tool.is(StickerItems.SHEET.get())) {
            drag=pointedPrint(tool);
        } else if (tool.is(StickerItems.REMOVER.get())&&StickerData.prep(tool)<2) {
            if (StickerData.prep(tool)==0 && Math.abs(x-BENCH_X)<.15F && y>.039F && y<.30F) drag=100;
            else if (StickerData.prep(tool)==1 && Math.abs(x-STRAW_REST_X)<.10F && Math.abs(y-NOZZLE_Y)<.058F) drag=101;
        } else {
            ItemStack target=game().player.getOffhandItem();
            if (tool.is(StickerItems.STICKER.get())) {
                if (!StickerData.sticky(tool)) { hint("Combine the non-sticky sticker with a slimeball for fresh glue."); return; }
                if (Math.abs(x-.29F)<.095F && Math.abs(y+.14F)<.076F) drag=102;
                return;
            }
            Target point=pick(target);
            if (point==null) return;
            var decals=StickerData.list(target);
            for (int i=decals.size()-1;i>=0;i--) {
                var sticker=decals.get(i);
                if (sticker.face()!=VIEWS[view]||Math.hypot(sticker.u()/255F-point.u,sticker.v()/255F-point.v)>.14) continue;
                if (tool.is(StickerItems.REMOVER.get())&&sticker.loosenedAt()==0) {
                    sprayStart=System.nanoTime();
                    send(StickerItems.TREAT,i,point);
                    hint("Let the solvent sit until the corner curls.");
                } else drag=110+i;
                return;
            }
        }
    }

    private static int pointedPrint(ItemStack tool) {
        float paperX=(x-LEFT)/SHEET_WIDTH*StickerCatalog.SHEET_WIDTH;
        float paperY=(TOP-y)/SHEET_HEIGHT*StickerCatalog.SHEET_HEIGHT;
        for (int i=sheet.size()-1;i>=0;i--) {
            if (!StickerData.peeled(tool,i)&&sheet.get(i).contains(paperX,paperY)) return i;
        }
        return -1;
    }

    private static void release(ItemStack tool) {
        int selectedPrint=drag;
        drag=-1;
        float travel=(float)Math.hypot(x-grabX,y-grabY);
        if (selectedPrint>=0 && selectedPrint<100 && travel>.054F) send(StickerItems.TAKE,selectedPrint,null);
        if (selectedPrint==100 && y-grabY>.11F) { send(StickerItems.UNCAP,0,null); hint("Drag the red straw into the nozzle"); }
        if (selectedPrint==101 && x-STRAW_LENGTH*.5F<=SOCKET_X+.029F && Math.abs(y-NOZZLE_Y)<.047F) {
            fittedUntil=System.nanoTime()+650_000_000L;
            send(StickerItems.FIT,0,null);
        }
        if (selectedPrint==102) {
            Target point=pick(game().player.getOffhandItem());
            if (point!=null) send(StickerItems.APPLY,0,point);
        }
        if (selectedPrint>=110 && travel>.040F) send(tool.is(StickerItems.SCRAPER.get())?StickerItems.SCRAPE:StickerItems.TREAT,
            selectedPrint-110,null);
    }

    private record Target(float u,float v) {}
    private record Fit(float scale,StickerMesh.Frame frame) {}

    private static BakedModel model(ItemStack item) {
        var client=game();
        return client.getItemRenderer().getModel(item,client.level,client.player,0);
    }

    private static Fit fit(ItemStack item) {
        var frame=StickerClient.surface(item,model(item)).bounds().frame(VIEWS[view]);
        return new Fit(.57F/Math.max(frame.width(),frame.height()),frame);
    }

    private static Target pick(ItemStack target) {
        if (target.isEmpty()) return null;
        Fit fit=fit(target);
        float u=(x-BENCH_X)/(fit.frame.width()*fit.scale)+.5F;
        float v=(BENCH_Y-y)/(fit.frame.height()*fit.scale)+.5F;
        if (u<0 || u>1 || v<0 || v>1) return null;
        var mesh=StickerClient.surface(target,model(target));
        return mesh.empty || !Float.isNaN(mesh.depth(VIEWS[view],u,v,-1))?new Target(u,v):null;
    }

    private static void send(int op,int i,Target point) {
        PacketDistributor.sendToServer(new StickerNet.Action(op,selected,40,i,VIEWS[view].get3DDataValue(),
            point==null?0:Math.round(point.u*255),point==null?0:Math.round(point.v*255),rotation));
    }

    private static boolean showFitted() { return System.nanoTime()<fittedUntil; }

    private static void hand(RenderHandEvent event) {
        if (!active() || game().player.isInvisible()) return;
        event.setCanceled(true);
        if (event.getHand()!=InteractionHand.MAIN_HAND) return;
        ItemStack tool=game().player.getMainHandItem();
        ItemStack other=game().player.getOffhandItem();
        PoseStack pose=event.getPoseStack();
        MultiBufferSource buffers=event.getMultiBufferSource();
        int light=event.getPackedLight();
        renderX+=(x-renderX)*.53F; renderY+=(y-renderY)*.53F;
        pose.pushPose();
        pose.translate(0,.01,Z);
        if (tool.is(StickerItems.SHEET.get())) {
            drawSheet(pose,buffers,tool,light);
        } else if (tool.is(StickerItems.REMOVER.get()) && (StickerData.prep(tool)<2 || showFitted())) {
            drawCan(pose,buffers,tool,light);
        } else {
            drawTarget(pose,buffers,tool,other,light);
        }
        arms(pose,buffers,light,tool);
        pose.popPose();
    }

    private static void drawSheet(PoseStack pose,MultiBufferSource buffers,ItemStack tool,int light) {
        for (int layer=0;layer<3;layer++) {
            float o=layer*.003F;
            quad(pose,buffers.getBuffer(PAPER),LEFT+o,TOP-SHEET_HEIGHT-o, SHEET_WIDTH,SHEET_HEIGHT,-.006F+o,
                0,0,1,1,layer==2?0xfffff1d8:0xff9a886a,light);
        }
        int pointed=drag<0?pointedPrint(tool):-1;
        for (int i=0;i<sheet.size();i++) {
            if (StickerData.peeled(tool,i)) continue;
            var p=sheet.get(i);
            pose.pushPose();
            float k=SHEET_WIDTH/StickerCatalog.SHEET_WIDTH;
            float offsetX=drag==i?(renderX-grabX):0,offsetY=drag==i?(renderY-grabY):0;
            float lift=drag==i?(float)Math.min(.10,Math.hypot(offsetX,offsetY)*.45):pointed==i?.018F:0;
            pose.translate(LEFT+p.x()*k+offsetX,TOP-p.y()*k+offsetY,.010F+lift);
            pose.mulPose(Axis.ZP.rotationDegrees(-p.rotation()-lift*60));
            pose.mulPose(Axis.XP.rotationDegrees(-lift*210));
            decalQuad(pose,buffers,p.id(),p.width()*k,p.height()*k,light);
            pose.popPose();
        }
    }

    private static void drawCan(PoseStack pose,MultiBufferSource buffers,ItemStack tool,int light) {
        int stage=StickerData.prep(tool);
        if (stage==0 && drag==100) {
            itemAt(pose,buffers,tool,BENCH_X,BENCH_Y,CAN_SCALE,Direction.SOUTH,
                game().getModelManager().getModel(StickerClient.UNCAPPED),light);
            float lift=Math.max(0,renderY-grabY);
            itemAt(pose,buffers,tool,BENCH_X+(renderX-grabX)*.25F,BENCH_Y+lift,CAN_SCALE,Direction.SOUTH,
                game().getModelManager().getModel(StickerClient.CAP),light);
        } else itemAt(pose,buffers,tool,BENCH_X,BENCH_Y,CAN_SCALE,stage==0?Direction.SOUTH:Direction.EAST,null,light);
        if (stage==1) {
            pose.pushPose();
            float tip=drag==101?Math.max(SOCKET_X,renderX-STRAW_LENGTH*.5F):STRAW_REST_X-STRAW_LENGTH*.5F;
            float approach=drag==101?Math.clamp((tip-SOCKET_X)/.095F,0,1):1;
            float height=drag==101?NOZZLE_Y+(renderY-NOZZLE_Y)*approach:NOZZLE_Y;
            pose.translate(tip,height,.012F+.078F*approach);
            pose.mulPose(Axis.ZP.rotationDegrees(drag==101?9*approach:-7));
            quad(pose,buffers.getBuffer(PAPER),0,-.0031F,STRAW_LENGTH,.0062F,.002F,0,0,1,1,0xff92251b,light);
            quad(pose,buffers.getBuffer(PAPER),0,0,STRAW_LENGTH,.0024F,.003F,0,0,1,1,0xffeb5041,light);
            pose.popPose();
        }
    }

    private static void drawTarget(PoseStack pose,MultiBufferSource buffers,ItemStack tool,ItemStack target,int light) {
        if (!target.isEmpty()) {
            Fit fit=fit(target);
            itemAt(pose,buffers,target,BENCH_X-fit.frame.centerX()*fit.scale,BENCH_Y+fit.frame.centerY()*fit.scale,
                fit.scale,VIEWS[view],null,light);
        }
        var loose=StickerData.loose(tool);
        if (loose!=null) {
            float sx=drag==102?renderX:.29F, sy=drag==102?renderY:-.14F;
            pose.pushPose();
            pose.translate(sx,sy,.17F);
            pose.mulPose(Axis.ZP.rotationDegrees(-rotation));
            decalQuad(pose,buffers,loose.id(),drag==102?.127F:.17F,drag==102?.095F:.128F,light);
            pose.popPose();
        } else {
            float sprayAge=(System.nanoTime()-sprayStart)/250_000_000F;
            float spray=sprayAge>=0&&sprayAge<1?(float)Math.sin(sprayAge*Math.PI):0;
            float slide=drag>=110?0.10F:0;
            if (drag>=110&&tool.is(StickerItems.REMOVER.get())) {
                var stickers=StickerData.list(target);
                int index=drag-110;
                if (index<stickers.size()) {
                    var sticker=stickers.get(index);
                    pose.pushPose();
                    pose.translate(renderX,renderY,.17F);
                    pose.mulPose(Axis.XP.rotationDegrees((renderY-grabY)*-150));
                    decalQuad(pose,buffers,sticker.id(),.13F,.10F,light);
                    pose.popPose();
                }
            }
            pose.pushPose();
            pose.translate(.26F+(renderX-.26F)*.51F-.055F*spray,-.18F+(renderY+.18F)*.63F+.035F*spray,.12F+slide);
            pose.mulPose(Axis.YP.rotationDegrees(tool.is(StickerItems.REMOVER.get())?58:21));
            pose.mulPose(Axis.ZP.rotationDegrees(drag>=110?-22:-11+15*spray));
            itemAt(pose,buffers,tool,0,0,tool.is(StickerItems.REMOVER.get())?.62F:.30F,Direction.SOUTH,null,light);
            pose.popPose();
        }
    }

    private static void itemAt(PoseStack pose,MultiBufferSource buffers,ItemStack item,float x,float y,float scale,
                               Direction face,BakedModel override,int light) {
        pose.pushPose();
        pose.translate(x,y,.012F);
        pose.scale(scale,scale,scale);
        StickerClient.orient(pose,face);
        if (!ScooterStickerArt.isScooter(item) || !ScooterStickerArt.preview(item,pose,buffers,light)) {
            game().getItemRenderer().render(item,ItemDisplayContext.NONE,false,pose,buffers,light,
                OverlayTexture.NO_OVERLAY,override==null?model(item):override);
        }
        pose.popPose();
    }

    private static void arms(PoseStack pose,MultiBufferSource buffers,int light,ItemStack tool) {
        var client=game();
        if (!(client.getEntityRenderDispatcher().getRenderer(client.player) instanceof PlayerRenderer player)) return;
        boolean right=client.player.getMainArm()==HumanoidArm.RIGHT;
        float side=right?1:-1;
        if (tool.is(StickerItems.REMOVER.get()) && (StickerData.prep(tool)<StickerData.STRAW || showFitted())) {
            renderArm(pose,buffers,light,player,right,BENCH_X+side*.11F,-.31F,.15F);
            if (drag==100 || drag==101) {
                float gripX=drag==101?Math.max(SOCKET_X+STRAW_LENGTH*.5F,renderX):renderX;
                renderArm(pose,buffers,light,player,!right,gripX-side*.07F,renderY-.16F,.14F);
            }
            return;
        }
        if (tool.is(StickerItems.SHEET.get())) {
            renderArm(pose,buffers,light,player,!right,-side*.30F,TOP-SHEET_HEIGHT-.10F,.13F);
            if (drag>=0) renderArm(pose,buffers,light,player,right,renderX+side*.04F,renderY-.13F,.17F);
            return;
        }
        float reach=drag>=0?1:.58F;
        renderArm(pose,buffers,light,player,right,renderX*reach+side*.26F,renderY*reach-.26F,.15F);
        renderArm(pose,buffers,light,player,!right,BENCH_X-side*.15F,-.38F,.13F);
    }

    private static void renderArm(PoseStack pose,MultiBufferSource buffers,int light,PlayerRenderer render,
                                  boolean right,float x,float y,float z) {
        pose.pushPose();
        pose.translate(x,y,z);
        pose.mulPose(Axis.XP.rotationDegrees(-75));
        pose.mulPose(Axis.YP.rotationDegrees(right?20:-20));
        pose.mulPose(Axis.ZP.rotationDegrees(right?24:-24));
        pose.scale(.62F,.62F,.62F);
        // Keep the hand at the supplied grip rather than inheriting the shoulder offset.
        pose.translate((right?5:-5)/16.0,-2/16.0,0);
        if (right) render.renderRightHand(pose,buffers,light,game().player);
        else render.renderLeftHand(pose,buffers,light,game().player);
        pose.popPose();
    }

    private static void decalQuad(PoseStack pose,MultiBufferSource buffers,int id,float w,float h,int light) {
        float u=id%StickerClient.COLS*StickerClient.TW/(float)StickerClient.ATLAS_W;
        float v=(id%StickerClient.PAGE_SIZE)/StickerClient.COLS*StickerClient.TH/(float)StickerClient.ATLAS_H;
        quad(pose,buffers.getBuffer(StickerClient.printType(id)),-w/2,-h/2,w,h,.001F,
            u,v,u+StickerClient.TW/(float)StickerClient.ATLAS_W,v+StickerClient.TH/(float)StickerClient.ATLAS_H,
            0xffffffff,Math.max(light,LightTexture.pack(7,7)));
    }

    private static void quad(PoseStack pose,VertexConsumer out,float left,float bottom,float w,float h,float z,
                             float u,float v,float u1,float v1,int color,int light) {
        for (int i=0;i<4;i++) {
            boolean right=i==1||i==2, top=i>=2;
            out.addVertex(pose.last(),left+(right?w:0),bottom+(top?h:0),z)
                .setColor(color).setUv(right?u1:u,top?v:v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose.last(),0,0,1);
        }
    }
}
