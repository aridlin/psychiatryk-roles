package pl.aridlin.hammer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import org.joml.Vector3f;

final class ThrowingCards extends Item {
    static final int JP2 = 52;
    static final int CHARGE_TICKS = 12;
    private static final int USE_TICKS = 72000;
    private static final double CHARGED_RANGE = 256.0;
    private static final double ENTITY_SCAN_STEP = 16.0;
    private static final String NEXT_CARD = "NextThrowingCard";
    ThrowingCards(Properties properties) {
        super(properties);
    }

    @Override public int getEnchantmentValue() { return 12; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BOW; }
    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return USE_TICKS; }

    private static int storedFace(ItemStack deck) {
        var tag = deck.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe();
        return tag.contains(NEXT_CARD, Tag.TAG_INT) ? Math.clamp(tag.getInt(NEXT_CARD), 0, JP2) : -1;
    }

    static int nextFace(ItemStack deck) {
        return Math.max(0, storedFace(deck));
    }

    private static int roll(RandomSource random) {
        return random.nextInt(2137) == 0 ? JP2 : random.nextInt(JP2);
    }

    private static void prepareNext(ItemStack deck, RandomSource random) {
        int next = roll(random);
        CustomData.update(DataComponents.CUSTOM_DATA, deck, tag -> tag.putInt(NEXT_CARD, next));
    }

    @Override public void inventoryTick(ItemStack deck, Level level, Entity owner, int slot, boolean selected) {
        if (owner instanceof ServerPlayer player && storedFace(deck) < 0) prepareNext(deck, player.getRandom());
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.cards.controls").withStyle(ChatFormatting.GRAY));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.pass(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingTicks) {
        if (user instanceof ServerPlayer player && USE_TICKS - remainingTicks >= CHARGE_TICKS) {
            fire(player, stack, true);
        }
    }

    static void flick(ServerPlayer player) {
        if (!player.isUsingItem()) fire(player, player.getMainHandItem(), false);
    }

    static void cancelMelee(AttackEntityEvent event) {
        if (event.getEntity().getMainHandItem().is(HammerMod.CARDS.get())) event.setCanceled(true);
    }

    private static void fire(ServerPlayer player, ItemStack deck, boolean charged) {
        if (player.getMainHandItem() != deck || !deck.is(HammerMod.CARDS.get()) || !player.isAlive()
            || player.isSpectator() || player.getCooldowns().isOnCooldown(deck.getItem())) return;

        int prepared = storedFace(deck);
        int face = prepared < 0 ? roll(player.getRandom()) : prepared;
        ServerLevel world = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 direction = player.getLookAngle();
        if (charged) {
            Vec3 limit = eye.add(direction.scale(loadedRange(world, eye, direction)));
            HitResult block = world.clip(new ClipContext(eye, limit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            Vec3 end = block.getType() == HitResult.Type.BLOCK ? block.getLocation() : limit;
            EntityHitResult target = findTarget(player, eye, end, direction);
            Card card = new Card(HammerMod.FLYING_CARD.get(), world);
            card.setOwner(player);
            card.setFace(face);
            if (target != null && target.getEntity() instanceof LivingEntity living) {
                end = surfaceOf(living, eye, target.getLocation(), target.getLocation());
                if (strike(player, living, null, end, face, 7)) card.embed(living, end, direction);
            } else if (block instanceof BlockHitResult surface && block.getType() == HitResult.Type.BLOCK) {
                card.embed(surface, direction);
            }
            if (!card.embedded()) {
                card.spent = true;
                card.setPos(end);
                card.setDeltaMovement(new Vec3(0, .16, 0));
            }
            Vec3 hand = direction.cross(new Vec3(0, 1, 0)).normalize();
            double side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? .24 : -.24;
            Vec3 start = eye.add(direction.scale(.38)).add(hand.scale(side)).subtract(0, .2, 0);
            if (end.subtract(start).dot(direction) > .01) HammerNet.cardTrail(world, start, end);
            if (world.hasChunkAt(card.blockPosition())) world.addFreshEntity(card);
            HammerMod.sound(world, eye, SoundEvents.BREEZE_SHOOT, 1.2F, 1.4F);
        } else {
            Card card = new Card(HammerMod.FLYING_CARD.get(), world);
            card.setOwner(player);
            card.setFace(face);
            card.aimedDown = direction.y < -.5;
            card.setPos(eye.subtract(0, .14, 0));
            card.shoot(direction.x, direction.y, direction.z, 2.9F, 0);
            if (!world.addFreshEntity(card)) return;
            HammerMod.sound(world, eye, SoundEvents.BOOK_PAGE_TURN, 1.05F, 1.55F);
        }
        player.swing(InteractionHand.MAIN_HAND, true);
        player.getCooldowns().addCooldown(deck.getItem(), charged ? 12 : 5);
        prepareNext(deck, player.getRandom());
        deck.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
    }

    private static double loadedRange(ServerLevel world, Vec3 start, Vec3 direction) {
        int x = SectionPos.blockToSectionCoord(BlockPos.containing(start).getX());
        int z = SectionPos.blockToSectionCoord(BlockPos.containing(start).getZ());
        int stepX = direction.x < 0 ? -1 : 1;
        int stepZ = direction.z < 0 ? -1 : 1;
        double nextX = nextBoundary(start.x, direction.x, x, stepX);
        double nextZ = nextBoundary(start.z, direction.z, z, stepZ);
        double distance = 0;
        // Walk the chunk columns along the ray without requesting new chunks.
        while (distance < CHARGED_RANGE && world.hasChunk(x, z)) {
            if (nextX <= nextZ) {
                distance = nextX;
                nextX += 16.0 / Math.abs(direction.x);
                x += stepX;
            } else {
                distance = nextZ;
                nextZ += 16.0 / Math.abs(direction.z);
                z += stepZ;
            }
        }
        return distance >= CHARGED_RANGE ? CHARGED_RANGE : Math.max(0, distance - .08);
    }

    private static double nextBoundary(double coordinate, double direction, int chunk, int step) {
        return direction == 0 ? Double.POSITIVE_INFINITY : ((chunk + (step > 0 ? 1 : 0)) * 16.0 - coordinate) / direction;
    }

    private static EntityHitResult findTarget(ServerPlayer player, Vec3 start, Vec3 end, Vec3 direction) {
        double length = start.distanceTo(end);
        for (double offset = 0; offset < length; offset += ENTITY_SCAN_STEP) {
            Vec3 from = start.add(direction.scale(offset));
            Vec3 to = start.add(direction.scale(Math.min(offset + ENTITY_SCAN_STEP, length)));
            var bounds = new net.minecraft.world.phys.AABB(from, to).inflate(1);
            var hit = ProjectileUtil.getEntityHitResult(player, from, to, bounds,
                candidate -> canHit(player, candidate), from.distanceToSqr(to));
            if (hit != null) return hit;
        }
        return null;
    }

    private static boolean canHit(ServerPlayer owner, Entity entity) {
        return entity instanceof LivingEntity target && target != owner && target.isAlive()
            && target.isPickable() && target.isAttackable() && !target.isSpectator()
            && target != owner.getVehicle() && (!(target instanceof Player player) || owner.canHarmPlayer(player));
    }

    private static Vec3 surfaceOf(LivingEntity target, Vec3 from, Vec3 to, Vec3 fallback) {
        var bounds = target.getBoundingBox();
        return bounds.clip(from, to).orElseGet(() -> bounds.clip(from, bounds.getCenter()).orElse(fallback));
    }

    private static boolean strike(ServerPlayer owner, Entity target, Card projectile, Vec3 contact, int face, float damage) {
        var source = projectile == null ? owner.damageSources().playerAttack(owner) : owner.damageSources().thrown(projectile, owner);
        boolean damaged = target.hurt(source, face == JP2 ? 2137 : damage);
        if (damaged) {
            HammerMod.sound(owner.level(), contact, face == JP2 ? SoundEvents.BELL_BLOCK : SoundEvents.PLAYER_ATTACK_CRIT,
                .72F, face == JP2 ? .87F : 1.5F);
        }
        return damaged;
    }

    static final class Card extends ThrowableProjectile {
        private static final EntityDataAccessor<Integer> FACE = SynchedEntityData.defineId(Card.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Boolean> GROUNDED =
            SynchedEntityData.defineId(Card.class, EntityDataSerializers.BOOLEAN);
        private static final EntityDataAccessor<Integer> ATTACHED_ENTITY =
            SynchedEntityData.defineId(Card.class, EntityDataSerializers.INT);
        private static final EntityDataAccessor<Vector3f> EMBED_DIRECTION =
            SynchedEntityData.defineId(Card.class, EntityDataSerializers.VECTOR3);
        private static final EntityDataAccessor<Vector3f> BODY_OFFSET =
            SynchedEntityData.defineId(Card.class, EntityDataSerializers.VECTOR3);
        private boolean spent;
        private boolean aimedDown;
        private int settledTicks;
        private LivingEntity attachment;
        private BlockPos struckBlock;
        private BlockState struckState;

        Card(EntityType<? extends Card> type, Level level) {
            super(type, level);
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
            builder.define(FACE, 0);
            builder.define(GROUNDED, false);
            builder.define(ATTACHED_ENTITY, -1);
            builder.define(EMBED_DIRECTION, new Vector3f());
            builder.define(BODY_OFFSET, new Vector3f());
        }

        int face() { return getEntityData().get(FACE); }
        void setFace(int face) { getEntityData().set(FACE, face); }
        boolean grounded() { return getEntityData().get(GROUNDED); }
        boolean embedded() { return getEntityData().get(EMBED_DIRECTION).lengthSquared() > .001F; }
        int attachedId() { return getEntityData().get(ATTACHED_ENTITY); }
        Vec3 bodyOffset() { return new Vec3(getEntityData().get(BODY_OFFSET)); }
        Vec3 embedDirection() { return new Vec3(getEntityData().get(EMBED_DIRECTION)); }

        @Override protected double getDefaultGravity() { return .042; }

        @Override protected boolean canHitEntity(Entity entity) {
            return !spent && super.canHitEntity(entity) && getOwner() instanceof ServerPlayer owner && canHit(owner, entity);
        }

        @Override protected void onHit(HitResult hit) {
            if (!(level() instanceof ServerLevel world)) return;
            if (hit instanceof EntityHitResult target && target.getEntity() instanceof LivingEntity living
                && !spent && getOwner() instanceof ServerPlayer owner && canHit(owner, living)) {
                Vec3 velocity = getDeltaMovement();
                Vec3 contact = surfaceOf(living, position(), position().add(velocity), hit.getLocation());
                if (strike(owner, living, this, contact, face(), 5)) {
                    embed(living, contact, velocity.normalize());
                    return;
                }
                setDeltaMovement(velocity.x * .13, .15, velocity.z * .13);
                spent = true;
            } else if (hit instanceof BlockHitResult surface) {
                if (!spent && (surface.getDirection() != Direction.UP || aimedDown)) {
                    embed(surface, getDeltaMovement().normalize());
                    HammerMod.sound(world, hit.getLocation(), SoundEvents.BOOK_PAGE_TURN, .5F, 1.25F);
                    return;
                }
                spent = true;
                Vec3 normal = Vec3.atLowerCornerOf(surface.getDirection().getNormal());
                setPos(hit.getLocation().add(normal.scale(.04)));
                if (surface.getDirection() == Direction.UP) {
                    setDeltaMovement(Vec3.ZERO);
                    setNoGravity(true);
                    getEntityData().set(GROUNDED, true);
                    HammerMod.sound(world, hit.getLocation(), SoundEvents.BOOK_PAGE_TURN, .5F, 1.25F);
                } else {
                    Vec3 velocity = getDeltaMovement();
                    setDeltaMovement(velocity.subtract(normal.scale(1.4 * velocity.dot(normal))).scale(.35));
                }
            }
        }

        private void embed(LivingEntity living, Vec3 contact, Vec3 direction) {
            attachment = living;
            float yaw = living.yBodyRot * Mth.DEG_TO_RAD;
            getEntityData().set(ATTACHED_ENTITY, living.getId());
            getEntityData().set(BODY_OFFSET, contact.subtract(living.position()).yRot(yaw).toVector3f());
            seat(contact, direction.yRot(yaw));
        }

        private void embed(BlockHitResult hit, Vec3 direction) {
            struckBlock = hit.getBlockPos();
            struckState = level().getBlockState(struckBlock);
            seat(hit.getLocation(), direction);
        }

        private void seat(Vec3 contact, Vec3 direction) {
            spent = true;
            setPos(contact);
            setDeltaMovement(Vec3.ZERO);
            setNoGravity(true);
            getEntityData().set(EMBED_DIRECTION, direction.toVector3f());
        }

        @Override public void tick() {
            if (!grounded() && !embedded()) {
                super.tick();
                return;
            }
            if (level().isClientSide()) return;
            if (++settledTicks >= 80) {
                discard();
                return;
            }
            if (attachment != null && !attachment.isRemoved() && attachment.level() == level()) {
                setPos(attachment.position().add(bodyOffset().yRot(-attachment.yBodyRot * Mth.DEG_TO_RAD)));
            } else if (embedded() && (attachment != null || struckBlock != null && level().getBlockState(struckBlock) != struckState)) {
                attachment = null;
                struckBlock = null;
                getEntityData().set(ATTACHED_ENTITY, -1);
                getEntityData().set(EMBED_DIRECTION, new Vector3f());
                setNoGravity(false);
            }
        }
    }
}
