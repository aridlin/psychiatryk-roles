package pl.aridlin.hammer;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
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
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class SurveyTripod extends Item {
    SurveyTripod(Properties properties) { super(properties); }

    static CompoundTag selection(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound("Survey");
    }

    private static void setSelection(ItemStack stack, CompoundTag selection) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.put("Survey", selection));
    }

    static SurveyPlan selected(ItemStack stack, Level level) {
        CompoundTag tag = selection(stack);
        return level.dimension().location().toString().equals(tag.getString("Dimension"))
            ? SurveyPlan.read(tag.getCompound("Plan")) : null;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
        var world = player.serverLevel();
        var stack = context.getItemInHand();
        var pos = context.getClickedPos();
        var face = context.getClickedFace();
        if (player.isSpectator() || !player.mayBuild() || !world.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (player.isShiftKeyDown()) return deploy(player, stack, pos, face);
        var data = selection(stack);
        String dimension = world.dimension().location().toString();
        if (!dimension.equals(data.getString("Dimension")) || !data.contains("First") || data.contains("Plan")) {
            data = new CompoundTag();
            data.putString("Dimension", dimension);
            data.putLong("First", pos.asLong());
            data.putInt("Face", face.get3DDataValue());
            setSelection(stack, data);
            message(player, "first");
        } else {
            var plan = SurveyPlan.between(BlockPos.of(data.getLong("First")), pos, face, 1);
            if (data.getInt("Face") != face.get3DDataValue() || plan == null) {
                message(player, "corner");
                return InteractionResult.FAIL;
            }
            data.put("Plan", plan.save());
            setSelection(stack, data);
            message(player, "size", plan.width(), plan.height(), plan.depth());
        }
        world.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .55F, 1.35F);
        return InteractionResult.CONSUME;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        var plan = selected(stack, level);
        if (plan == null) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            var data = selection(stack);
            int depth = (plan.depth() + (player.isShiftKeyDown() ? SurveyPlan.LIMIT - 2 : 0)) % SurveyPlan.LIMIT + 1;
            data.put("Plan", new SurveyPlan(plan.origin(), plan.face(), plan.width(), plan.height(), depth).save());
            setSelection(stack, data);
            message(player, "size", plan.width(), plan.height(), depth);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static InteractionResult deploy(ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        var world = player.serverLevel();
        var plan = selected(stack, world);
        if (plan == null) {
            message(player, "mark");
            return InteractionResult.FAIL;
        }
        var feet = pos.above();
        var position = Vec3.atBottomCenterOf(feet);
        if (face != Direction.UP || plan.contains(pos) || plan.contains(feet) || !plan.canReach(position)
            || !world.mayInteract(player, feet) || !world.getBlockState(pos).isFaceSturdy(world, pos, Direction.UP)) {
            message(player, "site");
            return InteractionResult.FAIL;
        }
        var station = HammerMod.SURVEY_STATION.get().create(world);
        if (station == null) return InteractionResult.FAIL;
        station.moveTo(position.x, position.y, position.z, player.getYRot(), 0);
        station.owner = player.getUUID();
        station.item = stack.copyWithCount(1);
        station.getEntityData().set(Station.PLAN, plan.save());
        if (!world.noCollision(station) || !world.addFreshEntity(station)) return InteractionResult.FAIL;
        stack.consume(1, player);
        world.playSound(null, feet, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, .65F, 1.15F);
        message(player, "deploy");
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.survey.controls"));
        lines.add(Component.translatable("pneumatic_hammer.survey.depth"));
    }

    static void message(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("pneumatic_hammer.survey." + key, args), true);
    }

    static final class Station extends Entity {
        private static final EntityDataAccessor<CompoundTag> PLAN =
            SynchedEntityData.defineId(Station.class, EntityDataSerializers.COMPOUND_TAG);
        private static final EntityDataAccessor<Integer> WORK =
            SynchedEntityData.defineId(Station.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Boolean> PAUSED =
            SynchedEntityData.defineId(Station.class, EntityDataSerializers.BOOLEAN);
        private UUID owner;
        private UUID bot;
        private ItemStack item = ItemStack.EMPTY;

        Station(EntityType<? extends Station> type, Level level) {
            super(type, level);
            setNoGravity(true);
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            data.define(PLAN, new CompoundTag());
            data.define(WORK, 0);
            data.define(PAUSED, false);
        }

        SurveyPlan plan() { return SurveyPlan.read(entityData.get(PLAN)); }
        int work() { return entityData.get(WORK); }
        void progress(int index) { entityData.set(WORK, index); }
        boolean paused() { return entityData.get(PAUSED); }
        boolean controls(UUID candidate) { return candidate.equals(owner); }
        boolean linked(UUID candidate) { return candidate.equals(bot); }
        void unlink() { bot = null; }
        Vec3 dock() {
            var front = plan().approach(0).subtract(position()).multiply(1, 0, 1).normalize();
            if (front.lengthSqr() < .01) front = new Vec3(0, 0, 1);
            return position().add(front.scale(.72)).add(0, .22, 0);
        }

        @Override public boolean isPickable() { return !isRemoved(); }

        @Override public InteractionResult interact(Player user, InteractionHand hand) {
            if (level().isClientSide) return InteractionResult.SUCCESS;
            if (!(user instanceof ServerPlayer player) || !controls(player.getUUID()) || user.isSpectator()) {
                return InteractionResult.FAIL;
            }
            var stack = player.getItemInHand(hand);
            var world = player.serverLevel();
            var plan = plan();
            if (plan == null) return InteractionResult.FAIL;
            if (stack.is(HammerMod.SPIDER_DRILL.get())) {
                if (bot != null || work() >= plan.size()) {
                    message(user, bot != null ? "already" : "finished");
                    return InteractionResult.FAIL;
                }
                if (SpiderDrill.output(world, player, this) == null) {
                    message(user, "output");
                    return InteractionResult.FAIL;
                }
                var drill = HammerMod.DRILL_BOT.get().create(world);
                if (drill == null) return InteractionResult.FAIL;
                drill.attach(this, stack, player);
                if (!world.noCollision(drill) || !world.addFreshEntity(drill)) return InteractionResult.FAIL;
                bot = drill.getUUID();
                entityData.set(PAUSED, false);
                stack.consume(1, player);
                world.playSound(null, blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, .65F, 1.5F);
                return InteractionResult.CONSUME;
            }
            if (!stack.isEmpty()) return InteractionResult.PASS;
            if (player.isShiftKeyDown()) {
                if (bot != null) {
                    message(player, "collect");
                    return InteractionResult.FAIL;
                }
                if (!player.isCreative()) {
                    var recovered = item.copy();
                    if (recovered.isEmpty()) {
                        recovered = new ItemStack(HammerMod.SURVEY_TRIPOD.get());
                        var selection = new CompoundTag();
                        selection.putString("Dimension", world.dimension().location().toString());
                        selection.put("Plan", entityData.get(PLAN).copy());
                        setSelection(recovered, selection);
                    }
                    player.getInventory().add(recovered);
                    if (!recovered.isEmpty()) Containers.dropItemStack(world, getX(), getY(), getZ(), recovered);
                }
                discard();
            } else if (bot != null) {
                entityData.set(PAUSED, !paused());
                message(user, paused() ? "paused" : "resumed");
            }
            return InteractionResult.CONSUME;
        }

        @Override protected void addAdditionalSaveData(CompoundTag tag) {
            tag.put("Plan", entityData.get(PLAN).copy());
            tag.putInt("Work", work());
            tag.putBoolean("Paused", paused());
            if (owner != null) tag.putUUID("Owner", owner);
            if (bot != null) tag.putUUID("Bot", bot);
            if (!item.isEmpty()) tag.put("Kit", item.save(registryAccess()));
        }

        @Override protected void readAdditionalSaveData(CompoundTag tag) {
            var plan = SurveyPlan.read(tag.getCompound("Plan"));
            if (plan != null) {
                entityData.set(PLAN, plan.save());
                progress(Math.clamp(tag.getInt("Work"), 0, plan.size()));
            }
            entityData.set(PAUSED, tag.getBoolean("Paused"));
            owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
            bot = tag.hasUUID("Bot") ? tag.getUUID("Bot") : null;
            item = ItemStack.parseOptional(registryAccess(), tag.getCompound("Kit"));
        }
    }
}
