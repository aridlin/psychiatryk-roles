package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

final class HornOBoom extends Item {
    HornOBoom(Properties properties) { super(properties); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.horn_o_boom.controls").withStyle(ChatFormatting.GRAY));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        Direction face = context.getClickedFace();
        if (player == null || player.isSpectator() || !face.getAxis().isHorizontal()) return InteractionResult.PASS;
        if (!(context.getLevel() instanceof ServerLevel world)) return InteractionResult.SUCCESS;
        BlockPos wall = context.getClickedPos();
        if (!world.mayInteract(player, wall) || !world.getBlockState(wall).isFaceSturdy(world, wall, face)) return InteractionResult.FAIL;
        Vec3 mouth = wall.getCenter().relative(face, 1.15);
        var horn = new Mounted(HammerMod.MOUNTED_HORN.get(), world);
        horn.setPos(mouth);
        horn.mount(wall, face.getOpposite());
        if (!world.noCollision(horn) || !world.getEntities(horn, horn.getBoundingBox()).isEmpty()) return InteractionResult.FAIL;
        if (!world.addFreshEntity(horn)) return InteractionResult.FAIL;
        context.getItemInHand().consume(1, player);
        HammerMod.sound(world, mouth, SoundEvents.COPPER_PLACE, .78F, .70F);
        return InteractionResult.CONSUME;
    }

    static final class Mounted extends Entity {
        static final int LOAD_TICKS = 40;
        static final float PORT_HEIGHT = .42F, PORT_DEPTH = -.65F;
        static final int DEPTH = 20;
        private static final EntityDataAccessor<Integer> FACING = SynchedEntityData.defineId(Mounted.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Long> LOADED_AT = SynchedEntityData.defineId(Mounted.class, EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Long> BLAST_AT = SynchedEntityData.defineId(Mounted.class, EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Integer> LOADER = SynchedEntityData.defineId(Mounted.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Boolean> OFF_HAND = SynchedEntityData.defineId(Mounted.class, EntityDataSerializers.BOOLEAN);
        private BlockPos wall;
        private UUID operator;
        private int carved;

        Mounted(EntityType<? extends Mounted> type, Level level) { super(type, level); }

        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            data.define(FACING, Direction.SOUTH.get3DDataValue()).define(LOADED_AT, -1L).define(BLAST_AT, -1L).define(LOADER, -1).define(OFF_HAND, false);
        }

        void mount(BlockPos wall, Direction into) {
            this.wall = wall;
            getEntityData().set(FACING, into.get3DDataValue());
        }

        Direction into() { return Direction.from3DDataValue(getEntityData().get(FACING)); }
        long loadedAt() { return getEntityData().get(LOADED_AT); }
        long blastAt() { return getEntityData().get(BLAST_AT); }

        int loader() { return getEntityData().get(LOADER); }
        InteractionHand loadingHand() { return getEntityData().get(OFF_HAND) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND; }

        Vec3 inlet() {
            return position().add(0, PORT_HEIGHT, 0).relative(into(), PORT_DEPTH);
        }

        @Override public boolean isPickable() { return !isRemoved(); }
        @Override public boolean isPushable() { return false; }
        @Override public boolean isAttackable() { return false; }

        @Override public InteractionResult interact(Player player, InteractionHand hand) {
            if (player.isSpectator() || blastAt() >= 0) return InteractionResult.PASS;
            ItemStack held = player.getItemInHand(hand);
            boolean loading = held.is(HammerMod.TNT_VIAL.get()) && loadedAt() < 0;
            boolean pickup = player.isShiftKeyDown() && held.isEmpty();
            boolean hammer = HammerMod.isHammer(held) || held.is(Items.MACE);
            if (!loading && !pickup && !hammer) return InteractionResult.PASS;
            if (!(level() instanceof ServerLevel world)) return loading ? InteractionResult.CONSUME : InteractionResult.SUCCESS;
            if (wall == null || !world.mayInteract(player, wall)) return InteractionResult.FAIL;
            if (loading) {
                if (player.getEyePosition().distanceToSqr(inlet()) > 1.65 * 1.65) {
                    player.displayClientMessage(Component.translatable("pneumatic_hammer.horn_o_boom.move_closer"), true);
                    return InteractionResult.FAIL;
                }
                held.consume(1, player);
                getEntityData().set(LOADER, player.getId());
                getEntityData().set(OFF_HAND, hand == InteractionHand.OFF_HAND);
                getEntityData().set(LOADED_AT, world.getGameTime());
                HammerMod.sound(world, inlet(), SoundEvents.COPPER_HIT, .48F, 1.36F);
            } else if (pickup) {
                recover();
            } else if (player instanceof ServerPlayer serverPlayer && strike(serverPlayer)) {
                player.swing(hand, true);
            } else {
                return InteractionResult.FAIL;
            }
            return InteractionResult.CONSUME;
        }

        private boolean strike(ServerPlayer player) {
            var world = player.serverLevel();
            if (wall == null || level() != world || blastAt() >= 0 || loadedAt() < 0
                || world.getGameTime() - loadedAt() < LOAD_TICKS || !world.mayInteract(player, wall)
                || canCut(world, player, 0) == null) return false;
            operator = player.getUUID();
            getEntityData().set(BLAST_AT, world.getGameTime());
            getEntityData().set(LOADED_AT, -1L);
            HammerMod.sound(world, position(), SoundEvents.ANVIL_HIT, .8F, 1.26F);
            return true;
        }

        static void attack(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
            if (!(event.getTarget() instanceof Mounted horn)) return;
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer player && HammerMod.isHammer(player.getMainHandItem())) {
                horn.strike(player);
            }
        }

        @Override public void tick() {
            super.tick();
            if (!(level() instanceof ServerLevel world) || wall == null) return;
            long time = world.getGameTime();
            if (blastAt() < 0) {
                if (loader() >= 0 && time == loadedAt() + 11) {
                    HammerMod.sound(world, inlet(), SoundEvents.HONEY_BLOCK_SLIDE, .76F, .65F);
                }
                if (loader() >= 0 && time >= loadedAt() + LOAD_TICKS) {
                    getEntityData().set(LOADER, -1);
                    HammerMod.sound(world, inlet(), SoundEvents.BOTTLE_FILL, .76F, .66F);
                }
                if (!world.getBlockState(wall).isFaceSturdy(world, wall, into().getOpposite())) recover();
                return;
            }
            long age = time - blastAt();
            if (age == 3) {
                HammerMod.sound(world, position(), HammerMod.HORN_BWONK.get(), 3.2F, 1F);
                if (operator != null && world.getPlayerByUUID(operator) instanceof ServerPlayer player) {
                    HammerNet.around(player, HammerNet.HORN_BLAST, position(), getId());
                }
                world.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, getX(), getY(), getZ(), 13, .52, .4, .52, .10);
            }
            if (age < 3 || (age - 3) % 2 != 0) return;
            if (carved >= DEPTH || operator == null || !(world.getPlayerByUUID(operator) instanceof ServerPlayer player)) {
                recover();
                return;
            }
            var blocks = canCut(world, player, carved);
            if (blocks == null) {
                recover();
                return;
            }
            carve(world, player, blocks, carved++);
        }

        static List<BlockPos> slice(BlockPos wall, Direction into, int depth) {
            var wing = into.getClockWise();
            var center = wall.relative(into, depth);
            List<BlockPos> positions = new ArrayList<>(12);
            for (int y = -1; y <= 2; y++) {
                for (int x = -1; x <= 2; x++) {
                    if ((x == -1 || x == 2) && (y == -1 || y == 2)) continue;
                    positions.add(center.relative(wing, x).above(y));
                }
            }
            return positions;
        }

        private List<BlockPos> canCut(ServerLevel world, ServerPlayer player, int depth) {
            var positions = slice(wall, into(), depth);
            for (BlockPos pos : positions) {
                if (!world.hasChunkAt(pos) || !world.mayInteract(player, pos)) return null;
                BlockState state = world.getBlockState(pos);
                if (state.isAir()) continue;
                if (!state.getFluidState().isEmpty() || state.hasBlockEntity() || state.getDestroySpeed(world, pos) < 0
                    || !player.mayBuild() || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world, pos, state, player)).isCanceled()) return null;
            }
            return positions;
        }

        private void carve(ServerLevel world, ServerPlayer player, List<BlockPos> blocks, int depth) {
            var dust = Blocks.STONE.defaultBlockState();
            var drops = new ArrayList<ItemStack>();
            var tool = Items.IRON_PICKAXE.getDefaultInstance();
            for (BlockPos pos : blocks) {
                BlockState state = world.getBlockState(pos);
                if (state.isAir()) continue;
                dust = state;
                if (!player.getAbilities().instabuild
                    && (!state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state))) {
                    drops.addAll(Block.getDrops(state, world, pos, null, player, tool));
                }
                world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            for (ItemStack drop : drops) Block.popResource(world, wall.relative(into().getOpposite()), drop);
            Vec3 center = wall.relative(into(), depth).getCenter().add(0, .45, 0);
            world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, dust), center.x, center.y, center.z, 26, 1.0, 1.0, 1.0, .37);
            world.sendParticles(ParticleTypes.LARGE_SMOKE, center.x, center.y, center.z, 11, .8, .72, .8, .13);
            if (depth % 4 == 0) {
                world.sendParticles(ParticleTypes.FLAME, center.x, center.y, center.z, 6, .9, .8, .9, .06);
                scorch(world, player, depth);
            }
        }

        private void scorch(ServerLevel world, ServerPlayer player, int depth) {
            BlockPos center = wall.relative(into(), depth);
            var side = into().getClockWise();
            // The dark seams stay outside the cutting footprint, with all four retained corners untouched.
            for (BlockPos pos : List.of(center.relative(side, -2), center.relative(side, 3).above(1),
                center.below(2), center.above(3).relative(side))) {
                if (!world.hasChunkAt(pos) || !world.mayInteract(player, pos)) continue;
                var state = world.getBlockState(pos);
                if ((state.is(Blocks.STONE) || state.is(Blocks.ANDESITE))
                    && !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world, pos, state, player)).isCanceled()) {
                    world.setBlock(pos, Blocks.TUFF.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }

        private void recover() {
            if (isRemoved()) return;
            spawnAtLocation(HammerMod.HORN_O_BOOM.get());
            if (loadedAt() >= 0) spawnAtLocation(HammerMod.TNT_VIAL.get());
            discard();
        }

        @Override protected void readAdditionalSaveData(CompoundTag data) {
            if (data.contains("Wall")) wall = BlockPos.of(data.getLong("Wall"));
            getEntityData().set(FACING, data.getInt("Facing"));
            getEntityData().set(LOADED_AT, data.getLong("Loaded"));
            getEntityData().set(BLAST_AT, data.getLong("Blast"));
            if (data.hasUUID("Operator")) operator = data.getUUID("Operator");
            carved = data.getInt("Carved");
        }

        @Override protected void addAdditionalSaveData(CompoundTag data) {
            if (wall != null) data.putLong("Wall", wall.asLong());
            if (operator != null) data.putUUID("Operator", operator);
            data.putInt("Facing", into().get3DDataValue());
            data.putLong("Loaded", loadedAt());
            data.putLong("Blast", blastAt());
            data.putInt("Carved", carved);
        }
    }
}
