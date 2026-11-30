package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class Riveter extends Item {
    private static final float STROKE_DAMAGE = .5f, FINISH_DAMAGE = 20f;
    private static final int HIT_INTERVAL = 2;
    private static final int TRIGGER_TIMEOUT = 20;
    static final int RELOAD = 23;
    private static final int LIVE_PIN_TICKS = 200, CORPSE_TICKS = 1800;
    private static final String LOADED = "RivetLoaded";
    private static final String PINS = "PsychiatrykRivetPins";
    private static final String DROPPING = "PsychiatrykRivetDropUntil";
    private static final String HIT_STOP = "PsychiatrykRivetHitStop";
    private static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, HammerMod.id("rivet"));
    private static final ResourceKey<Enchantment> RIBBIT = ResourceKey.create(Registries.ENCHANTMENT,HammerMod.id("ribbit"));
    private static final Map<ServerPlayer, Trigger> TRIGGERS = new HashMap<>();

    private record Trigger(ItemStack weapon, ServerLevel level, int expires) {}

    Riveter(Properties properties) {
        super(properties);
    }

    @Override public int getEnchantmentValue() {
        return 12;
    }

    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        // A piston stroke changes durability and may change loaded state while the same tool stays in hand.
        return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
    }

    static boolean isHeld(ItemStack stack) {
        return stack.is(HammerMod.RIVETER.get());
    }

    static boolean loaded(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe().getBoolean(LOADED);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<net.minecraft.network.chat.Component> lines,
                                          net.minecraft.world.item.TooltipFlag flag) {
        if (loaded(stack)) {
            lines.add(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.rivet_loaded")
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        lines.add(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.rivet_reload")
            .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
        if (loaded(stack) || player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        var inventory = player.getInventory();
        for (int slot=0;slot<inventory.getContainerSize();slot++) {
            if (!inventory.getItem(slot).is(Items.IRON_NUGGET)) continue;
            if (player instanceof ServerPlayer serverPlayer) {
                inventory.removeItem(slot,1);
                inventory.setChanged();
                CustomData.update(DataComponents.CUSTOM_DATA,stack,tag -> {
                    tag.remove("RivetPressure");
                    tag.putBoolean(LOADED,true);
                });
                serverPlayer.getCooldowns().addCooldown(this,RELOAD);
                HammerMod.sound(level,player.position(),HammerMod.RIVET_LOAD.get(),.75f,1f);
                HammerNet.around(serverPlayer,HammerNet.RIVET_RELOAD,player.position(),player.getId());
            }
            return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.rivet_need_iron"),true);
        }
        return InteractionResultHolder.fail(stack);
    }

    static void trigger(ServerPlayer player, boolean held) {
        ItemStack stack = player.getMainHandItem();
        if (!held || !canStrike(player, stack)) {
            TRIGGERS.remove(player);
            return;
        }
        Trigger previous = TRIGGERS.put(player,
            new Trigger(stack, player.serverLevel(), player.server.getTickCount() + TRIGGER_TIMEOUT));
        if (previous == null || previous.weapon() != stack || previous.level() != player.level()) fire(player, stack);
    }

    static void fireHeld(ServerTickEvent.Post event) {
        int tick = event.getServer().getTickCount();
        var active = TRIGGERS.entrySet().iterator();
        while (active.hasNext()) {
            var next = active.next();
            ServerPlayer player = next.getKey();
            Trigger trigger = next.getValue();
            if (tick >= trigger.expires() || player.level() != trigger.level()
                || player.getMainHandItem() != trigger.weapon() || !canStrike(player, trigger.weapon())) {
                active.remove();
                continue;
            }
            fire(player, trigger.weapon());
        }
    }

    static void stop(ServerStoppedEvent event) {
        TRIGGERS.clear();
    }

    private static boolean canStrike(ServerPlayer player, ItemStack weapon) {
        return !player.isRemoved() && player.isAlive() && !player.isSpectator() && !player.isUsingItem() && isHeld(weapon);
    }

    private static boolean eligible(ServerPlayer player, LivingEntity target) {
        return target != player.getVehicle() && target.isAlive() && target.isAttackable() && !target.isSpectator()
            && player.canInteractWithEntity(target, 0) && player.hasLineOfSight(target)
            && (!(target instanceof ServerPlayer other) || (!other.getAbilities().invulnerable && player.canHarmPlayer(other)));
    }

    private static void fire(ServerPlayer player, ItemStack stack) {
        if (player.getCooldowns().isOnCooldown(stack.getItem())) return;
        double reach = player.entityInteractionRange();
        Vec3 eye = player.getEyePosition();
        Vec3 aim = player.getLookAngle();
        var block = player.pick(reach, 1, false);
        if (block.getType() == HitResult.Type.BLOCK) reach = eye.distanceTo(block.getLocation());
        var extent = aim.scale(reach);
        var hit = ProjectileUtil.getEntityHitResult(player, eye, eye.add(extent),
            player.getBoundingBox().expandTowards(extent).inflate(1),
            entity -> entity instanceof LivingEntity living && eligible(player, living), reach*reach);
        if (hit != null) {
            // Keep the ordinary attack event in the path so other mods can protect the target.
            player.attack(hit.getEntity());
            return;
        }
        player.getCooldowns().addCooldown(stack.getItem(),HIT_INTERVAL);
        Vec3 muzzle = eye.add(aim.scale(.75));
        HammerMod.sound(player.level(),muzzle,HammerMod.RIVET_AIR.get(),.40f,1.05f);
        HammerNet.around(player,HammerNet.RIVET_STROKE,muzzle,-1);
        stack.hurtAndBreak(1,player,EquipmentSlot.MAINHAND);
    }

    static void attack(AttackEntityEvent event) {
        ItemStack stack = event.getEntity().getMainHandItem();
        if (!isHeld(stack)) return;
        event.setCanceled(true);
        if (!(event.getEntity() instanceof ServerPlayer player) || !canStrike(player, stack)
            || player.getCooldowns().isOnCooldown(stack.getItem())) return;
        if (!(event.getTarget() instanceof LivingEntity target) || !eligible(player, target)) return;

        var level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 contact = target.getBoundingBox().clip(eye, eye.add(player.getLookAngle().scale(player.entityInteractionRange() + .3)))
            .orElseGet(() -> target.getBoundingBox().getCenter());
        player.getCooldowns().addCooldown(stack.getItem(),HIT_INTERVAL);

        boolean planting = loaded(stack);
        var marks = RivetDrive.read(target);
        RivetDrive.Stroke drive = planting || marks.stream().noneMatch(mark -> !mark.embedded())
            ? null : RivetDrive.advance(marks);
        int finished = drive == null ? 0 : drive.finishingCount();
        Vec3 velocity = target.getDeltaMovement();
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE);
        boolean ribbit = EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet().stream()
            .anyMatch(entry -> entry.getIntValue() > 0 && entry.getKey().is(RIBBIT));
        float multiplier = ribbit && target instanceof Frog ? 30f : 1f;
        if (!target.hurt(new DamageSource(type,player),(STROKE_DAMAGE + FINISH_DAMAGE * finished)*multiplier)) {
            stack.hurtAndBreak(1,player,EquipmentSlot.MAINHAND);
            return;
        }
        if (planting) {
            CustomData.update(DataComponents.CUSTOM_DATA,stack,tag -> tag.remove(LOADED));
            RivetDrive.save(target,RivetDrive.add(marks,RivetDrive.plant(target,contact,player.getLookAngle())));
        } else if (drive != null) {
            var updated = drive.advanced();
            for (RivetDrive.Mark mark : drive.completed()) {
                // The final stroke drives the rivet toward the surface behind the target.
                Pin pin = !(target instanceof EnderDragon) && (!(target instanceof ServerPlayer) || target.isAlive())
                    ? adjacentWall(level,target,player.getLookAngle(),mark.worldPoint(target.position(),target.yBodyRot))
                    : null;
                if (pin == null) RivetDrive.embed(updated,mark);
                else attach(target,pin,velocity);
            }
            RivetDrive.save(target,updated);
        }
        if (target.isAlive() && read(target) == null) nudgeTarget(player, target);
        HammerMod.sound(level,contact,finished > 0 ? HammerMod.RIVET_SEAT.get() : HammerMod.RIVET_TAP.get(),
            finished > 0 ? .95f : .57f, .94f + level.random.nextFloat()*.12f);
        if (ribbit && finished>0) HammerMod.sound(level,contact,HammerMod.RIBBIT.get(),.8f,1f);
        if (!(target instanceof ServerPlayer) && (planting || finished > 0)) {
            target.getPersistentData().putLong(HIT_STOP,level.getGameTime()+(finished>0 ? 5 : 2));
        }
        int action = finished>0 ? HammerNet.RIVET_FINISH : planting ? HammerNet.RIVET_PLANT : HammerNet.RIVET_HIT;
        HammerNet.around(player,action,contact,target.getId());
        stack.hurtAndBreak(1,player,EquipmentSlot.MAINHAND);
    }

    private static void nudgeTarget(ServerPlayer player, LivingEntity target) {
        Vec3 away = target.position().subtract(player.position()).multiply(1, 0, 1).normalize();
        double resistance = target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        double carry = target.getDeltaMovement().dot(away);
        double push = Math.min(.070 * (1 - resistance), .12 - carry);
        if (push <= 0 || away.lengthSqr() < .01) return;

        target.push(away.x * push, 0, away.z * push);
        target.hurtMarked = true;
    }

    static void holdImpact(EntityTickEvent.Pre event) {
        Entity target = event.getEntity();
        if (!(target instanceof LivingEntity) || target.level().isClientSide) return;
        long until = target.getPersistentData().getLong(HIT_STOP);
        if (until > target.level().getGameTime()) event.setCanceled(true);
        else if (until != 0) target.getPersistentData().remove(HIT_STOP);
    }

    private static Pin adjacentWall(ServerLevel level, LivingEntity target, Vec3 aim, Vec3 contact) {
        Direction into = Math.abs(aim.x) > Math.abs(aim.z)
            ? (aim.x > 0 ? Direction.EAST : Direction.WEST)
            : (aim.z > 0 ? Direction.SOUTH : Direction.NORTH);
        var bounds = target.getBoundingBox();
        double padding = Math.min(.10, target.getBbWidth() * .25);
        double y = Mth.clamp(contact.y, bounds.minY + .08, Math.max(bounds.minY + .08, bounds.maxY - .08));
        double x = Mth.clamp(contact.x, bounds.minX + padding, bounds.maxX - padding);
        double z = Mth.clamp(contact.z, bounds.minZ + padding, bounds.maxZ - padding);
        Vec3 start = new Vec3(into.getAxis() == Direction.Axis.X ? target.getX() : x, y,
            into.getAxis() == Direction.Axis.Z ? target.getZ() : z);
        Vec3 normal = Vec3.atLowerCornerOf(into.getOpposite().getNormal());
        Vec3 end = start.subtract(normal.scale(target.getBbWidth() * .5 + .13));
        var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != into.getOpposite()
            || !level.getBlockState(hit.getBlockPos()).isFaceSturdy(level, hit.getBlockPos(), hit.getDirection())) return null;
        double depth = hit.getLocation().distanceTo(start) + target.getBbWidth() * .5 + .026;
        Vec3 head = hit.getLocation().add(normal.scale(depth));
        return new Pin(hit.getBlockPos(), hit.getDirection(), hit.getLocation(), head);
    }

    private static void attach(LivingEntity target, Pin pin, Vec3 incomingVelocity) {
        long now = target.level().getGameTime();
        State current = read(target);
        List<Pin> pins = new ArrayList<>();
        if (current != null && current.expires() > now && current.pins().getFirst().face() == pin.face()) {
            pins.addAll(current.pins());
        }
        if (pins.stream().noneMatch(p -> p.head().distanceToSqr(pin.head()) < .07)) {
            if (pins.size() == 2) pins.removeLast();
            pins.add(pin);
        }
        Vec3 foot = current != null && !pins.isEmpty() && pins.getFirst() != pin ? current.foot() : target.position();
        Vec3 swivel = Vec3.atLowerCornerOf(pin.face().getNormal()).cross(new Vec3(0,1,0));
        float spin = (float)Mth.clamp(incomingVelocity.dot(swivel) * 4.0, -6, 6);
        if (Math.abs(spin) < .40f) spin = (target.getId() % 2 == 0) ? 2.25f : -2.25f;
        long died = target.isDeadOrDying() ? now : -1;
        state(target, new State(List.copyOf(pins), foot, target.getYRot(),
            died < 0 ? now + LIVE_PIN_TICKS : now + CORPSE_TICKS, died, spin));
        stop(target);
    }

    static void death(LivingDeathEvent event) {
        var target = event.getEntity();
        State old = read(target);
        if (old != null && target.level() instanceof ServerLevel level) {
            long now = level.getGameTime();
            state(target, target instanceof ServerPlayer ? null : new State(old.pins(), old.foot(), old.yaw(), now + CORPSE_TICKS, now, old.spin()));
        }
    }

    static void tick(EntityTickEvent.Post event) {
        Entity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !(target instanceof LivingEntity)
            || !target.getPersistentData().contains(PINS)) return;
        State data = read(target);
        if (data == null) return;
        long now = level.getGameTime();
        if (data.expires() <= now) {
            state(target, null);
            return;
        }
        var intact = data.pins().stream().filter(p -> level.hasChunkAt(p.block())
            && level.getBlockState(p.block()).isFaceSturdy(level,p.block(),p.face())).toList();
        if (intact.size() != data.pins().size()) {
            if (intact.isEmpty()) {
                if (((LivingEntity)target).isDeadOrDying()) target.getPersistentData().putLong(DROPPING, now + 12);
                state(target, null);
                return;
            }
            state(target, new State(intact,data.foot(),data.yaw(),data.expires(),data.death(),data.spin()));
        }
        if (target.position().distanceToSqr(data.foot()) > 2.25) {
            state(target, null);
            return;
        }
        if (target instanceof ServerPlayer player) {
            if (target.position().distanceToSqr(data.foot()) > .0144) {
                player.connection.teleport(data.foot().x, data.foot().y, data.foot().z, player.getYRot(), player.getXRot());
            }
        } else if (!target.position().equals(data.foot())) {
            target.setPos(data.foot());
        }
        if (target.getDeltaMovement().lengthSqr() > 0) stop(target);
    }

    private static void stop(Entity entity) {
        entity.setDeltaMovement(Vec3.ZERO);
        entity.hasImpulse = true;
        entity.hurtMarked = true;
    }

    static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Entity target = event.getTarget();
        if (target.getPersistentData().contains(PINS)) {
            PacketDistributor.sendToPlayer(player,new HammerNet.Rivets(target.getId(),target.getPersistentData().getCompound(PINS)));
        }
        var driven = RivetDrive.packet(target);
        if (!driven.marks().getList("Marks",10).isEmpty()) PacketDistributor.sendToPlayer(player,driven);
    }

    public static boolean holdCorpse(LivingEntity target) {
        if (target instanceof ServerPlayer || !(target.level() instanceof ServerLevel level) || target.deathTime < 19) return false;
        long now = level.getGameTime();
        if (target.getPersistentData().getLong(DROPPING) > now) return true;
        State data = read(target);
        return data != null && data.death() >= 0 && data.expires() > now;
    }

    private static State read(Entity target) {
        CompoundTag nbt = target.getPersistentData();
        return nbt.contains(PINS) ? State.fromTag(nbt.getCompound(PINS)) : null;
    }

    private static void state(Entity target, State state) {
        CompoundTag payload = state == null ? new CompoundTag() : state.toTag();
        if (state == null) target.getPersistentData().remove(PINS);
        else target.getPersistentData().put(PINS, payload);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(target, new HammerNet.Rivets(target.getId(),payload));
    }

    record Pin(BlockPos block, Direction face, Vec3 wallPoint, Vec3 head) {}

    record State(List<Pin> pins, Vec3 foot, float yaw, long expires, long death, float spin) {
        CompoundTag toTag() {
            var root = new CompoundTag();
            root.put("Foot", vector(foot));
            root.putFloat("Yaw", yaw);
            root.putLong("Expires", expires);
            root.putLong("Death", death);
            root.putFloat("Spin", spin);
            var list = new ListTag();
            for (Pin pin : pins) {
                var item = new CompoundTag();
                item.putLong("Block",pin.block().asLong());
                item.putString("Face",pin.face().getName());
                item.put("Wall",vector(pin.wallPoint()));
                item.put("Head",vector(pin.head()));
                list.add(item);
            }
            root.put("Pins",list);
            return root;
        }

        static State fromTag(CompoundTag root) {
            var list = root.getList("Pins",10);
            if (list.isEmpty()) return null;
            List<Pin> pins = new ArrayList<>();
            for (int i=0;i<Math.min(2,list.size());i++) {
                var item = list.getCompound(i);
                Direction face = Direction.byName(item.getString("Face"));
                if (face != null && face.getAxis().isHorizontal()) {
                    pins.add(new Pin(BlockPos.of(item.getLong("Block")),face,vector(item.getCompound("Wall")),vector(item.getCompound("Head"))));
                }
            }
            return pins.isEmpty() ? null : new State(List.copyOf(pins),vector(root.getCompound("Foot")),root.getFloat("Yaw"),
                root.getLong("Expires"),root.getLong("Death"),root.getFloat("Spin"));
        }

        private static CompoundTag vector(Vec3 v) {
            var tag = new CompoundTag();
            tag.putDouble("X",v.x);
            tag.putDouble("Y",v.y);
            tag.putDouble("Z",v.z);
            return tag;
        }

        private static Vec3 vector(CompoundTag tag) {
            return new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
        }
    }
}
