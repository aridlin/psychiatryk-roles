package pl.aridlin.hammer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class FoldingChair extends Item {
    FoldingChair(Properties properties) { super(properties); }

    public static boolean isChair(ItemStack stack) { return stack.getItem() instanceof FoldingChair; }
    static boolean hasCutout(ItemStack stack) { return stack.is(HammerMod.FONDLING_CHAIR.get()); }

    @Override public int getEnchantmentValue() { return 12; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.chair.controls").withStyle(ChatFormatting.GRAY));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (context.getClickedFace() != Direction.UP || player == null || player.isSpectator()
            || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(context.getLevel() instanceof ServerLevel world)) return InteractionResult.SUCCESS;
        var support = context.getClickedPos();
        if (!world.mayInteract(player, support) || !world.getBlockState(support).isFaceSturdy(world, support, Direction.UP)) {
            return InteractionResult.FAIL;
        }
        Vec3 position = context.getClickedPos().above().getBottomCenter();
        Seat seat = new Seat(HammerMod.CHAIR_SEAT.get(), world);
        seat.setPos(position);
        seat.setYRot(Math.round(player.getYRot() / 90F) * 90F);
        if (!world.noCollision(seat) || !world.getEntities(seat, seat.getBoundingBox()).isEmpty()) return InteractionResult.FAIL;
        ItemStack stack = context.getItemInHand();
        seat.setChair(stack.copyWithCount(1));
        if (!world.addFreshEntity(seat)) return InteractionResult.FAIL;
        stack.consume(1, player);
        HammerMod.sound(world, position, SoundEvents.IRON_TRAPDOOR_OPEN, 1, 1.24F);
        return InteractionResult.CONSUME;
    }

    public static final class Seat extends Entity {
        private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(Seat.class, EntityDataSerializers.ITEM_STACK);

        Seat(EntityType<? extends Seat> type, Level level) { super(type, level); }
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) { data.define(ITEM, ItemStack.EMPTY); }
        private void setChair(ItemStack item) { getEntityData().set(ITEM, item); }
        ItemStack chair() { return getEntityData().get(ITEM); }
        @Override public boolean isPickable() { return !isRemoved(); }
        @Override public boolean isPushable() { return false; }
        @Override protected boolean canAddPassenger(Entity rider) { return rider instanceof Player && !isVehicle(); }

        @Override protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float partialTick) {
            return new Vec3(0, .48, .02).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
        }

        @Override public InteractionResult interact(Player player, InteractionHand hand) {
            if (player.isSpectator() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (player.isShiftKeyDown()) {
                if (isVehicle()) return InteractionResult.PASS;
                if (!level().isClientSide()) {
                    if (!player.isCreative()) {
                        var recovered = chair().copy();
                        player.getInventory().add(recovered);
                        if (!recovered.isEmpty()) spawnAtLocation(recovered);
                    }
                    HammerMod.sound(level(), position(), SoundEvents.IRON_TRAPDOOR_CLOSE, .86F, 1.19F);
                    discard();
                }
                return InteractionResult.sidedSuccess(level().isClientSide());
            }
            if (isVehicle() || player.isPassenger()) return InteractionResult.PASS;
            if (!level().isClientSide() && !player.startRiding(this)) return InteractionResult.FAIL;
            return InteractionResult.sidedSuccess(level().isClientSide());
        }

        @Override public void tick() {
            super.tick();
            if (!level().isClientSide() && tickCount % 10 == 0) {
                var support = blockPosition().below();
                if (!level().getBlockState(support).isFaceSturdy(level(), support, Direction.UP)) {
                    if (!chair().isEmpty()) spawnAtLocation(chair());
                    discard();
                }
            }
        }

        @Override protected void readAdditionalSaveData(CompoundTag data) {
            setChair(ItemStack.parseOptional(registryAccess(), data.getCompound("Chair")));
        }

        @Override protected void addAdditionalSaveData(CompoundTag data) {
            data.put("Chair", chair().saveOptional(registryAccess()));
        }
    }
}
