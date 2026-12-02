package pl.aridlin.hammer;

import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class CombatTrace {
    private CombatTrace() {}

    static boolean targetable(Player attacker, LivingEntity target) {
        return target != attacker && target != attacker.getVehicle() && target.isAlive()
            && target.isPickable() && target.isAttackable() && !target.isSpectator()
            && (!(target instanceof Player opponent) || attacker.canHarmPlayer(opponent));
    }

    static EntityHitResult find(Entity source, Vec3 start, Vec3 end, double margin, double reach,
                                Predicate<LivingEntity> eligible) {
        if (start.distanceToSqr(end) < 1e-8) return null;
        EntityHitResult nearest = null;
        double best = start.distanceToSqr(end) + 1e-7;
        for (LivingEntity target : source.level().getEntitiesOfClass(LivingEntity.class,
            new AABB(start, end).inflate(margin + .01), eligible)) {
            AABB body = target.getBoundingBox();
            AABB sweep = body.inflate(margin);
            Vec3 entry = sweep.contains(start) ? start : sweep.clip(start, end).orElse(null);
            if (entry == null) continue;
            Vec3 contact = body.contains(start) ? start : body.clip(start, end).orElseGet(() -> nearestPoint(body, entry));
            double distance = start.distanceToSqr(contact);
            if (distance > best || distance > reach * reach + 1e-7) continue;
            // A widened sweep can reach around the aim line, so the actual contact needs its own wall check.
            HitResult obstruction = source.level().clip(new ClipContext(start, contact, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, source));
            if (obstruction.getType() == HitResult.Type.BLOCK && start.distanceToSqr(obstruction.getLocation()) < distance - 1e-7) {
                continue;
            }
            if (PocketBarricade.panelAlong(source, start, contact) != null) continue;
            nearest = new EntityHitResult(target, contact);
            best = distance;
        }
        return nearest;
    }

    private static Vec3 nearestPoint(AABB box, Vec3 point) {
        return new Vec3(Math.clamp(point.x, box.minX, box.maxX), Math.clamp(point.y, box.minY, box.maxY),
            Math.clamp(point.z, box.minZ, box.maxZ));
    }
}
