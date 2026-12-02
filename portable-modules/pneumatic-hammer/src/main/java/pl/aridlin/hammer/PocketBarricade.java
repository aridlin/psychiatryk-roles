package pl.aridlin.hammer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

final class PocketBarricade extends Item {
    static final double HEIGHT = 1.43;
    static final double WIDTH = 1.0;
    static final double HALF_DEPTH = .105;
    static final int CENTER = 1, LEFT = 0, RIGHT = 2;
    static final int OPEN_TICKS = 24;
    private static final int[] PANEL_READY = {17, 11, 23};

    PocketBarricade(Properties properties) { super(properties); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.pneumatic_hammer.pocket_barricade.controls").withStyle(ChatFormatting.GRAY));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (context.getClickedFace() != Direction.UP || player == null || player.isSpectator()) return InteractionResult.PASS;
        if (!(context.getLevel() instanceof ServerLevel world)) return InteractionResult.SUCCESS;
        BlockPos support = context.getClickedPos();
        Direction facing = player.getDirection();
        var barricade = new Barrier(HammerMod.BARRICADE.get(), world);
        barricade.setPos(support.above().getBottomCenter());
        barricade.getEntityData().set(Barrier.FACING, facing.get2DDataValue());
        int panels = 0;
        for (int i = 0; i < 3; i++) {
            BlockPos foot = support.relative(facing.getClockWise(), i - CENTER);
            AABB box = barricade.panels[i].getBoundingBox();
            if (world.mayInteract(player, foot) && world.mayInteract(player, foot.above())
                && world.getBlockState(foot).isFaceSturdy(world, foot, Direction.UP)
                && world.noCollision(barricade, box) && world.getEntities(barricade, box, Entity::isAlive).isEmpty()) {
                panels |= 1 << i;
            }
        }
        if ((panels & (1 << CENTER)) == 0) return InteractionResult.FAIL;
        barricade.getEntityData().set(Barrier.PANELS, panels);
        barricade.getEntityData().set(Barrier.OPEN_AT, world.getGameTime());
        barricade.returnCase = !player.getAbilities().instabuild;
        if (!world.addFreshEntity(barricade)) return InteractionResult.FAIL;
        context.getItemInHand().consume(1, player);
        HammerMod.sound(world, barricade.position(), SoundEvents.IRON_TRAPDOOR_OPEN, .8F, 1.5F);
        return InteractionResult.CONSUME;
    }

    static EntityHitResult panelAlong(Entity source, Vec3 start, Vec3 end) {
        EntityHitResult result = null;
        double best = start.distanceToSqr(end);
        for (Entity entity : source.level().getEntities(source, new AABB(start, end).inflate(.01),
            e -> e instanceof Panel panel && panel.isPickable())) {
            AABB box = entity.getBoundingBox();
            Vec3 point = box.contains(start) ? start : box.clip(start, end).orElse(null);
            if (point == null) continue;
            double distance = point.distanceToSqr(start);
            if (distance > best) continue;
            result = new EntityHitResult(entity, point);
            best = distance;
        }
        return result;
    }

    static final class Barrier extends Entity {
        private static final EntityDataAccessor<Integer> FACING = SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> PANELS = SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Long> OPEN_AT = SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Long> CLOSE_AT = SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG);
        private static final List<EntityDataAccessor<Long>> BUCKLED = List.of(
            SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG),
            SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG),
            SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG));
        private final Panel[] panels = {new Panel(this, LEFT), new Panel(this, CENTER), new Panel(this, RIGHT)};
        private boolean returnCase = true;

        Barrier(EntityType<? extends Barrier> type, Level level) {
            super(type, level);
            updatePanels();
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            data.define(FACING, Direction.SOUTH.get2DDataValue()).define(PANELS, 0).define(OPEN_AT, 0L).define(CLOSE_AT, -1L);
            BUCKLED.forEach(key -> data.define(key, -1L));
        }

        Direction facing() { return Direction.from2DDataValue(getEntityData().get(FACING)); }
        boolean hasPanel(int index) { return (getEntityData().get(PANELS) & (1 << index)) != 0; }
        long buckleAt(int index) { return getEntityData().get(BUCKLED.get(index)); }
        private long closeAt() { return getEntityData().get(CLOSE_AT); }

        float frame(float partial) {
            long close = closeAt();
            float t = close < 0 ? level().getGameTime() - getEntityData().get(OPEN_AT) + partial
                : OPEN_TICKS - (level().getGameTime() - close + partial);
            return Mth.clamp(t, 0, OPEN_TICKS);
        }

        private boolean solid(int index) {
            return !isRemoved() && hasPanel(index) && buckleAt(index) < 0 && frame(0) >= PANEL_READY[index];
        }

        @Override public boolean isMultipartEntity() { return true; }
        @Override public Panel[] getParts() { return panels; }

        @Override public void setId(int id) {
            super.setId(id);
            if (panels != null) for (int i = 0; i < panels.length; i++) panels[i].setId(id + i + 1);
        }

        @Override public void setPos(double x, double y, double z) {
            super.setPos(x, y, z);
            if (panels != null) updatePanels();
        }

        @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
            super.onSyncedDataUpdated(key);
            if (panels != null && FACING.equals(key)) updatePanels();
        }

        private void updatePanels() {
            Direction axis = facing().getClockWise();
            boolean eastWest = axis.getAxis() == Direction.Axis.X;
            double halfX = eastWest ? WIDTH / 2 : HALF_DEPTH;
            double halfZ = eastWest ? HALF_DEPTH : WIDTH / 2;
            for (int i = 0; i < panels.length; i++) {
                Vec3 at = position().relative(axis, i - CENTER);
                Panel panel = panels[i];
                panel.setPos(at);
                panel.setBoundingBox(new AABB(at.x - halfX, at.y, at.z - halfZ,
                    at.x + halfX, at.y + HEIGHT, at.z + halfZ));
            }
        }

        @Override public boolean isPickable() { return !isRemoved(); }
        @Override public boolean isPushable() { return false; }
        @Override public boolean isAttackable() { return false; }

        private boolean mayUse(Player player) {
            if (!level().mayInteract(player, blockPosition().below())) return false;
            for (int i = 0; i < panels.length; i++) {
                if (hasPanel(i) && !level().mayInteract(player, panels[i].blockPosition().below())) return false;
            }
            return true;
        }

        @Override public InteractionResult interact(Player player, InteractionHand hand) {
            if (!player.isShiftKeyDown() || player.isSpectator() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (closeAt() >= 0 || frame(0) < OPEN_TICKS || !mayUse(player)) return InteractionResult.FAIL;
            if (!level().isClientSide) {
                getEntityData().set(CLOSE_AT, level().getGameTime());
                HammerMod.sound(level(), position(), SoundEvents.IRON_TRAPDOOR_CLOSE, .86F, .83F);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        private boolean buckle(int index, ServerPlayer player, Vec3 contact) {
            if (!(level() instanceof ServerLevel world) || !solid(index)
                || !world.mayInteract(player, panels[index].blockPosition().below())) return false;
            getEntityData().set(BUCKLED.get(index), world.getGameTime());
            HammerMod.sound(world, contact, SoundEvents.IRON_GOLEM_DAMAGE, 1.45F, .68F);
            world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()),
                contact.x, contact.y, contact.z, 22, .22, .20, .16, .22);
            return true;
        }

        @Override public void tick() {
            super.tick();
            if (level().isClientSide) return;
            long time = level().getGameTime();
            if (closeAt() >= 0) {
                long age = time - closeAt();
                if (age == 8 || age == 15) HammerMod.sound(level(), position(), SoundEvents.CHAIN_PLACE, .68F, 1.2F);
                if (age >= OPEN_TICKS) {
                    HammerMod.sound(level(), position(), SoundEvents.STONE_BUTTON_CLICK_OFF, .5F, 1.9F);
                    packUp();
                }
                return;
            }
            int age = (int)(time - getEntityData().get(OPEN_AT));
            if (age == 5) HammerMod.sound(level(), position(), SoundEvents.PISTON_EXTEND, .64F, 1.3F);
            for (int i = 0; i < 3; i++) {
                if (hasPanel(i) && age == PANEL_READY[i]) HammerMod.sound(level(), panels[i].position(),
                    SoundEvents.ANVIL_PLACE, .92F, 1.05F - age * .011F);
            }
            if (tickCount % 10 == 0 && !level().getBlockState(blockPosition().below())
                .isFaceSturdy(level(), blockPosition().below(), Direction.UP)) packUp();
        }

        private void packUp() {
            if (returnCase) spawnAtLocation(HammerMod.POCKET_BARRICADE.get());
            discard();
        }

        @Override protected void readAdditionalSaveData(CompoundTag data) {
            getEntityData().set(FACING, data.getInt("Facing"));
            getEntityData().set(PANELS, data.getInt("Panels") & 7);
            getEntityData().set(OPEN_AT, data.getLong("OpenAt"));
            getEntityData().set(CLOSE_AT, data.contains("CloseAt") ? data.getLong("CloseAt") : -1L);
            for (int i = 0; i < 3; i++) {
                String key = "Buckled" + i;
                getEntityData().set(BUCKLED.get(i), data.contains(key) ? data.getLong(key) : -1L);
            }
            returnCase = data.getBoolean("ReturnCase");
        }

        @Override protected void addAdditionalSaveData(CompoundTag data) {
            data.putInt("Facing", getEntityData().get(FACING));
            data.putInt("Panels", getEntityData().get(PANELS));
            data.putLong("OpenAt", getEntityData().get(OPEN_AT));
            data.putLong("CloseAt", closeAt());
            for (int i = 0; i < 3; i++) data.putLong("Buckled" + i, buckleAt(i));
            data.putBoolean("ReturnCase", returnCase);
        }
    }

    static final class Panel extends PartEntity<Barrier> {
        private final int index;

        Panel(Barrier barrier, int index) {
            super(barrier);
            this.index = index;
        }

        @Override public boolean isPickable() { return getParent().solid(index); }
        @Override public boolean canBeCollidedWith() { return isPickable(); }
        @Override public boolean isPushable() { return false; }
        @Override public boolean isAttackable() { return false; }
        @Override public InteractionResult interact(Player player, InteractionHand hand) { return getParent().interact(player, hand); }

        boolean buckle(ServerPlayer player, Vec3 contact) { return getParent().buckle(index, player, contact); }

        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {}
        @Override protected void readAdditionalSaveData(CompoundTag data) {}
        @Override protected void addAdditionalSaveData(CompoundTag data) {}
    }
}
