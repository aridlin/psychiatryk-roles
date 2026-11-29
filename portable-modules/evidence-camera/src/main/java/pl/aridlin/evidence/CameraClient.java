package pl.aridlin.evidence;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

public final class CameraClient {
    private static final int INK = 0xff191815, PAPER = 0xfff4edda, ORANGE = 0xffee653c, RUST = 0xff943823;
    private static final int[] PHASES = {0, 4, 2, 6, 1, 5, 3, 7};
    private static final long SECOND = 1_000_000_000L;
    private static final long TAKE = 15 * SECOND;
    private static final long DECISION = 12 * SECOND;
    private static final Map<UUID, Long> RELEASES = new HashMap<>();
    private static final ArrayList<Wave> WAVES = new ArrayList<>();
    private static final Map<UUID, Dome> DOMES = new HashMap<>();
    private static final Map<UUID, Mount> MOUNTS = new HashMap<>();
    private static final double TURN = Math.PI * 2;
    private static long shockStart;
    private static float shockStrength;
    private static boolean frozen;
    private static boolean openingKick;
    private static long replayStarted;
    private static boolean reverseReplay, exitHeld;
    private static net.minecraft.client.multiplayer.ClientLevel effectsLevel;
    private static net.minecraft.client.CameraType previousCamera;

    record Wave(Vec3 center, int radius, boolean freeze, long start) {}
    record Mount(Vec3 point, long until, boolean frozen) {}
    private static final class Dome {
        final Vec3 center;
        final int radius;
        final long start;
        long frozenAt;
        boolean settled;
        boolean dustReleased;
        GroundSigil ground;
        Dome(Vec3 center, int radius, long start) { this.center = center; this.radius = radius; this.start = start; }
    }

    private static CameraPackets.VotePrompt vote;
    private static long voteUntil;
    private static int voteNo;
    private static net.minecraft.client.multiplayer.ClientPacketListener voteConnection;

    static void votePrompt(CameraPackets.VotePrompt payload) {
        if (payload.ticks() <= 0) {
            if (vote != null && vote.ballot().equals(payload.ballot())) vote = null;
            return;
        }
        vote = payload;
        voteNo = 0;
        voteConnection = Minecraft.getInstance().getConnection();
        voteUntil = System.nanoTime() + payload.ticks() * 50_000_000L;
    }

    static void voteTally(CameraPackets.VoteTally tally) {
        if (vote != null && vote.ballot().equals(tally.ballot())) voteNo = tally.no();
    }

    private static boolean voting(Minecraft mc) {
        return vote != null && mc.level != null && voteConnection == mc.getConnection()
            && System.nanoTime() < voteUntil;
    }

    public static boolean voteKey(int key) {
        if (!voting(Minecraft.getInstance())) return false;
        int choice = switch (key) {
            case com.mojang.blaze3d.platform.InputConstants.KEY_F1 -> 0;
            case com.mojang.blaze3d.platform.InputConstants.KEY_F2 -> 1;
            default -> -1;
        };
        if (choice < 0) return false;
        PacketDistributor.sendToServer(new CameraPackets.Vote(vote.ballot(), choice));
        vote = null;
        return true;
    }

    private static void drawVote(Minecraft mc, GuiGraphics graphics) {
        int x = 11, y = Math.max(6, graphics.guiHeight() / 2 - 63);
        int width = Math.min(191, graphics.guiWidth() - 24);
        int right = x + width, bottom = y + 124;
        int frame = 0xff91aeb0, ink = 0xf321282d, divider = 0xff526668;
        graphics.fill(x + 3, y + 4, right + 3, bottom + 3, 0x8007090c);
        graphics.fill(x + 4, y, right - 4, bottom, frame);
        graphics.fill(x, y + 4, right, bottom - 4, frame);
        graphics.fill(x + 5, y + 1, right - 5, bottom - 1, ink);
        graphics.fill(x + 1, y + 5, right - 1, bottom - 5, ink);
        graphics.fill(x + 2, y + 4, right - 2, bottom - 4, ink);
        graphics.fill(x + 10, y + 9, x + 13, y + 12, 0xffb5dcce);
        graphics.drawString(mc.font, "Chronicle called a vote", x + 18, y + 7, 0xffaec4c4, false);
        graphics.drawString(mc.font, mc.font.plainSubstrByWidth("Give " + vote.operator() + " AIDS?", width - 22),
            x + 11, y + 24, 0xfff8ecd8, false);
        graphics.fill(x + 11, y + 38, right - 11, y + 39, divider);

        drawVoteOption(mc, graphics, x + 11, y + 44, width - 22, "F1", !vote.swapped());
        drawVoteOption(mc, graphics, x + 11, y + 64, width - 22, "F2", vote.swapped());

        graphics.fill(x + 11, y + 85, right - 11, y + 86, divider);
        graphics.drawString(mc.font, "Vote count", x + 11, y + 91, 0xffaec4c4, false);
        drawVoteCount(mc, graphics, x + 11, y + 103, true, 0);
        drawVoteCount(mc, graphics, x + 52, y + 103, false, voteNo);

        int track = width - 22;
        int remaining = (int)(track * Math.max(0L, voteUntil - System.nanoTime()) / (vote.ticks() * 50_000_000L));
        graphics.fill(x + 11, bottom - 3, right - 11, bottom - 2, divider);
        graphics.fill(x + 11, bottom - 3, x + 11 + remaining, bottom - 2, 0xffb5dcce);
    }

    private static void drawVoteOption(Minecraft mc, GuiGraphics graphics, int x, int y, int width, String key, boolean yes) {
        if (yes) {
            graphics.fill(x, y, x + width, y + 17, 0xff3a575f);
            graphics.fill(x, y, x + 2, y + 17, 0xff96c5ba);
        }
        String label = "Press " + key + " to vote " + (yes ? "YES" : "NO");
        graphics.drawString(mc.font, label, x + 5, y + 5, yes ? 0xfff7efdf : 0xffb9c4c4, false);
    }

    private static void drawVoteCount(Minecraft mc, GuiGraphics graphics, int x, int y, boolean yes, int count) {
        int accent = yes ? 0xffa5cf8d : 0xffec9c94;
        graphics.fill(x, y, x + 14, y + 14, 0xff101519);
        for (int i = 0; i < 7; i++) {
            int px = x + 4 + i;
            if (yes) {
                int py = y + (i <= 2 ? 6 + i : 10 - i);
                graphics.fill(px, py, px + 1, py + 2, accent);
            } else {
                graphics.fill(px, y + 4 + i, px + 1, y + 5 + i, accent);
                graphics.fill(px, y + 10 - i, px + 1, y + 11 - i, accent);
            }
        }
        graphics.drawString(mc.font, Integer.toString(count), x + 19, y + 3, 0xfff8ecd8, false);
    }

    static void install(IEventBus bus) {
        bus.addListener(ChronicleShell::register);
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
            event.registerEntityRenderer(EvidenceCamera.THROWN.get(), context -> new ThrownItemRenderer<>(context, .75f, false)));
        NeoForge.EVENT_BUS.addListener(CameraClient::drawWorld);
        NeoForge.EVENT_BUS.addListener(CameraClient::drawHud);
        NeoForge.EVENT_BUS.addListener(CameraClient::shake);
        NeoForge.EVENT_BUS.addListener(CameraClient::keys);
    }

    static void effect(CameraPackets.Effect payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Vec3 point = payload.position();
        resetDimensionEffects(mc);
        long now = System.nanoTime();
        boolean own = payload.owner().equals(mc.player.getUUID());
        switch (payload.kind()) {
            case 0 -> {
                RELEASES.put(payload.owner(), now);
                sound("throw", point, .9f, 1f);
            }
            case 1, 2 -> {
                boolean freeze = payload.kind() == 2;
                WAVES.add(new Wave(point, payload.radius(), freeze, now));
                var dome = DOMES.computeIfAbsent(payload.owner(), id -> new Dome(point, payload.radius(), now));
                if (!freeze) dome.ground = new GroundSigil(mc.level, point, payload.radius());
                if (freeze) {
                    dome.frozenAt = now;
                    var mount = MOUNTS.get(payload.owner());
                    if (mount != null) MOUNTS.put(payload.owner(), new Mount(mount.point, now + DECISION, true));
                }
                if (freeze) {
                    for (int i = 0; i < 46; i++) {
                        double angle = (i * 2.3999632297) % TURN;
                        double vertical = (i + .5) / 23 - 1;
                        double radial = Math.sqrt(1 - vertical * vertical);
                        Vec3 normal = new Vec3(Math.cos(angle) * radial, vertical, Math.sin(angle) * radial);
                        var spark = point.add(normal.scale(payload.radius() * .99));
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE, spark.x, spark.y, spark.z,
                            normal.x * .07, normal.y * .07, normal.z * .07);
                    }
                }
                shockStrength = (float)Math.max(0, 1 - point.distanceTo(mc.gameRenderer.getMainCamera().getPosition()) / 16);
                if (!freeze) shockStrength = (float)Math.max(0, 1 - point.distanceTo(mc.gameRenderer.getMainCamera().getPosition()) / 30);
                shockStart = now;
                openingKick = !freeze;
                frozen = freeze;
                sound(freeze ? "freeze" : "opening", point, freeze ? 1.35f : 1.28f, freeze ? 1.02f : 1f);
                var random = mc.level.random;
                if (!freeze) {
                    for (int i = 0; i < 76; i++) {
                        double angle = i * 2.3999632297;
                        double rise = .07 + .30 * random.nextDouble();
                        double speed = (.20 + .29 * random.nextDouble()) * (.75 + payload.radius() * .045);
                        var particle = i % 3 == 0 ? net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK
                            : net.minecraft.core.particles.ParticleTypes.END_ROD;
                        mc.level.addParticle(particle, point.x, point.y, point.z,
                            Math.cos(angle) * speed, rise, Math.sin(angle) * speed);
                    }
                    for (int i = 0; i < 19; i++) {
                        double angle = i * TURN / 19;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE,
                            point.x + Math.cos(angle) * .52, point.y - .38, point.z + Math.sin(angle) * .52,
                            Math.cos(angle) * .12, .04, Math.sin(angle) * .12);
                    }
                }
                for (int i = 0; i < 124; i++) {
                    Vec3 dir = new Vec3(random.nextGaussian(), random.nextGaussian() * .68, random.nextGaussian()).normalize();
                    double r = .15 + payload.radius() * random.nextFloat() * .83;
                    Vec3 p = point.add(dir.scale(r));
                    int color = (i & 3) == 0 ? INK : (freeze ? PAPER : ORANGE);
                    mc.level.addParticle(new DustParticleOptions(new Vector3f(((color >> 16) & 255) / 255f,
                        ((color >> 8) & 255) / 255f, (color & 255) / 255f), .86f),
                        p.x, p.y, p.z, 0, 0, 0);
                }
            }
            case 3, 9, 10 -> { if (own) mc.setScreen(new DecisionScreen(payload.kind() == 9, payload.kind() == 10)); }
            case 4 -> {
                MOUNTS.put(payload.owner(), new Mount(point, now + TAKE, false));
                if (payload.radius() == 3) sound("impact", point, .7f, 1.08f);
            }
            case 5 -> {
                MOUNTS.remove(payload.owner());
                DOMES.remove(payload.owner());
                if (own && mc.screen instanceof DecisionScreen) mc.setScreen(null);
            }
            case 6, 8 -> {
                if (own) {
                    previousCamera = mc.options.getCameraType();
                    mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                    replayStarted = now;
                    reverseReplay = payload.kind() == 8;
                }
            }
            case 7 -> { if (own) leaveReplay(mc); }
            default -> { }
        }
    }

    private static void sound(String event, Vec3 p, float volume, float pitch) {
        var id = EvidenceCamera.id(event);
        Minecraft.getInstance().level.playLocalSound(p.x, p.y, p.z, SoundEvent.createVariableRangeEvent(id),
            SoundSource.PLAYERS, volume, pitch, false);
    }

    /** Anticipation followed by a much faster release and eased follow-through. */
    public static float overhead(Player player, float partialTick) {
        if (player.isUsingItem() && player.getUseItem().is(EvidenceCamera.CAMERA.get())) {
            float progress = Mth.clamp((player.getTicksUsingItem() + partialTick) / 11f, 0, 1);
            return -(progress * progress * (3 - 2 * progress));
        }
        Long began = RELEASES.get(player.getUUID());
        if (began == null) return 0;
        float t = (System.nanoTime() - began) / 350_000_000f;
        if (t >= 1) {
            RELEASES.remove(player.getUUID());
            return 0;
        }
        if (t < .26f) {
            float phase = t / .26f;
            return Mth.lerp(phase * phase, -1f, .78f);
        }
        return .78f * Mth.square((1f - t) / .74f);
    }

    private static void drawWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        resetDimensionEffects(mc);
        long now = System.nanoTime();
        MOUNTS.values().removeIf(mount -> now >= mount.until);
        DOMES.values().removeIf(dome -> now - dome.start > TAKE + DECISION + SECOND);
        WAVES.removeIf(wave -> now - wave.start >= 980_000_000L);
        var stack = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        Vec3 camera = event.getCamera().getPosition();
        stack.pushPose();
        try {
            stack.translate(-camera.x, -camera.y, -camera.z);
            for (Mount mount : MOUNTS.values()) {
                stack.pushPose();
                stack.translate(mount.point.x, mount.point.y, mount.point.z);
                stack.mulPose(Axis.XP.rotationDegrees(-15));
                stack.scale(.62f, .62f, .62f);
                mc.getItemRenderer().renderStatic(EvidenceCamera.CAMERA.toStack(), ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, stack, buffers, mc.level, 0);
                stack.popPose();
            }
            if (!DOMES.isEmpty()) {
                var ink = buffers.getBuffer(GroundSigil.LAYER);
                for (Dome dome : DOMES.values()) {
                    if (dome.ground == null || dome.frozenAt != 0) continue;
                    double age = (now - dome.start) / (double)SECOND;
                    if (age < 1.55) dome.ground.draw(ink, stack.last(), age);
                    if (age >= .32 && !dome.dustReleased) {
                        dome.dustReleased = true;
                        dome.ground.dust(mc.level, dome.center);
                    }
                }
                buffers.endBatch(GroundSigil.LAYER);
            }
            if (!DOMES.isEmpty() && ChronicleShell.copyScene(mc)) {
                var shell = buffers.getBuffer(ChronicleShell.LAYER);
                for (Dome dome : DOMES.values()) {
                    double age = (now - dome.start) / (double)SECOND;
                    double progress = Mth.clamp(age / .78, 0, 1);
                    double falloff = Mth.clamp((age - .083) / .697, 0, 1);
                    double reach = (1 - Math.pow(1 - falloff, 3.65)) * (dome.radius - .27) + .27;
                    if (progress >= 1 && !dome.settled) {
                        dome.settled = true;
                        if (dome.frozenAt == 0) {
                            sound("settle", dome.center, .96f, 1f);
                            shockStrength = (float)Math.max(0, 1 - dome.center.distanceTo(camera) / 13) * .36f;
                            openingKick = false;
                            shockStart = now;
                        }
                    }
                    float frost = dome.frozenAt == 0 ? 0f : Mth.clamp((now - dome.frozenAt) / 65_000_000f, 0, 1);
                    float charge = age < .083 ? (float)(.16 + .45 * (age / .083)) :
                        (float)(Math.exp(-4.5 * falloff) * (1 - progress));
                    double compression = dome.frozenAt == 0 ? 0 : Math.max(0, 1 - (now - dome.frozenAt) / 210_000_000.0) * .12;
                    ChronicleShell.draw(shell, stack.last(), camera, dome.center, reach - compression, charge, frost, age);
                }
                buffers.endBatch(ChronicleShell.LAYER);
            }
            var layer = RenderType.debugQuads();
            var out = buffers.getBuffer(layer);
            for (Wave wave : WAVES) {
                double progress = (now - wave.start) / 980_000_000.0;
                double radius = .15 + (wave.radius + .65) * (1 - Math.pow(1 - progress, 2.4));
                int alpha = (int)(232 * (1 - progress));
                PoseStack.Pose pose = stack.last();
                ChronicleEffects.draw(out, pose, camera, wave.center, wave.radius, progress, wave.freeze);
                for (int i = 0; i < 96; i++) {
                    int coverage = (int)Math.ceil((1 - progress) * 8);
                    if (PHASES[i & 7] >= coverage) continue;
                    double angle = TURN * i / 96;
                    double next = angle + TURN / 96 * .8;
                    int color = (alpha << 24) | ((i & 3) == 0 ? PAPER & 0xffffff : (wave.freeze ? 0x97ddff : ORANGE & 0xffffff));
                    double height = wave.freeze ? .15 : .06;
                    ringSegment(out, pose, wave.center.add(0, height, 0), angle, next, radius, .17, color, false);
                    ringSegment(out, pose, wave.center, angle, next, radius * .82, .08, color, true);
                }
            }
            buffers.endBatch(layer);
            var refracting = DOMES.values().stream().filter(dome -> {
                double age = (now - dome.start) / (double)SECOND;
                return dome.frozenAt == 0 && age >= .235 && age < 1.36;
            }).toList();
            if (!refracting.isEmpty() && ChronicleShell.copyScene(mc)) {
                var air = buffers.getBuffer(ChronicleShell.AIR);
                for (Dome dome : refracting) {
                    double t = ((now - dome.start) / (double)SECOND - .235) / 1.125;
                    float strength = (float)(Math.min(1, 8 * t) * Math.pow(1 - t, .72) * .83);
                    double reach = dome.radius * (.63 + (1 - Math.pow(1 - t, 2.0)) * .94);
                    ChronicleShell.drawAir(air, stack.last(), event.getCamera(), dome.center, reach, strength);
                }
                buffers.endBatch(ChronicleShell.AIR);
            }
        } finally {
            stack.popPose();
        }
    }

    private static void ringSegment(VertexConsumer out, PoseStack.Pose pose, Vec3 center, double a, double b,
                                    double r, double width, int color, boolean vertical) {
        vertex(out, pose, center, a, r, color, vertical);
        vertex(out, pose, center, b, r, color, vertical);
        vertex(out, pose, center, b, Math.max(0, r - width), color, vertical);
        vertex(out, pose, center, a, Math.max(0, r - width), color, vertical);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, double a, double r, int color, boolean vertical) {
        float u = (float)(Math.cos(a) * r);
        float v = (float)(Math.sin(a) * r);
        out.addVertex(pose, (float)p.x + u, (float)p.y + (vertical ? v : 0), (float)p.z + (vertical ? 0 : v)).setColor(color);
    }

    private static void shake(ViewportEvent.ComputeCameraAngles event) {
        double t = (System.nanoTime() - shockStart) / 580_000_000.0;
        if (t >= 1 || t < 0) return;
        double power = shockStrength * (1 - t) * (1 - t);
        if (openingKick) {
            double kick = Math.sin(Math.min(t * 10, Math.PI)) * Math.exp(-5 * t);
            event.setPitch(event.getPitch() - (float)(3.15 * kick * shockStrength));
            power *= 1.52;
        }
        event.setRoll(event.getRoll() + (float)(2.35 * Math.sin(t * 31) * power));
        event.setPitch(event.getPitch() + (float)(1.45 * Math.sin(t * 22) * power));
        event.setYaw(event.getYaw() + (float)(.62 * Math.sin(t * 26) * power));
    }

    private static void resetDimensionEffects(Minecraft mc) {
        if (effectsLevel == mc.level) return;
        effectsLevel = mc.level;
        MOUNTS.clear();
        WAVES.clear();
        DOMES.clear();
        RELEASES.clear();
    }

    private static void leaveReplay(Minecraft mc) {
        ReplayPlayers.clear();
        replayStarted = 0;
        if (previousCamera != null) {
            mc.options.setCameraType(previousCamera);
            previousCamera = null;
        }
    }

    private static void drawHud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            leaveReplay(mc);
            MOUNTS.clear();
            WAVES.clear();
            DOMES.clear();
            RELEASES.clear();
            return;
        }
        var graphics = event.getGuiGraphics();
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        long now = System.nanoTime();
        float t = (now - shockStart) / 920_000_000f;
        if (frozen && t >= 0 && t < .4f && shockStrength > .09f) {
            int color = frozen ? PAPER : ORANGE;
            int alpha = (int)(190 * (1 - t) * shockStrength);
            int radius = (int)(Math.hypot(width, height) * t * .76);
            for (int y = 0; y < height; y += 5) for (int x = 0; x < width; x += 5) {
                if (PHASES[((x + y) / 5) & 7] >= 5) continue;
                int distance = (int)Math.hypot(x - width * .5, y - height * .5);
                if (Math.abs(distance - radius) > 19) continue;
                if ((x / 5 + 2 * y / 5) % 9 == 0) {
                    graphics.drawString(mc.font, ((x + y) & 1) == 0 ? "1" : "0", x, y, (alpha << 24) | (color & 0xffffff), false);
                } else {
                    graphics.fill(x, y, x+2, y+2, (alpha << 24) | (color & 0xffffff));
                }
            }
        }
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        boolean inStasis = MOUNTS.values().stream().anyMatch(mount ->
            mount.frozen && now < mount.until && mount.point.distanceToSqr(eye) <= 100);
        if (inStasis) {
            // A quiet border after the shockwave keeps the frozen region readable.
            for (int y = 0; y < height; y += 4) {
                for (int x = 0; x < width; x += 4) {
                    int edge = Math.min(Math.min(x, width - x), Math.min(y, height - y));
                    if (edge >= 25 || PHASES[((x + y) / 4) & 7] >= 6 - edge / 5) continue;
                    int opacity = 77 - edge * 2;
                    graphics.fill(x, y, x + 2, y + 2, opacity << 24 | 0xc2e5f5);
                }
            }
        }
        if (mc.player != null && mc.level.dimension().equals(EvidenceCamera.PLAYBACK) && replayStarted != 0) {
            int elapsed = (int)Math.min(15, (now - replayStarted) / SECOND);
            int x = width / 2 - 69;
            graphics.fill(x, 11, x + 138, 31, INK);
            graphics.fill(x, 11, x + 3, 31, ORANGE);
            graphics.drawString(mc.font, reverseReplay ? "REWIND  " + (15 - elapsed) + "/15" : "REPLAY  " + elapsed + "/15", x + 8, 17, PAPER, false);
        }
        if (voting(mc)) drawVote(mc, graphics);
    }

    private static void keys(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        boolean exit = mc.options.keyShift.isDown();
        if (exit && !exitHeld && mc.level != null && mc.level.dimension().equals(EvidenceCamera.PLAYBACK) && replayStarted != 0) {
            PacketDistributor.sendToServer(new CameraPackets.Decision(2));
        }
        exitHeld = exit;
    }

    private static final class DecisionScreen extends Screen {
        private final boolean canRewind;

        private final boolean waiting;

        DecisionScreen(boolean canRewind, boolean waiting) {
            super(Component.literal("Capture complete"));
            this.canRewind = canRewind;
            this.waiting = waiting;
        }

        @Override
        protected void init() {
            int x = width / 2, y = height / 2 + 12;
            var rewind = Button.builder(Component.literal(waiting ? "Awaiting consent" : canRewind ? "Rewind area" : "Rewind preview"),
                b -> choose(0)).bounds(x-109, y, 104, 20).build();
            rewind.active = !waiting;
            addRenderableWidget(rewind);
            addRenderableWidget(Button.builder(Component.literal("Approve clip"), b -> choose(1)).bounds(x+5, y, 104, 20).build());
        }

        private void choose(int n) {
            PacketDistributor.sendToServer(new CameraPackets.Decision(n));
            onClose();
        }

        @Override
        public boolean isPauseScreen() { return false; }

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
            // Keep the world and the freeze readable behind the choices.
        }

        @Override
        public void render(GuiGraphics graphics, int mx, int my, float partial) {
            int x = width / 2, y = height / 2;
            graphics.fill(x-119, y-38, x+119, y+45, INK);
            graphics.fill(x-119, y-38, x+119, y-35, ORANGE);
            for (int i = -111; i < 113; i += 3) if (PHASES[(i + 112) & 7] <= 3) {
                graphics.fill(x+i, y-29, x+i+1, y-26, RUST);
            }
            graphics.drawCenteredString(font, title, x, y-11, PAPER);
            super.render(graphics, mx, my, partial);
        }
    }
}
