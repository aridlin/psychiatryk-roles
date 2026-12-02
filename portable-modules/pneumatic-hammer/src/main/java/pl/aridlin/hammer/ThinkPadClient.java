package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class ThinkPadClient {
    private static final ResourceLocation DESKTOP = HammerMod.id("textures/thinkpad/desktop.png");
    private static final ResourceLocation LOADING = HammerMod.id("textures/thinkpad/loading.png");
    private static final ResourceLocation FAILED = HammerMod.id("textures/thinkpad/failed.png");
    private static final Map<UUID, Playing> ACTIVE = new HashMap<>();
    private static final double MAX_DISTANCE = 16;
    private static final int MAX_VIDEOS = 2;

    private record Visible(ThinkPad.Playback info, Vec3 point) {}

    private ThinkPadClient() {}

    static void install(IEventBus mod) {
        mod.addListener((EntityRenderersEvent.RegisterRenderers event) ->
            event.registerEntityRenderer(HammerMod.PLACED_THINKPAD.get(), PlacedRenderer::new));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> refresh());
    }

    private static void refresh() {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null) {
            for (var player : ACTIVE.values()) player.close();
            ACTIVE.clear();
            return;
        }
        var viewer = client.player.position();
        var candidates = new ArrayList<Visible>();
        for (var other : client.level.players()) {
            if (other.distanceToSqr(viewer) > MAX_DISTANCE * MAX_DISTANCE) continue;
            add(candidates, other.getMainHandItem(), other.getEyePosition());
            add(candidates, other.getOffhandItem(), other.getEyePosition());
        }
        for (var laptop : client.level.getEntitiesOfClass(ThinkPad.Placed.class, client.player.getBoundingBox().inflate(MAX_DISTANCE))) {
            if (laptop.distanceToSqr(viewer) <= MAX_DISTANCE * MAX_DISTANCE) {
                add(candidates, laptop.laptop(), laptop.position().add(0, .35, 0));
            }
        }
        candidates.sort(Comparator.comparingDouble(candidate -> candidate.point.distanceToSqr(viewer)));
        var nearby = new HashSet<UUID>();
        for (var candidate : candidates) {
            UUID id = candidate.info.session();
            if (!nearby.add(id)) continue;
            var player = ACTIVE.computeIfAbsent(id, ignored -> new Playing(candidate));
            player.source = candidate;
            player.tick();
            if (nearby.size() == MAX_VIDEOS) break;
        }
        ACTIVE.entrySet().removeIf(entry -> {
            if (nearby.contains(entry.getKey())) return false;
            // Keep the stream briefly while place / pickup packets move the same stack.
            if (++entry.getValue().absent < 10) return false;
            entry.getValue().close();
            return true;
        });
    }

    private static void add(ArrayList<Visible> list, ItemStack laptop, Vec3 position) {
        var playback = ThinkPad.playback(laptop);
        if (playback != null) list.add(new Visible(playback, position));
    }

    private static final class Playing {
        private Visible source;
        private final ThinkPadStream stream;
        private final ResourceLocation id;
        private DynamicTexture texture;
        private Speakers speakers;
        private int absent;

        Playing(Visible source) {
            this.source = source;
            stream = new ThinkPadStream(source.info);
            id = HammerMod.id("thinkpad/frame_" + source.info.session());
        }

        void tick() {
            absent = 0;
            if (stream.start()) {
                speakers = new Speakers(this);
                Minecraft.getInstance().getSoundManager().play(speakers);
            }
            var image = stream.picture();
            if (image == null) return;
            if (texture == null) {
                texture = new DynamicTexture(image);
                Minecraft.getInstance().getTextureManager().register(id, texture);
            } else {
                texture.setPixels(image);
                texture.upload();
            }
        }

        void close() {
            stream.close();
            if (speakers != null) speakers.stopPlaying();
            if (texture != null) Minecraft.getInstance().getTextureManager().release(id);
        }
    }

    private static final class Speakers extends AbstractTickableSoundInstance {
        private final Playing player;

        Speakers(Playing player) {
            super(HammerMod.THINKPAD_SPEAKERS.get(), SoundSource.RECORDS, RandomSource.create());
            this.player = player;
            volume = .7F;
            pitch = 1;
            tick();
        }

        void stopPlaying() { stop(); }

        @Override public void tick() {
            if (player.stream.ended() || player.stream.failed()) {
                stop();
                return;
            }
            Vec3 position = player.source.point;
            x = position.x;
            y = position.y;
            z = position.z;
        }

        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
            return CompletableFuture.completedFuture(player.stream.speaker());
        }
    }

    static void open(net.minecraft.world.InteractionHand hand, ThinkPad.Placed laptop) {
        var client = Minecraft.getInstance();
        if (client.player == null || client.screen != null) return;
        int slot = hand == net.minecraft.world.InteractionHand.OFF_HAND ? 40 : client.player.getInventory().selected;
        client.setScreen(new ThinkPadScreen(laptop, slot));
    }

    record Display(ResourceLocation desktop, ResourceLocation movie) {}

    static Display textures(ItemStack stack) {
        var state = ThinkPad.playback(stack);
        Playing session = state == null ? null : ACTIVE.get(state.session());
        ResourceLocation background = DESKTOP;
        if (session != null) {
            if (session.stream.failed()) background = FAILED;
            else if (session.texture == null && !session.stream.ended()) background = LOADING;
        }
        return new Display(background, session == null || session.texture == null ? null : session.id);
    }

    public static void screen(ItemStack stack, PoseStack pose, MultiBufferSource buffers) {
        if (!ThinkPad.isLaptop(stack)) return;
        Display state = textures(stack);
        display(pose, buffers, state.desktop, 1.32F, 2.2F, 14.68F, 10.02F, 1.667F);
        if (state.movie != null) display(pose, buffers, state.movie, 4.65F, 2.78F, 14.00F, 8.04F, 1.68F);
    }

    private static void display(PoseStack pose, MultiBufferSource buffers, ResourceLocation texture,
                                float left, float bottom, float right, float top, float depth) {
        var vertices = buffers.getBuffer(RenderType.entityCutout(texture));
        for (int corner = 0; corner < 4; corner++) {
            boolean u = corner == 1 || corner == 2, upper = corner >= 2;
            vertices.addVertex(pose.last(), (u ? right : left) / 16F, (upper ? top : bottom) / 16F, depth / 16F)
                .setColor(-1).setUv(u ? 1 : 0, upper ? 0 : 1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 0, 1);
        }
    }

    private static final class PlacedRenderer extends EntityRenderer<ThinkPad.Placed> {
        PlacedRenderer(EntityRendererProvider.Context context) { super(context); }

        @Override
        public void render(ThinkPad.Placed pad, float yaw, float tick, PoseStack pose, MultiBufferSource buffers, int packedLight) {
            pose.pushPose();
            pose.translate(0, .5, 0);
            pose.mulPose(Axis.YP.rotationDegrees(180 - pad.getYRot()));
            Minecraft.getInstance().getItemRenderer().renderStatic(
                pad.laptop(), ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY, pose, buffers, pad.level(), 0);
            pose.popPose();
        }

        @Override public ResourceLocation getTextureLocation(ThinkPad.Placed pad) { return DESKTOP; }
    }
}
