package pl.aridlin.hammer;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

final class MaceImpact {
    private static final float MIN_FALL = 2.5f;
    private static final float MIN_DAMAGE = 9f;

    static void afterDamage(LivingDamageEvent.Post event) {
        if (!(event.getSource().getDirectEntity() instanceof ServerPlayer striker)
            || !event.getSource().is(DamageTypes.PLAYER_ATTACK)
            || !striker.getMainHandItem().is(Items.MACE)
            || !net.minecraft.world.item.MaceItem.canSmashAttack(striker)
            || striker.fallDistance <= MIN_FALL
            || event.getNewDamage() < MIN_DAMAGE) return;
        var target = event.getEntity();
        var contact = target.getBoundingBox().getCenter();
        HammerNet.around(striker, HammerNet.MACE, contact, Math.round(event.getNewDamage() * 10f));
    }
}
