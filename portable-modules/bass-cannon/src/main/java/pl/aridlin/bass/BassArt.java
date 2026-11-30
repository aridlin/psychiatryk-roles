package pl.aridlin.bass;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import pl.aridlin.bass.client.BassModels;

public final class BassArt {
    public static final int GRINDER_OVERLAY_U = 14;
    public static final int GRINDER_OVERLAY_V = 6;
    private static final Map<Integer, Long> SNIPS = new HashMap<>();
    private static final Map<Integer, Movement> MOUNTED = new HashMap<>();
    private static final Map<Integer, Grip> GRIPS = new HashMap<>();
    private static LivingEntity heldBy;
    private static final long MILLIS = 1_000_000L;
    private record Movement(long start, int windup) {}
    private record Grip(long since, int duration, long until) {
        boolean visibleAt(LivingEntity entity, long tick) {
            return tick <= until || (entity.deathTime > 0 && tick <= until + 20);
        }
    }

    static void register(IEventBus bus) {
        bus.addListener(BassArt::items);
        bus.addListener(BassArt::blockEntities);
    }

    private static void blockEntities(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BassMod.BOX_ENTITY.get(), context -> new CabinetRenderer());
    }

    private static void items(RegisterClientExtensionsEvent event) {
        var extension = new IClientItemExtensions() {
            private ItemModel renderer;

            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new ItemModel(Minecraft.getInstance());
                return renderer;
            }
        };
        event.registerItem(extension, BassMod.SCISSORS.get(), BassMod.BOX_ITEM.get());
    }

    public static void heldBy(LivingEntity entity) {
        heldBy = entity;
    }

    public static boolean scissors(ItemStack item) {
        return item.is(BassMod.SCISSORS.get());
    }

    static void snip(int entity) {
        SNIPS.put(entity, System.nanoTime());
    }

    static void arm(int scooter, int ticks) {
        MOUNTED.put(scooter, new Movement(System.nanoTime(), ticks * 50));
    }

    static void fired(int scooter) {
        MOUNTED.put(scooter, new Movement(System.nanoTime(), 0));
    }

    static void grind(int entity, long since, int duration, long tick) {
        GRIPS.put(entity, new Grip(since, duration, tick + 3));
    }

    public static boolean grinderRed(LivingEntity entity) {
        Grip grip = GRIPS.get(entity.getId());
        return grip != null && grip.visibleAt(entity, entity.level().getGameTime());
    }

    public static void grinderPose(LivingEntity entity,float partial,PoseStack pose) {
        Grip grip = GRIPS.get(entity.getId());
        if (grip == null) return;
        long tick = entity.level().getGameTime();
        if (!grip.visibleAt(entity, tick)) return;
        float age = tick - grip.since + partial;
        float descent = ease(age / grip.duration);
        if (entity.deathTime > 0) {
            descent = Mth.lerp(ease((entity.deathTime + partial) / 5), descent, 1);
        }
        float tuck = ease(age / 7);
        float drop = .55f + Math.min(.75f, entity.getBbHeight() * .4f);
        pose.translate(0, -drop * descent, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(age * 1.04f) * tuck * (1 - descent) * 3.2f));
        float side = Mth.lerp(tuck, 1, Math.min(.83f, .48f / entity.getBbWidth()));
        float buriedHeight = Math.min(.32f, .34f / entity.getBbHeight());
        float fold = ease((descent - .40f) / .60f);
        pose.scale(side, Mth.lerp(fold, 1, buriedHeight), side);
    }

    static void expire() {
        long now = System.nanoTime();
        SNIPS.values().removeIf(start -> now - start > 550 * MILLIS);
        MOUNTED.values().removeIf(move -> now - move.start > (650 + move.windup) * MILLIS);
        var level = Minecraft.getInstance().level;
        if (level != null) GRIPS.values().removeIf(grip -> level.getGameTime() > grip.until + 20);
    }

    static void clear() {
        SNIPS.clear();
        MOUNTED.clear();
        GRIPS.clear();
        heldBy = null;
    }

    private static float snipAge(ItemDisplayContext display) {
        LivingEntity actor = heldBy;
        if (actor == null && display.firstPerson()) actor = Minecraft.getInstance().player;
        if (actor == null) return Float.POSITIVE_INFINITY;
        Long start = SNIPS.get(actor.getId());
        return start == null ? Float.POSITIVE_INFINITY : (System.nanoTime() - start) / (float)MILLIS;
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float snipAngle(float age) {
        if (age < 75) return Mth.lerp(ease(age / 75), 13, 30);
        if (age < 128) return Mth.lerp(ease((age - 75) / 53), 30, .4f);
        if (age < 174) return .4f;
        return Mth.lerp(ease((age - 174) / 215), .4f, 13);
    }

    private static float coneKick(float ticksSinceDischarge) {
        if (ticksSinceDischarge < 0 || ticksSinceDischarge > 14) return 0;
        return -.048f * (float)(Math.exp(-ticksSinceDischarge * .29) * Math.cos(ticksSinceDischarge * 2.15));
    }

    static void drawMounted(int id, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Movement move = MOUNTED.get(id);
        float kick = 0;
        int lamps = 0;
        if (move != null) {
            float age = (System.nanoTime() - move.start) / (float)MILLIS;
            if (age < move.windup) {
                kick = .044f * ease(age / move.windup);
                lamps = 2;
            } else {
                kick = coneKick((age - move.windup) / 50);
                lamps = age - move.windup < 100 ? 3 : 0;
            }
        }
        BassModels.mounted(pose,buffers,light,overlay,kick,lamps);
    }

    private static final class ItemModel extends BlockEntityWithoutLevelRenderer {
        ItemModel(Minecraft minecraft) {
            super(minecraft.getBlockEntityRenderDispatcher(), minecraft.getEntityModels());
        }

        @Override public void renderByItem(ItemStack item, ItemDisplayContext display, PoseStack pose,
                                            MultiBufferSource buffers, int light, int overlay) {
            if (scissors(item)) {
                float age = snipAge(display);
                pose.pushPose();
                if (display.firstPerson() && age < 395) {
                    float impulse = (float)Math.sin(Math.PI * Mth.clamp(age / 395, 0, 1));
                    pose.translate(0, impulse*.034, -impulse*.13);
                    pose.mulPose(Axis.XP.rotationDegrees(-8 * impulse));
                }
                BassModels.scissors(pose,buffers,light,overlay,snipAngle(age));
                pose.popPose();
            } else {
                BassModels.boombox(pose,buffers,light,overlay,0,0,0,true);
            }
        }
    }

    private static final class CabinetRenderer implements BlockEntityRenderer<BoomboxEntity> {
        @Override public void render(BoomboxEntity box, float partial, PoseStack pose,
                                     MultiBufferSource buffers, int light, int overlay) {
            if (box.getLevel() == null) return;
            float realTick = (box.getLevel().getGameTime() % 3600) + partial;
            double age = box.getLevel().getGameTime() - box.clientFiredAt + partial;
            double wait = box.clientFireAt - box.getLevel().getGameTime() - partial;
            boolean filling = box.hasVisual(BoomboxEntity.LOADED);
            boolean running = box.hasVisual(BoomboxEntity.ACTIVE) || box.hasVisual(BoomboxEntity.ECHO);
            boolean charging = wait > 0 && wait <= BoomboxEntity.WINDUP;
            float kick = charging ? .046f * ease(1 - (float)wait / BoomboxEntity.WINDUP) : coneKick((float)age);
            if (running && !charging && age > 14) kick -= .006f * Mth.sin(realTick * 1.9f);
            int lamps = age >= 0 && age < 2.5 ? 3 : charging ? 2 : filling ? 1 : 0;
            pose.pushPose();
            pose.translate(.5,0,.5);
            pose.mulPose(Axis.YP.rotationDegrees(180 - box.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot()));
            pose.translate(-.5,0,-.5);
            BassModels.boombox(pose,buffers,light,overlay,kick,running ? realTick * 29 : 0,lamps,true);
            pose.popPose();
        }
    }
}
