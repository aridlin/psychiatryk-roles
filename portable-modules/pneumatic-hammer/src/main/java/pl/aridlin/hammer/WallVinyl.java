package pl.aridlin.hammer;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

final class WallVinyl extends Item {
    static final int COLUMNS = 8, BANDS = 6;
    static final long SEALED = (1L << (COLUMNS * BANDS)) - 1;
    static final float WIDTH = 3.88F, HEIGHT = 2.86F;
    static final double REACH = 4.5;
    WallVinyl(Properties properties) { super(properties); }

    static ItemStack roll(int id) {
        ItemStack stack = new ItemStack(StickerItems.VINYL.get());
        StickerData.update(stack, data -> data.putShort("Vinyl", (short)id));
        return stack;
    }

    static int design(ItemStack stack) {
        var data = StickerData.read(stack);
        int id = data.getShort("Vinyl");
        return StickerCatalog.valid(id) ? id : 0;
    }

    @Override public Component getName(ItemStack stack) {
        return Component.translatable("item.pneumatic_hammer.wall_vinyl.named", StickerCatalog.name(design(stack)));
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.vinyl.mount"));
        lines.add(Component.translatable("pneumatic_hammer.vinyl.reset"));
        lines.add(Component.translatable("pneumatic_hammer.vinyl.peel"));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var face = context.getClickedFace();
        if (face.getAxis().isVertical() || context.getPlayer() == null) return InteractionResult.PASS;
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.FAIL;
        return mount(player, context.getClickedPos(), face, context.getItemInHand())
            ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    private boolean mount(ServerPlayer player, BlockPos anchor, Direction face, ItemStack stack) {
        ServerLevel world = player.serverLevel();
        var vinyl = new Panel(HammerMod.WALL_VINYL.get(), world);
        vinyl.anchor = anchor.immutable();
        vinyl.owner = player.getUUID();
        vinyl.creative = player.isCreative();
        vinyl.getEntityData().set(Panel.FACE, face.get3DDataValue());
        vinyl.getEntityData().set(Panel.DESIGN, design(stack));
        vinyl.getEntityData().set(Panel.ADHESION,vinyl.blankCells());
        Vec3 center = anchor.getCenter().add(Vec3.atLowerCornerOf(face.getNormal()).scale(.519))
            .add(Vec3.atLowerCornerOf(face.getCounterClockWise().getNormal()).scale(1.5)).add(0,-2.43,0);
        vinyl.setPos(center.x, center.y, center.z);
        vinyl.updateBounds();
        if (!vinyl.validWall(world, player) || !world.getEntitiesOfClass(Panel.class, vinyl.getBoundingBox().inflate(.015)).isEmpty()) {
            player.displayClientMessage(Component.translatable("pneumatic_hammer.vinyl.wall_needed"), true);
            return false;
        }
        if (!world.addFreshEntity(vinyl)) return false;
        stack.consume(1, player);
        HammerMod.sound(world, center, SoundEvents.BOOK_PAGE_TURN, .62F, .85F);
        player.displayClientMessage(Component.translatable("pneumatic_hammer.vinyl.tack"), true);
        return true;
    }

    static final class Squeegee extends Item {
        Squeegee(Properties properties) { super(properties); }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("pneumatic_hammer.vinyl.squeegee"));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(player.getItemInHand(hand));
        }

        @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72000; }
        @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BRUSH; }

        @Override public void onUseTick(Level level, LivingEntity user, ItemStack stack, int time) {
            if (!(user instanceof ServerPlayer player)) return;
            Vec3 from = player.getEyePosition();
            Vec3 to = from.add(player.getLookAngle().scale(REACH));
            to = level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getLocation();
            var hit = ProjectileUtil.getEntityHitResult(level, player, from, to, new AABB(from, to).inflate(.16),
                entity -> entity instanceof Panel panel && panel.isPickable(),0);
            if (hit != null && hit.getEntity() instanceof Panel panel) {
                Vec3 normal=Vec3.atLowerCornerOf(panel.face().getNormal());
                Vec3 sweep=to.subtract(from);
                double denominator=sweep.dot(normal);
                if (Math.abs(denominator)<1.0E-6) return;
                double amount=panel.position().subtract(from).dot(normal)/denominator;
                if (amount>=0 && amount<=1) panel.smooth(player,from.add(sweep.scale(amount)));
            }
        }
    }

    static final class Panel extends Entity {
        private static final EntityDataAccessor<Integer> FACE = SynchedEntityData.defineId(Panel.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Integer> DESIGN = SynchedEntityData.defineId(Panel.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Boolean> TACKED = SynchedEntityData.defineId(Panel.class, EntityDataSerializers.BOOLEAN);
        private static final EntityDataAccessor<Byte> TILT = SynchedEntityData.defineId(Panel.class, EntityDataSerializers.BYTE);
        private static final EntityDataAccessor<Long> ADHESION = SynchedEntityData.defineId(Panel.class, EntityDataSerializers.LONG);
        private static final EntityDataAccessor<Boolean> SOFTENED = SynchedEntityData.defineId(Panel.class, EntityDataSerializers.BOOLEAN);
        private BlockPos anchor = BlockPos.ZERO;
        private UUID owner;
        private boolean creative;
        private long softenAt;
        private int lastCell = -1;
        private long lastStroke;

        Panel(EntityType<? extends Panel> type, Level level) {
            super(type, level);
            noPhysics = true;
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
            data.define(FACE, Direction.SOUTH.get3DDataValue());
            data.define(DESIGN, 0);
            data.define(TACKED, false);
            data.define(TILT, (byte)0);
            data.define(ADHESION, 0L);
            data.define(SOFTENED, false);
        }

        Direction face() { return Direction.from3DDataValue(entityData.get(FACE)); }
        int design() { return entityData.get(DESIGN); }
        boolean tacked() { return entityData.get(TACKED); }
        float tilt() { return entityData.get(TILT)/1000F; }
        boolean softened() { return entityData.get(SOFTENED); }
        long adhesion() { return entityData.get(ADHESION); }
        private long blankCells() { return SEALED & ~StickerCatalog.vinylCoverage(design()); }
        int band() { return band(adhesion()); }

        static int band(long adhesion) {
            for (int band = 0; band < BANDS; band++) {
                long rowMask = ((1L << COLUMNS) - 1) << (band * COLUMNS);
                if ((adhesion & rowMask) != rowMask) return band;
            }
            return BANDS;
        }

        private float side(Vec3 hit) {
            Vec3 right = Vec3.atLowerCornerOf(face().getCounterClockWise().getNormal());
            return (float)(hit.subtract(position()).dot(right) / WIDTH + .5);
        }

        private float down(Vec3 hit) {
            return 1 - ((float)(hit.y - getY()) - Mth.clamp(side(hit),0,1)*tilt()) / HEIGHT;
        }

        private void updateBounds() {
            boolean x = face().getAxis() == Direction.Axis.Z;
            double hx = x ? WIDTH/2 : .13, hz = x ? .13 : WIDTH/2;
            setBoundingBox(new AABB(getX()-hx,getY(),getZ()-hz,getX()+hx,getY()+HEIGHT+.073,getZ()+hz));
        }

        private boolean accessible(Player player) {
            return player.mayBuild() && !player.isSpectator() && level().mayInteract(player,anchor)
                && Vec3.atLowerCornerOf(face().getNormal()).dot(player.getEyePosition().subtract(position())) > 0;
        }

        private boolean validWall(ServerLevel level, ServerPlayer player) {
            for (int row = 0; row < 3; row++) for (int col = 0; col < 4; col++) {
                BlockPos pos = anchor.below(row).relative(face().getCounterClockWise(), col);
                BlockPos front = pos.relative(face());
                if (!level.hasChunkAt(pos) || !level.hasChunkAt(front)) {
                    if (player == null) continue;
                    return false;
                }
                var support = level.getBlockState(pos);
                if (!support.isFaceSturdy(level,pos,face()) || !support.getFluidState().isEmpty()
                    || player!=null && level.getBlockState(front).isCollisionShapeFullBlock(level,front)) return false;
                if (player != null && (!level.mayInteract(player,pos)
                    || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,pos,support,player)).isCanceled())) return false;
            }
            return true;
        }

        @Override public InteractionResult interactAt(Player player, Vec3 relativeHit, InteractionHand hand) {
            var held = player.getItemInHand(hand);
            if (held.is(StickerItems.SQUEEGEE.get()) && !player.isShiftKeyDown()) return InteractionResult.PASS;
            if (level().isClientSide) return InteractionResult.SUCCESS;
            if (!(player instanceof ServerPlayer serverPlayer) || !accessible(player)) return InteractionResult.FAIL;
            Vec3 hit = position().add(relativeHit);
            boolean rightTack = side(hit) > .76F && down(hit) < .24F;
            if (player.isShiftKeyDown() && (player.getUUID().equals(owner) || player.isCreative())
                && (adhesion() != SEALED || softened())) {
                if (rightTack && tacked() && adhesion()!=SEALED) {
                    entityData.set(TACKED,false);
                    entityData.set(TILT,(byte)0);
                    entityData.set(ADHESION,blankCells());
                    lastCell=-1;
                    HammerMod.sound(level(),hit,SoundEvents.BOOK_PAGE_TURN,.54F,.89F);
                } else recover(!player.isCreative());
                return InteractionResult.CONSUME;
            }
            if (adhesion() == SEALED && held.is(StickerItems.REMOVER.get())
                && StickerData.prep(held) == StickerData.STRAW && (player.getUUID().equals(owner) || player.isCreative())) {
                if (softenAt == 0) {
                    softenAt = level().getGameTime()+StickerItems.WAIT;
                    StickerItems.spray(serverPlayer,getBoundingBox().getCenter());
                }
                return InteractionResult.CONSUME;
            }
            if (!tacked() && rightTack) {
                entityData.set(TILT,(byte)Mth.clamp((int)((hit.y-getY()-HEIGHT+.074)*1000),-57,57));
                entityData.set(TACKED,true);
                HammerMod.sound(level(),hit,SoundEvents.BOOK_PAGE_TURN,.54F,1.35F);
                serverPlayer.displayClientMessage(Component.translatable("pneumatic_hammer.vinyl.squeegee"),true);
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        }

        void smooth(ServerPlayer player, Vec3 hit) {
            if (!tacked() || !accessible(player) || adhesion()==SEALED) return;
            int row = band();
            float t = down(hit);
            if (t < row/(float)BANDS-.027F || t > (row+1)/(float)BANDS+.027F) {
                lastCell = -1;
                return;
            }
            int cell = Mth.clamp((int)(side(hit)*COLUMNS),0,COLUMNS-1);
            long now = level().getGameTime();
            int previous = lastCell >= 0 && now-lastStroke <= 2 ? lastCell : cell;
            long mask = 0;
            for (int col = Math.min(previous,cell); col <= Math.max(previous,cell); col++) mask |= 1L << (row*COLUMNS+col);
            long next = adhesion() | mask;
            lastCell = cell;
            lastStroke = now;
            if (next == adhesion()) return;
            entityData.set(ADHESION,next);
            if (band(next) != row) {
                lastCell = -1;
                HammerMod.sound(level(),hit,SoundEvents.BOOK_PAGE_TURN,.65F,next==SEALED?.8F:1.04F);
            }
        }

        @Override public boolean isPickable() { return !isRemoved(); }
        @Override public boolean isPushable() { return false; }
        @Override public boolean isAttackable() { return false; }

        @Override public void tick() {
            super.tick();
            updateBounds();
            if (!(level() instanceof ServerLevel world)) return;
            if (softenAt>0 && world.getGameTime()>=softenAt && !softened()) entityData.set(SOFTENED,true);
            if (tickCount%20==0 && !validWall(world,null)) recover(!creative);
        }

        private void recover(boolean refund) {
            if (refund) spawnAtLocation(roll(design()));
            discard();
        }

        @Override protected void addAdditionalSaveData(CompoundTag tag) {
            tag.putLong("Anchor",anchor.asLong());
            if (owner!=null) tag.putUUID("Owner",owner);
            tag.putBoolean("Creative",creative);
            tag.putInt("Face",face().get3DDataValue());
            tag.putInt("Design",design());
            tag.putBoolean("Tacked",tacked());
            tag.putByte("Tilt",entityData.get(TILT));
            tag.putLong("Adhesion",adhesion());
            tag.putLong("SoftenAt",softenAt);
        }

        @Override protected void readAdditionalSaveData(CompoundTag tag) {
            anchor=BlockPos.of(tag.getLong("Anchor"));
            owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;
            creative=tag.getBoolean("Creative");
            Direction face=Direction.from3DDataValue(tag.getInt("Face"));
            entityData.set(FACE,face.getAxis().isVertical()?Direction.SOUTH.get3DDataValue():face.get3DDataValue());
            entityData.set(DESIGN,StickerCatalog.valid(tag.getInt("Design"))?tag.getInt("Design"):0);
            entityData.set(TACKED,tag.getBoolean("Tacked"));
            entityData.set(TILT,(byte)Mth.clamp(tag.getByte("Tilt"),-57,57));
            entityData.set(ADHESION,(tag.getLong("Adhesion") | blankCells()) & SEALED);
            softenAt=tag.getLong("SoftenAt");
            updateBounds();
        }
    }

    static final class Recipe extends CustomRecipe {
        Recipe(CraftingBookCategory category) { super(category); }

        private ItemStack source(CraftingInput input) {
            ItemStack sticker=ItemStack.EMPTY;
            int paper=0, slime=0;
            for (ItemStack stack : input.items()) {
                if (stack.isEmpty()) continue;
                if (stack.is(Items.PAPER)) paper++;
                else if (stack.is(Items.SLIME_BALL)) slime++;
                else if (sticker.isEmpty() && stack.is(StickerItems.STICKER.get()) && StickerData.loose(stack)!=null) sticker=stack;
                else return ItemStack.EMPTY;
            }
            return paper==3 && slime==1?sticker:ItemStack.EMPTY;
        }

        @Override public boolean matches(CraftingInput input, Level level) { return !source(input).isEmpty(); }
        @Override public ItemStack assemble(CraftingInput input, net.minecraft.core.HolderLookup.Provider access) {
            var loose=StickerData.loose(source(input));
            return loose==null?ItemStack.EMPTY:roll(loose.id());
        }
        @Override public boolean canCraftInDimensions(int w,int h) { return w*h>=5; }
        @Override public RecipeSerializer<?> getSerializer() { return StickerItems.VINYL_RECIPE.get(); }
    }
}
