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
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public final class HammerClient {
    public static final ModelResourceLocation CRANK = ModelResourceLocation.standalone(HammerMod.id("item/hammer_crank"));
    private static final long MILLIS = 1_000_000L;
    private static final Map<UUID, Motion> MOTIONS = new HashMap<>();
    private static net.minecraft.client.multiplayer.ClientLevel level;
    private static long shakeAt;
    private static float shake;
    public static Player modelActor;
    private static Matrix4f firstCamera;
    public static boolean drawingGrip;

    private static class Motion {
        long swingAt;
        long struckAt;
        boolean hit;
    }

    public static void install(IEventBus bus) {
        bus.addListener((ModelEvent.RegisterAdditional event) -> event.register(CRANK));
        bus.addListener(HammerShaders::register);
        NeoForge.EVENT_BUS.addListener(HammerClient::attack);
        NeoForge.EVENT_BUS.addListener(HammerClient::tick);
        NeoForge.EVENT_BUS.addListener(HammerClient::hud);
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Pre event) -> {
            if (HammerShaders.inkDrawn) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(HammerClient::camera);
        NeoForge.EVENT_BUS.addListener(HammerShaders::render);
    }

    static void receive(HammerNet.Action action) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        reset(mc);
        long now = System.nanoTime();
        if (action.kind() == HammerNet.READY) {
            var player = mc.level.getPlayerByUUID(action.player());
            if (player != null) steam(player, 9);
            return;
        }
        var motion = MOTIONS.computeIfAbsent(action.player(), id -> new Motion());
        if (action.kind() == HammerNet.SWING) {
            motion.swingAt = now;
            motion.struckAt = 0;
            return;
        }
        motion.struckAt = now;
        motion.hit = action.kind() != HammerNet.MISS;
        if (!motion.hit) return;
        float nearby = (float)Mth.clamp(1 - mc.player.position().distanceTo(action.point()) / 18, 0, 1);
        shakeAt = now;
        shake = action.player().equals(mc.player.getUUID()) ? 1 : nearby * .45f;
        if (action.player().equals(mc.player.getUUID())) HammerShaders.hit(action.point());
        if (action.kind() == HammerNet.GROUND) HammerShaders.wave(action.point());
    }

    private static void reset(Minecraft mc) {
        if (level == mc.level) return;
        level = mc.level;
        MOTIONS.clear();
        HammerShaders.clear();
        shakeAt = 0;
    }

    private static void attack(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (!event.isAttack() || player == null || !player.getMainHandItem().is(HammerMod.HAMMER.get())) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (!player.isUsingItem() && !player.getCooldowns().isOnCooldown(HammerMod.HAMMER.get())) {
            PacketDistributor.sendToServer(new HammerNet.Attack());
        }
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        reset(mc);
        if (mc.level == null) return;
        long now = System.nanoTime();
        if (!MOTIONS.isEmpty()) MOTIONS.values().removeIf(move -> now - Math.max(move.swingAt, move.struckAt) > 1900 * MILLIS);
        for (var player : mc.level.players()) {
            if (player.tickCount % 6 != 0 || !player.getMainHandItem().is(HammerMod.HAMMER.get())) continue;
            if (HammerMod.pressure(player.getMainHandItem()) >= HammerMod.FULL) steam(player, 2);
        }
    }

    private static void steam(Player player, int count) {
        var direction = player.getLookAngle();
        double side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        var mouth = player.getEyePosition().add(direction.scale(.44)).add(-direction.z * .38 * side, -.18, direction.x * .38 * side);
        for (int i = 0; i < count; i++) {
            var random = player.getRandom();
            player.level().addParticle(ParticleTypes.CLOUD, mouth.x + random.nextGaussian() * .10,
                mouth.y + random.nextGaussian() * .08, mouth.z,
                -direction.z * .13 * side + random.nextGaussian() * .028, .02 + random.nextDouble() * .11,
                direction.x * .13 * side + random.nextGaussian() * .028);
        }
    }

    private static boolean charging(Player player) {
        return player != null && player.isUsingItem() && player.getUseItem().is(HammerMod.HAMMER.get());
    }

    public static float crank(Player player, float partial) {
        return charging(player) ? (player.getTicksUsingItem() + partial) * 36 : 0;
    }

    private static float effort(Player player, float partial) {
        return charging(player) ? (float)Math.sin(Math.toRadians(crank(player, partial))) : 0;
    }

    public static float strike(Player player) {
        var motion = MOTIONS.get(player.getUUID());
        if (motion == null) return 0;
        long now = System.nanoTime();
        if (motion.struckAt == 0) {
            float time = Mth.clamp((now - motion.swingAt) / (HammerCombat.WINDUP * 50f * MILLIS), 0, 1);
            if (time < .64f) return -smooth(time / .64f);
            if (time < .72f) return -1f;
            float drive = (time - .72f) / .28f;
            return Mth.lerp(drive * drive * (1.7f - .7f * drive), -1f, 1f);
        }
        long hold = motion.hit ? HammerCombat.HIT_STOP * 50L * MILLIS : 0;
        return 1 - smooth(Mth.clamp((now - motion.struckAt - hold) / (HammerCombat.RECOVERY * 50f * MILLIS), 0, 1));
    }

    private static float smooth(float t) { return t * t * (3 - 2 * t); }

    private static float vibration(Player player, float partial) {
        return HammerMod.pressure(player.getMainHandItem()) >= HammerMod.FULL
            ? (float)Math.sin((player.tickCount + partial) * 2.83) : 0;
    }

    public static boolean hideHands() {
        return HammerShaders.inkDrawn;
    }

    public static void firstPerson(AbstractClientPlayer player, float partial, PoseStack pose) {
        firstCamera = new Matrix4f(pose.last().pose());
        int side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float swing = strike(player), crank = effort(player, partial), vibration = vibration(player, partial);
        float raised = Math.max(-swing, 0);
        float driven = Math.max(swing, 0);

        // Arc around the hands in view space, then apply the regular carry pose.
        float gripX = side * .37f, gripY = -.44f, gripZ = -.88f;
        pose.translate(gripX + side * (.14f * raised - .33f * driven),
            gripY + .31f * raised - .26f * driven, gripZ - .08f * raised - .16f * driven);
        pose.mulPose(Axis.XP.rotationDegrees(58 * raised - 113 * driven + vibration * 1.3f));
        pose.mulPose(Axis.YP.rotationDegrees(side * (19 * raised - 18 * driven)));
        pose.mulPose(Axis.ZP.rotationDegrees(side * (-24 * raised + 19 * driven + crank * 2.5f)));
        pose.translate(-gripX, -gripY, -gripZ);
        pose.translate(-side * .13f, -.065f + vibration * .011f, -.23f);
    }

    private static Vector3f crankGrip(float angle) {
        float radians = angle * Mth.DEG_TO_RAD;
        float arm = 2.65f / 16;
        return new Vector3f(15.1f / 16, 12.5f / 16 + arm * Mth.cos(radians), .5f + arm * Mth.sin(radians));
    }

    public static void firstGrips(Matrix4f model, float angle, boolean left, MultiBufferSource buffers, int light) {
        var mc = Minecraft.getInstance();
        if (firstCamera == null || modelActor != mc.player || mc.player == null
            || !(mc.getEntityRenderDispatcher().getRenderer(mc.player) instanceof PlayerRenderer renderer)) return;
        Matrix4f cameraModel = new Matrix4f(firstCamera).invert().mul(model);
        Vector3f main = cameraModel.transformPosition(new Vector3f(.5f, -1.6f / 16, .50f));
        Vector3f support = cameraModel.transformPosition(charging(mc.player)
            ? crankGrip(angle) : new Vector3f(.5f, 5.5f / 16, .5f));

        drawingGrip = true;
        try {
            firstArm(renderer, mc.player, main, left, buffers, light);
            if (mc.player.getOffhandItem().isEmpty()) firstArm(renderer, mc.player, support, !left, buffers, light);
        } finally {
            drawingGrip = false;
        }
    }

    private static void firstArm(PlayerRenderer renderer, AbstractClientPlayer player, Vector3f grip,
                                 boolean left, MultiBufferSource buffers, int light) {
        float side = left ? -1 : 1;
        var shoulder = new Vector3f(side * .44f, -.79f, -.34f);
        var reach = new Vector3f(grip).sub(shoulder);
        float stretch = Mth.clamp(reach.length() / .50f, .72f, 1.44f);
        var direction = reach.normalize();
        var hand = new PoseStack();
        hand.mulPose(new Matrix4f(firstCamera));
        hand.translate(grip.x, grip.y, grip.z);
        hand.mulPose(new Quaternionf().rotationTo(0, 1, 0, direction.x, direction.y, direction.z));
        hand.scale(.81f, stretch, .81f);
        hand.translate(side * 5f / 16, -10f / 16, 0);
        if (left) renderer.renderLeftHand(hand, buffers, light, player);
        else renderer.renderRightHand(hand, buffers, light, player);
    }

    public static void thirdPerson(Player player, PlayerModel<?> model, float partial) {
        float strike = strike(player), vibration = vibration(player, partial);
        boolean left = player.getMainArm() == HumanoidArm.LEFT;
        var main = left ? model.leftArm : model.rightArm;
        var off = left ? model.rightArm : model.leftArm;
        float side = left ? 1 : -1;
        float lift = charging(player) ? 1 : 0;
        main.xRot = -1.73f + .70f * lift + 1.48f * strike + vibration * .036f;
        main.yRot = side * (.27f + .26f * lift - .29f * strike);
        main.zRot = -side * (.60f - .21f * lift - .10f * strike);
        if (player.getOffhandItem().isEmpty()) {
            var hand = new PoseStack();
            var mainArm = left ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
            model.translateToHand(mainArm, hand);
            hand.mulPose(Axis.XP.rotationDegrees(-90));
            hand.mulPose(Axis.YP.rotationDegrees(180));
            hand.translate(left ? -.0625 : .0625, .125, -.625);
            var mc = Minecraft.getInstance();
            var item = mc.getItemRenderer().getModel(player.getMainHandItem(), player.level(), player, player.getId());
            item.applyTransform(left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, hand, left);
            hand.translate(-.5, -.5, -.5);
            var grip = hand.last().pose().transformPosition(charging(player) ? crankGrip(crank(player, partial))
                : new Vector3f(.5f, 5.5f / 16, .5f));
            var shoulder = new Vector3f(off.x / 16, off.y / 16, off.z / 16);
            var direction = grip.sub(shoulder).normalize();
            var euler = new Quaternionf().rotationTo(0, 1, 0, direction.x, direction.y, direction.z)
                .getEulerAnglesZYX(new Vector3f());
            off.xRot = euler.x;
            off.yRot = euler.y;
            off.zRot = euler.z;
        }
        model.body.yRot = side * strike * .36f;
        model.body.xRot += Math.max(0, strike) * .13f;
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.jacket.copyFrom(model.body);
    }

    private static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.getMainHandItem().is(HammerMod.HAMMER.get())) return;
        ItemStack weapon = mc.player.getMainHandItem();
        int ticks = HammerMod.pressure(weapon) + (charging(mc.player) ? mc.player.getTicksUsingItem() : 0);
        if (ticks <= 0) return;
        var graphics = event.getGuiGraphics();
        int x = graphics.guiWidth() / 2 - 43, y = graphics.guiHeight() - 64;
        boolean full = ticks >= HammerMod.FULL;
        String text = full ? "FULL PRESSURE" : Math.min(100, ticks / 2) + "%";
        graphics.fill(x, y, x + 86, y + 17, 0xde202429);
        graphics.drawCenteredString(mc.font, text, x + 43, y + 3, full ? 0xffffc45e : 0xfff3e4cf);
        graphics.fill(x + 3, y + 14, x + 3 + Math.min(80, ticks * 80 / HammerMod.FULL), y + 16, 0xffdd9446);
    }

    private static void camera(ViewportEvent.ComputeCameraAngles event) {
        float seconds = (System.nanoTime() - shakeAt) / (1000f * MILLIS);
        if (seconds >= .38f) return;
        float force = shake * (1 - seconds / .38f);
        event.setPitch(event.getPitch() + force * (float)Math.sin(seconds * 69) * 3.5f);
        event.setRoll(event.getRoll() + force * (float)Math.cos(seconds * 53) * 2.4f);
    }
}
