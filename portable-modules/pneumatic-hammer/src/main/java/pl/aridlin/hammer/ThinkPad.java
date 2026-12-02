package pl.aridlin.hammer;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.commands.Commands;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

final class ThinkPad extends Item {
    private static final String KEY = "ThinkPadPlayback";
    private static final Pattern YOUTUBE_ID = Pattern.compile("[a-zA-Z0-9_-]{11}");
    private static final String CONTROLS = "Use /thinkpad play <YouTube URL> or /thinkpad stop";
    private static final double REACH = 4.5;
    record Playback(UUID session, String video, long startedAt) {}

    ThinkPad(Properties properties) { super(properties); }

    static boolean isLaptop(ItemStack stack) { return stack.getItem() instanceof ThinkPad; }

    static Playback playback(ItemStack stack) {
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        if (!isLaptop(stack) || custom == null || !custom.contains(KEY)) return null;
        var data = custom.copyTag().getCompound(KEY);
        String video = data.getString("Video");
        return data.hasUUID("Session") && YOUTUBE_ID.matcher(video).matches()
            ? new Playback(data.getUUID("Session"), video, data.getLong("Start")) : null;
    }

    private static ItemStack setVideo(ItemStack original, String video) {
        ItemStack next = original.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, next, tag -> {
            if (video == null) {
                tag.remove(KEY);
            } else {
                var data = new CompoundTag();
                data.putString("Video", video);
                data.putUUID("Session", UUID.randomUUID());
                data.putLong("Start", System.currentTimeMillis() + 1500);
                tag.put(KEY, data);
            }
        });
        return next;
    }

    static String videoId(String input) {
        String link = input.strip();
        if (YOUTUBE_ID.matcher(link).matches()) return link;
        try {
            URI uri = URI.create(link);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                || uri.getPort() != -1 || uri.getHost() == null) return null;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            String path = uri.getRawPath();
            String id = null;
            if (host.equals("youtu.be") && path.startsWith("/")) {
                id = path.substring(1);
            } else if (List.of("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com").contains(host)) {
                if (path.equals("/watch") && uri.getRawQuery() != null) {
                    for (String part : uri.getRawQuery().split("&")) {
                        if (part.startsWith("v=")) {
                            id = part.substring(2);
                            break;
                        }
                    }
                } else if (path.startsWith("/shorts/") || path.startsWith("/live/")) {
                    id = path.substring(path.lastIndexOf('/') + 1);
                }
            }
            return id != null && YOUTUBE_ID.matcher(id).matches() ? id : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("thinkpad")
            .then(Commands.literal("play").then(Commands.argument("video", StringArgumentType.greedyString())
                .executes(ctx -> {
                    var source = ctx.getSource();
                    String id = videoId(StringArgumentType.getString(ctx, "video"));
                    if (id == null) {
                        source.sendFailure(Component.literal("Paste a YouTube video URL."));
                        return 0;
                    }
                    return select(source.getPlayerOrException(), id);
                })))
            .then(Commands.literal("stop").executes(ctx -> select(ctx.getSource().getPlayerOrException(), null))));
    }

    private static int select(ServerPlayer player, String id) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (isLaptop(stack)) {
                player.setItemInHand(hand, setVideo(stack, id));
                return 1;
            }
        }
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(REACH));
        var target = ProjectileUtil.getEntityHitResult(player, eye, end,
            player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
            entity -> entity instanceof Placed, REACH * REACH);
        if (target != null && target.getEntity() instanceof Placed pad
            && pad.canEdit(player) && player.hasLineOfSight(pad)) {
            pad.setLaptop(setVideo(pad.laptop(), id));
            return 1;
        }
        player.sendSystemMessage(Component.literal("Hold a ThinkPad or look at one you placed."));
        return 0;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) player.displayClientMessage(Component.literal(CONTROLS), true);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null || player.isSpectator() || context.getClickedFace() != Direction.UP) {
            return InteractionResult.PASS;
        }
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        var support = context.getClickedPos();
        if (!level.mayInteract(player, support)
            || !level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)) return InteractionResult.FAIL;
        var laptop = new Placed(HammerMod.PLACED_THINKPAD.get(), level);
        laptop.setPos(support.above().getBottomCenter());
        laptop.setYRot(Math.round(player.getYRot() / 90F) * 90F);
        laptop.owner = player.getUUID();
        if (!level.noCollision(laptop) || !level.getEntities(laptop, laptop.getBoundingBox(), Entity::isAlive).isEmpty()) {
            return InteractionResult.FAIL;
        }
        ItemStack original = context.getItemInHand();
        laptop.setLaptop(original.copyWithCount(1));
        if (!level.addFreshEntity(laptop)) return InteractionResult.FAIL;
        original.shrink(1);
        HammerMod.sound(level, laptop.position(), SoundEvents.IRON_TRAPDOOR_OPEN, .32F, 1.65F);
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> text, TooltipFlag flag) {
        text.add(Component.literal(CONTROLS));
        text.add(Component.literal("Use on a surface to place. Sneak-use the laptop to pick it up."));
    }

    static final class Placed extends Entity {
        private static final EntityDataAccessor<ItemStack> ITEM =
            SynchedEntityData.defineId(Placed.class, EntityDataSerializers.ITEM_STACK);
        private UUID owner;

        Placed(EntityType<? extends Placed> type, Level level) { super(type, level); }
        ItemStack laptop() { return entityData.get(ITEM); }
        void setLaptop(ItemStack laptop) { entityData.set(ITEM, laptop); }

        boolean canEdit(Player player) {
            return !player.isSpectator() && (owner == null || owner.equals(player.getUUID()) || player.hasPermissions(2));
        }

        @Override public boolean isPickable() { return !isRemoved(); }
        @Override public boolean isPushable() { return false; }
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) { data.define(ITEM, ItemStack.EMPTY); }

        @Override public InteractionResult interact(Player player, InteractionHand hand) {
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!player.isShiftKeyDown()) {
                if (level().isClientSide) player.displayClientMessage(Component.literal(CONTROLS), true);
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
            if (!level().isClientSide) {
                if (!canEdit(player) || !player.getInventory().add(laptop().copy())) return InteractionResult.FAIL;
                discard();
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        @Override public void tick() {
            super.tick();
            if (!level().isClientSide && tickCount % 10 == 0) {
                var support = blockPosition().below();
                if (!level().getBlockState(support).isFaceSturdy(level(), support, Direction.UP)) {
                    if (!laptop().isEmpty()) spawnAtLocation(laptop());
                    discard();
                }
            }
        }

        @Override protected void readAdditionalSaveData(CompoundTag data) {
            setLaptop(ItemStack.parseOptional(registryAccess(), data.getCompound("ThinkPad")));
            owner = data.hasUUID("Owner") ? data.getUUID("Owner") : null;
        }

        @Override protected void addAdditionalSaveData(CompoundTag data) {
            data.put("ThinkPad", laptop().saveOptional(registryAccess()));
            if (owner != null) data.putUUID("Owner", owner);
        }
    }
}
