package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

final class SpiderDrill extends Item {
    SpiderDrill(Properties properties) { super(properties); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.survey.bot_controls"));
    }

    record Output(BlockPos position, Container inventory) {}

    static Output output(ServerLevel world, ServerPlayer player, SurveyTripod.Station station) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos pos = station.blockPosition().relative(side);
            if (!world.hasChunkAt(pos) || station.plan().contains(pos) || !world.mayInteract(player, pos)) continue;
            var state = world.getBlockState(pos);
            if (state.getBlock() instanceof ChestBlock chest) {
                // Both halves of a double chest must be outside the cut and accessible.
                var connected = ChestBlock.getConnectedDirection(state);
                if (state.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                    var other = pos.relative(connected);
                    if (station.plan().contains(other) || !world.mayInteract(player, other)) continue;
                }
                var container = ChestBlock.getContainer(chest, state, world, pos, false);
                if (container != null) return new Output(pos, container);
            } else if (state.getBlock() instanceof BarrelBlock && world.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) {
                return new Output(pos, barrel);
            }
        }
        return null;
    }

    static final class Bot extends Entity {
        static final int PARKED = 0, MOVING = 1, BORING = 2, RETURNING = 3, PAUSED = 4, UNLOADING = 5;
        private static final EntityDataAccessor<Integer> MOTION =
            SynchedEntityData.defineId(Bot.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> FACE =
            SynchedEntityData.defineId(Bot.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Boolean> BRACED =
            SynchedEntityData.defineId(Bot.class, EntityDataSerializers.BOOLEAN);
        private static final double HEIGHT_OFFSET = .22;
        private final SimpleContainer cargo = new SimpleContainer(4);
        private final ItemStack bit = new ItemStack(Items.DIAMOND_PICKAXE);
        private UUID owner;
        private UUID station;
        private ItemStack item = ItemStack.EMPTY;
        private boolean noRefund;
        private boolean returning;
        private boolean docked;
        private int waypoint = -1;
        private int stroke;
        private int stuck;
        private BlockState cutting;

        Bot(EntityType<? extends Bot> type, Level level) {
            super(type, level);
            setNoGravity(true);
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            data.define(MOTION, PARKED);
            data.define(FACE, Direction.UP.get3DDataValue());
            data.define(BRACED, false);
        }

        void attach(SurveyTripod.Station tripod, ItemStack stack, ServerPlayer player) {
            owner = player.getUUID();
            station = tripod.getUUID();
            item = stack.copyWithCount(1);
            noRefund = player.isCreative();
            var dock = tripod.dock();
            moveTo(dock.x, dock.y - HEIGHT_OFFSET, dock.z, player.getYRot(), 0);
        }

        int motion() { return entityData.get(MOTION); }
        Direction surface() { return Direction.from3DDataValue(entityData.get(FACE)); }
        boolean braced() { return entityData.get(BRACED); }

        @Override public boolean isPickable() { return !isRemoved(); }

        @Override public void tick() {
            super.tick();
            if (!(level() instanceof ServerLevel world) || station == null || owner == null) return;
            if (!(world.getEntity(station) instanceof SurveyTripod.Station tripod)
                || !tripod.linked(getUUID()) || tripod.plan() == null) {
                idle();
                return;
            }
            ServerPlayer player = world.getServer().getPlayerList().getPlayer(owner);
            if (tripod.paused() || player == null || player.level() != world || player.isSpectator() || !player.mayBuild()) {
                idle();
                return;
            }
            var plan = tripod.plan();
            int cursor = tripod.work();
            if (returning || cursor >= plan.size()) {
                returnHome(world, player, tripod, plan, cursor);
            } else {
                work(world, player, tripod, plan, cursor);
            }
        }

        private void idle() {
            pose(PAUSED, surface(), braced());
        }

        private void pose(int motion, Direction face, boolean brace) {
            entityData.set(MOTION, motion);
            entityData.set(FACE, face.get3DDataValue());
            entityData.set(BRACED, brace);
        }

        private Vec3 center() { return position().add(0, HEIGHT_OFFSET, 0); }

        private boolean move(Vec3 destination, Direction face, int motion) {
            Vec3 delta = destination.subtract(center());
            if (delta.lengthSqr() < .0004) return true;
            Vec3 step = delta.scale(Math.min(1, .085 / delta.length()));
            pose(motion, face, false);
            if (!level().noCollision(this, getBoundingBox().move(step))) return false;
            if ((face == Direction.UP || face == Direction.DOWN) && delta.horizontalDistanceSqr() > .001) {
                setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            }
            setPos(position().add(step));
            return delta.lengthSqr() <= .085 * .085;
        }

        private boolean clearLine(Vec3 destination) {
            Vec3 delta = destination.subtract(center());
            int samples = Math.max(1, (int) Math.ceil(delta.length() / .24));
            for (int i = 1; i <= samples; i++) {
                Vec3 offset = delta.scale(i / (double) samples);
                if (!level().noCollision(this, getBoundingBox().move(offset))) return false;
            }
            return true;
        }

        private void work(ServerLevel world, ServerPlayer player, SurveyTripod.Station tripod, SurveyPlan plan, int cursor) {
            var block = plan.block(cursor);
            if (!world.hasChunkAt(block)) {
                idle();
                return;
            }
            var goal = plan.approach(cursor);
            if (waypoint >= 0 && waypoint < cursor) {
                if (move(plan.approach(waypoint), plan.face(), MOVING)) waypoint++;
                return;
            }
            if (center().distanceToSqr(goal) >= .0004) {
                docked = false;
                var before = position();
                move(goal, plan.face(), MOVING);
                if (before.equals(position())) {
                    if (cursor > 0 && stuck == 0 && clearLine(plan.approach(0))) waypoint = 0;
                    if (++stuck == 20) SurveyTripod.message(player, "route");
                } else stuck = 0;
                return;
            }
            waypoint = -1;
            var state = world.getBlockState(block);
            if (state.isAir()) {
                advance(tripod, cursor);
                return;
            }

            float hardness = state.getDestroySpeed(world, block);
            if (hardness < 0 || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || state.requiresCorrectToolForDrops() && !bit.isCorrectToolForDrops(state)
                || !world.mayInteract(player, block) || !world.getWorldBorder().isWithinBounds(block)) {
                skip(player, tripod, cursor);
                return;
            }

            faceCut(plan.face());
            pose(BORING, plan.face(), true);
            if (state != cutting) {
                cutting = state;
                stroke = 0;
            }
            int duration = Math.clamp(9 + Math.round(hardness * 4), 9, 48);
            ++stroke;
            world.destroyBlockProgress(getId(), block, Math.min(9, stroke * 10 / duration));
            if (stroke % 12 == 1) {
                world.playSound(null, block, HammerMod.RIVET_AIR.get(), SoundSource.BLOCKS, .32F, .78F);
            }
            if (stroke % 6 == 1) {
                var point = plan.point(cursor / plan.area(), plan.column(cursor) + .5, plan.row(cursor) + .5, .04);
                world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), point.x, point.y, point.z,
                    5, .09, .09, .09, .09);
                world.playSound(null, block, state.getSoundType().getHitSound(), SoundSource.BLOCKS, .32F, 1.17F);
            }
            if (stroke < duration) return;
            world.destroyBlockProgress(getId(), block, -1);
            var event = NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world, block, state, player));
            if (event.isCanceled() || world.getBlockState(block) != state) {
                skip(player, tripod, cursor);
                return;
            }
            var drops = Block.getDrops(state, world, block, null, player, bit);
            var held = new ArrayList<ItemStack>();
            for (int slot = 0; slot < cargo.getContainerSize(); slot++) held.add(cargo.getItem(slot).copy());
            var trial = new SimpleContainer(held.toArray(ItemStack[]::new));
            for (var drop : drops) {
                if (!trial.addItem(drop.copy()).isEmpty()) {
                    if (cargo.isEmpty()) skip(player, tripod, cursor);
                    else beginReturn(cursor - 1);
                    return;
                }
            }
            if (!world.destroyBlock(block, false, player)) {
                skip(player, tripod, cursor);
                return;
            }
            for (int slot = 0; slot < cargo.getContainerSize(); slot++) cargo.setItem(slot, trial.getItem(slot));
            advance(tripod, cursor);
            if (cargo.getItems().stream().mapToInt(ItemStack::getCount).sum() >= 64) beginReturn(cursor);
        }

        private void faceCut(Direction face) {
            if (!face.getAxis().isVertical()) setYRot(face.getOpposite().toYRot());
        }

        private void advance(SurveyTripod.Station tripod, int cursor) {
            tripod.progress(cursor + 1);
            stroke = 0;
            cutting = null;
        }

        private void skip(ServerPlayer player, SurveyTripod.Station tripod, int cursor) {
            SurveyTripod.message(player, "skipped");
            advance(tripod, cursor);
        }

        private void beginReturn(int previous) {
            returning = true;
            waypoint = previous;
            stroke = 0;
            cutting = null;
        }

        private void returnHome(ServerLevel world, ServerPlayer player, SurveyTripod.Station tripod,
                                SurveyPlan plan, int cursor) {
            if (!returning) beginReturn(cursor - 1);
            var dock = tripod.dock();
            if (!docked) {
                if (tickCount % 8 == 0 && waypoint >= 0 && clearLine(dock)) waypoint = -1;
                if (waypoint >= 0) {
                    if (move(plan.approach(waypoint), plan.face(), RETURNING)) waypoint--;
                } else if (move(dock, Direction.UP, RETURNING)) {
                    docked = true;
                }
                if (!docked) return;
            }
            pose(cargo.isEmpty() ? PARKED : UNLOADING, Direction.UP, false);
            if (!cargo.isEmpty() && tickCount % 10 == 0) {
                var output = output(world, player, tripod);
                if (output == null) {
                    if (tickCount % 80 == 0) SurveyTripod.message(player, "output");
                    return;
                }
                for (int slot = 0; slot < cargo.getContainerSize(); slot++) {
                    var stack = cargo.getItem(slot);
                    if (!stack.isEmpty()) {
                        int amount = stack.getCount();
                        var sample = stack.copyWithCount(1);
                        var remaining = HopperBlockEntity.addItem(null, output.inventory(), stack, null);
                        cargo.setItem(slot, remaining);
                        if (remaining.getCount() < amount) {
                            var opening = center().add(0, .17, 0);
                            var toss = output.position().getCenter().add(0, .45, 0).subtract(opening).scale(.22);
                            world.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, sample),
                                opening.x, opening.y, opening.z, 0, toss.x, toss.y, toss.z, 1);
                        }
                    }
                }
                if (cargo.isEmpty()) {
                    world.playSound(null, blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .5F, 1.6F);
                } else if (tickCount % 80 == 0) SurveyTripod.message(player, "full");
            }
            if (cargo.isEmpty() && cursor < plan.size()) {
                returning = false;
                waypoint = clearLine(plan.approach(cursor)) ? -1 : 0;
            }
        }

        @Override public InteractionResult interact(Player user, InteractionHand hand) {
            if (level().isClientSide) return InteractionResult.SUCCESS;
            if (!(user instanceof ServerPlayer player) || !player.getUUID().equals(owner)
                || !player.isShiftKeyDown() || user.isSpectator()) return InteractionResult.FAIL;
            if (player.serverLevel().getEntity(station) instanceof SurveyTripod.Station tripod && tripod.linked(getUUID())) {
                tripod.unlink();
            }
            for (ItemStack drop : cargo.getItems()) returnStack(player, drop);
            if (!noRefund) returnStack(player, item);
            discard();
            return InteractionResult.CONSUME;
        }

        @Override public void remove(RemovalReason reason) {
            if (reason.shouldDestroy() && station != null && level() instanceof ServerLevel world
                && world.getEntity(station) instanceof SurveyTripod.Station tripod && tripod.linked(getUUID())) {
                tripod.unlink();
            }
            super.remove(reason);
        }

        private void returnStack(ServerPlayer player, ItemStack stack) {
            if (stack.isEmpty()) return;
            var copy = stack.copy();
            player.getInventory().add(copy);
            if (!copy.isEmpty()) Containers.dropItemStack(player.serverLevel(), getX(), getY(), getZ(), copy);
        }

        @Override protected void addAdditionalSaveData(CompoundTag tag) {
            if (station != null) tag.putUUID("Station", station);
            if (owner != null) tag.putUUID("Owner", owner);
            tag.put("Cargo", cargo.createTag(registryAccess()));
            if (!item.isEmpty()) tag.put("Kit", item.save(registryAccess()));
            tag.putBoolean("NoRefund", noRefund);
            tag.putBoolean("Returning", returning);
            tag.putInt("Waypoint", waypoint);
            tag.putInt("Face", surface().get3DDataValue());
        }

        @Override protected void readAdditionalSaveData(CompoundTag tag) {
            station = tag.hasUUID("Station") ? tag.getUUID("Station") : null;
            owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
            cargo.fromTag(tag.getList("Cargo", 10), registryAccess());
            item = ItemStack.parseOptional(registryAccess(), tag.getCompound("Kit"));
            noRefund = tag.getBoolean("NoRefund");
            returning = tag.getBoolean("Returning");
            waypoint = Math.clamp(tag.getInt("Waypoint"), -1, 511);
            pose(PAUSED, Direction.from3DDataValue(tag.getInt("Face")), false);
        }
    }
}
