package pl.aridlin.hammer;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

final class FunctionalStickers {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(HammerMod.ID);
    private static final List<Supplier<BlockItem>> ITEMS = new ArrayList<>();
    private static final VoxelShape FILM = Block.box(0,0,0,16,1,16);

    enum Kind { HOT, TORCH, ICE, GRIP, BOOST, BOUNCE, CUSHION, CLIMB }

    static void install(IEventBus mod) { BLOCKS.register(mod); }

    static void fillTab(CreativeModeTab.Output output) { ITEMS.forEach(item -> output.accept(item.get())); }

    static {
        add("crossing_line", CrossingLine::new);
        surface("magma_sticker", Kind.HOT);
        surface("torch_sticker", Kind.TORCH);
        surface("ice_sticker", Kind.ICE);
        surface("grip_sticker", Kind.GRIP);
        surface("boost_sticker", Kind.BOOST);
        surface("bounce_sticker", Kind.BOUNCE);
        surface("cushion_sticker", Kind.CUSHION);
        add("switch_sticker", SwitchSticker::new);
        surface("climb_sticker", Kind.CLIMB);
    }

    private FunctionalStickers() {}

    private static void surface(String name, Kind kind) { add(name, () -> new Film(kind)); }

    private static void add(String name, Supplier<? extends Block> factory) {
        var block = BLOCKS.register(name,factory);
        ITEMS.add(HammerMod.ITEMS.register(name, () -> new BlockItem(block.get(),new Item.Properties()) {
            @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("pneumatic_hammer.functional_sticker."+name));
            }
        }));
    }

    private static Properties stickerProperties() {
        return Properties.of().strength(.12F).sound(SoundType.WOOL).noOcclusion()
            .pushReaction(PushReaction.DESTROY).isValidSpawn((state,level,pos,type) -> false);
    }

    static final class CrossingLine extends DoorBlock {
        CrossingLine() { super(BlockSetType.IRON,stickerProperties().pushReaction(PushReaction.BLOCK).explosionResistance(12)); }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockPos pos=context.getClickedPos();
            BlockState base=defaultBlockState().setValue(FACING,context.getHorizontalDirection());
            var level=context.getLevel();
            if (context.getClickedFace()!=Direction.UP || pos.getY()>=level.getMaxBuildHeight()-1
                || !level.getBlockState(pos.above()).canBeReplaced(context)
                || !level.isUnobstructed(base.setValue(HALF,DoubleBlockHalf.UPPER),pos.above(),CollisionContext.empty())) return null;
            return base;
        }

        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
            boolean x=state.getValue(FACING).getAxis()==Direction.Axis.X;
            VoxelShape barrier=wall(x);
            VoxelShape tape=x?Block.box(5.5,0,0,10.5,.20,16):Block.box(0,0,5.5,16,.20,10.5);
            return state.getValue(HALF)==DoubleBlockHalf.LOWER?Shapes.or(barrier,tape):barrier;
        }

        @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
            return wall(state.getValue(FACING).getAxis()==Direction.Axis.X);
        }

        private VoxelShape wall(boolean x) {
            return x?Block.box(7.5,0,0,8.5,16,16):Block.box(0,0,7.5,16,16,8.5);
        }

        @Override protected void neighborChanged(BlockState state,Level level,BlockPos pos,Block neighbor,BlockPos from,boolean moving) {}
        @Override public void setOpen(Entity entity,Level level,BlockState state,BlockPos pos,boolean open) {}
    }

    static final class SwitchSticker extends PressurePlateBlock {
        SwitchSticker() { super(BlockSetType.STONE,stickerProperties().noCollission()); }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return context.getClickedFace()==Direction.UP?super.getStateForPlacement(context):null;
        }
    }

    static final class Film extends Block {
        private final Kind kind;

        Film(Kind kind) {
            super(stickerProperties().lightLevel(state -> kind==Kind.TORCH?14:kind==Kind.HOT?3:0));
            this.kind=kind;
            registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.FACING,Direction.UP));
        }

        private boolean wallMounted() { return kind==Kind.TORCH || kind==Kind.CLIMB; }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction face=context.getClickedFace();
            if (!wallMounted() && face!=Direction.UP || kind==Kind.CLIMB && face.getAxis().isVertical()) return null;
            Direction facing=kind==Kind.BOOST?context.getHorizontalDirection():face;
            return defaultBlockState().setValue(BlockStateProperties.FACING,facing);
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> state) {
            state.add(BlockStateProperties.FACING);
        }

        @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos) {
            Direction face=wallMounted()?state.getValue(BlockStateProperties.FACING):Direction.UP;
            BlockPos support=pos.relative(face.getOpposite());
            return level.getBlockState(support).isFaceSturdy(level,support,face);
        }

        @Override protected BlockState updateShape(BlockState state,Direction side,BlockState neighbor,LevelAccessor level,
                                                  BlockPos pos,BlockPos neighborPos) {
            return canSurvive(state,level,pos)?super.updateShape(state,side,neighbor,level,pos,neighborPos):Blocks.AIR.defaultBlockState();
        }

        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
            if (!wallMounted()) return FILM;
            return switch (state.getValue(BlockStateProperties.FACING)) {
                case NORTH -> Block.box(0,0,15,16,16,16);
                case SOUTH -> Block.box(0,0,0,16,16,1);
                case EAST -> Block.box(0,0,0,1,16,16);
                case WEST -> Block.box(15,0,0,16,16,16);
                case DOWN -> Block.box(0,15,0,16,16,16);
                case UP -> FILM;
            };
        }

        @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
            return wallMounted()?Shapes.empty():FILM;
        }

        @Override public BlockState rotate(BlockState state,Rotation rotation) {
            return state.setValue(BlockStateProperties.FACING,rotation.rotate(state.getValue(BlockStateProperties.FACING)));
        }

        @Override public BlockState mirror(BlockState state,Mirror mirror) {
            return rotate(state,mirror.getRotation(state.getValue(BlockStateProperties.FACING)));
        }

        @Override public boolean isLadder(BlockState state,LevelReader level,BlockPos pos,LivingEntity entity) {
            return kind==Kind.CLIMB;
        }

        @Override public void stepOn(Level level,BlockPos pos,BlockState state,Entity entity) {
            super.stepOn(level,pos,state,entity);
            if (entity instanceof Player player && player.isSpectator() || entity.isSteppingCarefully()) return;
            Vec3 velocity=entity.getDeltaMovement();
            switch (kind) {
                case HOT -> Blocks.MAGMA_BLOCK.stepOn(level,pos,Blocks.MAGMA_BLOCK.defaultBlockState(),entity);
                case ICE -> {
                    double speed=velocity.horizontalDistance();
                    if (speed>.013 && speed<.46) entity.setDeltaMovement(velocity.multiply(1.34,1,1.34));
                }
                case GRIP -> entity.setDeltaMovement(velocity.multiply(.58,1,.58));
                case BOOST -> {
                    Vec3 forward=Vec3.atLowerCornerOf(state.getValue(BlockStateProperties.FACING).getNormal());
                    double power=Math.clamp(.56-velocity.dot(forward),0,.12);
                    entity.setDeltaMovement(velocity.add(forward.scale(power)));
                }
                default -> {}
            }
        }

        @Override public void fallOn(Level level,BlockState state,BlockPos pos,Entity entity,float distance) {
            if (kind==Kind.CUSHION || kind==Kind.BOUNCE && !entity.isSuppressingBounce()) {
                entity.causeFallDamage(distance,0,level.damageSources().fall());
            } else super.fallOn(level,state,pos,entity,distance);
        }

        @Override public void updateEntityAfterFallOn(BlockGetter level,Entity entity) {
            Vec3 velocity=entity.getDeltaMovement();
            if (kind==Kind.BOUNCE && !entity.isSuppressingBounce() && velocity.y<0) {
                entity.setDeltaMovement(velocity.x,-.89*velocity.y,velocity.z);
            } else super.updateEntityAfterFallOn(level,entity);
        }
    }
}
