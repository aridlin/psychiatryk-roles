package pl.aridlin.bass;

import com.mojang.math.Axis;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

final class BassClient {
    private static final int MAX_MOTORS = 6;
    static final int WAVE_TICKS = BassBlast.TRAVEL_TICKS;
    private static final DustParticleOptions RIPPLE = new DustParticleOptions(new Vector3f(.18f, .84f, .74f), .53f);
    private static final DustParticleOptions SIGNAL = new DustParticleOptions(new Vector3f(.40f, .96f, .76f), .7f);
    private static final ArrayList<Wave> WAVES = new ArrayList<>();
    private static final ArrayList<Snip> SNIPS = new ArrayList<>();
    private static final Map<BlockPos, GrinderEffects.Motor> MOTORS = new HashMap<>();
    private static final ClassValue<ScooterPose> SCOOTER_POSES = new ClassValue<>() {
        @Override protected ScooterPose computeValue(Class<?> type) {
            return new ScooterPose(method(type,"lean"),method(type,"suspension"),method(type,"stepOffset"));
        }
    };
    private static ClientLevel level;
    private static long recoilAt;
    private static float recoil;

    record Wave(BassNet.Shot shot,long tick,net.minecraft.world.phys.AABB bounds) {}
    private record Snip(BassNet.Motion motion,long tick) {}

    static void register(IEventBus bus) {
        bus.addListener((RegisterParticleProvidersEvent event) -> event.registerSpriteSet(BassMod.DROPLET.get(),GrinderEffects.Factory::new));
        bus.addListener(BassRefraction::register);
        NeoForge.EVENT_BUS.addListener(BassClient::tick);
        NeoForge.EVENT_BUS.addListener(BassClient::render);
        NeoForge.EVENT_BUS.addListener(BassClient::feedback);
    }

    private static void play(Minecraft mc, net.minecraft.sounds.SoundEvent event, Vec3 at,float volume,float pitch) {
        mc.getSoundManager().play(new SimpleSoundInstance(event, SoundSource.BLOCKS, volume, pitch,
            RandomSource.create(), at.x, at.y, at.z));
    }

    static void motion(BassNet.Motion motion) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        syncLevel(mc);
        if (motion.kind() == BassNet.Motion.ARM) {
            BassArt.arm(motion.actor(),motion.ticks());
            play(mc,SoundEvents.NOTE_BLOCK_BASEDRUM.value(),motion.origin(),.26f,.55f);
        } else if (motion.kind() == BassNet.Motion.SNIP) {
            BassArt.snip(motion.actor());
            if (SNIPS.size() >= 16) SNIPS.removeFirst();
            SNIPS.add(new Snip(motion,mc.level.getGameTime()));
        }
    }

    static void shot(BassNet.Shot shot) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        syncLevel(mc);
        if (WAVES.size() >= 16) WAVES.removeFirst();
        var endpoint = shot.origin().add(shot.direction().scale(shot.reach()));
        WAVES.add(new Wave(shot,mc.level.getGameTime(),
            new net.minecraft.world.phys.AABB(shot.origin(),endpoint).inflate(2.55)));
        if (shot.scooter() >= 0 && shot.audio()) BassArt.fired(shot.scooter());
        if (shot.audio()) {
            if (mc.player != null) {
                float distance = (float)mc.player.position().distanceTo(shot.origin());
                if (distance < 8) {
                    recoil = .78f * (1 - distance / 8);
                    recoilAt = System.nanoTime();
                }
            }
            mc.getSoundManager().play(new BoostedSound(shot));
            play(mc,SoundEvents.NOTE_BLOCK_BASS.value(),shot.origin(),.28f,.58f);
        }
        if (shot.scooter() >= 0) return;
        Vec3 at=shot.origin().add(shot.direction().scale(.21));
        Vec3 d=shot.direction();
        for (int i=0; i<9; i++) {
            level.addParticle(ParticleTypes.POOF,at.x,at.y,at.z,
                d.x*.20+(level.random.nextDouble()-.5)*.15,(level.random.nextDouble()-.43)*.09,
                d.z*.20+(level.random.nextDouble()-.5)*.15);
        }
    }

    static void tickMechanism(Level world,BlockPos pos,BlockState state,BoomboxEntity cabinet) {
        Minecraft mc = Minecraft.getInstance();
        syncLevel(mc);
        if (mc.player == null || world != level) return;
        var motor = MOTORS.get(pos);
        boolean grinding = cabinet.hasVisual(BoomboxEntity.ACTIVE);
        boolean echo = cabinet.hasVisual(BoomboxEntity.ECHO);
        if ((grinding || echo) && mc.player.distanceToSqr(Vec3.atCenterOf(pos)) < 196
            && (motor == null || motor.isStopped()) && canHear(mc,pos)) {
            motor = new GrinderEffects.Motor(cabinet);
            MOTORS.put(pos.immutable(),motor);
            mc.getSoundManager().play(motor);
        }
        long now = world.getGameTime();
        if (grinding && cabinet.clientCaught >= 0) {
            BassArt.grind(cabinet.clientCaught, cabinet.clientCaughtAt, cabinet.clientCaughtDuration, now);
        }
        var facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        if (cabinet.clientFireAt > now && cabinet.clientFireAt - now <= BoomboxEntity.WINDUP) {
            Vec3 p=Vec3.atBottomCenterOf(pos).add(facing.getStepX()*.48,.39,facing.getStepZ()*.48);
            world.addParticle(SIGNAL,p.x,p.y,p.z,0,.015,0);
        }
    }

    private static boolean canHear(Minecraft mc,BlockPos candidate) {
        if (MOTORS.size() < MAX_MOTORS) return true;
        BlockPos swap = null;
        double furthest = mc.player.distanceToSqr(Vec3.atCenterOf(candidate)) + 2;
        for (BlockPos current : MOTORS.keySet()) {
            double distance = mc.player.distanceToSqr(Vec3.atCenterOf(current));
            if (distance > furthest) {
                swap = current;
                furthest = distance;
            }
        }
        if (swap == null) return false;
        mc.getSoundManager().stop(MOTORS.remove(swap));
        return true;
    }

    static float motorMix() {
        return 1f / (float)Math.sqrt(Math.max(1,MOTORS.size()));
    }

    private static void syncLevel(Minecraft mc) {
        if (level != mc.level) {
            for (var sound : MOTORS.values()) mc.getSoundManager().stop(sound);
            MOTORS.clear();
            level = mc.level;
            WAVES.clear();
            SNIPS.clear();
            BassArt.clear();
            recoilAt = 0;
        }
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        syncLevel(mc);
        if (level == null || mc.isPaused()) return;
        BassArt.expire();
        MOTORS.values().removeIf(GrinderEffects.Motor::isStopped);
        long now = level.getGameTime();
        WAVES.removeIf(wave -> now - wave.tick() > WAVE_TICKS);
        SNIPS.removeIf(snip -> now - snip.tick() > 8);
        for (Wave wave : WAVES) plume(wave,now);
        for (Snip snip : SNIPS) trail(snip,now,mc);
    }

    private static void plume(Wave wave,long now) {
        var shot = wave.shot();
        if (shot.scooter() >= 0) return;
        double t = (now - wave.tick()) / (double)WAVE_TICKS;
        if (t < .07 || t > .81 || (now-wave.tick())%2 != 0) return;
        double progress = BassBlast.progress(t);
        Vec3 forward = shot.direction();
        Vec3 center = shot.origin().add(forward.scale(.24 + shot.reach() * progress));
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        double radius = BassBlast.radius(progress,shot.width());
        for (int i=0; i<10; i++) {
            double angle = i * Math.PI * 2 / 10 + t*.41;
            Vec3 position = center.add(right.scale(radius * Math.cos(angle))).add(0, radius * .74 * Math.sin(angle), 0);
            level.addParticle(RIPPLE, position.x, position.y, position.z, forward.x*.012, .006, forward.z*.012);
        }
    }

    private static void trail(Snip snip,long now,Minecraft mc) {
        int age = (int)(now - snip.tick());
        var data = snip.motion();
        if (age == 3) play(mc,SoundEvents.SHEEP_SHEAR,data.end(),.47f,1.34f);
        Vec3 separation = data.end().subtract(data.origin());
        if (age < 3 || separation.lengthSqr() < .1) return;
        double pct = (age - 3) / 5.0;
        Vec3 forward = separation.normalize();
        Vec3 cross = new Vec3(-forward.z,0,forward.x).normalize();
        Vec3 blades = data.end().subtract(forward.scale(.77)).add(cross.scale(.21)).add(0,-.28,0);
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        for (int point=0;point<4;point++) {
            double p = Mth.clamp(pct - point*.04,0,1);
            Vec3 at = data.origin().lerp(blades,p).add(cross.scale(Math.sin(age*1.65 - point*.9)*.12*(1-p)))
                .add(0,.09*Math.cos(point*.9)*Math.sin(Math.PI*p),0);
            if (at.distanceToSqr(eye) > .92) level.addParticle(RIPPLE,at.x,at.y,at.z,0,.002,0);
        }
    }

    private static void feedback(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        if (recoilAt == 0) return;
        double age=(System.nanoTime()-recoilAt)/1_000_000.0;
        if (age > 235) return;
        double falloff=Math.pow(1 - age/235,2);
        event.setPitch(event.getPitch() - (float)(recoil*falloff*Math.cos(age*.036)));
        event.setRoll(event.getRoll() + (float)(recoil*.38*falloff*Math.sin(age*.082)));
    }

    private static void render(RenderLevelStageEvent event) {
        BassRefraction.render(event,WAVES);
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity.distanceToSqr(camera) > 1296 || !BoomboxUpgrade.mounted(entity)) continue;
            var loc = entity.getPosition(partial).subtract(camera);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(entity.position()));
            var physics = SCOOTER_POSES.get(entity.getClass());
            pose.pushPose();
            pose.translate(loc.x,loc.y + physics.height(entity,partial),loc.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, entity.yRotO, entity.getYRot())));
            pose.mulPose(Axis.ZP.rotationDegrees(physics.roll(entity,partial)));
            for (int side=-1;side<=1;side+=2) {
                pose.pushPose();
                pose.translate(side*.37-.185,.24,.21);
                pose.scale(.37f,.37f,.37f);
                BassArt.drawMounted(entity.getId(),pose,buffers,light,OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
            pose.popPose();
        }
    }

    private static Method method(Class<?> type,String key) {
        try {
            return type.getMethod(key,float.class);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private record ScooterPose(Method lean,Method suspension,Method stepOffset) {
        float roll(Entity scooter,float partial) { return sample(lean,scooter,partial); }
        float height(Entity scooter,float partial) { return sample(suspension,scooter,partial) + sample(stepOffset,scooter,partial); }

        private static float sample(Method method,Entity scooter,float partial) {
            if (method == null) return 0;
            try {
                return ((Number)method.invoke(scooter,partial)).floatValue();
            } catch (ReflectiveOperationException ignored) {
                return 0;
            }
        }
    }
}
