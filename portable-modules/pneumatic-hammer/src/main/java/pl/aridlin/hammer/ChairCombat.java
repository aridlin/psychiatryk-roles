package pl.aridlin.hammer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

final class ChairCombat {
    static final int WINDUP = 5;
    static final int CADENCE = 17;
    private static final int COMBO_WINDOW = CADENCE + 8;
    private static final int BUFFER = 3;
    private static final double REACH = 3.45;
    private static final Map<UUID, Swing> SWINGS = new HashMap<>();

    static void cancelVanilla(AttackEntityEvent event) {
        if (FoldingChair.isChair(event.getEntity().getMainHandItem())) event.setCanceled(true);
    }

    static void attack(ServerPlayer player) {
        ItemStack chair = player.getMainHandItem();
        if (!FoldingChair.isChair(chair) || !player.isAlive() || player.isSpectator() || player.isUsingItem()) return;
        int now = player.server.getTickCount();
        Swing previous = SWINGS.get(player.getUUID());
        int elapsed = previous == null ? COMBO_WINDOW + 1 : now - previous.start;
        if (elapsed < CADENCE) {
            if (elapsed >= CADENCE - BUFFER && previous.chair == chair) previous.followUp = true;
            return;
        }
        if (player.getCooldowns().isOnCooldown(chair.getItem())) return;
        int combo = previous != null && previous.chair == chair && elapsed <= COMBO_WINDOW ? (previous.combo + 1) % 3 : 0;
        SWINGS.put(player.getUUID(), begin(player, chair, now, combo));
    }

    private static Swing begin(ServerPlayer player, ItemStack chair, int now, int combo) {
        player.getCooldowns().addCooldown(HammerMod.FOLDING_CHAIR.get(), CADENCE);
        player.getCooldowns().addCooldown(HammerMod.FONDLING_CHAIR.get(), CADENCE);
        HammerNet.around(player, HammerNet.CHAIR_SWING, player.getEyePosition(), combo);
        return new Swing(player, chair, player.serverLevel(), now, combo);
    }

    static void tick(ServerTickEvent.Post event) {
        int now = event.getServer().getTickCount();
        var entries = SWINGS.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            Swing swing = entry.getValue();
            if (swing.player.server != event.getServer()) continue;
            int elapsed = now - swing.start;
            if (!swing.player.isAlive() || swing.player.isRemoved() || swing.player.level() != swing.level
                || swing.player.getMainHandItem() != swing.chair || elapsed > COMBO_WINDOW) {
                entries.remove();
            } else if (elapsed >= WINDUP - 3 && !swing.playedSwoosh) {
                swing.playedSwoosh = true;
                HammerMod.sound(swing.level, swing.player.getEyePosition(), HammerMod.CHAIR_SWISH.get(), .64F,
                    swing.combo == 2 ? .89F : 1.04F);
            } else if (elapsed >= WINDUP && !swing.connected) {
                swing.connected = true;
                impact(swing);
            } else if (elapsed >= CADENCE && swing.followUp) {
                entry.setValue(begin(swing.player, swing.chair, now, (swing.combo + 1) % 3));
            }
        }
    }

    private static void impact(Swing swing) {
        var player = swing.player;
        Vec3 eye = player.getEyePosition();
        HitResult block = player.pick(REACH, 1, false);
        Vec3 end = block.getType() == HitResult.Type.BLOCK ? block.getLocation() : eye.add(player.getLookAngle().scale(REACH));
        Vec3 delta = end.subtract(eye);
        var hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(delta).inflate(.8),
            entity -> entity instanceof LivingEntity living && living.isAlive() && living.isAttackable()
                && living.isPickable() && !living.isSpectator() && living != player.getVehicle()
                && (!(living instanceof Player opposing) || player.canHarmPlayer(opposing)), delta.lengthSqr());
        if (hit != null && hit.getEntity() instanceof LivingEntity living
            && living.hurt(player.damageSources().playerAttack(player), 8.0F)) {
            Vec3 contact = living.getBoundingBox().clip(eye, end).orElse(hit.getLocation());
            HammerMod.sound(swing.level, contact, SoundEvents.ANVIL_LAND, .93F, 1.47F);
            HammerMod.sound(swing.level, contact, SoundEvents.IRON_DOOR_CLOSE, .74F, .84F);
            swing.level.sendParticles(ParticleTypes.CRIT, contact.x, contact.y, contact.z, 7, .12, .13, .12, .12);
            HammerNet.around(player, HammerNet.CHAIR_HIT, contact, living.getId());
            swing.chair.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        } else if (block.getType() == HitResult.Type.BLOCK) {
            HammerMod.sound(swing.level, block.getLocation(), SoundEvents.IRON_TRAPDOOR_CLOSE, .46F, .77F);
        }
    }

    static void stop(ServerStoppedEvent event) {
        SWINGS.values().removeIf(swing -> swing.player.server == event.getServer());
    }

    private static final class Swing {
        final ServerPlayer player;
        final ItemStack chair;
        final ServerLevel level;
        final int start;
        final int combo;
        boolean playedSwoosh;
        boolean connected;
        boolean followUp;

        Swing(ServerPlayer player, ItemStack chair, ServerLevel level, int start, int combo) {
            this.player = player;
            this.chair = chair;
            this.level = level;
            this.start = start;
            this.combo = combo;
        }
    }
}
