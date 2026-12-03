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
    static final double WINDOW_TOP = 2.13;
    static final float STEP_HEIGHT = .49F;
    static final double WIDTH = 1.0;
    static final double HALF_DEPTH = .105;
    static final int CENTER = 1, LEFT = 0, RIGHT = 2;
    static final int LOW_STEP = 3, HIGH_STEP = 4;
    static final int OPEN_TICKS = 60;
    private static final int CLOSING_RELEASE = 8;
    static final int CLOSE_TICKS = OPEN_TICKS + CLOSING_RELEASE;
    static final int STEP_READY = 29;
    private static final int[] PANEL_START = {25, 3, 36};
    private static final int[] PANEL_READY = {47, 18, 58};

    static int panelStart(int index) { return PANEL_START[index]; }
    static int panelReady(int index) { return PANEL_READY[index]; }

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
        int windows = 0;
        for (int i = 0; i < 3; i++) {
            BlockPos foot = support.relative(facing.getClockWise(), i - CENTER);
            AABB box = barricade.panels[i].getBoundingBox();
            if (world.mayInteract(player, foot) && world.mayInteract(player, foot.above())
                && world.getBlockState(foot).isFaceSturdy(world, foot, Direction.UP)
                && hasRoom(world, barricade, box)) {
                panels |= 1 << i;
                AABB over = new AABB(box.minX, box.maxY, box.minZ, box.maxX,
                    barricade.getY() + WINDOW_TOP, box.maxZ);
                if (world.mayInteract(player, foot.above(3)) && hasRoom(world, barricade, over)) windows |= 1 << i;
            }
        }
        if ((panels & (1 << CENTER)) == 0) return InteractionResult.FAIL;
        barricade.getEntityData().set(Barrier.PANELS, panels);
        barricade.getEntityData().set(Barrier.WINDOWS, windows);
        BlockPos stoolFloor = support.relative(facing.getOpposite());
        AABB topStep = barricade.panels[HIGH_STEP].getBoundingBox();
        AABB standingRoom = topStep.expandTowards(0, 1.8, 0);
        if (world.mayInteract(player, stoolFloor) && world.mayInteract(player, stoolFloor.above())
            && world.mayInteract(player, stoolFloor.above(2)) && world.mayInteract(player, stoolFloor.above(3))
            && world.getBlockState(stoolFloor).isFaceSturdy(world, stoolFloor, Direction.UP)
            && hasRoom(world, barricade, barricade.panels[LOW_STEP].getBoundingBox())
            && hasRoom(world, barricade, standingRoom)) {
            barricade.getEntityData().set(Barrier.STOOL, true);
        }
        barricade.getEntityData().set(Barrier.OPEN_AT, world.getGameTime());
        barricade.returnCase = !player.getAbilities().instabuild;
        barricade.packedCase = context.getItemInHand().copyWithCount(1);
        if (!world.addFreshEntity(barricade)) return InteractionResult.FAIL;
        context.getItemInHand().consume(1, player);
        HammerMod.sound(world, barricade.position(), SoundEvents.STONE_BUTTON_CLICK_ON, .67F, 1.45F);
        return InteractionResult.CONSUME;
    }

    private static boolean hasRoom(ServerLevel world, Barrier barrier, AABB box) {
        return world.noCollision(barrier, box) && world.getEntities(barrier, box, Entity::isAlive).isEmpty();
    }

    static EntityHitResult panelAlong(Entity source, Vec3 start, Vec3 end) {
        EntityHitResult result = null;
        double best = start.distanceToSqr(end);
        for (Entity entity : source.level().getEntities(source, new AABB(start, end).inflate(.01),
            e -> e instanceof Panel panel && panel.index < LOW_STEP && panel.isPickable())) {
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
        private static final EntityDataAccessor<Integer> WINDOWS = SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Boolean> STOOL = SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.BOOLEAN);
        private static final EntityDataAccessor<Long> OPEN_AT = SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Long> CLOSE_AT = SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG);
        private static final List<EntityDataAccessor<Long>> BUCKLED = List.of(
            SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG),
            SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG),
            SynchedEntityData.defineId(Barrier.class, EntityDataSerializers.LONG));
        private final Panel[] panels = {new Panel(this, LEFT), new Panel(this, CENTER), new Panel(this, RIGHT),
            new Panel(this, LOW_STEP), new Panel(this, HIGH_STEP)};
        private boolean returnCase = true;
        private boolean refundOnFold;
        private ItemStack packedCase = ItemStack.EMPTY;

        Barrier(EntityType<? extends Barrier> type, Level level) {
            super(type, level);
            updatePanels();
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            data.define(FACING, Direction.SOUTH.get2DDataValue()).define(PANELS, 0).define(WINDOWS, 0)
                .define(STOOL, false).define(OPEN_AT, 0L).define(CLOSE_AT, -1L);
            BUCKLED.forEach(key -> data.define(key, -1L));
        }

        Direction facing() { return Direction.from2DDataValue(getEntityData().get(FACING)); }
        boolean hasPanel(int index) { return (getEntityData().get(PANELS) & (1 << index)) != 0; }
        boolean hasWindow(int index) { return (getEntityData().get(WINDOWS) & (1 << index)) != 0; }
        boolean hasStool() { return getEntityData().get(STOOL); }
        long buckleAt(int index) { return getEntityData().get(BUCKLED.get(index)); }
        private long closeAt() { return getEntityData().get(CLOSE_AT); }

        float frame(float partial) {
            long close = closeAt();
            float t = close < 0 ? level().getGameTime() - getEntityData().get(OPEN_AT) + partial
                : CLOSE_TICKS - (level().getGameTime() - close + partial);
            return Mth.clamp(t, 0, OPEN_TICKS);
        }

        boolean panelDetached(int index) { return buckleAt(index) >= 0; }

        private boolean solid(int index) {
            if (isRemoved()) return false;
            if (index >= LOW_STEP) return hasStool() && frame(0) >= STEP_READY;
            return hasPanel(index) && !panelDetached(index) && frame(0) >= PANEL_READY[index];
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
            if (panels != null && (FACING.equals(key) || WINDOWS.equals(key))) updatePanels();
        }

        private void updatePanels() {
            Direction axis = facing().getClockWise();
            boolean eastWest = axis.getAxis() == Direction.Axis.X;
            double halfX = eastWest ? WIDTH / 2 : HALF_DEPTH;
            double halfZ = eastWest ? HALF_DEPTH : WIDTH / 2;
            for (int i = 0; i < 3; i++) {
                Vec3 at = position().relative(axis, i - CENTER);
                placePart(i, at, halfX, hasWindow(i) ? WINDOW_TOP : HEIGHT, halfZ);
            }
            double stepHalfX = eastWest ? .28 : .127;
            double stepHalfZ = eastWest ? .127 : .28;
            Direction rear = facing().getOpposite();
            placePart(LOW_STEP, position().relative(rear, .68), stepHalfX, STEP_HEIGHT, stepHalfZ);
            placePart(HIGH_STEP, position().relative(rear, .43), stepHalfX, STEP_HEIGHT * 2, stepHalfZ);
        }

        private void placePart(int index, Vec3 point, double halfX, double height, double halfZ) {
            Panel part = panels[index];
            part.setPos(point);
            part.setBoundingBox(new AABB(point.x - halfX, point.y, point.z - halfZ,
                point.x + halfX, point.y + height, point.z + halfZ));
        }

        @Override public boolean isPickable() { return !isRemoved(); }
        @Override public boolean isPushable() { return false; }
        @Override public boolean isAttackable() { return false; }

        private boolean mayUse(Player player) {
            if (!level().mayInteract(player, blockPosition().below())) return false;
            for (int i = 0; i < 3; i++) {
                if (hasPanel(i) && !level().mayInteract(player, panels[i].blockPosition().below())) return false;
            }
            return !hasStool() || level().mayInteract(player, blockPosition().below().relative(facing().getOpposite()));
        }

        @Override public InteractionResult interact(Player player, InteractionHand hand) {
            if (!player.isShiftKeyDown() || player.isSpectator() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (closeAt() >= 0 || frame(0) < OPEN_TICKS || !mayUse(player)) return InteractionResult.FAIL;
            if (!level().isClientSide) {
                refundOnFold = !player.isCreative();
                getEntityData().set(CLOSE_AT, level().getGameTime());
                HammerMod.sound(level(), position(), SoundEvents.IRON_TRAPDOOR_OPEN, .78F, .94F);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        private boolean detach(int index, ServerPlayer player, Vec3 contact, Vec3 launch) {
            if (!(level() instanceof ServerLevel world) || !solid(index)
                || !world.mayInteract(player, panels[index].blockPosition().below())) return false;
            var debris = new BarricadeDebris(HammerMod.BARRICADE_DEBRIS.get(), world);
            debris.launch(panels[index].position(), facing(), hasWindow(index), contact, launch);
            if (!world.addFreshEntity(debris)) return false;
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
                if (age == 3 || age == 8) HammerMod.sound(level(), position(), SoundEvents.CHAIN_PLACE, .66F, 1.12F);
                if (age >= CLOSE_TICKS) {
                    HammerMod.sound(level(), position(), SoundEvents.IRON_TRAPDOOR_CLOSE, .65F, 1.31F);
                    HammerMod.sound(level(), position(), SoundEvents.STONE_BUTTON_CLICK_OFF, .55F, 1.7F);
                    packUp();
                } else if (age > CLOSING_RELEASE) {
                    mechanismSounds(CLOSE_TICKS - (int)age, true);
                }
                return;
            }
            long age = time - getEntityData().get(OPEN_AT);
            if (age <= OPEN_TICKS) mechanismSounds((int)age, false);
            if (tickCount % 10 == 0 && !level().getBlockState(blockPosition().below())
                .isFaceSturdy(level(), blockPosition().below(), Direction.UP)) packUp();
        }

        private void mechanismSounds(int frame, boolean closing) {
            switch (frame) {
                case 3, 6 -> HammerMod.sound(level(), position(), SoundEvents.IRON_TRAPDOOR_OPEN, .57F, 1.18F);
                case 8, 24 -> HammerMod.sound(level(), position(), SoundEvents.PISTON_EXTEND, .64F, 1.20F);
                case 9, 12, 15, 23, 29, 34, 41, 46, 53 -> {
                    var sound = closing ? SoundEvents.PISTON_CONTRACT : SoundEvents.CHAIN_PLACE;
                    HammerMod.sound(level(), position(), sound, .46F, 1.10F + (frame % 3) * .13F);
                }
                default -> { }
            }
            for (int i = 0; i < 3; i++) {
                if (!hasPanel(i) || panelDetached(i)) continue;
                Vec3 at = panels[i].position();
                int phase = (frame - panelStart(i)) * 20 / (panelReady(i) - panelStart(i));
                if (frame == panelStart(i) + 4 || frame == panelReady(i) - 3) {
                    HammerMod.sound(level(), at, SoundEvents.IRON_TRAPDOOR_CLOSE, .48F, 1.32F - phase * .012F);
                }
                if (frame == PANEL_READY[i]) {
                    HammerMod.sound(level(), at, closing ? SoundEvents.CHAIN_PLACE : SoundEvents.ANVIL_PLACE,
                        closing ? .55F : .89F, 1.06F - i * .12F);
                }
            }
        }

        private void packUp() {
            if (closeAt() >= 0 ? refundOnFold : returnCase) {
                spawnAtLocation(packedCase.isEmpty() ? new ItemStack(HammerMod.POCKET_BARRICADE.get()) : packedCase.copy());
            }
            discard();
        }

        @Override protected void readAdditionalSaveData(CompoundTag data) {
            getEntityData().set(FACING, data.getInt("Facing"));
            getEntityData().set(PANELS, data.getInt("Panels") & 7);
            getEntityData().set(WINDOWS, data.getInt("Windows") & 7);
            getEntityData().set(STOOL, data.getBoolean("Stool"));
            long opened = data.getLong("OpenAt");
            long closed = data.contains("CloseAt") ? data.getLong("CloseAt") : -1L;
            if (!data.getBoolean("MechanicalSequence")) {
                long now = level().getGameTime();
                opened = now - Math.clamp(now - opened, 0, 24) * OPEN_TICKS / 24;
                if (closed >= 0) closed = now - Math.clamp(now - closed, 0, 24) * CLOSE_TICKS / 24;
            }
            getEntityData().set(OPEN_AT, opened);
            getEntityData().set(CLOSE_AT, closed);
            for (int i = 0; i < 3; i++) {
                String key = "Buckled" + i;
                getEntityData().set(BUCKLED.get(i), data.contains(key) ? data.getLong(key) : -1L);
            }
            returnCase = data.getBoolean("ReturnCase");
            refundOnFold = data.contains("RefundOnFold") ? data.getBoolean("RefundOnFold") : returnCase;
            packedCase = ItemStack.parseOptional(registryAccess(), data.getCompound("PackedCase"));
        }

        @Override protected void addAdditionalSaveData(CompoundTag data) {
            data.putBoolean("MechanicalSequence", true);
            data.putInt("Facing", getEntityData().get(FACING));
            data.putInt("Panels", getEntityData().get(PANELS));
            data.putInt("Windows", getEntityData().get(WINDOWS));
            data.putBoolean("Stool", hasStool());
            data.putLong("OpenAt", getEntityData().get(OPEN_AT));
            data.putLong("CloseAt", closeAt());
            for (int i = 0; i < 3; i++) data.putLong("Buckled" + i, buckleAt(i));
            data.putBoolean("ReturnCase", returnCase);
            data.putBoolean("RefundOnFold", refundOnFold);
            if (!packedCase.isEmpty()) data.put("PackedCase", packedCase.save(registryAccess()));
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

        boolean detach(ServerPlayer player, Vec3 contact, Vec3 launch) {
            return getParent().detach(index, player, contact, launch);
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {}
        @Override protected void readAdditionalSaveData(CompoundTag data) {}
        @Override protected void addAdditionalSaveData(CompoundTag data) {}
    }
}
