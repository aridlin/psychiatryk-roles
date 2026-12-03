package pl.aridlin.kukirin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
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
final class ScooterRecallProjection extends RenderType {
    private static final double STEP = 1.0 / 128;
    private static final int GRID_STEP = 16;
    private static final double SKIN = .003;
    private static final int READY = 0x37b29a;
    private static final int BLOCKED = 0xbb3e30;
    private static final int ARRIVED = 0x75bca8;
    private static final double LINE_HALF_WIDTH = .045;
    private static final double ARROW_HALF_WIDTH = .21;
    private static final double ARROW_HALF_STROKE = .036;
    private static final double FILL = .08;
    private static final List<Ink> MASK = makeMask();

    private static final TransparencyStateShard SURFACE_TINT = new TransparencyStateShard(
        "kukirin_recall_surface_tint", () -> {
            RenderSystem.enableBlend();
            // The source is a gain map. Half intensity is neutral and the ground supplies all detail.
            RenderSystem.blendFuncSeparate(SourceFactor.DST_COLOR, DestFactor.SRC_COLOR,
                SourceFactor.ZERO, DestFactor.ONE);
        }, () -> {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
        });
    private static final RenderType PROJECTION = RenderType.create("kukirin_recall_projection",
        DefaultVertexFormat.POSITION_COLOR, Mode.TRIANGLES, 32768, false, false,
        CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER)
            .setTransparencyState(SURFACE_TINT)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(NO_CULL)
            .createCompositeState(false));

    private ScooterRecallProjection() {
        super("kukirin_recall_projection", DefaultVertexFormat.POSITION_COLOR, Mode.TRIANGLES, 0,
            false, false, () -> {}, () -> {});
    }
    private static final Footprint preview = new Footprint();
    private static final Footprint arrival = new Footprint();

    private record Sample(Vec3 point, Direction face) {}
    private record Vertex(Vec3 position, double ink, boolean blocked) {}
    private record UV(double x, double z) {
        double coordinate(boolean across) { return across ? x : z; }
    }

    private record Ink(List<UV> polygon, double minX, double minZ, double maxX, double maxZ, double strength) {
        boolean intersects(double x, double z, double right, double far) {
            return minX < right && maxX > x && minZ < far && maxZ > z;
        }
    }

    private static List<Ink> makeMask() {
        var mask = new ArrayList<Ink>();
        double innerX = ScooterRecallSpot.HALF_WIDTH - LINE_HALF_WIDTH;
        double outerX = ScooterRecallSpot.HALF_WIDTH + LINE_HALF_WIDTH;
        double innerZ = ScooterRecallSpot.HALF_LENGTH - LINE_HALF_WIDTH;
        double outerZ = ScooterRecallSpot.HALF_LENGTH + LINE_HALF_WIDTH;
        band(mask, -outerX, outerX, -outerZ, -innerZ, .93);
        band(mask, -outerX, outerX, innerZ, outerZ, .93);
        band(mask, -outerX, -innerX, -innerZ, innerZ, .93);
        band(mask, innerX, outerX, -innerZ, innerZ, .93);
        band(mask, -innerX, -ARROW_HALF_WIDTH, -innerZ, innerZ, FILL);
        band(mask, ARROW_HALF_WIDTH, innerX, -innerZ, innerZ, FILL);

        // These five bands cover each side exactly, including the floor tint
        // between the chevrons, so no pixel is tinted twice where strokes meet.
        double[] edges = {-innerZ, .36 - ARROW_HALF_STROKE, .36 + ARROW_HALF_STROKE,
            .61 - ARROW_HALF_STROKE, .61 + ARROW_HALF_STROKE, innerZ};
        for (int i = 0; i < edges.length - 1; i++) {
            double near = edges[i];
            double far = edges[i + 1];
            double nearOffset = i == 0 ? 0 : -ARROW_HALF_WIDTH;
            double farOffset = i == edges.length - 2 ? 0 : -ARROW_HALF_WIDTH;
            double strength = i % 2 == 0 ? FILL : .75;
            quadrilateral(mask, -ARROW_HALF_WIDTH, 0, near + nearOffset, far + farOffset, near, far, strength);
            quadrilateral(mask, 0, ARROW_HALF_WIDTH, near, far, near + nearOffset, far + farOffset, strength);
        }
        return List.copyOf(mask);
    }

    private static void band(List<Ink> mask, double minX, double maxX, double near, double far,
                             double strength) {
        quadrilateral(mask, minX, maxX, near, far, near, far, strength);
    }

    private static void quadrilateral(List<Ink> mask, double minX, double maxX,
                                      double leftNear, double leftFar, double rightNear, double rightFar,
                                      double strength) {
        var polygon = List.of(new UV(minX, leftNear), new UV(maxX, rightNear),
            new UV(maxX, rightFar), new UV(minX, leftFar));
        mask.add(new Ink(polygon, minX, Math.min(leftNear, rightNear),
            maxX, Math.max(leftFar, rightFar), strength));
    }

    private static List<UV> clip(List<UV> polygon, boolean across, double boundary, boolean keepAbove) {
        if (polygon.isEmpty()) return polygon;
        var result = new ArrayList<UV>(polygon.size() + 1);
        UV from = polygon.getLast();
        double start = from.coordinate(across) - boundary;
        for (UV to : polygon) {
            double end = to.coordinate(across) - boundary;
            if ((start >= 0) != (end >= 0)) {
                double t = start / (start - end);
                result.add(new UV(from.x + (to.x - from.x) * t, from.z + (to.z - from.z) * t));
            }
            if (keepAbove ? end >= 0 : end <= 0) result.add(to);
            from = to;
            start = end;
        }
        return result;
    }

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
        VertexConsumer vertices = buffers.getBuffer(PROJECTION);
        var matrix = event.getPoseStack().last().pose();
        var camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (target != null) draw(vertices, matrix, camera, preview.vertices, 1, false);
        if (landed != null) {
            double remaining = Math.max(0, (ScooterRecallKey.arrivalTicks() - partial) / 13);
            draw(vertices, matrix, camera, arrival.vertices, Math.sqrt(remaining), true);
        }
        buffers.endBatch(PROJECTION);
    }

    private static void draw(VertexConsumer output, Matrix4f matrix, Vec3 camera, List<Vertex> mesh,
                             double fade, boolean landed) {
        for (Vertex vertex : mesh) {
            double strength = vertex.ink * fade;
            Vec3 position = vertex.position.subtract(camera);
            int color = landed ? ARRIVED : vertex.blocked ? BLOCKED : READY;
            output.addVertex(matrix, (float) position.x, (float) position.y, (float) position.z)
                .setColor(tint(color >> 16 & 255, strength),
                          tint(color >> 8 & 255, strength),
                          tint(color & 255, strength), 255);
        }
    }

    private static int tint(int channel, double strength) {
        return (int) Math.round(127.5 + (channel - 127.5) * strength);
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
            for (int z = -128; z < 128; z += GRID_STEP) {
                for (int x = -64; x < 64; x += GRID_STEP) {
                    patch(player, x, z, GRID_STEP);
                }
            }
            if (globallyBlocked && vertices.stream().noneMatch(Vertex::blocked)) {
                vertices.replaceAll(v -> new Vertex(v.position, v.ink, true));
            }
        }

        private void patch(Player player, int x, int z, int size) {
            double left = x * STEP;
            double near = z * STEP;
            double width = size * STEP;
            double right = left + width;
            double far = near + width;
            if (MASK.stream().noneMatch(ink -> ink.intersects(left, near, right, far))) return;

            var p = sample(player, x, z);
            var q = sample(player, x + size, z);
            var r = sample(player, x + size, z + size);
            var s = sample(player, x, z + size);
            if (p.face == null && q.face == null && r.face == null && s.face == null
                && sample(player, x + size / 2, z + size / 2).face == null) return;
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

            boolean blocked = globallyBlocked && obstructed(player, x + size / 2, z + size / 2);
            var normal = p.face.getNormal();
            Vec3 origin = p.point.add(normal.getX() * SKIN, normal.getY() * SKIN, normal.getZ() * SKIN);
            Vec3 across = q.point.subtract(p.point).scale(1 / width);
            Vec3 forward = s.point.subtract(p.point).scale(1 / width);
            for (Ink ink : MASK) {
                if (!ink.intersects(left, near, right, far)) continue;
                // Clip in the projector plane first. On one planar receiver, the
                // parallel light rays map the clipped edges affinely to the surface.
                var polygon = clip(ink.polygon, true, left, true);
                polygon = clip(polygon, true, right, false);
                polygon = clip(polygon, false, near, true);
                polygon = clip(polygon, false, far, false);
                if (polygon.size() < 3) continue;
                var first = vertex(polygon.getFirst(), left, near, origin, across, forward, ink.strength, blocked);
                var previous = vertex(polygon.get(1), left, near, origin, across, forward, ink.strength, blocked);
                for (int i = 2; i < polygon.size(); i++) {
                    var next = vertex(polygon.get(i), left, near, origin, across, forward, ink.strength, blocked);
                    vertices.add(first);
                    vertices.add(previous);
                    vertices.add(next);
                    previous = next;
                }
            }
        }

        private Vertex vertex(UV point, double x, double z, Vec3 origin, Vec3 across, Vec3 forward,
                              double strength, boolean blocked) {
            return new Vertex(origin.add(across.scale(point.x - x)).add(forward.scale(point.z - z)),
                strength, blocked);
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

        private static long key(int x, int z) {
            return (long) x << 32 | (z & 0xffffffffL);
        }
    }
}
