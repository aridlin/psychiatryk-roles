package pl.aridlin.gravityanchor;

import gravitychanger.api.GravityChangerAPI;
import gravitychanger.api.GravityUpdateEvent;
import gravitychanger.api.RotationParameters;
import gravitychanger.util.RotationUtil;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class AnchorGravity {
    private static final RotationParameters ROTATION = new RotationParameters(false, false, 360);
    private static final RotationParameters SCOOTER_ROTATION = new RotationParameters(true, false, 360);
    private static final net.minecraft.resources.ResourceLocation SCOOTER = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("goplanska_kukirin", "scooter");
    private static final Map<Entity, FieldState> FIELDS = new WeakHashMap<>();

    private record FieldState(AnchorFields.Sample field, Direction footing) {}

    public static boolean isScooter(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).equals(SCOOTER);
    }

    static boolean eligible(Entity entity) {
        return entity != null && !(entity instanceof AnchorBolt) && !(entity instanceof Player player
            && (player.isSpectator() || player.getAbilities().flying));
    }

    static synchronized void update(GravityUpdateEvent event) {
        Entity entity = event.getEntity();
        FieldState old = FIELDS.get(entity);
        // The contact position stays fixed when Gravity Control rotates the hitbox by 90 degrees.
        var sample = eligible(entity) ? AnchorFields.sample(entity.level(), entity.position(),
            old == null ? null : old.field.group()) : null;
        if (sample == null) {
            if (FIELDS.remove(entity) != null) {
                event.getGravity().applyGravityDirectionEffect(GravityChangerAPI.getBaseGravityDirection(entity), rotation(entity), .0001);
            }
            return;
        }
        Direction desired = Direction.getNearest(sample.down());
        if (sample.tunnel() && old != null && old.field.group().equals(sample.group())) {
            // Keep the collision and input axes steady through a diagonal without quantizing the pull.
            double difference = sample.down().dot(axis(desired).subtract(axis(old.footing)));
            if (difference < .18) desired = old.footing;
        }
        FIELDS.put(entity, new FieldState(sample, desired));
        event.getGravity().applyGravityDirectionEffect(desired, rotation(entity), 700);
    }

    private static RotationParameters rotation(Entity entity) {
        return isScooter(entity) ? SCOOTER_ROTATION : ROTATION;
    }

    static synchronized void applyTunnelPull(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        FieldState state = FIELDS.get(entity);
        if (state == null || !state.field.tunnel() || !(entity instanceof LivingEntity living)
            || living.isInWaterOrBubble() || living.isInLava() || living.isFallFlying()
            || entity.level().isClientSide && !entity.isControlledByLocalInstance()) return;
        Direction current = GravityChangerAPI.getGravityDirection(entity);
        if (current != state.footing) return;
        Vec3 down = state.field.down();
        double t = Math.clamp((state.field.edge() + .8) / 1.65, 0, 1);
        double blend = t * t * (3 - 2 * t);
        Vec3 wanted = axis(GravityChangerAPI.getBaseGravityDirection(entity)).lerp(down, blend);
        Vec3 correction = wanted.subtract(axis(current)).scale(entity.getGravity());
        Vec3 local = RotationUtil.vecWorldToPlayer(correction, current);
        if (entity.onGround()) local = new Vec3(0, Math.min(0, local.y), 0);
        entity.addDeltaMovement(local);
    }

    private static Vec3 axis(Direction direction) {
        return Vec3.atLowerCornerOf(direction.getNormal());
    }
}
