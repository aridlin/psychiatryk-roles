package pl.aridlin.hammer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

final class HammerCombat {
    static final int WINDUP = 14;
    static final int RECOVERY = 15;
    static final int HIT_STOP = 3;
    static final double WAVE_RADIUS = 12;
    static final double WAVE_STEP = 1.0;
    private static final double REACH = 5;
    private static final int MAX_GLASS = 256;
    private static final TagKey<Block> GLASS = TagKey.create(Registries.BLOCK, ResourceLocation.parse("c:glass_blocks"));
    private static final TagKey<Block> PANES = TagKey.create(Registries.BLOCK, ResourceLocation.parse("c:glass_panes"));
    private static final Map<UUID, Swing> SWINGS = new HashMap<>();
    private static final Map<UUID, HeldHit> HIT_STOPS = new HashMap<>();
    private static final ArrayList<Wave> WAVES = new ArrayList<>();

    private record Swing(ServerPlayer player, ItemStack weapon, ServerLevel level, int impact) {}
    private record HeldHit(ServerPlayer player, LivingEntity target, int launch, Vec3 velocity) {}
    private record Wave(ServerPlayer player, ServerLevel world, Vec3 center, int start, Set<UUID> pushed) {}

    static boolean swinging(ServerPlayer player) { return SWINGS.containsKey(player.getUUID()); }

    static void attack(ServerPlayer player) {
        var stack = player.getMainHandItem();
        if (!player.isAlive() || player.isSpectator() || player.isUsingItem() || !stack.is(HammerMod.HAMMER.get())
            || swinging(player) || player.getCooldowns().isOnCooldown(stack.getItem())) return;
        if (HammerMod.pressure(stack) < HammerMod.FULL) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.low_pressure"), true);
            return;
        }
        SWINGS.put(player.getUUID(), new Swing(player, stack, player.serverLevel(), player.server.getTickCount() + WINDUP));
        player.getCooldowns().addCooldown(stack.getItem(), WINDUP + HIT_STOP + RECOVERY);
        var pos = player.getEyePosition();
        HammerMod.sound(player.level(), pos, SoundEvents.BREEZE_WHIRL, 1.20f, .61f);
        HammerNet.around(player, HammerNet.SWING, pos, -1);
    }

    static void melee(AttackEntityEvent event) {
        if (!event.getEntity().getMainHandItem().is(HammerMod.HAMMER.get())) return;
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player) attack(player);
    }

    static void tick(ServerTickEvent.Post event) {
        int now = event.getServer().getTickCount();
        var swings = SWINGS.values().iterator();
        while (swings.hasNext()) {
            var swing = swings.next();
            var player = swing.player();
            if (!player.isAlive() || player.isRemoved() || player.level() != swing.level()
                || player.getMainHandItem() != swing.weapon()) {
                swings.remove();
            } else if (now >= swing.impact()) {
                swings.remove();
                HammerMod.pressure(swing.weapon(), 0);
                impact(player, now);
            }
        }

        var hits = HIT_STOPS.values().iterator();
        while (hits.hasNext()) {
            var hit = hits.next();
            if (now < hit.launch()) continue;
            hits.remove();
            var target = hit.target();
            if (!target.isAlive() || target.level() != hit.player().level()) continue;
            float damage = Math.min(6, target.getHealth() - 1);
            if (damage > 0) target.hurt(hit.player().serverLevel().damageSources().playerAttack(hit.player()), damage);
            launch(target, hit.velocity());
        }

        WAVES.removeIf(wave -> {
            if (now < wave.start()) return false;
            double radius = (now - wave.start() + 1) * WAVE_STEP;
            pushWave(wave, Math.min(WAVE_RADIUS, radius));
            return radius >= WAVE_RADIUS;
        });
    }

    private static void impact(ServerPlayer player, int now) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        var block = player.pick(REACH, 1, false);
        double range = block.getType() == HitResult.Type.BLOCK ? eye.distanceTo(block.getLocation()) : REACH;
        Vec3 ray = look.scale(range);
        var mob = ProjectileUtil.getEntityHitResult(player, eye, eye.add(ray),
            player.getBoundingBox().expandTowards(ray).inflate(1), entity -> entity instanceof LivingEntity living
                && living.isAlive() && living.isPickable() && !living.isSpectator() && entity != player.getVehicle()
                && (!(entity instanceof ServerPlayer other) || player.canHarmPlayer(other)), range * range);
        if (mob != null && mob.getEntity() instanceof LivingEntity target) {
            Vec3 hit = mob.getLocation();
            Vec3 velocity = horizontal(look).scale(2.8).add(0, 1.05, 0);
            HIT_STOPS.putIfAbsent(target.getUUID(), new HeldHit(player, target, now + HIT_STOP, velocity));
            gong(level, hit);
            level.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, 26, .24, .25, .24, .48);
            HammerNet.around(player, HammerNet.MOB, hit, target.getId());
            return;
        }
        if (block instanceof BlockHitResult struck && block.getType() == HitResult.Type.BLOCK) {
            BlockPos at = struck.getBlockPos();
            Vec3 hit = struck.getLocation();
            BlockState state = level.getBlockState(at);
            if (isGlass(state)) {
                if (shatter(player, at) > 0) {
                    HammerMod.sound(level, hit, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.8f, .54f);
                    HammerMod.sound(level, hit, HammerMod.STRIKE_REVERB.get(), .42f, 1.2f);
                    HammerNet.around(player, HammerNet.GLASS, hit, -1);
                } else {
                    HammerNet.around(player, HammerNet.MISS, hit, -1);
                }
                return;
            }
            gong(level, hit);
            HammerMod.sound(level, hit, SoundEvents.GENERIC_EXPLODE.value(), 1.5f, .52f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                hit.x, hit.y, hit.z, 35, .35, .17, .35, .38);
            level.sendParticles(ParticleTypes.POOF, hit.x, hit.y + .15, hit.z, 25, .45, .12, .45, .2);
            WAVES.add(new Wave(player, level, hit, now + HIT_STOP, new HashSet<>()));
            HammerNet.around(player, HammerNet.GROUND, hit, -1);
            return;
        }
        HammerMod.sound(level, eye, SoundEvents.FIRE_EXTINGUISH, .85f, .69f);
        HammerNet.around(player, HammerNet.MISS, eye.add(look.scale(2)), -1);
    }

    private static void gong(ServerLevel level, Vec3 point) {
        level.playSeededSound(null, point.x, point.y, point.z,
            net.minecraft.core.Holder.direct(SoundEvents.ANVIL_LAND), net.minecraft.sounds.SoundSource.PLAYERS,
            1.22f, .58f, level.random.nextLong());
        HammerMod.sound(level, point, SoundEvents.BELL_BLOCK, 1.6f, .67f);
        HammerMod.sound(level, point, SoundEvents.IRON_GOLEM_ATTACK, .76f, .62f);
        HammerMod.sound(level, point, HammerMod.STRIKE_REVERB.get(), .98f, 1);
    }

    private static boolean isGlass(BlockState state) {
        return state.is(GLASS) || state.is(PANES) || state.is(Blocks.GLASS)
            || state.is(Blocks.GLASS_PANE) || state.is(Blocks.TINTED_GLASS)
            || state.getBlock() instanceof net.minecraft.world.level.block.StainedGlassBlock
            || state.getBlock() instanceof net.minecraft.world.level.block.StainedGlassPaneBlock;
    }

    private static int shatter(ServerPlayer player, BlockPos start) {
        var world = player.serverLevel();
        var pending = new ArrayDeque<BlockPos>();
        var visited = new HashSet<BlockPos>();
        pending.add(start);
        visited.add(start);
        int broken = 0;
        while (!pending.isEmpty() && broken < MAX_GLASS) {
            BlockPos pos = pending.removeFirst();
            if (!world.hasChunkAt(pos) || !isGlass(world.getBlockState(pos)) || !player.mayInteract(world, pos)
                || !player.gameMode.destroyBlock(pos)) continue;
            broken++;
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (visited.add(next)) pending.addLast(next);
            }
        }
        return broken;
    }

    private static void pushWave(Wave wave, double radius) {
        var center = wave.center();
        var field = new AABB(center.x - radius, center.y - 1.75, center.z - radius,
            center.x + radius, center.y + 3.25, center.z + radius);
        for (Entity entity : wave.world().getEntities(wave.player(), field,
            other -> other instanceof LivingEntity || other instanceof ItemEntity)) {
            if (entity.isSpectator() || wave.player().getVehicle() == entity
                || entity instanceof ServerPlayer other && !wave.player().canHarmPlayer(other)) continue;
            Vec3 offset = entity.position().subtract(center);
            double distance = offset.horizontalDistance();
            if (distance > radius || !wave.pushed().add(entity.getUUID())) continue;
            double force = 1.22 + 1.1 * (1 - distance / WAVE_RADIUS);
            Vec3 direction = distance > .025 ? horizontal(offset) : horizontal(wave.player().getLookAngle()).reverse();
            launch(entity, direction.scale(force).add(0, .52 + .20 * (1 - distance / WAVE_RADIUS), 0));
        }
    }

    private static Vec3 horizontal(Vec3 vector) {
        return new Vec3(vector.x, 0, vector.z).normalize();
    }

    private static void launch(Entity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.hurtMarked = true;
        if (entity instanceof ServerPlayer player) {
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
        }
    }

    static void holdTarget(EntityTickEvent.Pre event) {
        var entity = event.getEntity();
        if (entity.level().isClientSide || entity instanceof ServerPlayer || HIT_STOPS.isEmpty()) return;
        if (HIT_STOPS.containsKey(entity.getUUID())) event.setCanceled(true);
    }

    static void stop(ServerStoppedEvent event) {
        SWINGS.clear();
        HIT_STOPS.clear();
        WAVES.clear();
    }
}
