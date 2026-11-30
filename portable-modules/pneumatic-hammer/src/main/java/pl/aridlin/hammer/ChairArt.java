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
        int direction = motion.combo() == 1 ? -1 : 1;
        Pose cocked = motion.combo() == 2 ? new Pose(3, -95, -7, .24F, .06F)
            : new Pose(direction * -55, -29, direction * -35, .02F, .06F);
        Pose hit = motion.combo() == 2 ? new Pose(0, 62, 0, -.12F, -.24F)
            : new Pose(direction * 55, 22, direction * 38, .03F, -.20F);
        Pose follow = motion.combo() == 2 ? new Pose(0, 47, 3, -.14F, -.08F)
            : new Pose(direction * 61, 5, direction * 34, -.01F, -.07F);
        if (ticks < 3.2F) return motion.from().toward(cocked, ticks / 3.2F);
        if (ticks < 5.3F) return cocked.toward(hit, (ticks - 3.2F) / 2.1F);
        if (ticks < 9F) return hit.toward(follow, (ticks - 5.3F) / 3.7F);
        // Keep some follow-through at the next attack so its windup starts from the current pose.
        return follow.toward(Pose.REST, (ticks - 9F) / 15F);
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
        stack.translate(side * .24 + motion.yaw() * .004, -.40 + motion.lift(), -1.02 + motion.depth());
        stack.mulPose(Axis.YP.rotationDegrees(side * 20 + motion.yaw()));
        stack.mulPose(Axis.XP.rotationDegrees(-24 + motion.pitch()));
        stack.mulPose(Axis.ZP.rotationDegrees(side * -19 + motion.roll()));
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
        if (!FoldingChair.isChair(player.getMainHandItem())) return false;
        Pose motion = pose(player);
        boolean left = player.getMainArm() == HumanoidArm.LEFT;
        float side = left ? -1 : 1;
        var primary = left ? model.leftArm : model.rightArm;
        var support = left ? model.rightArm : model.leftArm;
        float twist = motion.yaw() * Mth.DEG_TO_RAD;
        model.body.yRot += twist * .28F;
        primary.xRot = -1.28F + motion.pitch() * Mth.DEG_TO_RAD * .9F;
        primary.yRot = side * -.23F + twist * .76F;
        primary.zRot = side * .17F + motion.roll() * Mth.DEG_TO_RAD * .37F;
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
                float shift = Mth.clamp(reach.length() - .56F, 0, .14F) * 16;
                support.z += direction.z * shift;
            }
        }
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.jacket.copyFrom(model.body);
        return true;
    }

    private record Motion(long start, int combo, Pose from) {}

    private record Pose(float yaw, float pitch, float roll, float lift, float depth) {
        private static final Pose REST = new Pose(0, 0, 0, 0, 0);

        Pose toward(Pose other, float fraction) {
            float t = Mth.clamp(fraction, 0, 1);
            t = t * t * (3 - 2 * t);
            return new Pose(Mth.lerp(t, yaw, other.yaw), Mth.lerp(t, pitch, other.pitch),
                Mth.lerp(t, roll, other.roll), Mth.lerp(t, lift, other.lift), Mth.lerp(t, depth, other.depth));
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
