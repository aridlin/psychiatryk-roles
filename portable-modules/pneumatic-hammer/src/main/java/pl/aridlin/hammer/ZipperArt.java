package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;

final class ZipperArt {
    private static final ResourceLocation SURFACE = HammerMod.id("textures/item/white.png");
    private static final RenderType MATERIAL = RenderType.entityCutoutNoCull(SURFACE);
    private static final int WEBBING = 0xff443b34, TEETH = 0xffaeb2aa, TAB = 0xffecb224, SCUFF = 0xffa77224;

    private static boolean useHeld;

    static void install(IEventBus bus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) -> {
                if (event.isUseItem() && Minecraft.getInstance().hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                    && Minecraft.getInstance().level != null
                    && Minecraft.getInstance().level.getBlockState(hit.getBlockPos()).is(HammerMod.ZIPPER_PANEL.get())) {
                    useHeld = true;
                }
            });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.client.event.ClientTickEvent.Post event) -> {
                var game = Minecraft.getInstance();
                if (useHeld && (!game.options.keyUse.isDown() || game.screen != null || game.player == null)) {
                    useHeld = false;
                    if (game.getConnection() != null && game.getConnection().hasChannel(HammerNet.ZipperRelease.TYPE)) {
                        net.neoforged.neoforge.network.PacketDistributor.sendToServer(HammerNet.ZipperRelease.INSTANCE);
                    }
                }
            });
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(HammerMod.THROWN_ZIPPER.get(), WhipRenderer::new);
            event.registerBlockEntityRenderer(HammerMod.ZIPPER_TILE.get(), context -> new PanelRenderer());
        });
    }

    private static void tab(BarricadeArt.Mesh mesh, float x, float y, float z) {
        mesh.box(x-.078F,y-.055F,z,x+.078F,y+.052F,z+.045F,SCUFF);
        mesh.box(x-.067F,y+.025F,z+.039F,x-.038F,y+.23F,z+.076F,TAB);
        mesh.box(x+.038F,y+.025F,z+.039F,x+.067F,y+.23F,z+.076F,TAB);
        mesh.box(x-.038F,y+.176F,z+.039F,x+.038F,y+.23F,z+.076F,TAB);
        mesh.box(x-.035F,y+.028F,z+.040F,x+.035F,y+.075F,z+.074F,TAB);
    }

    private static final class PanelRenderer implements BlockEntityRenderer<ZipperPanel.Panel> {
        @Override public void render(ZipperPanel.Panel panel, float partialTick, PoseStack pose, MultiBufferSource buffers,
                                     int light, int overlay) {
            if (panel.original.isAir()) return;
            boolean first = panel.index % 2 == 0;
            boolean lower = first == (panel.width.getAxisDirection() == Direction.AxisDirection.POSITIVE);
            float thickness = Math.max(.0625F, 1 - panel.opening);
            pose.pushPose();
            float shift = lower ? 0 : 1 - thickness;
            boolean x = panel.width.getAxis() == Direction.Axis.X;
            pose.translate(x ? shift : 0, 0, x ? 0 : shift);
            pose.scale(x ? thickness : 1, 1, x ? 1 : thickness);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(panel.original, pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();

            Vec3 across = Vec3.atLowerCornerOf(panel.width.getNormal());
            Vec3 down = Vec3.atLowerCornerOf(panel.row.getNormal());
            Vec3 front = Vec3.atLowerCornerOf(panel.face.getNormal());
            float side = first ? 1 : -1;
            for (int faceSign = -1; faceSign <= 1; faceSign += 2) {
                Vec3 normal = front.scale(faceSign);
                Vec3 seam = new Vec3(.5,.5,.5).add(across.scale(side * (.5 - (1 - thickness))))
                    .subtract(down.scale(.5)).add(normal.scale(.506));
                pose.pushPose();
                pose.translate(seam.x,seam.y,seam.z);
                pose.mulPose(new Matrix4f().set(
                    (float)across.x,(float)across.y,(float)across.z,0,
                    (float)down.x,(float)down.y,(float)down.z,0,
                    (float)normal.x,(float)normal.y,(float)normal.z,0,0,0,0,1));
                var mesh = new BarricadeArt.Mesh(pose,buffers.getBuffer(MATERIAL),light);
                float left = first ? -.092F : .002F, right = first ? -.002F : .092F;
                mesh.box(left,.001F,0,right,.999F,.012F,WEBBING);
                for (int i=0;i<8;i++) {
                    float y = .036F + i * .12F + (first ? 0 : .045F);
                    mesh.box(first ? -.055F : .002F,y,.010F,first ? -.002F : .055F,y+.048F,.027F,TEETH);
                }
                int tabRow = Math.min(2, (int)panel.progress);
                if (first && panel.index / 2 == tabRow) {
                    tab(mesh, 0, panel.progress - tabRow, .026F);
                }
                pose.popPose();
            }
        }
    }

    private static final class WhipRenderer extends EntityRenderer<SurfaceZipper.Thrown> {
        WhipRenderer(EntityRendererProvider.Context context) { super(context); }

        @Override public ResourceLocation getTextureLocation(SurfaceZipper.Thrown entity) { return SURFACE; }

        @Override public void render(SurfaceZipper.Thrown zipper, float yaw, float partialTick, PoseStack pose,
                                     MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(90 - Mth.rotLerp(partialTick, zipper.yRotO, zipper.getYRot())));
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partialTick, zipper.xRotO, zipper.getXRot())));
            pose.mulPose(Axis.XP.rotationDegrees((zipper.tickCount + partialTick) * 31));
            var mesh = new BarricadeArt.Mesh(pose,buffers.getBuffer(MATERIAL),light);
            for (int i=0;i<12;i++) {
                float phase = (zipper.tickCount + partialTick) * .85F - i * .48F;
                float curl = Mth.sin(phase) * i * .008F;
                float x = -i * .079F;
                mesh.box(x-.091F,curl-.05F,-.015F,x,curl+.05F,.015F,WEBBING);
                mesh.box(x-.054F,curl-.024F,.014F,x-.023F,curl+.024F,.032F,TEETH);
            }
            mesh.box(-.008F,-.063F,-.040F,.125F,.063F,.040F,TAB);
            pose.popPose();
            super.render(zipper,yaw,partialTick,pose,buffers,light);
        }
    }
}
