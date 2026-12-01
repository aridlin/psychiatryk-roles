package pl.aridlin.hammer;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class WinchHitStop {
    static final int HOLD_TICKS = 4;
    private static final Map<Entity, Hold> SERVER = new HashMap<>();
    private static final Map<Entity, Long> CLIENT = new WeakHashMap<>();

    private WinchHitStop() {}

    public static boolean frozen(Entity actor) {
        if (actor.level().isClientSide()) {
            Long until = CLIENT.get(actor);
            return until != null && until > System.nanoTime();
        }
        return SERVER.containsKey(actor);
    }

    static void latch(ServerPlayer owner, Entity target, Vec3 contact) {
        int until = owner.server.getTickCount() + HOLD_TICKS;
        hold(owner, until, true);
        hold(target, until, false);
        HammerNet.around(owner, HammerNet.WINCH_LATCH, contact, target.getId());
    }

    static void briefImpact(ServerPlayer owner, Entity target) {
        int until = owner.server.getTickCount() + 1;
        hold(owner, until, true);
        hold(target, until, true);
    }

    private static void hold(Entity actor, int until, boolean resume) {
        Hold previous = SERVER.get(actor);
        Vec3 momentum = previous == null ? (resume ? actor.getDeltaMovement() : Vec3.ZERO) : previous.momentum();
        SERVER.put(actor, new Hold(actor.level(), previous == null ? until : Math.max(until, previous.until()), momentum));
        setMotion(actor, Vec3.ZERO);
    }

    private static void setMotion(Entity actor, Vec3 velocity) {
        actor.setDeltaMovement(velocity);
        actor.hurtMarked = true;
        if (actor instanceof ServerPlayer player && player.connection != null) {
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
        }
    }

    static void clientLatch(Entity actor) {
        if (actor == null) return;
        CLIENT.put(actor, System.nanoTime() + (HOLD_TICKS + 1) * 50_000_000L);
        actor.setDeltaMovement(Vec3.ZERO);
    }

    static void clientRelease(Entity actor) { CLIENT.remove(actor); }

    static void tick(ServerTickEvent.Pre event) {
        var holds = SERVER.entrySet().iterator();
        while (holds.hasNext()) {
            var entry = holds.next();
            var actor = entry.getKey();
            var hold = entry.getValue();
            if (hold.level().getServer() != event.getServer()) continue;
            if (actor.isAlive() && actor.level() == hold.level() && event.getServer().getTickCount() < hold.until()) continue;
            holds.remove();
            if (!actor.isAlive()) continue;
            Vec3 point = actor.position();
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(actor, new HammerNet.Action(
                actor.getUUID(), HammerNet.WINCH_RELEASE, point.x, point.y, point.z, actor.getId()));
            if (actor.level() == hold.level() && hold.momentum().lengthSqr() > 0 && !Handbrake.parked(actor)) {
                setMotion(actor, hold.momentum());
            }
        }
    }

    static void holdPose(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.player.Player) && frozen(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    static void stop(ServerStoppedEvent event) {
        SERVER.values().removeIf(hold -> hold.level().getServer() == event.getServer());
    }

    private record Hold(Level level, int until, Vec3 momentum) {}
}
