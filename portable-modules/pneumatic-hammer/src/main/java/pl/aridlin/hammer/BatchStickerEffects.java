package pl.aridlin.hammer;

import static pl.aridlin.hammer.StickerEffects.*;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class BatchStickerEffects {
    private static final String RIVET_COOLDOWN = "StickerRivetBiteReady";
    private static final String BELL_COOLDOWN = "StickerBreachBellReady";
    private static final String BACKBEAT_COOLDOWN = "StickerBackbeatReady";
    private static final String RUSH_COOLDOWN = "StickerRushHourReady";
    private static final String COUNTER_COOLDOWN = "StickerCounterweightReady";
    private static final String AIR_COOLDOWN = "StickerAirTabReady";
    private static final String EMBER_COOLDOWN = "StickerEmberLinerReady";
    private static final Map<ServerPlayer, Mark> BEATS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Mark> RETALIATION = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> STEADY = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> SNOW = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> LAST_AIR = new WeakHashMap<>();
    private static final String BITE_COOLDOWN = "StickerSecondBiteReady";
    private static final Map<ServerPlayer, Strike> STRIKES = new WeakHashMap<>();
    private static final Map<ServerPlayer, Map<LivingEntity, Long>> BURNS = new WeakHashMap<>();

    private record Mark(LivingEntity entity, long until) {}

    private static final class Strike {
        final LivingEntity target;
        final long tick;
        final float strength;
        final boolean sprinting;
        boolean rivet, bell, beat, counter;

        Strike(LivingEntity target, long tick, float strength, boolean sprinting) {
            this.target = target;
            this.tick = tick;
            this.strength = strength;
            this.sprinting = sprinting;
        }
    }

    private BatchStickerEffects() {}

    static void install() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, BatchStickerEffects::aim);
        bus.addListener(BatchStickerEffects::raw);
        bus.addListener(EventPriority.LOWEST, BatchStickerEffects::landing);
        bus.addListener(BatchStickerEffects::confirmedStrike);
        bus.addListener(BatchStickerEffects::workSpeed);
        bus.addListener(BatchStickerEffects::wearing);
        bus.addListener(EventPriority.LOWEST, BatchStickerEffects::mined);
    }

    private static void aim(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        STRIKES.remove(player);
        if (event.getTarget() instanceof LivingEntity target && !(target instanceof Player)
            && StickerData.present(player.getMainHandItem())) {
            STRIKES.put(player, new Strike(target, tick(player), player.getAttackStrengthScale(.5F),
                player.isSprinting() && player.onGround()));
        }
    }

    private static long tick(ServerPlayer player) { return player.serverLevel().getGameTime(); }

    private static Strike strike(ServerPlayer player, DamageSource source, LivingEntity target) {
        var strike = STRIKES.get(player);
        return strike != null && strike.tick == tick(player) && strike.target == target
            && source.getDirectEntity() == player && source.is(DamageTypes.PLAYER_ATTACK) ? strike : null;
    }

    private static boolean ready(ServerPlayer player, String cooldown) {
        return tick(player) >= player.getPersistentData().getLong(cooldown);
    }

    private static void setCooldown(ServerPlayer player, String key, int duration) {
        player.getPersistentData().putLong(key, tick(player) + duration);
    }

    private static void raw(LivingIncomingDamageEvent event) {
        var target = event.getEntity();
        if (event.getSource().is(DamageTypeTags.IS_FALL) && event.getAmount() > 0 && event.getAmount() <= 6
            && SOFT_STEP.worn(target, EquipmentSlot.FEET)) event.setAmount(event.getAmount() * .85F);
        if (target instanceof ServerPlayer wearer && event.getSource().is(DamageTypeTags.IS_FREEZING)
            && wearer.isInPowderSnow && SNOW_SHOE.worn(wearer, EquipmentSlot.FEET) && !SNOW.containsKey(wearer)) {
            SNOW.put(wearer, tick(wearer) + 20);
            event.setCanceled(true);
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        var hit = strike(player, event.getSource(), target);
        if (hit == null || event.getAmount() <= 0) return;
        var weapon = player.getMainHandItem();
        hit.bell = target instanceof Enemy && weapon.getItem() instanceof SwordItem
            && BREACH_BELL.present(weapon) && ready(player, BELL_COOLDOWN);
        hit.rivet = hit.strength >= .99F && target.getHealth() < target.getMaxHealth() * .5F
            && RIVET_BITE.present(weapon) && ready(player, RIVET_COOLDOWN);
        if (hit.bell) event.setAmount(event.getAmount() + 3);
        if (hit.rivet) event.setAmount(event.getAmount() + 2);
        hit.beat = hit.strength >= .90F && target instanceof Enemy && weapon.getItem() instanceof SwordItem
            && BACKBEAT.present(weapon) && ready(player, BACKBEAT_COOLDOWN)
            && matches(BEATS.get(player), target, player);
        hit.counter = hit.strength >= .99F && COUNTERWEIGHT.present(weapon) && ready(player, COUNTER_COOLDOWN)
            && matches(RETALIATION.get(player), target, player);
        if (hit.beat) event.setAmount(event.getAmount() + 3);
        if (hit.counter) event.setAmount(event.getAmount() + 2);
    }

    private static void confirmedStrike(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0) return;
        var target = event.getEntity();
        if (target instanceof ServerPlayer wearer && directMelee(event.getSource())
            && event.getSource().getDirectEntity() instanceof LivingEntity attacker) {
            RETALIATION.put(wearer, new Mark(attacker, tick(wearer) + 40));
            if (wearer.isCrouching() && wearer.onGround() && STEADY_STEP.worn(wearer, EquipmentSlot.FEET)) {
                STEADY.put(wearer, tick(wearer));
            }
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        var hit = strike(player, event.getSource(), target);
        if (hit == null) return;
        if (hit.bell) setCooldown(player, BELL_COOLDOWN, 120);
        if (hit.rivet) setCooldown(player, RIVET_COOLDOWN, 40);
        if (hit.counter) setCooldown(player, COUNTER_COOLDOWN, 80);
        if (hit.beat) {
            BEATS.remove(player);
            setCooldown(player, BACKBEAT_COOLDOWN, 100);
        }
        var weapon = player.getMainHandItem();
        if (!(target instanceof Enemy) || !(weapon.getItem() instanceof SwordItem)) return;
        if (!hit.beat && hit.strength >= .90F && BACKBEAT.present(weapon) && ready(player, BACKBEAT_COOLDOWN)) {
            BEATS.put(player, new Mark(target, tick(player) + 60));
        }
        if (hit.sprinting && RUSH_HOUR.present(weapon) && ready(player, RUSH_COOLDOWN)) {
            var speed = player.getEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED);
            if (speed == null || speed.getAmplifier() < 1 || speed.getAmplifier() == 1 && speed.getDuration() < 80) {
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, 80, 1));
                setCooldown(player, RUSH_COOLDOWN, 240);
            }
        }
        if (hit.strength >= .99F && target.getHealth() <= 0 && SECOND_BITE.present(weapon)
            && ready(player, BITE_COOLDOWN)) {
            player.heal(2);
            setCooldown(player, BITE_COOLDOWN, 100);
        }
        if (hit.strength >= .90F && target.isAlive() && !target.isOnFire() && CINDER_EDGE.present(weapon)) {
            var fireAspect = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.FIRE_ASPECT);
            if (EnchantmentHelper.getItemEnchantmentLevel(fireAspect, weapon) > 0) return;
            var cooldowns = BURNS.computeIfAbsent(player, ignored -> new WeakHashMap<>());
            if (tick(player) >= cooldowns.getOrDefault(target, 0L)) {
                target.igniteForTicks(60);
                cooldowns.put(target, tick(player) + 100);
            }
        }
    }

    private static boolean matches(Mark mark, LivingEntity target, ServerPlayer player) {
        return mark != null && mark.entity == target && mark.until >= tick(player);
    }

    private static boolean directMelee(DamageSource source) {
        return source.getEntity() == source.getDirectEntity()
            && (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO));
    }

    public static boolean steady(ServerPlayer player) { return STEADY.getOrDefault(player, -1L) == tick(player); }

    private static void landing(LivingDamageEvent.Pre event) {
        if (event.getNewDamage() <= 0) return;
        if (event.getSource().is(DamageTypes.ON_FIRE) && event.getEntity() instanceof ServerPlayer player
            && EMBER_LINER.worn(player, EquipmentSlot.CHEST) && ready(player, EMBER_COOLDOWN)) {
            event.setNewDamage(Math.max(0, event.getNewDamage() - 1));
            setCooldown(player, EMBER_COOLDOWN, 80);
            return;
        }
        if (!event.getSource().is(DamageTypeTags.IS_FALL)) return;
        var target = event.getEntity();
        var boots = target.getItemBySlot(EquipmentSlot.FEET);
        boolean shortFall = target.fallDistance > 3 && target.fallDistance <= 5 && KERB_PAD.present(boots);
        if (SOFT_LAND.present(boots) || SOFT_DROP.present(boots) || shortFall) {
            event.setNewDamage(Math.max(0, event.getNewDamage() - 1));
        }
    }

    private static void workSpeed(PlayerEvent.BreakSpeed event) {
        var player = event.getEntity();
        if (player.isEyeInFluid(FluidTags.WATER) && CLEAR_LENS.worn(player, EquipmentSlot.HEAD)) {
            event.setNewSpeed(event.getNewSpeed() * 1.10F);
        }
        var hand = player.getMainHandItem();
        if (!(hand.getItem() instanceof net.minecraft.world.item.PickaxeItem)) return;
        var block = event.getState().getBlock();
        if ((block == net.minecraft.world.level.block.Blocks.COAL_ORE || block == net.minecraft.world.level.block.Blocks.DEEPSLATE_COAL_ORE)
            && COAL_METER.present(hand)) event.setNewSpeed(event.getNewSpeed() * 1.10F);
        if (stone(block) && charges(hand, player.level().getGameTime()) > 0) event.setNewSpeed(event.getNewSpeed() * 1.30F);
    }

    private static final String CUT = "StickerDeepCut";
    private static final java.util.Set<net.minecraft.world.level.block.Block> STONE = java.util.Set.of(
        net.minecraft.world.level.block.Blocks.STONE, net.minecraft.world.level.block.Blocks.DEEPSLATE,
        net.minecraft.world.level.block.Blocks.GRANITE, net.minecraft.world.level.block.Blocks.DIORITE,
        net.minecraft.world.level.block.Blocks.ANDESITE, net.minecraft.world.level.block.Blocks.TUFF);
    private static final java.util.List<net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block>> ORES = java.util.List.of(
        net.minecraft.tags.BlockTags.COAL_ORES, net.minecraft.tags.BlockTags.IRON_ORES, net.minecraft.tags.BlockTags.COPPER_ORES,
        net.minecraft.tags.BlockTags.GOLD_ORES, net.minecraft.tags.BlockTags.REDSTONE_ORES, net.minecraft.tags.BlockTags.LAPIS_ORES,
        net.minecraft.tags.BlockTags.EMERALD_ORES, net.minecraft.tags.BlockTags.DIAMOND_ORES);

    private static boolean stone(net.minecraft.world.level.block.Block block) { return STONE.contains(block); }

    private static int charges(net.minecraft.world.item.ItemStack stack, long now) {
        if (!DEEP_CUT.present(stack)) return 0;
        var custom = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (custom == null || !custom.contains(CUT)) return 0;
        var stored = custom.copyTag().getCompound(CUT);
        return stored.getLong("Until") >= now ? stored.getInt("Charges") : 0;
    }

    private static void mined(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        var tool = player.getMainHandItem();
        if (!(tool.getItem() instanceof net.minecraft.world.item.PickaxeItem) || !DEEP_CUT.present(tool)
            || !player.hasCorrectToolForDrops(event.getState())) return;
        var state = event.getState();
        var block = state.getBlock();
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
        boolean ore = id.getNamespace().equals("minecraft") && !id.getPath().equals("nether_gold_ore")
            && ORES.stream().anyMatch(state::is);
        long now = tick(player);
        int charges = charges(tool, now);
        if (!ore && (!stone(block) || charges <= 0)) return;
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, tool, tag -> {
            var stored = tag.getCompound(CUT);
            stored.putInt("Charges", ore ? 12 : charges - 1);
            if (ore) stored.putLong("Until", now + 400);
            tag.put(CUT, stored);
        });
    }

    private static void wearing(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.getAirSupply() > player.getMaxAirSupply()) player.setAirSupply(player.getMaxAirSupply());
        int before = LAST_AIR.getOrDefault(player, player.getAirSupply());
        int current = player.getAirSupply();
        if (current <= 0 && before > 0 && player.isEyeInFluid(FluidTags.WATER)
            && AIR_TAB.worn(player, EquipmentSlot.HEAD) && ready(player, AIR_COOLDOWN)) {
            player.setAirSupply(30);
            current = 30;
            setCooldown(player, AIR_COOLDOWN, 600);
        }
        LAST_AIR.put(player, current);
        Long freezingAt = SNOW.get(player);
        if (player.getTicksFrozen() == 0) SNOW.remove(player);
        else if (freezingAt != null && freezingAt > 0 && tick(player) >= freezingAt) {
            SNOW.put(player, 0L);
            if (player.isFullyFrozen() && player.isInPowderSnow) player.hurt(player.damageSources().freeze(), 1);
        }
        if (player.isInPowderSnow && player.tickCount % 5 == 0 && player.getTicksFrozen() > 0
            && player.canFreeze() && SNOW_SEAL.worn(player, EquipmentSlot.HEAD)) {
            player.setTicksFrozen(player.getTicksFrozen() - 1);
        }
    }
}
