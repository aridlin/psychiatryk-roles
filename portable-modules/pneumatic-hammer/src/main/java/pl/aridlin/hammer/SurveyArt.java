package pl.aridlin.hammer;

import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

final class SurveyArt extends RenderType {
    private static final ResourceLocation ATLAS = ResourceLocation.withDefaultNamespace("textures/atlas/blocks.png");
    private static final int GRID = 0xff4baca0, PATH = 0xff31bda9, ACTIVE = 0xffb7a936;
    private static final TransparencyStateShard SURFACE_TINT = new TransparencyStateShard("survey_surface_tint",
        () -> {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.DST_COLOR, DestFactor.SRC_COLOR, SourceFactor.ZERO, DestFactor.ONE);
        },
        () -> {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
        });
    private static final RenderType PROJECTION = create("survey_grid", DefaultVertexFormat.POSITION_COLOR,
        Mode.QUADS, 32768, false, false, CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER)
            .setTransparencyState(SURFACE_TINT)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(NO_CULL)
            .createCompositeState(false));
    private static final RenderType BODY = RenderType.debugQuads();
    private static final Map<Integer, Projection> CACHE = new HashMap<>();
    private static ClientLevel world;

    private SurveyArt() { super("survey_art", DefaultVertexFormat.POSITION_COLOR, Mode.QUADS, 0, false, false, () -> {}, () -> {}); }

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(HammerMod.SURVEY_STATION.get(), TripodRenderer::new);
            event.registerEntityRenderer(HammerMod.DRILL_BOT.get(), BotRenderer::new);
        });
        NeoForge.EVENT_BUS.addListener(SurveyArt::render);
    }

    private record Patch(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {}
    private record Projection(SurveyPlan plan, int cursor, int validUntil, List<Patch> patches) {}
    private record Hit(Vec3 point, net.minecraft.core.Direction side) {}

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var game = Minecraft.getInstance();
        if (world != game.level) {
            CACHE.clear();
            world = game.level;
        }
        var player = game.player;
        if (world == null || player == null) return;
        var retained = new java.util.HashSet<Integer>();
        var candidates = new ArrayList<>(world.getEntitiesOfClass(SurveyTripod.Station.class, player.getBoundingBox().inflate(20)));
        candidates.sort(java.util.Comparator.comparingDouble(station -> station.distanceToSqr(player)));
        for (int i = 0; i < Math.min(4, candidates.size()); i++) {
            var station = candidates.get(i);
            project(player, station.getId(), station.plan(), station.work(), retained);
        }
        var held = player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (held.is(HammerMod.SURVEY_TRIPOD)) project(player, -1, SurveyTripod.selected(held, world), 0, retained);
        CACHE.keySet().retainAll(retained);
        if (CACHE.isEmpty()) return;
        var buffers = game.renderBuffers().bufferSource();
        var output = buffers.getBuffer(PROJECTION);
        var pose = event.getPoseStack().last().pose();
        Vec3 camera = event.getCamera().getPosition();
        for (var projection : CACHE.values()) {
            for (var patch : projection.patches) {
                quad(output, pose, patch.a.subtract(camera), patch.b.subtract(camera),
                    patch.c.subtract(camera), patch.d.subtract(camera), patch.color);
            }
        }
        buffers.endBatch(PROJECTION);
    }

    private static void project(Player player, int id, SurveyPlan plan, int cursor, java.util.Set<Integer> retained) {
        if (plan == null || cursor >= plan.size()) return;
        if (plan.origin().getCenter().distanceToSqr(player.position()) > 32 * 32) return;
        retained.add(id);
        var previous = CACHE.get(id);
        if (previous != null && previous.plan.equals(plan) && previous.cursor == cursor
            && previous.validUntil > player.tickCount) return;

        int layer = cursor / plan.area();
        var patches = new ArrayList<Patch>();
        int end = (layer + 1) * plan.area();
        for (int i = cursor; i < end; i++) {
            double x = plan.column(i), y = plan.row(i);
            double t = .045;
            int color = i == cursor && id != -1 ? ACTIVE : GRID;
            stamp(patches, player, plan, layer, x + .012, y + .012, x + .988, y + t, color, 3);
            stamp(patches, player, plan, layer, x + .012, y + 1 - t, x + .988, y + .988, color, 3);
            stamp(patches, player, plan, layer, x + .012, y + t, x + t, y + 1 - t, color, 3);
            stamp(patches, player, plan, layer, x + 1 - t, y + t, x + .988, y + 1 - t, color, 3);
            double radius = .045;
            x += .5;
            y += .5;
            int pathColor = color == ACTIVE ? ACTIVE : PATH;
            stamp(patches, player, plan, layer, x - radius, y - radius, x + radius, y + radius, pathColor, 3);
            if (i > cursor) arm(patches, player, plan, layer, i, i - 1, radius, pathColor);
            if (i + 1 < end) arm(patches, player, plan, layer, i, i + 1, radius, pathColor);
        }
        CACHE.put(id, new Projection(plan, cursor, player.tickCount + 5, patches));
    }

    private static void arm(List<Patch> out, Player player, SurveyPlan plan, int layer,
                            int index, int neighbour, double radius, int color) {
        double x = plan.column(index) + .5;
        double y = plan.row(index) + .5;
        int dx = plan.column(neighbour) - plan.column(index);
        int dy = plan.row(neighbour) - plan.row(index);
        double x0 = dx == 0 ? x - radius : x + dx * radius;
        double y0 = dy == 0 ? y - radius : y + dy * radius;
        double x1 = dx == 0 ? x + radius : x + dx * .5;
        double y1 = dy == 0 ? y + radius : y + dy * .5;
        stamp(out, player, plan, layer, Math.min(x0, x1), Math.min(y0, y1),
            Math.max(x0, x1), Math.max(y0, y1), color, 3);
    }

    private static Hit hit(Player player, SurveyPlan plan, int layer, double x, double y) {
        var trace = world.clip(new ClipContext(plan.point(layer, x, y, .45),
            plan.point(layer, x, y, -.995), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (trace.getType() != HitResult.Type.BLOCK) return null;
        var normal = Vec3.atLowerCornerOf(trace.getDirection().getNormal());
        return new Hit(trace.getLocation().add(normal.scale(.004)), trace.getDirection());
    }

    private static void stamp(List<Patch> out, Player player, SurveyPlan plan, int layer,
                              double x0, double y0, double x1, double y1, int color, int split) {
        var a = hit(player, plan, layer, x0, y0);
        var b = hit(player, plan, layer, x1, y0);
        var c = hit(player, plan, layer, x1, y1);
        var d = hit(player, plan, layer, x0, y1);
        if (samePlane(a, b) && samePlane(a, c) && samePlane(a, d)) {
            out.add(new Patch(a.point, b.point, c.point, d.point, color));
            return;
        }
        if (split == 0 || a == null && b == null && c == null && d == null) return;
        // Split along the long edge first to follow treads and irregular faces.
        if (x1 - x0 >= y1 - y0) {
            double mid = (x0 + x1) / 2;
            stamp(out, player, plan, layer, x0, y0, mid, y1, color, split - 1);
            stamp(out, player, plan, layer, mid, y0, x1, y1, color, split - 1);
        } else {
            double mid = (y0 + y1) / 2;
            stamp(out, player, plan, layer, x0, y0, x1, mid, color, split - 1);
            stamp(out, player, plan, layer, x0, mid, x1, y1, color, split - 1);
        }
    }

    private static boolean samePlane(Hit a, Hit b) {
        return a != null && b != null && a.side == b.side
            && Math.abs(a.point.get(a.side.getAxis()) - b.point.get(b.side.getAxis())) < .001;
    }

    private static void quad(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        vertex(out, pose, a, color);
        vertex(out, pose, b, color);
        vertex(out, pose, c, color);
        vertex(out, pose, d, color);
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Vec3 point, int color) {
        out.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(color);
    }

    private static void box(VertexConsumer out, Matrix4f m, double x, double y, double z,
                            double dx, double dy, double dz, int rgb) {
        var a = new Vec3(x - dx, y - dy, z - dz);
        var b = new Vec3(x + dx, y - dy, z - dz);
        var c = new Vec3(x + dx, y + dy, z - dz);
        var d = new Vec3(x - dx, y + dy, z - dz);
        var e = a.add(0, 0, 2 * dz);
        var f = b.add(0, 0, 2 * dz);
        var g = c.add(0, 0, 2 * dz);
        var h = d.add(0, 0, 2 * dz);
        quad(out, m, a, b, c, d, shade(rgb, .77));
        quad(out, m, e, f, g, h, shade(rgb, .86));
        quad(out, m, a, d, h, e, shade(rgb, .64));
        quad(out, m, b, c, g, f, shade(rgb, .92));
        quad(out, m, d, c, g, h, shade(rgb, 1));
        quad(out, m, a, b, f, e, shade(rgb, .52));
    }

    private static int shade(int rgb, double light) {
        return 0xff000000 | (int) ((rgb >> 16 & 255) * light) << 16
            | (int) ((rgb >> 8 & 255) * light) << 8 | (int) ((rgb & 255) * light);
    }

    private static void strut(VertexConsumer out, PoseStack stack, Vec3 start, Vec3 end, double width, int rgb) {
        Vec3 length = end.subtract(start);
        Vec3 dir = length.normalize();
        stack.pushPose();
        stack.translate(start.x, start.y, start.z);
        stack.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) dir.x, (float) dir.y, (float) dir.z));
        box(out, stack.last().pose(), 0, length.length() / 2, 0, width, length.length() / 2, width, rgb);
        stack.popPose();
    }

    private abstract static class MachineRenderer<T extends Entity> extends EntityRenderer<T> {
        MachineRenderer(EntityRendererProvider.Context context, float shadow) {
            super(context);
            shadowRadius = shadow;
        }
        @Override public ResourceLocation getTextureLocation(T machine) { return ATLAS; }
    }

    private static final class TripodRenderer extends MachineRenderer<SurveyTripod.Station> {
        TripodRenderer(EntityRendererProvider.Context context) { super(context, .21F); }

        @Override public void render(SurveyTripod.Station station, float yaw, float tick, PoseStack stack,
                                     MultiBufferSource buffers, int light) {
            var out = buffers.getBuffer(BODY);
            stack.pushPose();
            for (int i = 0; i < 3; i++) {
                double angle = (i / 3.0) * Math.PI * 2;
                var knee = new Vec3(Math.sin(angle) * .17, .24, Math.cos(angle) * .17);
                var foot = new Vec3(Math.sin(angle) * .26, .032, Math.cos(angle) * .26);
                strut(out, stack, new Vec3(0, .49, 0), knee, .028, 0xd4aa49);
                strut(out, stack, knee, foot, .020, 0x879497);
                box(out, stack.last().pose(), foot.x, .021, foot.z, .049, .021, .049, 0x272e31);
            }
            box(out, stack.last().pose(), 0, .47, 0, .11, .047, .10, 0x343b3c);
            if (station.plan() != null) {
                var toward = station.plan().origin().getCenter().subtract(station.position());
                stack.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(toward.x, toward.z))));
            }
            var m = stack.last().pose();
            box(out, m, 0, .57, 0, .155, .082, .115, 0xe7b947);
            box(out, m, 0, .57, .128, .135, .058, .028, 0x253238);
            box(out, m, 0, .578, .159, .097, .019, .008, station.paused() ? 0xeb9f54 : 0x73ffd2);
            box(out, m, -.109, .67, 0, .032, .027, .046, 0x667376);
            box(out, m, .09, .66, -.052, .050, .018, .035, 0x323d41);
            stack.popPose();
            super.render(station, yaw, tick, stack, buffers, light);
        }
    }

    private static final class BotRenderer extends MachineRenderer<SpiderDrill.Bot> {
        BotRenderer(EntityRendererProvider.Context context) { super(context, .16F); }

        @Override public void render(SpiderDrill.Bot bot, float yaw, float tick, PoseStack stack,
                                     MultiBufferSource buffers, int light) {
            boolean walking = bot.motion() == SpiderDrill.Bot.MOVING || bot.motion() == SpiderDrill.Bot.RETURNING;
            boolean drilling = bot.motion() == SpiderDrill.Bot.BORING;
            var out = buffers.getBuffer(BODY);
            double clock = bot.tickCount + tick;
            stack.pushPose();
            stack.translate(0, .22, 0);
            stack.mulPose(bot.surface().getRotation());
            if (bot.surface().getAxis().isVertical()) stack.mulPose(Axis.YP.rotationDegrees(-yaw));
            stack.translate(0, walking ? .013 * Math.cos(clock * 1.28) : 0, 0);
            var matrix = stack.last().pose();
            box(out, matrix, 0, 0, 0, .145, .062, .176, 0x354549);
            box(out, matrix, 0, .056, -.025, .126, .037, .125, 0xd9a638);
            box(out, matrix, 0, .085, -.037, .088, .023, .087, 0x5c686a);
            stack.pushPose();
            stack.translate(0, .108, -.113);
            if (bot.motion() == SpiderDrill.Bot.UNLOADING) {
                stack.mulPose(Axis.XP.rotationDegrees((float) (-54 + Math.sin(clock * .9) * 4)));
            }
            box(out, stack.last().pose(), 0, .012, .075, .096, .012, .088, 0xa2adb0);
            stack.popPose();
            box(out, matrix, 0, .008, .168, .089, .042, .054, 0x223035);
            for (int i = -1; i <= 1; i += 2) {
                box(out, matrix, i * .049, .025, .221, .023, .012, .007,
                    bot.motion() == SpiderDrill.Bot.PAUSED ? 0xec9275 : 0xa9ffe8);
                for (int leg = -1; leg <= 1; leg++) {
                    double wave = clock * .66 + (leg + ((i + 1) / 2)) * Math.PI;
                    double lift = walking ? Math.max(0, Math.sin(wave)) * .066 : 0;
                    double stride = walking ? Math.cos(wave) * .076 : 0;
                    var hip = new Vec3(i * .137, -.024, leg * .091);
                    var knee = new Vec3(i * .218, -.050 + lift * .35, leg * .13);
                    var foot = new Vec3(i * (bot.braced() ? .283 : .267), -.225 + lift, leg * .157 + stride);
                    strut(out, stack, hip, knee, .027, 0xcca34c);
                    strut(out, stack, knee, foot, .015, 0x778588);
                    box(out, matrix, foot.x, foot.y, foot.z, .028, .021, .040, 0x2a3337);
                }
            }

            stack.pushPose();
            double extension = drilling ? .105 + Math.sin(clock * 1.6) * .013 : .018;
            stack.translate(0, -.058 - extension, .022);
            stack.mulPose(Axis.YP.rotationDegrees(drilling ? (float) (clock * 114) : 20));
            var drill = stack.last().pose();
            box(out, drill, 0, -.012, 0, .071, .032, .071, 0x465b63);
            box(out, drill, 0, -.056, 0, .047, .047, .047, 0xc3cdd0);
            for (int edge = 0; edge < 3; edge++) {
                stack.pushPose();
                stack.mulPose(Axis.YP.rotationDegrees(edge * 43));
                box(out, stack.last().pose(), 0, -.065 - edge * .024, 0, .064 - edge * .010, .013, .023, 0x879fa8);
                stack.popPose();
            }
            box(out, drill, 0, -.114, 0, .019, .023, .019, 0xd5e7e9);
            stack.popPose();
            stack.popPose();
            super.render(bot, yaw, tick, stack, buffers, light);
        }
    }
}
