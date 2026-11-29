package pl.aridlin.psychiatryk.confetti;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

final class ConfettiStrips {
    private static final int PIECES_PER_BURST = 320;
    private static final int MAX_PIECES = 1280;
    private static final int GROUND_LIFETIME = 140;
    private static final Deque<Strip> strips = new ArrayDeque<>();
    private static ClientLevel world;

    static void install() {
        NeoForge.EVENT_BUS.addListener(ConfettiStrips::tick);
        NeoForge.EVENT_BUS.addListener(ConfettiStrips::render);
    }

    static void burst(ClientLevel level, UUID target, Vec3 origin) {
        useWorld(level);
        Random random = new Random(target.getMostSignificantBits() ^ Double.doubleToLongBits(origin.x + origin.z));
        for (int i = 0; i < PIECES_PER_BURST; i++) {
            double yaw = random.nextDouble() * Math.TAU;
            double speed = .035 + random.nextDouble() * .29;
            Vec3 velocity = new Vec3(Math.cos(yaw) * speed, .045 + random.nextDouble() * .31, Math.sin(yaw) * speed);
            int color = ConfettiWandMod.PALETTE[random.nextInt(ConfettiWandMod.PALETTE.length)];
            strips.addLast(new Strip(origin.add(0, (random.nextDouble() - .5) * .45, 0), velocity,
                yaw, random.nextDouble() * Math.TAU, .18 + random.nextDouble() * .57,
                .045 + random.nextDouble() * .11, .017 + random.nextDouble() * .022, color));
        }
        while (strips.size() > MAX_PIECES) strips.removeFirst();
    }

    private static void useWorld(ClientLevel level) {
        if (level != world) {
            world = level;
            strips.clear();
        }
    }

    private static void tick(ClientTickEvent.Post event) {
        useWorld(Minecraft.getInstance().level);
        if (world == null || Minecraft.getInstance().isPaused()) return;
        strips.removeIf(strip -> !strip.tick(world));
    }

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || strips.isEmpty()) return;
        var camera = event.getCamera().getPosition();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var vertices = buffers.getBuffer(type);
        Matrix4f matrix = event.getPoseStack().last().pose();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Strip strip : strips) {
            Vec3 origin = strip.previous.lerp(strip.position, partial).subtract(camera);
            if (origin.lengthSqr() > 64 * 64) continue;
            double spin = strip.grounded ? 0 : strip.spin + partial * strip.spinRate;
            double yaw = strip.yaw + (strip.grounded ? 0 : spin * .18);
            double cos = Math.cos(yaw), sin = Math.sin(yaw);
            Vec3 across = new Vec3(-sin * Math.cos(spin), Math.sin(spin), cos * Math.cos(spin)).scale(strip.width);
            Vec3 along = new Vec3(cos, 0, sin).scale(strip.length);
            int alpha = strip.grounded ? Math.min(255, (GROUND_LIFETIME - strip.groundAge) * 13) : 255;
            int color = (alpha << 24) | strip.color;
            // Two joined quads give each strip a bent paper silhouette. Landed strips lie flat.
            Vec3 left = origin.subtract(across);
            Vec3 right = origin.add(across);
            Vec3 first = along.scale(-.5);
            Vec3 last = along.scale(.5).add(0, strip.grounded ? 0 : Math.sin(spin * 2) * .02, 0);
            for (Vec3 vertex : new Vec3[]{left.add(first), right.add(first), right, left,
                    left, right, right.add(last), left.add(last)}) {
                vertices.addVertex(matrix, (float) vertex.x, (float) vertex.y, (float) vertex.z).setColor(color);
            }
        }
        buffers.endBatch(type);
    }

    private static final class Strip {
        Vec3 position, previous, velocity;
        double yaw, spin;
        final double spinRate, length, width;
        final int color;
        int age, groundAge;
        boolean grounded;

        Strip(Vec3 position, Vec3 velocity, double yaw, double spin, double spinRate, double length, double width, int color) {
            this.position = this.previous = position;
            this.velocity = velocity;
            this.yaw = yaw;
            this.spin = spin;
            this.spinRate = spinRate;
            this.length = length;
            this.width = width;
            this.color = color;
        }

        boolean tick(ClientLevel level) {
            previous = position;
            if (grounded) return ++groundAge < GROUND_LIFETIME;
            if (++age > 180) return false;
            spin += spinRate;
            velocity = velocity.scale(.94).add(Math.cos(spin) * .004, -.025, Math.sin(spin) * .004);
            Vec3 next = position.add(velocity);
            BlockHitResult hit = level.clip(new ClipContext(position, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, Minecraft.getInstance().player));
            if (hit.getType() == HitResult.Type.MISS) {
                position = next;
            } else {
                Direction face = hit.getDirection();
                position = hit.getLocation().add(face.getStepX() * .006, face.getStepY() * .006, face.getStepZ() * .006);
                if (face == Direction.UP && velocity.y < 0) {
                    yaw += spin * .18;
                    grounded = true;
                } else {
                    Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
                    velocity = velocity.subtract(normal.scale(1.35 * velocity.dot(normal))).scale(.72);
                }
            }
            return true;
        }
    }
}
