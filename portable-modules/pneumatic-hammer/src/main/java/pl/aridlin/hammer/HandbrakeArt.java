package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class HandbrakeArt {
    private static final ModelResourceLocation BASE = model("handbrake_base");
    private static final ModelResourceLocation LEVER = model("handbrake_lever");
    private static final ModelResourceLocation BUTTON = model("handbrake_button");
    private static final Map<Integer, Motion> MOTIONS = new HashMap<>();
    private static net.minecraft.client.multiplayer.ClientLevel level;
    private static boolean useHeld;
    private static long joltAt;
    private static final float PIVOT_Y = .0125f, PIVOT_Z = .25f;

    private record Motion(float from, boolean engaged, long start) {
        float amount(long now) {
            float age = (now - start) / 1_000_000f;
            float t = Mth.clamp((age - (engaged ? 0 : 88)) / (engaged ? 170 : 200), 0, 1);
            float progress = engaged ? 1 - (1-t)*(1-t)*(1-t) : t*t*(3 - 2*t);
            return Mth.lerp(progress, from, engaged ? 1 : 0);
        }

        float button(long now) {
            if (engaged) return 0;
            float age = (now - start) / 1_000_000f;
            return .041f * Mth.clamp(Math.min(age / 48, (275-age)/100), 0, 1);
        }
    }

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(HammerMod.id("item/" + name));
    }

    static void install(IEventBus bus) {
        bus.addListener((ModelEvent.RegisterAdditional e) -> {
            e.register(BASE);
            e.register(LEVER);
            e.register(BUTTON);
            e.register(LINK);
        });
        NeoForge.EVENT_BUS.addListener(HandbrakeArt::input);
        NeoForge.EVENT_BUS.addListener(HandbrakeArt::tick);
        NeoForge.EVENT_BUS.addListener(HandbrakeArt::camera);
    }

    static void receive(HandbrakePackets.State payload) {
        var mc = Minecraft.getInstance();
        sync(mc);
        Entity entity = level == null ? null : level.getEntity(payload.entity());
        if (entity == null) return;
        Handbrake.clientState(entity, payload);
        long now = System.nanoTime();
        Motion previous = MOTIONS.get(entity.getId());
        float from = payload.animate() ? (previous == null ? (payload.engaged() ? 0 : 1) : previous.amount(now))
            : (payload.engaged() ? 1 : 0);
        MOTIONS.put(entity.getId(), new Motion(from, payload.engaged(), payload.animate() ? now : now - 400_000_000L));
        if (payload.engaged() && payload.animate() && mc.player != null
            && (entity == mc.player || entity == mc.player.getVehicle())) joltAt = now;
    }

    public static InteractionHand hand(Player player) {
        for (var hand : InteractionHand.values()) if (Handbrake.held(player, hand)) return hand;
        return null;
    }

    private static void input(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.isSpectator() || !event.isUseItem()) return;
        var hand = hand(player);
        int control;
        if (HandbrakeUpgrade.installed(player.getVehicle()) && player.getVehicle().getFirstPassenger() == player
            && player.getMainHandItem().isEmpty()) control = 2;
        else if (hand != null && !player.isPassenger()) control = hand == InteractionHand.MAIN_HAND ? 0 : 1;
        else return;

        event.setCanceled(true);
        event.setSwingHand(false);
        if (useHeld) return;
        useHeld = true;
        PacketDistributor.sendToServer(new HandbrakePackets.Use(control));
    }

    private static void sync(Minecraft mc) {
        if (mc.level == level) return;
        level = mc.level;
        MOTIONS.clear();
        useHeld = false;
        joltAt = 0;
    }

    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        sync(mc);
        if (!mc.options.keyUse.isDown()) useHeld = false;
        if (level == null) return;
        long now = System.nanoTime();
        MOTIONS.entrySet().removeIf(entry -> level.getEntity(entry.getKey()) == null
            || (!entry.getValue().engaged && now - entry.getValue().start > 350_000_000L));
    }

    private static void camera(ViewportEvent.ComputeCameraAngles event) {
        double elapsed = (System.nanoTime()-joltAt)/1_000_000.0;
        if (elapsed < 0 || elapsed > 155) return;
        double falloff = Math.pow(1 - elapsed/155,2);
        event.setPitch(event.getPitch() + (float)(1.1*falloff*Math.cos(elapsed*.052)));
        event.setRoll(event.getRoll() + (float)(.32*falloff*Math.sin(elapsed*.06)));
    }

    public static boolean firstPerson(AbstractClientPlayer player, PoseStack pose, MultiBufferSource buffers, int light) {
        var which = hand(player);
        if (which == null || player.isPassenger()) return false;
        var mc = Minecraft.getInstance();
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return false;
        boolean left = which == InteractionHand.MAIN_HAND ? player.getMainArm() == HumanoidArm.LEFT
            : player.getMainArm() != HumanoidArm.LEFT;
        var camera = new Matrix4f(pose.last().pose());
        long now = System.nanoTime();
        Motion motion = MOTIONS.get(player.getId());

        pose.pushPose();
        pose.translate(left ? -.13 : .13, -.26, -.85);
        pose.mulPose(Axis.YP.rotationDegrees(left ? -31 : 31));
        pose.mulPose(Axis.XP.rotationDegrees(-9));
        pose.scale(.73f,.73f,.73f);
        var relative = new Matrix4f(camera).invert().mul(pose.last().pose());
        float supportSide = left ? 1 : -1;
        var holding = relative.transformPosition(new Vector3f(-supportSide * .12f,-.063f,.14f));
        var pulling = grip(relative, motion, now, supportSide * .083f);
        draw(player.getItemInHand(which), pose, buffers, light, motion, now);
        pose.popPose();

        HammerClient.drawingGrip = true;
        try {
            HammerClient.firstArm(renderer, player, holding, left, buffers, light, camera);
            HammerClient.firstArm(renderer, player, pulling, !left, buffers, light, camera);
        } finally {
            HammerClient.drawingGrip = false;
        }
        return true;
    }

    public static void thirdItem(Entity actor, ItemStack item, ItemDisplayContext context, boolean left,
                                 PoseStack pose, MultiBufferSource buffers, int light) {
        var renderer = Minecraft.getInstance().getItemRenderer();
        pose.pushPose();
        renderer.getModel(item, actor.level(), actor instanceof Player player ? player : null, actor.getId())
            .applyTransform(context, pose, left);
        draw(item, pose, buffers, light, MOTIONS.get(actor.getId()), System.nanoTime());
        pose.popPose();
    }

    public static void thirdPerson(Player player, PlayerModel<?> model, InteractionHand which) {
        boolean left = which == InteractionHand.MAIN_HAND ? player.getMainArm() == HumanoidArm.LEFT
            : player.getMainArm() != HumanoidArm.LEFT;
        var holder = left ? model.leftArm : model.rightArm;
        holder.xRot = -1.24f;
        holder.yRot = left ? .26f : -.26f;
        holder.zRot = left ? -.06f : .06f;
        var handPose = new PoseStack();
        model.translateToHand(left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, handPose);
        handPose.mulPose(Axis.XP.rotationDegrees(-90));
        handPose.mulPose(Axis.YP.rotationDegrees(180));
        handPose.translate(left ? -.0625 : .0625,.125,-.625);
        var item = player.getItemInHand(which);
        var context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        Minecraft.getInstance().getItemRenderer().getModel(item,player.level(),player,player.getId()).applyTransform(context,handPose,left);
        var support = left ? model.rightArm : model.leftArm;
        var point = grip(handPose.last().pose(), MOTIONS.get(player.getId()), System.nanoTime(), left ? .083f : -.083f);
        var dir = point.sub(support.x/16,support.y/16,support.z/16);
        if (dir.lengthSquared() > .001f) {
            dir.normalize();
            var angles = new Quaternionf().rotationTo(0,1,0,dir.x,dir.y,dir.z).getEulerAnglesZYX(new Vector3f());
            support.xRot = angles.x;
            support.yRot = angles.y;
            support.zRot = angles.z;
        }
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
    }

    private static Vector3f grip(Matrix4f pose, Motion motion, long now, float side) {
        float press = motion == null ? 0 : motion.button(now);
        return leverPose(new Matrix4f(pose), motion, now).transformPosition(new Vector3f(side,.063f,-.30f - press));
    }

    private static Matrix4f leverPose(Matrix4f pose, Motion motion, long now) {
        float amount = motion == null ? 0 : motion.amount(now);
        return pose.translate(0,PIVOT_Y,PIVOT_Z).rotateX(amount * 58 * Mth.DEG_TO_RAD).translate(0,-PIVOT_Y,-PIVOT_Z);
    }

    private static void draw(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, Motion motion, long now) {
        part(BASE, stack, pose, buffers, light);
        pose.pushPose();
        float amount = motion == null ? 0 : motion.amount(now);
        // The exposed clevis slides back as the pawl rotates.
        pose.translate(0,0,amount*.07);
        part(LINK, stack, pose, buffers, light);
        pose.popPose();

        pose.pushPose();
        pose.translate(0,PIVOT_Y,PIVOT_Z);
        pose.mulPose(Axis.XP.rotationDegrees(amount * 58));
        pose.translate(0,-PIVOT_Y,-PIVOT_Z);
        part(LEVER, stack, pose, buffers, light);
        if (motion != null) pose.translate(0,0,motion.button(now));
        part(BUTTON, stack, pose, buffers, light);
        pose.popPose();
    }

    private static final ModelResourceLocation LINK = model("handbrake_link");

    private static void part(ModelResourceLocation model, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
        var mc = Minecraft.getInstance();
        mc.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, pose, buffers, light,
            OverlayTexture.NO_OVERLAY, mc.getModelManager().getModel(model));
    }

    public static void mounted(Entity entity, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!HandbrakeUpgrade.installed(entity)) return;
        pose.pushPose();
        pose.translate(.171,.232,-.19);
        pose.scale(.56f,.56f,.56f);
        draw(HammerMod.HANDBRAKE.get().getDefaultInstance(), pose, buffers, light,
            MOTIONS.get(entity.getId()), System.nanoTime());
        pose.popPose();
    }
}
