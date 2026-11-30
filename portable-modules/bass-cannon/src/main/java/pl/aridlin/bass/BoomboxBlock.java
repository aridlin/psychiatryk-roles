package pl.aridlin.bass;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class BoomboxBlock extends BaseEntityBlock {
    private static final MapCodec<BoomboxBlock> CODEC = simpleCodec(BoomboxBlock::new);
    private static final VoxelShape BODY = Block.box(0, 0, 0, 16, 10, 16);
    private static final VoxelShape OUTLINE = Shapes.or(BODY, Block.box(3, 10, 3, 13, 16, 13));

    BoomboxBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override protected MapCodec<BoomboxBlock> codec() {
        return CODEC;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BoomboxEntity(pos, state);
    }

    @Override protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE;
    }

    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof BoomboxEntity box) {
            box.placedBy(player.getUUID());
        }
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                         Player player, InteractionHand hand, BlockHitResult hit) {
        if (SoundSample.read(stack) == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof BoomboxEntity box) {
            ItemStack remainder = box.samples.insertItem(0, stack.copyWithCount(1), false);
            if (remainder.isEmpty()) {
                stack.consume(1, player);
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE, net.minecraft.sounds.SoundSource.BLOCKS, .55f, 1.4f);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BoomboxEntity box
            && player instanceof net.minecraft.server.level.ServerPlayer actor) {
            if (player.isShiftKeyDown()) box.toggle(actor);
            else box.fire(server, actor);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block source,
                                              BlockPos sourcePos, boolean moved) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BoomboxEntity box) {
            box.checkPower(server);
        }
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level instanceof ServerLevel
            && level.getBlockEntity(pos) instanceof BoomboxEntity box) {
            popResource(level, pos, box.samples.extractItem(0, 16, false));
            popResource(level, pos, box.removeChamber());
        }
        super.onRemove(state, level, pos, replacement, moving);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> requested) {
        return level.isClientSide() ? createTickerHelper(requested, BassMod.BOX_ENTITY.get(), BassClient::tickMechanism)
            : createTickerHelper(requested, BassMod.BOX_ENTITY.get(), BoomboxEntity::tick);
    }
}
