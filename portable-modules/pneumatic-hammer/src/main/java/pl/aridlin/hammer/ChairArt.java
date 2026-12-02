package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ChairArt {
    private static final ModelResourceLocation OPEN = ModelResourceLocation.standalone(HammerMod.id("item/chair_open"));
    private static final ModelResourceLocation CUTOUT = ModelResourceLocation.standalone(HammerMod.id("item/chair_open_cutout"));
    private static final ResourceLocation ATLAS = ResourceLocation.withDefaultNamespace("textures/atlas/blocks.png");
    private static final Map<UUID, Motion> MOTIONS = new HashMap<>();

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
            event.registerEntityRenderer(HammerMod.CHAIR_SEAT.get(), SeatRenderer::new));
        bus.addListener((ModelEvent.RegisterAdditional event) -> {
            event.register(OPEN);
            event.register(CUTOUT);
        });
        NeoForge.EVENT_BUS.addListener(ChairArt::input);
    }

    private static void input(InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (!event.isAttack() || player == null || !FoldingChair.isChair(player.getMainHandItem())) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (!player.isSpectator() && !player.isUsingItem()) {
            PacketDistributor.sendToServer(HammerNet.ChairAttack.INSTANCE);
        }
    }

    static void clear() { MOTIONS.clear(); }

    static void swing(UUID player, int combo, long now) {
        MOTIONS.values().removeIf(motion -> now - motion.start() > 1_300_000_000L);
        MOTIONS.put(player, new Motion(now, combo, pose(player, now)));
    }

    private static Pose pose(Player player) { return pose(player.getUUID(), System.nanoTime()); }

    private static Pose pose(UUID player, long now) {
        Motion motion = MOTIONS.get(player);
        if (motion == null) return Pose.REST;
        float ticks = (now - motion.start()) / 50_000_000F;
        boolean overhead = motion.combo() == 2;
        int direction = motion.combo() == 1 ? -1 : 1;
        Pose cocked = overhead ? new Pose(0, -117, -7, .12F)
            : new Pose(direction * -113, -22, direction * -64, .04F);
        Pose follow = overhead ? new Pose(0, 76, 8, .26F)
            : new Pose(direction * 117, 18, direction * 68, .18F);
        float startDrive = ChairCombat.WINDUP - 1.65F;
        float endDrive = ChairCombat.WINDUP + 1.65F;
        if (ticks < startDrive) return motion.from().toward(cocked, ticks / startDrive);
        // Keep the chair moving fastest as it crosses the hit point.
        if (ticks < endDrive) return cocked.toward(follow, (ticks - startDrive) / (endDrive - startDrive));
        Pose carry = follow.toward(Pose.REST, .45F);
        if (ticks < ChairCombat.CADENCE) {
            return follow.toward(carry, (ticks - endDrive) / (ChairCombat.CADENCE - endDrive));
        }
        // A buffered swing starts here. Let the pose settle only if the player pauses.
        return carry.toward(Pose.REST, (ticks - ChairCombat.CADENCE) / 7F);
    }

    public static boolean firstPerson(AbstractClientPlayer player, PoseStack stack, MultiBufferSource buffers, int light) {
        var item = player.getMainHandItem();
        if (!FoldingChair.isChair(item) || player.isUsingItem()) return false;
        var mc = Minecraft.getInstance();
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return false;
        boolean left = player.getMainArm() == HumanoidArm.LEFT;
        float side = left ? -1 : 1;
        Pose motion = pose(player);
        Matrix4f camera = new Matrix4f(stack.last().pose());
        stack.pushPose();
        float sweep = motion.yaw() * Mth.DEG_TO_RAD;
        float elevation = -motion.pitch() * Mth.DEG_TO_RAD;
        float radius = .80F + motion.extension();
        stack.translate(side * .16 + Mth.sin(sweep) * radius,
            -.38 + Mth.sin(elevation) * radius,
            -.64 - Math.max(0, Mth.cos(sweep) * Mth.cos(elevation)) * radius * .68F);
        stack.mulPose(Axis.YP.rotationDegrees(side * 16 - motion.yaw() * .83F));
        stack.mulPose(Axis.XP.rotationDegrees(-18 + motion.pitch()));
        stack.mulPose(Axis.ZP.rotationDegrees(side * -14 + motion.roll()));
        stack.scale(.88F, .88F, .88F);
        Matrix4f relative = new Matrix4f(camera).invert().mul(stack.last().pose());
        Vector3f primary = relative.transformPosition(new Vector3f(side * .28F, -.26F, .02F));
        Vector3f support = relative.transformPosition(new Vector3f(-side * .28F, -.08F, .02F));
        var items = mc.getItemRenderer();
        items.render(item, ItemDisplayContext.NONE, false, stack, buffers, light, OverlayTexture.NO_OVERLAY,
            items.getModel(item, player.level(), player, player.getId()));
        stack.popPose();
        HammerClient.drawingGrip = true;
        try {
            HammerClient.firstArm(renderer, player, primary, left, buffers, light, camera);
            if (player.getOffhandItem().isEmpty()) HammerClient.firstArm(renderer, player, support, !left, buffers, light, camera);
        } finally {
            HammerClient.drawingGrip = false;
        }
        if (!player.getOffhandItem().isEmpty()) {
            stack.pushPose();
            stack.translate(-side * .53, -.53, -.76);
            items.renderStatic(player.getOffhandItem(), left ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, light, OverlayTexture.NO_OVERLAY, stack, buffers,
                player.level(), player.getId());
            stack.popPose();
        }
        return true;
    }

    public static boolean thirdPerson(Player player, PlayerModel<?> model) {
        if (!FoldingChair.isChair(player.getMainHandItem()) || player.isUsingItem()) return false;
        Pose motion = pose(player);
        boolean left = player.getMainArm() == HumanoidArm.LEFT;
        float side = left ? -1 : 1;
        var primary = left ? model.leftArm : model.rightArm;
        var support = left ? model.rightArm : model.leftArm;
        float sweep = motion.yaw() * Mth.DEG_TO_RAD;
        float elevation = motion.pitch() * Mth.DEG_TO_RAD;
        // The player renderer reuses its model across players and frames. Never add to its roll.
        float bodyYaw = sweep * .26F;
        model.body.yRot = bodyYaw;
        rotateShoulder(primary, -side, bodyYaw);
        primary.xRot = -1.32F + elevation * .89F;
        primary.yRot = side * -.14F + sweep * .69F;
        primary.zRot = side * .14F + motion.roll() * Mth.DEG_TO_RAD * .27F;
        rotateShoulder(support, side, bodyYaw);
        if (player.getOffhandItem().isEmpty()) {
            PoseStack grip = new PoseStack();
            model.translateToHand(player.getMainArm(), grip);
            grip.mulPose(Axis.XP.rotationDegrees(-90));
            grip.mulPose(Axis.YP.rotationDegrees(180));
            grip.translate(side / 16F, .125F, -.625F);
            var held = player.getMainHandItem();
            var items = Minecraft.getInstance().getItemRenderer();
            var context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            items.getModel(held, player.level(), player, player.getId()).applyTransform(context, grip, left);
            Vector3f anchor = grip.last().pose().transformPosition(new Vector3f(-side * .30F, -.12F, .055F));
            Vector3f reach = anchor.sub(support.x / 16F, support.y / 16F, support.z / 16F);
            if (reach.lengthSquared() > .001F) {
                Vector3f direction = new Vector3f(reach).normalize();
                Vector3f angles = new Quaternionf().rotationTo(0, 1, 0, direction.x, direction.y, direction.z)
                    .getEulerAnglesZYX(new Vector3f());
                support.xRot = angles.x;
                support.yRot = angles.y;
                support.zRot = angles.z;
            }
        }
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.jacket.copyFrom(model.body);
        return true;
    }

    private static void rotateShoulder(net.minecraft.client.model.geom.ModelPart arm, float side, float twist) {
        float x = side * 5;
        arm.x = x * Mth.cos(twist);
        arm.z = -x * Mth.sin(twist);
    }

    private record Motion(long start, int combo, Pose from) {}

    private record Pose(float yaw, float pitch, float roll, float extension) {
        private static final Pose REST = new Pose(0, 0, 0, 0);

        Pose toward(Pose other, float fraction) {
            float t = Mth.clamp(fraction, 0, 1);
            t = t * t * (3 - 2 * t);
            return new Pose(Mth.lerp(t, yaw, other.yaw), Mth.lerp(t, pitch, other.pitch),
                Mth.lerp(t, roll, other.roll), Mth.lerp(t, extension, other.extension));
        }
    }

    static boolean isOpenModel(net.minecraft.client.resources.model.BakedModel model) {
        var models=Minecraft.getInstance().getModelManager();
        return model==models.getModel(OPEN) || model==models.getModel(CUTOUT);
    }

    static int stickerPart(int quad) {
        // chair_art.py emits six uncullable faces per element and appends the seat pan last.
        int element=quad/6;
        if (element>=15) return 4;
        if (element<8) return 0;
        if (element==8 || element==9) return 1;
        if (element==14) return 5;
        return element==10 || element==12?2:element==11?3:6;
    }

    static void drawOpenStickers(ItemStack chair,PoseStack pose,MultiBufferSource buffers,int light) {
        var mc=Minecraft.getInstance();
        var folded=mc.getItemRenderer().getModel(chair,mc.level,null,0);
        var mesh=StickerClient.surface(chair,folded);
        for (var decal:StickerData.list(chair)) {
            var hit=mesh.hit(decal.face(),decal.u()/255F,decal.v()/255F,-1);
            if (hit==null) continue;
            pose.pushPose();
            // The pan's source coordinates are (x, a, 8.14-depth).
            // When open they are (x, 7.64+depth, a), in model pixels.
            switch (hit.part()) {
                case 0 -> pose.translate(0,.55/16,3.10/16);
                case 1 -> {
                    pose.translate(0,8.85/16,9.73/16);
                    pose.mulPose(Axis.XP.rotationDegrees(-22.5F));
                    pose.translate(0,-10.6/16,-7.48/16);
                }
                case 2 -> pose.translate(0,-.05/16,-7.01/16);
                case 3 -> pose.translate(-.06/16,-.10/16,-.20/16);
                case 5 -> pose.translate(0,2.21/16,4.51/16);
                case 6 -> pose.translate(.13/16,-.10/16,-.20/16);
                case 4 -> {
                    pose.translate(0,15.78/16,0);
                    pose.mulPose(Axis.XP.rotationDegrees(90));
                }
                default -> throw new IllegalStateException("Unknown chair part");
            }
            StickerClient.drawMeshDecal(pose,buffers,mesh,decal,light,hit.part());
            pose.popPose();
        }
    }

    private static final class SeatRenderer extends EntityRenderer<FoldingChair.Seat> {
        SeatRenderer(EntityRendererProvider.Context context) { super(context); }

        @Override public ResourceLocation getTextureLocation(FoldingChair.Seat seat) { return ATLAS; }

        @Override public void render(FoldingChair.Seat seat, float yaw, float partialTick, PoseStack stack,
                                     MultiBufferSource buffers, int light) {
            var mc = Minecraft.getInstance();
            var model = mc.getModelManager().getModel(FoldingChair.hasCutout(seat.chair()) ? CUTOUT : OPEN);
            stack.pushPose();
            stack.translate(0, .5, 0);
            stack.mulPose(Axis.YP.rotationDegrees(180 - yaw));
            mc.getItemRenderer().render(seat.chair(), ItemDisplayContext.NONE, false, stack, buffers, light,
                OverlayTexture.NO_OVERLAY, model);
            stack.popPose();
            super.render(seat, yaw, partialTick, stack, buffers, light);
        }
    }
}
