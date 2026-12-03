package pl.aridlin.hammer;

import com.mojang.serialization.MapCodec;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

final class ZipperPanel extends BaseEntityBlock {
    private static final int RUN = 3;
    private static final float CLEAR = .92F;
    private static final MapCodec<ZipperPanel> CODEC = MapCodec.unit(ZipperPanel::new);

    ZipperPanel() {
        super(Properties.of().strength(-1, 3600000).noOcclusion().dynamicShape().noLootTable()
            .pushReaction(PushReaction.BLOCK).isSuffocating((s,l,p) -> false).isViewBlocking((s,l,p) -> false));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Panel(pos, state); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, HammerMod.ZIPPER_TILE.get(), Panel::tick);
    }

    @Override protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }

    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (level.getBlockEntity(pos) instanceof Panel panel) return panel.shape(true);
        return Shapes.block();
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (level.getBlockEntity(pos) instanceof Panel panel) return panel.shape(false);
        return Shapes.block();
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof Panel panel)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer && level.hasChunkAt(panel.anchor)
            && level.getBlockEntity(panel.anchor) instanceof Panel control) control.interact(serverPlayer, hit);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    static boolean install(ServerLevel world, ServerPlayer player, BlockHitResult hit, ItemStack stack, boolean creative) {
        Direction face = hit.getDirection();
        Direction row = face.getAxis().isVertical() ? player.getDirection() : Direction.DOWN;
        Direction width = (face.getAxis().isVertical() ? row : face).getClockWise();
        for (int back = 0; back < RUN; back++) {
            for (int offset = 0; offset < 2; offset++) {
                BlockPos start = hit.getBlockPos().relative(row, -back).relative(width, -offset);
                if (installAt(world, player, start, face, row, width, stack, creative)) return true;
            }
        }
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.zipper.no_surface"), true);
        return false;
    }

    private static boolean installAt(ServerLevel world, ServerPlayer player, BlockPos start, Direction face,
                                     Direction row, Direction width, ItemStack stack, boolean creative) {
        BlockState[] originals = new BlockState[RUN * 2];
        if (!player.mayBuild() || player.isSpectator()) return false;
        for (int i = 0; i < originals.length; i++) {
            BlockPos pos = start.relative(row, i / 2).relative(width, i % 2);
            if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos) || !world.mayInteract(player, pos)) return false;
            BlockPos front = pos.relative(face);
            if (world.getBlockState(front).isCollisionShapeFullBlock(world, front)) return false;
            BlockState state = world.getBlockState(pos);
            if (state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.getDestroySpeed(world, pos) < 0
                || state.getPistonPushReaction() == PushReaction.DESTROY || state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock
                || !state.isCollisionShapeFullBlock(world, pos)) return false;
            if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world, pos, state, player)).isCanceled()) return false;
            originals[i] = state;
        }
        var replacement = HammerMod.ZIPPER_PANEL.get().defaultBlockState();
        for (int i = 0; i < originals.length; i++) {
            BlockPos pos = start.relative(row, i / 2).relative(width, i % 2);
            if (world.setBlock(pos, replacement, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)
                && world.getBlockEntity(pos) instanceof Panel panel) {
                panel.original = originals[i];
                panel.anchor = start;
                panel.face = face;
                panel.row = row;
                panel.width = width;
                panel.index = i;
                if (i == 0) panel.recovery = creative ? ItemStack.EMPTY : stack.copyWithCount(1);
                panel.sync();
            } else {
                for (int restored = 0; restored <= i; restored++) {
                    world.setBlock(start.relative(row, restored / 2).relative(width, restored % 2),
                        originals[restored], Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
                return false;
            }
        }
        return true;
    }

    static final class Panel extends BlockEntity {
        BlockPos anchor;
        BlockState original = Blocks.AIR.defaultBlockState();
        Direction face = Direction.NORTH, row = Direction.DOWN, width = Direction.WEST;
        int index;
        float opening;
        float progress;
        private ItemStack recovery = ItemStack.EMPTY;
        private UUID operator;
        private float grabOffset;

        Panel(BlockPos pos, BlockState state) {
            super(HammerMod.ZIPPER_TILE.get(), pos, state);
            anchor = pos;
        }

        void sync() {
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        VoxelShape shape(boolean collision) {
            if (opening >= CLEAR && collision) return Shapes.empty();
            float size = Math.max(.0625F, 1 - opening);
            boolean lower = (index % 2 == 0) == (width.getAxisDirection() == Direction.AxisDirection.POSITIVE);
            float min = lower ? 0 : 1 - size, max = lower ? size : 1;
            return width.getAxis() == Direction.Axis.X ? Shapes.box(min, 0, 0, max, 1, 1)
                : Shapes.box(0, 0, min, 1, 1, max);
        }

        private void interact(ServerPlayer player, BlockHitResult hit) {
            if (!player.mayBuild() || player.isSpectator() || !level.mayInteract(player, anchor)) return;
            if (player.isShiftKeyDown() && progress == 0 && operator == null) {
                dismantle();
                return;
            }
            if (player.getUUID().equals(operator)) {
                operator = null;
                return;
            }
            if (operator != null) return;
            operator = player.getUUID();
            grabOffset = progress - along(hit.getLocation());
            click();
        }

        private float along(Vec3 point) {
            Vec3 from = Vec3.atCenterOf(anchor).subtract(Vec3.atLowerCornerOf(row.getNormal()).scale(.5));
            return (float)point.subtract(from).dot(Vec3.atLowerCornerOf(row.getNormal()));
        }

        private void click() {
            level.playSound(null, anchor, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .66F, 1.35F + progress * .12F);
        }

        private void dismantle() {
            for (int i = 0; i < RUN * 2; i++) {
                BlockPos pos = anchor.relative(row, i / 2).relative(width, i % 2);
                if (!level.hasChunkAt(pos)) return;
            }
            for (int i = 0; i < RUN * 2; i++) {
                BlockPos pos = anchor.relative(row, i / 2).relative(width, i % 2);
                if (level.getBlockEntity(pos) instanceof Panel part && part.anchor.equals(anchor)) {
                    level.setBlock(pos, part.original, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
            if (!recovery.isEmpty()) Block.popResource(level, anchor.relative(face), recovery.copy());
            click();
        }

        private static void tick(Level level, BlockPos pos, BlockState state, Panel panel) {
            if (panel.index != 0 || !panel.anchor.equals(pos) || panel.operator == null || !(level instanceof ServerLevel world)) return;
            var player = world.getPlayerByUUID(panel.operator);
            if (player == null || !player.isAlive() || player.isSpectator() || player.distanceToSqr(pos.getCenter()) > 49
                || !player.mayBuild() || !world.mayInteract(player, pos)) {
                panel.operator = null;
                return;
            }
            Vec3 normal = Vec3.atLowerCornerOf(panel.face.getNormal());
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle();
            Vec3 center = pos.getCenter();
            double divisor = normal.dot(look);
            if (Math.abs(divisor) < .02) return;
            double surface = Math.copySign(.501, normal.dot(eye.subtract(center)));
            double distance = (normal.dot(center.subtract(eye)) + surface) / divisor;
            if (distance < 0 || distance > 9) return;
            float target = Mth.clamp(panel.along(eye.add(look.scale(distance))) + panel.grabOffset, 0, RUN);
            float next = Mth.approach(panel.progress, target, .30F);
            if (Math.abs(next - panel.progress) < .015F && next != 0 && next != RUN) return;
            if (next == panel.progress) return;
            for (int i = 0; i < RUN * 2; i++) {
                BlockPos at = pos.relative(panel.row, i / 2).relative(panel.width, i % 2);
                if (!world.hasChunkAt(at)) return;
                float nextOpening = Mth.clamp(next - i / 2, 0, 1);
                if (next < panel.progress && world.getBlockEntity(at) instanceof Panel part && nextOpening < part.opening
                    && !world.getEntities((Entity)null, new AABB(at), entity -> entity.isAlive() && !entity.noPhysics).isEmpty()) return;
            }
            if ((int)(panel.progress * 5) != (int)(next * 5) && (world.getGameTime() & 1) == 0) panel.click();
            panel.progress = next;
            for (int i = 0; i < RUN * 2; i++) {
                BlockPos at = pos.relative(panel.row, i / 2).relative(panel.width, i % 2);
                if (world.getBlockEntity(at) instanceof Panel part && part.anchor.equals(pos)) {
                    float open = Mth.clamp(next - i / 2, 0, 1);
                    if (part.opening == open && part.index != 0 && part.index / 2 != (int)next && part.index / 2 != (int)part.progress) continue;
                    part.opening = open;
                    part.progress = next;
                    part.sync();
                }
            }
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookups) {
            super.saveAdditional(tag, lookups);
            tag.putLong("Anchor", anchor.asLong());
            tag.put("Material", NbtUtils.writeBlockState(original));
            tag.putByte("Face", (byte)face.get3DDataValue());
            tag.putByte("Row", (byte)row.get3DDataValue());
            tag.putByte("Width", (byte)width.get3DDataValue());
            tag.putInt("Index", index);
            tag.putFloat("Opening", opening);
            tag.putFloat("Pull", progress);
            if (!recovery.isEmpty()) tag.put("Zipper", recovery.save(lookups));
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookups) {
            super.loadAdditional(tag, lookups);
            anchor = BlockPos.of(tag.getLong("Anchor"));
            original = NbtUtils.readBlockState(lookups.lookupOrThrow(Registries.BLOCK), tag.getCompound("Material"));
            face = Direction.from3DDataValue(tag.getByte("Face"));
            row = Direction.from3DDataValue(tag.getByte("Row"));
            width = Direction.from3DDataValue(tag.getByte("Width"));
            index = tag.getInt("Index");
            opening = tag.getFloat("Opening");
            progress = tag.getFloat("Pull");
            recovery = ItemStack.parseOptional(lookups, tag.getCompound("Zipper"));
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookups) {
            CompoundTag tag = saveWithoutMetadata(lookups);
            tag.remove("Zipper");
            return tag;
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
