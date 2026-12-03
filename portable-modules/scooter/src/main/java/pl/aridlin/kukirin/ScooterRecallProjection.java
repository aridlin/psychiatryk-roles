package pl.aridlin.kukirin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

@EventBusSubscriber(modid = "goplanska_kukirin", value = Dist.CLIENT)
final class ScooterRecallProjection {
    private static final double STEP = 1.0 / 32;
    private static final int GRID_STEP = 4;
    private static final double SKIN = .003;
    private static final int READY = 0x66ffd4;
    private static final int BLOCKED = 0xff4933;
    private static final int ARRIVED = 0xcaffeb;
    private static final Footprint preview = new Footprint();
    private static final Footprint arrival = new Footprint();

    private record Sample(Vec3 point, Direction face) {}
    private record Vertex(Vec3 position, double forward, double ink, boolean blocked) {}

    static void clear() {
        preview.clear();
        arrival.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var game = Minecraft.getInstance();
        if (game.player == null || game.level == null) return;
        var target = ScooterRecallKey.preview();
        var landed = ScooterRecallKey.arrival();
        if (target == null && landed == null) return;

        int now = game.player.tickCount;
        if (target != null) preview.update(game.player, target, now, false);
        if (landed != null) arrival.update(game.player, landed, now, true);
        var buffers = game.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        VertexConsumer vertices = buffers.getBuffer(type);
        var matrix = event.getPoseStack().last().pose();
        var camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time = now + partial;
        if (target != null) {
            double sweep = (time % 46) / 46 * 2.8 - 1.4;
            draw(vertices, matrix, camera, preview.vertices, sweep, 1, false);
        }
        if (landed != null) {
            double remaining = Math.max(0, (ScooterRecallKey.arrivalTicks() - partial) / 13);
            draw(vertices, matrix, camera, arrival.vertices, (1 - remaining) * 2.4 - 1.2, remaining, true);
        }
        buffers.endBatch(type);
    }

    private static void draw(VertexConsumer output, Matrix4f matrix, Vec3 camera, List<Vertex> mesh,
                             double sweep, double fade, boolean landed) {
        for (Vertex vertex : mesh) {
            double wave = Math.exp(-Math.pow((vertex.forward - sweep) / .16, 2));
            int alpha = (int) (Math.min(.88, vertex.ink * (1 + wave * .6)) * fade * 255);
            Vec3 position = vertex.position.subtract(camera);
            int color = landed ? ARRIVED : vertex.blocked ? BLOCKED : READY;
            output.addVertex(matrix, (float) position.x, (float) position.y, (float) position.z)
                .setColor(color | alpha << 24);
        }
    }

    private static final class Footprint {
        private final List<Vertex> vertices = new ArrayList<>();
        private final Map<Long, Sample> samples = new HashMap<>();
        private final Map<Long, Boolean> blockedCells = new HashMap<>();
        private ScooterRecallSpot spot;
        private int refresh;
        private boolean globallyBlocked;

        void clear() {
            spot = null;
            vertices.clear();
        }

        void update(Player player, ScooterRecallSpot target, int now, boolean landed) {
            if (target.equals(spot) && now < refresh) return;
            spot = target;
            refresh = now + (landed ? 30 : 5);
            globallyBlocked = !landed && !target.available(player.level(), player);
            vertices.clear();
            samples.clear();
            blockedCells.clear();
            for (int z = -44; z < 44; z += GRID_STEP) {
                for (int x = -28; x < 28; x += GRID_STEP) {
                    patch(player, x, z, GRID_STEP);
                }
            }
            if (globallyBlocked && vertices.stream().noneMatch(Vertex::blocked)) {
                vertices.replaceAll(v -> new Vertex(v.position, v.forward, v.ink, true));
            }
        }

        private void patch(Player player, int x, int z, int size) {
            int middleX = x + size / 2;
            int middleZ = z + size / 2;
            double a = ink(x * STEP, z * STEP);
            double b = ink((x + size) * STEP, z * STEP);
            double c = ink((x + size) * STEP, (z + size) * STEP);
            double d = ink(x * STEP, (z + size) * STEP);
            if (a + b + c + d == 0 && ink(middleX * STEP, middleZ * STEP) == 0) return;

            var p = sample(player, x, z);
            var q = sample(player, x + size, z);
            var r = sample(player, x + size, z + size);
            var s = sample(player, x, z + size);
            if (!continuous(p, q, r, s)) {
                if (size > 1) {
                    int half = size / 2;
                    patch(player, x, z, half);
                    patch(player, x + half, z, half);
                    patch(player, x + half, z + half, half);
                    patch(player, x, z + half, half);
                }
                return;
            }
            boolean blocked = globallyBlocked && obstructed(player, middleX, middleZ);
            vertex(p, z * STEP, a, blocked);
            vertex(q, z * STEP, b, blocked);
            vertex(r, (z + size) * STEP, c, blocked);
            vertex(s, (z + size) * STEP, d, blocked);
        }

        private void vertex(Sample sample, double z, double ink, boolean blocked) {
            var normal = sample.face.getNormal();
            Vec3 point = sample.point.add(normal.getX() * SKIN, normal.getY() * SKIN, normal.getZ() * SKIN);
            vertices.add(new Vertex(point, z, ink, blocked));
        }

        private boolean obstructed(Player player, int x, int z) {
            int cellX = Math.floorDiv(x, GRID_STEP) * GRID_STEP;
            int cellZ = Math.floorDiv(z, GRID_STEP) * GRID_STEP;
            return blockedCells.computeIfAbsent(key(cellX, cellZ), unused -> {
                double across = Math.clamp((cellX + GRID_STEP / 2.0) * STEP, -.41, .41);
                double forward = Math.clamp((cellZ + GRID_STEP / 2.0) * STEP, -.86, .86);
                var column = spot.volume(across - .025, forward - .025, across + .025, forward + .025,
                    .001, ScooterRecallSpot.HEIGHT);
                return player.getBoundingBox().intersects(column) || !player.level().noCollision(null, column)
                    || player.level().containsAnyLiquid(column);
            });
        }

        private Sample sample(Player player, int x, int z) {
            return samples.computeIfAbsent(key(x, z), unused -> {
                double across = x * STEP;
                double forward = z * STEP;
                // Parallel, oblique light rays give vertical risers a projected image.
                Vec3 from = spot.point(across - .32 * 1.65, 1.65, forward - .63 * 1.65);
                Vec3 to = spot.point(across + .32 * 1.05, -1.05, forward + .63 * 1.05);
                var hit = player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player));
                return hit.getType() == HitResult.Type.BLOCK ? new Sample(hit.getLocation(), hit.getDirection())
                    : new Sample(Vec3.ZERO, null);
            });
        }

        private static boolean continuous(Sample p, Sample q, Sample r, Sample s) {
            if (p.face == null || p.face != q.face || p.face != r.face || p.face != s.face) return false;
            var axis = p.face.getAxis();
            double plane = p.point.get(axis);
            return Math.abs(q.point.get(axis) - plane) < .001 && Math.abs(r.point.get(axis) - plane) < .001
                && Math.abs(s.point.get(axis) - plane) < .001;
        }

        private static double ink(double x, double z) {
            double edge = Math.max(Math.abs(x) - ScooterRecallSpot.HALF_WIDTH,
                Math.abs(z) - ScooterRecallSpot.HALF_LENGTH);
            double perimeter = .54 * Math.exp(-Math.pow(edge / .060, 2));
            double bleed = .16 * Math.exp(-Math.pow(edge / .23, 2));
            double fill = edge < 0 ? .08 : 0;
            // A pair of lit chevrons marks the front of the scooter bay.
            double chevron = Math.min(Math.abs(z - .36 + Math.abs(x)), Math.abs(z - .61 + Math.abs(x)));
            double arrow = Math.abs(x) < .25 ? .45 * Math.exp(-Math.pow(chevron / .055, 2)) : 0;
            return edge > .40 ? 0 : perimeter + bleed + fill + arrow;
        }

        private static long key(int x, int z) {
            return (long) x << 32 | (z & 0xffffffffL);
        }
    }
}
