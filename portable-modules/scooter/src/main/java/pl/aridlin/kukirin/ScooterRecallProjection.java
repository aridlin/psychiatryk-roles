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
    private static final double STEP = 1.0 / 32;
    private static final int GRID_STEP = 4;
    private static final double SKIN = .003;
    private static final int READY = 0x37b29a;
    private static final int BLOCKED = 0xbb3e30;
    private static final int ARRIVED = 0x75bca8;
    private static final double LINE_HALF_WIDTH = .045;
    private static final double EDGE_FEATHER = STEP / 2;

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
        DefaultVertexFormat.POSITION_COLOR, Mode.QUADS, 32768, false, false,
        CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER)
            .setTransparencyState(SURFACE_TINT)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(NO_CULL)
            .createCompositeState(false));

    private ScooterRecallProjection() {
        super("kukirin_recall_projection", DefaultVertexFormat.POSITION_COLOR, Mode.QUADS, 0,
            false, false, () -> {}, () -> {});
    }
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
        VertexConsumer vertices = buffers.getBuffer(PROJECTION);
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
        buffers.endBatch(PROJECTION);
    }

    private static void draw(VertexConsumer output, Matrix4f matrix, Vec3 camera, List<Vertex> mesh,
                             double sweep, double fade, boolean landed) {
        for (Vertex vertex : mesh) {
            double wave = Math.max(0, 1 - Math.abs(vertex.forward - sweep) / .12);
            double strength = Math.min(1, vertex.ink * (1 + wave * (landed ? .55 : .18))) * fade;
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
            for (int z = -32; z < 32; z += GRID_STEP) {
                for (int x = -16; x < 16; x += GRID_STEP) {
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
            double middleAcross = (x + size / 2.0) * STEP;
            double middleForward = (z + size / 2.0) * STEP;
            double edge = edgeDistance(middleAcross, middleForward);
            double margin = size * STEP / 2;
            if (edge > LINE_HALF_WIDTH + EDGE_FEATHER + margin) return;
            double arrow = arrowDistance(middleAcross, middleForward);
            // Refine sharp ink edges independently of the terrain tessellation.
            if (size > 1 && (Math.abs(edge) < LINE_HALF_WIDTH + EDGE_FEATHER + margin
                || arrow < LINE_HALF_WIDTH + EDGE_FEATHER + margin * 2)) {
                subdivide(player, x, z, size);
                return;
            }
            var p = sample(player, x, z);
            var q = sample(player, x + size, z);
            var r = sample(player, x + size, z + size);
            var s = sample(player, x, z + size);
            if (!continuous(p, q, r, s)) {
                if (size > 1) subdivide(player, x, z, size);
                return;
            }
            double a = ink(x * STEP, z * STEP);
            double b = ink((x + size) * STEP, z * STEP);
            double c = ink((x + size) * STEP, (z + size) * STEP);
            double d = ink(x * STEP, (z + size) * STEP);
            if (a + b + c + d == 0) return;
            boolean blocked = globallyBlocked && obstructed(player, middleX, middleZ);
            vertex(p, z * STEP, a, blocked);
            vertex(q, z * STEP, b, blocked);
            vertex(r, (z + size) * STEP, c, blocked);
            vertex(s, (z + size) * STEP, d, blocked);
        }

        private void subdivide(Player player, int x, int z, int size) {
            int half = size / 2;
            patch(player, x, z, half);
            patch(player, x + half, z, half);
            patch(player, x + half, z + half, half);
            patch(player, x, z + half, half);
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

        private static double edgeDistance(double x, double z) {
            return Math.max(Math.abs(x) - ScooterRecallSpot.HALF_WIDTH,
                Math.abs(z) - ScooterRecallSpot.HALF_LENGTH);
        }

        private static double arrowDistance(double x, double z) {
            double across = Math.abs(x);
            double chevrons = Math.min(Math.abs(z - .36 + across), Math.abs(z - .61 + across));
            return Math.max(across - .21, chevrons);
        }

        private static double stroke(double distance, double width) {
            return Math.clamp((width + EDGE_FEATHER - distance) / (2 * EDGE_FEATHER), 0, 1);
        }

        private static double ink(double x, double z) {
            double edge = edgeDistance(x, z);
            double outline = .93 * stroke(Math.abs(edge), LINE_HALF_WIDTH);
            double arrow = .75 * stroke(arrowDistance(x, z), LINE_HALF_WIDTH * .8);
            return Math.max(Math.max(outline, arrow), edge < 0 ? .08 : 0);
        }

        private static long key(int x, int z) {
            return (long) x << 32 | (z & 0xffffffffL);
        }
    }
}
