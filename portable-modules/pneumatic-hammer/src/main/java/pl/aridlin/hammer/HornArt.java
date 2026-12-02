package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import org.joml.Matrix4f;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.common.NeoForge;

public final class HornArt {
    private static final ResourceLocation GRAIN = HammerMod.id("textures/item/white.png");
    private static final RenderType SOLID = RenderType.entityCutoutNoCull(GRAIN);
    private static final RenderType GLASS = RenderType.entityTranslucent(GRAIN);
    private static final Map<HornOBoom.Mounted, VialLiquid.Motion> LOADING_LIQUID = new WeakHashMap<>();
    private static final Map<ItemStack, EnumMap<ItemDisplayContext, VialLiquid.Motion>> ITEM_LIQUID = new WeakHashMap<>();
    private static final ResourceLocation BRASS_TEXTURE = HammerMod.id("textures/item/horn_patinated_brass.png");
    private static final RenderType METAL = RenderType.entityCutoutNoCull(BRASS_TEXTURE);
    private static final int SIDES = 24;
    private static final int BRASS = 0xffffe8be;
    private static final float VIAL_LENGTH = .49F;
    private static final float PORT = -.45F;
    private static final float PORT_Y = .29F;
    private static final float[] GLASS_RADII = {.036F, .042F, .052F, .065F, .065F, .065F, .053F, .001F};
    private static final float[] GLASS_DEPTH = {.064F, .10F, .13F, .16F, .37F, .44F, .47F, VIAL_LENGTH};
    private static final int LIP = 0xffffcc65;
    private static final int DARK_BRASS = 0xff916020;

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(HammerMod.MOUNTED_HORN.get(), Renderer::new);
            event.registerEntityRenderer(HammerMod.THROWN_VIAL.get(), context -> new ThrownItemRenderer<>(context, 1, false));
        });
        bus.addListener((RegisterShadersEvent event) -> VialLiquid.register(event));
        bus.addListener(HornArt::itemRenderers);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, HornArt::tap);
    }

    private static void tap(InteractionKeyMappingTriggered event) {
        var client = Minecraft.getInstance();
        if (!event.isAttack() || client.player == null || client.gameMode == null
            || !HammerMod.isHammer(client.player.getMainHandItem())
            || !(client.hitResult instanceof EntityHitResult hit)
            || !(hit.getEntity() instanceof HornOBoom.Mounted)) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        client.gameMode.attack(client.player, hit.getEntity());
        client.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    private static class Renderer extends EntityRenderer<HornOBoom.Mounted> {
        Renderer(EntityRendererProvider.Context context) { super(context); }

        @Override public ResourceLocation getTextureLocation(HornOBoom.Mounted entity) { return GRAIN; }

        @Override public void render(HornOBoom.Mounted horn, float yaw, float partialTick, PoseStack stack,
                                     MultiBufferSource buffers, int light) {
            stack.pushPose();
            try {
                stack.mulPose(Axis.YP.rotationDegrees(horn.modelYaw()));
                if (horn.floor()) {
                    stack.scale(HornOBoom.Mounted.FLOOR_SCALE, HornOBoom.Mounted.FLOOR_SCALE, HornOBoom.Mounted.FLOOR_SCALE);
                    stack.mulPose(Axis.XP.rotationDegrees(90));
                }
                long gameTime = horn.level().getGameTime();
                float age = horn.blastAt() < 0 ? -1 : gameTime - horn.blastAt() + partialTick;
                if (age >= 0 && age < 15) {
                    float force = 1 - age / 15;
                    stack.translate(.10F * force * Mth.sin(age * 2.7F), .055F * force * Mth.cos(age * 3.2F), -.10F * force);
                    stack.mulPose(Axis.ZP.rotationDegrees(Mth.sin(age * 2.8F) * 9 * force));
                }
                stack.translate(0, .13F, -.20F);
                VertexConsumer metal = buffers.getBuffer(METAL);
                bell(stack.last(), metal, light);
                stickers(horn.hornItem(),stack,buffers,light,false);
                if (horn.loadedAt() >= 0) {
                    float t = Mth.clamp((gameTime - horn.loadedAt() + partialTick) / HornOBoom.Mounted.LOAD_TICKS, 0, 1);
                    Vec3 grip = vialPosition(t, horn.level().getEntity(horn.loader()) instanceof Player player
                        && left(player, horn.loadingHand()));
                    stack.translate(grip.x, grip.y, grip.z);
                    float pinch = smooth(Mth.clamp((t - .22F) / .12F, 0, 1));
                    var motion = LOADING_LIQUID.computeIfAbsent(horn, key -> new VialLiquid.Motion());
                    var up = horn.floor() ? new Vector3f(0, 0, -1) : new Vector3f(0, 1, 0);
                    var displacement = new Vector3f((float)grip.x, (float)grip.y, (float)grip.z);
                    float port = (float)(PORT - grip.z);
                    vial(stack.last(), buffers, light, port, pinch, port + .002F,
                        motion.update(up, displacement, null, System.nanoTime()));
                }
            } finally {
                stack.popPose();
            }
            super.render(horn, yaw, partialTick, stack, buffers, light);
        }
    }

    private static void itemRenderers(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    var mc = Minecraft.getInstance();
                    renderer = new BlockEntityWithoutLevelRenderer(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels()) {
                        @Override public void renderByItem(ItemStack item, ItemDisplayContext display, PoseStack stack,
                                                           MultiBufferSource buffers, int light, int overlay) {
                            stack.pushPose();
                            stack.translate(.5, .5, .5);
                            if (item.is(HammerMod.HORN_O_BOOM.get())) {
                                bell(stack.last(), buffers.getBuffer(METAL), light);
                                stickers(item,stack,buffers,light,false);
                            } else {
                                stack.translate(0, 0, -VIAL_LENGTH / 2);
                                vial(stack.last(), buffers, light, 0, 0, VIAL_LENGTH, itemSurface(item, display, stack.last().pose()));
                                stickers(item,stack,buffers,light,true);
                            }
                            stack.popPose();
                        }
                    };
                }
                return renderer;
            }
        }, HammerMod.HORN_O_BOOM.get(), HammerMod.TNT_VIAL.get());
    }

    private static final float[] DEPTH = {PORT, -.40F, -.33F, -.24F, -.14F, -.03F, .08F, .20F,
        .31F, .42F, .54F, .65F, .73F, .79F, .83F};
    private static final float[] HEIGHT = {PORT_Y, .29F, .29F, .27F, .22F, .13F, .025F, -.07F,
        -.12F, -.128F, -.105F, -.066F, -.029F, -.008F, 0};
    private static final float[] RADIUS = {.080F, .081F, .071F, .076F, .081F, .093F, .111F, .138F,
        .179F, .224F, .287F, .369F, .465F, .527F, .532F};

    static StickerMesh stickerMesh(boolean vial) {
        var capture=new StickerMesh.Capture();
        var pose=new PoseStack();
        pose.translate(.5,.5,.5);
        if (!vial) bell(pose.last(),capture,0);
        else {
            pose.translate(0,0,-VIAL_LENGTH/2);
            sleeve(pose.last(),capture,vialRing(0,.047F,0,0),vialRing(.069F,.043F,0,0),-1,0);
            for (int i=1;i<GLASS_DEPTH.length;i++) {
                sleeve(pose.last(),capture,vialRing(GLASS_DEPTH[i-1],GLASS_RADII[i-1],0,0),
                    vialRing(GLASS_DEPTH[i],GLASS_RADII[i],0,0),-1,0);
            }
        }
        return capture.finish();
    }

    private static void stickers(ItemStack item,PoseStack pose,MultiBufferSource buffers,int light,boolean vial) {
        if (!StickerData.present(item)) return;
        var model=Minecraft.getInstance().getItemRenderer().getModel(item,null,null,0);
        pose.pushPose();
        pose.translate(-.5,-.5,-.5+(vial?VIAL_LENGTH/2:0));
        StickerClient.drawMesh(pose,buffers,item,StickerClient.surface(item,model),light,-1);
        pose.popPose();
    }

    private static void bell(PoseStack.Pose pose, VertexConsumer out, int light) {
        for (int i = 1; i < DEPTH.length; i++) {
            float u0 = (DEPTH[i - 1] - PORT) / (.83F - PORT);
            float u1 = (DEPTH[i] - PORT) / (.83F - PORT);
            int color = i == 1 || i >= DEPTH.length - 2 ? LIP : BRASS;
            sleeve(pose, out, hornRing(i - 1, RADIUS[i - 1], u0), hornRing(i, RADIUS[i], u1), color, light);
        }
        int end = DEPTH.length - 1;
        var rim = hornRing(end, .484F, .99F);
        sleeve(pose, out, hornRing(end, .532F, 1), rim, LIP, light);
        for (int i = end - 1; i >= 3; i--) {
            var next = hornRing(i, RADIUS[i] * .81F, (DEPTH[i] - PORT) / (.83F - PORT));
            sleeve(pose, out, rim, next, DARK_BRASS, light);
            rim = next;
        }
        sleeve(pose, out, rim, hornRing(3, 0, .22F), DARK_BRASS, light);
        var lip = hornRing(0, .054F, .02F);
        sleeve(pose, out, hornRing(0, .080F, 0), lip, LIP, light);
        sleeve(pose, out, lip, new Ring(0, PORT_Y, PORT + .082F, .038F, 0, .06F), DARK_BRASS, light);
    }

    private static Ring hornRing(int i, float radius, float v) {
        int before = Math.max(0, i - 1), after = Math.min(DEPTH.length - 1, i + 1);
        float pitch = i == 0 || i == DEPTH.length - 1 ? 0
            : (float)Math.atan2(HEIGHT[after] - HEIGHT[before], DEPTH[after] - DEPTH[before]);
        return new Ring(0, HEIGHT[i], DEPTH[i], radius, pitch, v);
    }

    private static Vec3 vialPosition(float t, boolean left) {
        float align = smooth(Mth.clamp(t / .25F, 0, 1));
        float press = Mth.clamp((t - .24F) / .63F, 0, 1);
        // Brief resistance as the shoulder of the glass finds the narrower brass bore.
        float feed = .53F * smooth(Mth.clamp(press / .57F, 0, 1))
            + .47F * smooth(Mth.clamp((press - .45F) / .55F, 0, 1));
        return new Vec3((left ? -.22F : .22F) * (1 - align),
            PORT_Y - .24F * (1 - align), PORT - VIAL_LENGTH - .18F * (1 - align) + .445F * feed);
    }

    private static boolean left(Player player, InteractionHand hand) {
        return (player.getMainArm() == HumanoidArm.LEFT) == (hand == InteractionHand.MAIN_HAND);
    }

    private static HornOBoom.Mounted loading(Player player, float partial) {
        for (var horn : player.level().getEntitiesOfClass(HornOBoom.Mounted.class, player.getBoundingBox().inflate(3))) {
            if (horn.loader() == player.getId() && horn.loadedAt() >= 0
                && player.level().getGameTime() - horn.loadedAt() + partial < HornOBoom.Mounted.LOAD_TICKS) return horn;
        }
        return null;
    }

    private static Vec3 grip(Player player, HornOBoom.Mounted horn, float partial) {
        float t = Mth.clamp((player.level().getGameTime() - horn.loadedAt() + partial) / HornOBoom.Mounted.LOAD_TICKS, 0, 1);
        boolean left = left(player, horn.loadingHand());
        Vec3 offset = vialPosition(t, left).add(left ? .032 : -.032, .114, -.173);
        Vec3 touch = horn.position().add(horn.modelOffset(offset));
        Vec3 rest = player.getEyePosition(partial).add(new Vec3(left ? .32 : -.32, -.87, .21)
            .yRot(-player.yBodyRot * Mth.DEG_TO_RAD));
        return touch.lerp(rest, smooth(Mth.clamp((t - .87F) / .13F, 0, 1)));
    }

    public static boolean firstPerson(AbstractClientPlayer player, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        var horn = loading(player, partial);
        if (horn == null) return false;
        var mc = Minecraft.getInstance();
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return false;
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 delta = grip(player, horn, partial).subtract(camera.getPosition());
        var target = new Quaternionf(camera.rotation()).conjugate().transform(new Vector3f((float)delta.x, (float)delta.y, (float)delta.z));
        HammerClient.drawingGrip = true;
        try {
            HammerClient.firstArm(renderer, player, target, left(player, horn.loadingHand()), buffers, light, pose.last().pose());
        } finally {
            HammerClient.drawingGrip = false;
        }
        return true;
    }

    public static boolean thirdPerson(Player player, PlayerModel<?> model, float partial) {
        var horn = loading(player, partial);
        if (horn == null) return false;
        boolean left = left(player, horn.loadingHand());
        float bodyYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        Vec3 offset = grip(player, horn, partial).subtract(player.getPosition(partial)).yRot(bodyYaw * Mth.DEG_TO_RAD);
        var arm = left ? model.leftArm : model.rightArm;
        var dir = new Vector3f((float)offset.x - arm.x / 16F, 1.501F - (float)offset.y - arm.y / 16F,
            -(float)offset.z - arm.z / 16F);
        if (dir.lengthSquared() < .0001F) return false;
        arm.yScale = Mth.clamp(dir.length() / .625F, .78F, 1.9F);
        dir.normalize();
        var angles = new Quaternionf().rotationTo(0, 1, 0, dir.x, dir.y, dir.z).getEulerAnglesZYX(new Vector3f());
        arm.xRot = angles.x;
        arm.yRot = angles.y;
        arm.zRot = angles.z;
        (left ? model.leftSleeve : model.rightSleeve).copyFrom(arm);
        return true;
    }

    public static boolean suppressThirdItem(Player player, ItemStack item, ItemDisplayContext display) {
        if (!item.is(HammerMod.TNT_VIAL.get())) return false;
        if (display != ItemDisplayContext.THIRD_PERSON_LEFT_HAND && display != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) return false;
        var horn = loading(player, 0);
        return horn != null && left(player, horn.loadingHand()) == (display == ItemDisplayContext.THIRD_PERSON_LEFT_HAND);
    }

    private static Vector3f itemSurface(ItemStack item, ItemDisplayContext display, Matrix4f pose) {
        var inverse = new Matrix4f(pose).invert();
        var mc = Minecraft.getInstance();
        var up = new Vector3f(0, display == ItemDisplayContext.GUI ? -1 : 1, 0);
        if (display != ItemDisplayContext.GUI && mc.gameRenderer.getMainCamera().isInitialized()) {
            new Quaternionf(mc.gameRenderer.getMainCamera().rotation()).conjugate().transform(up);
        }
        var position = pose.getTranslation(new Vector3f());
        var motions = ITEM_LIQUID.computeIfAbsent(item, key -> new EnumMap<>(ItemDisplayContext.class));
        var motion = motions.computeIfAbsent(display, key -> new VialLiquid.Motion());
        return motion.update(inverse.transformDirection(up).normalize(), position, inverse, System.nanoTime());
    }

    private static void vial(PoseStack.Pose pose, MultiBufferSource buffers, int light, float port, float pressure,
                             float cut, Vector3f up) {
        var solid = buffers.getBuffer(SOLID);
        if (cut > 0) {
            sleeve(pose, solid, vialRing(0, 0, port, 0), vialRing(0, .047F, port, 0), 0xffd0a167, light);
            float corkEnd = Math.min(.069F, cut);
            sleeve(pose, solid, vialRing(0, .047F, port, 0),
                vialRing(corkEnd, Mth.lerp(corkEnd / .069F, .047F, .043F), port, 0), 0xffa66d3a, light);
        }
        VialLiquid.draw(pose, buffers, light, port, pressure, cut, up);
        var glass = buffers.getBuffer(GLASS);
        final int samples = 44;
        for (int i = 1; i <= samples; i++) {
            float a = Mth.lerp((i - 1F) / samples, GLASS_DEPTH[0], VIAL_LENGTH);
            if (a >= cut) break;
            float b = Math.min(Mth.lerp(i / (float)samples, GLASS_DEPTH[0], VIAL_LENGTH), cut);
            sleeve(pose, glass, vialRing(a, glassRadius(a), port, pressure), vialRing(b, glassRadius(b), port, pressure),
                0x66bdeeff, light);
        }
        if (cut > .066F) {
            float collarEnd = Math.min(.086F, cut);
            sleeve(pose, glass, vialRing(.066F, .039F, port, pressure),
                vialRing(collarEnd, Mth.lerp((collarEnd - .066F) / .020F, .039F, .046F), port, pressure), 0xaaf2fdff, light);
        }
    }

    static float glassRadius(float z) {
        for (int i = 1; i < GLASS_DEPTH.length; i++) {
            if (z <= GLASS_DEPTH[i]) {
                float t = (z - GLASS_DEPTH[i-1]) / (GLASS_DEPTH[i] - GLASS_DEPTH[i-1]);
                return Mth.lerp(t, GLASS_RADII[i-1], GLASS_RADII[i]);
            }
        }
        return 0;
    }

    private static Ring vialRing(float z, float radius, float port, float pressure) {
        float pinch = pressure * inletPressure(z, port);
        return new Ring(0, 0, z, radius * (1 - .42F * pinch), 0, z / VIAL_LENGTH);
    }

    static float inletPressure(float z, float port) {
        return smooth(Math.max(0, 1 - Math.abs(z - port) / .093F));
    }

    private static float smooth(float v) { return v * v * (3 - 2 * v); }

    private record Ring(float x, float y, float z, float radius, float pitch, float v) {}

    private static void sleeve(PoseStack.Pose pose, VertexConsumer out, Ring from, Ring to, int color, int light) {
        for (int i = 0; i < SIDES; i++) {
            float a = i * Mth.TWO_PI / SIDES;
            float b = (i + 1) * Mth.TWO_PI / SIDES;
            vertex(pose, out, a, from, i, color, light);
            vertex(pose, out, b, from, i + 1, color, light);
            vertex(pose, out, b, to, i + 1, color, light);
            vertex(pose, out, a, to, i, color, light);
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, float a, Ring ring, int u, int color, int light) {
        float x = Mth.cos(a), y = Mth.sin(a);
        float ny = y * Mth.cos(ring.pitch), nz = -y * Mth.sin(ring.pitch);
        float glow = .72F + .28F * Math.max(0, y);
        int red = (int)(((color >> 16) & 255) * glow), green = (int)(((color >> 8) & 255) * glow);
        int blue = (int)((color & 255) * glow);
        out.addVertex(pose, ring.x + x * ring.radius, ring.y + ny * ring.radius, ring.z + nz * ring.radius)
            .setColor(red, green, blue, color >>> 24).setUv(u / (float)SIDES, ring.v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, x, ny, nz);
    }
}
