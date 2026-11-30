package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class RivetArt {
    private static final RenderType METAL = RenderType.debugQuads();
    private static final Map<Integer, Riveter.State> PINS = new HashMap<>();
    private static final Map<Integer, List<RivetDrive.Mark>> MARKS = new HashMap<>();
    private static final Map<UUID, Motion> MOTIONS = new HashMap<>();
    private static final long RELOAD_NS = Riveter.RELOAD * 50_000_000L;
    private static final long STROKE_NS = 90_000_000L;
    // Model coordinates relative to the baked item center at (8, 8, 8).
    private static final float TRIGGER_X = .34f, TRIGGER_Y = .05f;
    private static final float BARREL_X = -.126f, BARREL_Y = .025f;
    private static ClientLevel level;
    private static Matrix4f firstCamera;
    private static boolean triggerDown;
    private static int lastTriggerRefresh;
    public static LivingEntity actor;

    private record Motion(long start, boolean reload) {}

    private RivetArt() {}

    static void pins(HammerNet.Rivets payload) {
        sync();
        Riveter.State state = Riveter.State.fromTag(payload.pins());
        if (state == null) PINS.remove(payload.entity());
        else PINS.put(payload.entity(),state);
    }

    static void marks(HammerNet.DrivenRivets payload) {
        sync();
        var marks = RivetDrive.decode(payload.marks().getList("Marks",10));
        if (marks.isEmpty()) MARKS.remove(payload.entity());
        else MARKS.put(payload.entity(),marks);
    }

    static void action(HammerNet.Action action, long now) {
        sync();
        if (level == null) return;
        boolean reload = action.kind() == HammerNet.RIVET_RELOAD;
        MOTIONS.put(action.player(), new Motion(now,reload));
        if (action.kind() != HammerNet.RIVET_PLANT && action.kind() != HammerNet.RIVET_FINISH) return;
        var player = Minecraft.getInstance().player;
        boolean finish = action.kind() == HammerNet.RIVET_FINISH;
        if (player != null && (action.player().equals(player.getUUID()) || action.entity()==player.getId())) {
            if (finish) HammerShaders.rivetFinish(action.point(),now);
            else HammerShaders.rivet(action.point(),now);
        }
        Vec3 point = action.point();
        for (int i=0;i<(finish ? 14 : 3);i++) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK,point.x,point.y,point.z,
                (level.random.nextDouble()-.5)*.18,.03+level.random.nextDouble()*.13,(level.random.nextDouble()-.5)*.18);
        }
    }

    private static void sync() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == level) return;
        level = current;
        PINS.clear();
        MARKS.clear();
        MOTIONS.clear();
        actor = null;
        firstCamera = null;
        triggerDown = false;
    }

    static void tick(ClientTickEvent.Post event) {
        sync();
        if (level == null) return;
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        boolean active = player != null && mc.screen == null && !mc.isPaused() && player.isAlive()
            && !player.isSpectator() && !player.isUsingItem() && Riveter.isHeld(player.getMainHandItem())
            && mc.options.keyAttack.isDown();
        if (active && (!triggerDown || player.tickCount - lastTriggerRefresh >= 8)) sendTrigger(mc,true);
        if (!active && triggerDown) sendTrigger(mc,false);
        long now = System.nanoTime();
        MOTIONS.values().removeIf(motion -> now - motion.start() > RELOAD_NS);
        PINS.values().removeIf(state -> state.expires() + 20 < level.getGameTime());
        MARKS.keySet().removeIf(id -> level.getEntity(id) == null);
    }

    static void startTrigger(Minecraft mc) {
        sync();
        if (!triggerDown) sendTrigger(mc,true);
    }

    private static void sendTrigger(Minecraft mc, boolean down) {
        triggerDown = down;
        if (mc.player == null || mc.getConnection() == null) return;
        lastTriggerRefresh = mc.player.tickCount;
        PacketDistributor.sendToServer(new HammerNet.RivetTrigger(down));
    }

    public static void animate(ItemDisplayContext context, PoseStack poses) {
        if (actor == null || !hand(context)) return;
        applyMotion(poses,MOTIONS.get(actor.getUUID()));
    }

    private static void applyMotion(PoseStack poses, Motion motion) {
        if (motion == null) return;
        double age = System.nanoTime() - motion.start();
        if (motion.reload()) {
            float fraction = Mth.clamp((float)(age / RELOAD_NS),0,1);
            float smooth = fraction * fraction * (3 - 2 * fraction);
            // Pivot around the open grip so the barrel rolls over the trigger finger.
            poses.translate(TRIGGER_X,TRIGGER_Y,0);
            poses.mulPose(Axis.ZP.rotationDegrees(-360 * smooth));
            poses.translate(-TRIGGER_X,-TRIGGER_Y,0);
        } else {
            float fraction = (float)(age / STROKE_NS);
            if (fraction < 1) {
                // The piston reacts along the barrel (+X toward the grip), then rebounds as the hands damp it.
                double travel = .023 * Math.exp(-5.5 * fraction) * Math.sin(fraction * Math.PI * 3);
                double vibration = .0018 * Math.sin(fraction * Math.PI * 6) * (1 - fraction);
                poses.translate(travel, vibration, 0);
                poses.mulPose(Axis.ZP.rotationDegrees((float)(travel * 18)));
            }
        }
    }

    public static void captureCamera(PoseStack camera) {
        firstCamera = new Matrix4f(camera.last().pose());
    }

    private static float insertion(Motion motion) {
        if (motion == null || !motion.reload()) return 0;
        float t = (System.nanoTime()-motion.start())/(float)RELOAD_NS;
        return Mth.clamp(1-Math.abs(t-.53f)*6,0,1);
    }

    public static void muzzleFastener(net.minecraft.world.item.ItemStack stack, ItemDisplayContext context,
                                      PoseStack pose, MultiBufferSource buffers) {
        if (!Riveter.loaded(stack)) return;
        Motion motion = actor == null || !hand(context) ? null : MOTIONS.get(actor.getUUID());
        float t = motion == null || !motion.reload() ? 1 : (System.nanoTime()-motion.start())/(float)RELOAD_NS;
        if (t < .30f) return;
        float inset = Mth.clamp((.53f-t)/.23f,0,1);
        Vec3 end = new Vec3(-.483-inset*.16,.0406,-inset*.06);
        Vec3 head = end.add(-.075,0,0);
        metal(buffers.getBuffer(METAL),pose.last(),end,head,new Vec3(-1,0,0),.024,0xffa0a5aa,0xffc1c2c7);
    }

    public static void firstGrips(PoseStack item, boolean left, MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || actor != player || firstCamera == null || !Riveter.isHeld(player.getMainHandItem())
            || player.getMainArm() != (left ? HumanoidArm.LEFT : HumanoidArm.RIGHT)
            || !(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return;
        Matrix4f relative = new Matrix4f(firstCamera).invert().mul(item.last().pose());
        var trigger = relative.transformPosition(new Vector3f(TRIGGER_X,TRIGGER_Y,0));
        var barrel = relative.transformPosition(new Vector3f(BARREL_X,BARREL_Y,0));
        Motion motion = MOTIONS.get(player.getUUID());
        float release = supportRelease(motion);
        barrel.lerp(new Vector3f(left ? .36f : -.36f,-.56f,-.52f),release);
        barrel.lerp(relative.transformPosition(new Vector3f(-.56f,.035f,.025f)),insertion(motion));
        HammerClient.drawingGrip = true;
        try {
            HammerClient.firstArm(renderer,player,trigger,left,buffers,light,firstCamera);
            if (player.getOffhandItem().isEmpty()) {
                HammerClient.firstArm(renderer,player,barrel,!left,buffers,light,firstCamera);
            }
        } finally {
            HammerClient.drawingGrip = false;
        }
    }

    public static void thirdGrips(Player player, PlayerModel<?> model) {
        boolean left = player.getMainArm() == HumanoidArm.LEFT;
        var triggerArm = left ? model.leftArm : model.rightArm;
        triggerArm.xRot = -1.42f;
        triggerArm.yRot = left ? .31f : -.31f;
        triggerArm.zRot = left ? .06f : -.06f;
        if (player.getOffhandItem().isEmpty()) {
            var item = new PoseStack();
            model.translateToHand(player.getMainArm(),item);
            item.mulPose(Axis.XP.rotationDegrees(-90));
            item.mulPose(Axis.YP.rotationDegrees(180));
            item.translate(left ? -.0625 : .0625,.125,-.625);
            var stack = player.getMainHandItem();
            var baked = Minecraft.getInstance().getItemRenderer().getModel(stack,player.level(),player,player.getId());
            baked.applyTransform(left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,item,left);
            Motion motion = MOTIONS.get(player.getUUID());
            applyMotion(item,motion);
            var support = left ? model.rightArm : model.leftArm;
            var point = item.last().pose().transformPosition(new Vector3f(.09f,BARREL_Y,0));
            var shoulder = new Vector3f(support.x/16,support.y/16,support.z/16);
            point.lerp(new Vector3f(shoulder.x,shoulder.y+.45f,shoulder.z-.19f),supportRelease(motion));
            point.lerp(item.last().pose().transformPosition(new Vector3f(-.51f,.04f,0)),insertion(motion));
            var reach = point.sub(shoulder);
            if (reach.lengthSquared() > .0001f) {
                var direction = new Vector3f(reach).normalize();
                var euler = new Quaternionf().rotationTo(0,1,0,direction.x,direction.y,direction.z).getEulerAnglesZYX(new Vector3f());
                support.xRot = euler.x;
                support.yRot = euler.y;
                support.zRot = euler.z;
                float offset = Mth.clamp(reach.length()-.57f,0,.19f)*16;
                support.z = direction.z*offset;
            }
        }
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
    }

    private static float supportRelease(Motion motion) {
        if (motion == null || !motion.reload()) return 0;
        float time = Mth.clamp((System.nanoTime()-motion.start())/(float)RELOAD_NS,0,1);
        return Mth.clamp(Mth.sin(time*Mth.PI)*1.5f,0,1);
    }

    private static boolean hand(ItemDisplayContext context) {
        return context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
            || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
    }

    public static boolean hanging(LivingEntity entity) {
        var state = PINS.get(entity.getId());
        return state != null && (state.death() >= 0 || entity.isDeadOrDying());
    }

    public static float hangingYaw(LivingEntity entity) {
        return PINS.get(entity.getId()).yaw();
    }

    public static void rotateBody(LivingEntity entity, PoseStack poses, float partial) {
        var data = PINS.get(entity.getId());
        if (data == null || !hanging(entity) || data.pins().size() > 1) return;
        Riveter.Pin pin = data.pins().getFirst();
        Vec3 pivot = pin.head().subtract(entity.position());
        var normal = pin.face().getNormal();
        var axis = Axis.of(new Vector3f(normal.getX(),normal.getY(),normal.getZ()));
        poses.translate(pivot.x,pivot.y,pivot.z);
        poses.mulPose(axis.rotation(swing(data,entity,partial)));
        poses.translate(-pivot.x,-pivot.y,-pivot.z);
    }

    // Integrate a damped pendulum about the wall fastener. A second fastener fixes the torso.
    private static float swing(Riveter.State data, LivingEntity entity, float partial) {
        Vec3 normal = Vec3.atLowerCornerOf(data.pins().getFirst().face().getNormal());
        Vec3 pivot = data.pins().getFirst().head();
        Vec3 center = data.foot().add(0,entity.getBbHeight() * .53,0);
        Vec3 arm = center.subtract(pivot);
        Vec3 inPlane = arm.subtract(normal.scale(arm.dot(normal)));
        double length = Math.max(.35,inPlane.length());
        double x = normal.cross(new Vec3(0,1,0)).dot(inPlane), y = inPlane.y;
        double angle = 0, speed = data.spin();
        double time = Math.min(3.0,Math.max(0,(corpseAge(data,entity) + partial) / 20));
        while (time > 1e-5) {
            double dt = Math.min(.02,time);
            double torque = 9.81 * (x * Math.cos(angle) + y * Math.sin(angle)) / (length * length);
            speed += (torque - 3.3 * speed) * dt;
            angle = Mth.clamp(angle + speed * dt,-.90,.90);
            time -= dt;
        }
        return (float)angle;
    }

    public static void sag(LivingEntity entity, HumanoidModel<?> model) {
        if (!hanging(entity)) return;
        var state = PINS.get(entity.getId());
        float age = Mth.clamp(corpseAge(state,entity) / 20f,0,3);
        float motion = (float)(Math.sin(age * 11) * Math.exp(-age * 3));
        model.head.xRot = .47f + motion * .29f;
        model.head.zRot = .16f + motion * .19f;
        model.hat.copyFrom(model.head);
        model.leftArm.xRot = -.16f - motion * .58f;
        model.rightArm.xRot = -.23f + motion * .43f;
        model.leftArm.zRot = -.22f + motion * .28f;
        model.rightArm.zRot = .16f + motion * .16f;
        model.leftLeg.xRot = .16f + motion * .28f;
        model.rightLeg.xRot = .34f - motion * .23f;
    }

    private static long corpseAge(Riveter.State state, LivingEntity entity) {
        return state.death() < 0 ? entity.deathTime : entity.level().getGameTime() - state.death();
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || (PINS.isEmpty() && MARKS.isEmpty()) || level == null) return;
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-camera.x,-camera.y,-camera.z);
        for (var entry : PINS.entrySet()) {
            if (!(level.getEntity(entry.getKey()) instanceof LivingEntity mob) || mob.isRemoved()
                || mob.distanceToSqr(camera) > 48 * 48) continue;
            var out = buffers.getBuffer(METAL);
            for (Riveter.Pin pin : entry.getValue().pins()) drawRivet(out,pose.last(),pin);
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var entry : MARKS.entrySet()) {
            if (!(level.getEntity(entry.getKey()) instanceof LivingEntity mob) || !mob.isAlive()
                || mob.distanceToSqr(camera)>48*48) continue;
            var out = buffers.getBuffer(METAL);
            float yaw = Mth.rotLerp(partial,mob.yBodyRotO,mob.yBodyRot);
            Vec3 root = mob.getPosition(partial);
            for (RivetDrive.Mark mark : entry.getValue()) {
                Vec3 normal = mark.worldNormal(yaw);
                Vec3 base = mark.worldPoint(root,yaw);
                Vec3 side = new Vec3(-normal.z,0,normal.x);
                for (int i=0;i<Math.min(4,mark.count());i++) {
                    Vec3 spot = base.add(side.scale((i%2)*.075)).add(0,(i/2)*.075,0);
                    double length = mark.embedded() ? .008 : .035 + .14*(RivetDrive.FULL_DEPTH-mark.depth())/29;
                    metal(out,pose.last(),spot,spot.add(normal.scale(length)),normal,.026,0xff7d8389,0xffaeb6c0);
                }
            }
        }
        buffers.endBatch(METAL);
        pose.popPose();
    }

    private static void metal(VertexConsumer out, PoseStack.Pose pose, Vec3 base, Vec3 head, Vec3 normal,
                              double radius, int shaft, int face) {
        Vec3 up = new Vec3(0,1,0);
        Vec3 right = up.cross(normal);
        round(out,pose,base,head,radius*.48,right,up,shaft);
        Vec3 edge = head.add(normal.scale(.014));
        round(out,pose,head,edge,radius,right,up,shaft);
        for (int i=0;i<8;i++) {
            vertex(out,pose,edge,face);
            vertex(out,pose,around(edge,right,up,radius,i),face);
            vertex(out,pose,around(edge,right,up,radius,i+1),face);
            vertex(out,pose,edge,face);
        }
    }

    private static void drawRivet(VertexConsumer out, PoseStack.Pose pose, Riveter.Pin pin) {
        Vec3 normal = Vec3.atLowerCornerOf(pin.face().getNormal());
        Vec3 up = new Vec3(0,1,0);
        Vec3 right = up.cross(normal);
        Vec3 tip = pin.head().add(normal.scale(.024));
        var exposure = pin.block().relative(pin.face());
        int light = Math.max(level.getBrightness(LightLayer.BLOCK,exposure),
            level.getBrightness(LightLayer.SKY,exposure) - level.getSkyDarken());
        float brightness = .46f + .54f * light / 15f;
        int shaft = shade(0x73767b,brightness), edge = shade(0x7f8791,brightness);
        int face = shade(0xb9bec4,brightness), rimColor = shade(0x96a3ad,brightness);
        round(out,pose,pin.wallPoint(),tip,.027,right,up,shaft);
        round(out,pose,tip,tip.add(normal.scale(.034)),.075,right,up,edge);
        Vec3 rim = tip.add(normal.scale(.035));
        for (int i=0;i<8;i++) {
            vertex(out,pose,rim,face);
            vertex(out,pose,around(rim,right,up,.075,i),rimColor);
            vertex(out,pose,around(rim,right,up,.075,i+1),rimColor);
            vertex(out,pose,rim,face);
        }
    }

    private static int shade(int rgb, float brightness) {
        int r = Math.round((rgb >> 16 & 255) * brightness);
        int g = Math.round((rgb >> 8 & 255) * brightness);
        int b = Math.round((rgb & 255) * brightness);
        return 0xff000000 | r << 16 | g << 8 | b;
    }

    private static void round(VertexConsumer out, PoseStack.Pose pose, Vec3 start, Vec3 end, double radius, Vec3 right, Vec3 up, int color) {
        for (int i=0;i<8;i++) {
            vertex(out,pose,around(start,right,up,radius,i),color);
            vertex(out,pose,around(start,right,up,radius,i+1),color);
            vertex(out,pose,around(end,right,up,radius,i+1),color);
            vertex(out,pose,around(end,right,up,radius,i),color);
        }
    }

    private static Vec3 around(Vec3 center, Vec3 right, Vec3 up, double radius, int i) {
        double angle = i * Math.PI / 4;
        return center.add(right.scale(radius * Math.cos(angle))).add(up.scale(radius * Math.sin(angle)));
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 point, int rgba) {
        out.addVertex(pose,(float)point.x,(float)point.y,(float)point.z).setColor(rgba);
    }
}
