package pl.aridlin.hammer;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class Handbrake extends Item {
    static final ResourceLocation SCOOTER = ResourceLocation.parse("goplanska_kukirin:scooter");
    private static final String SAVED_PARK = "PsychiatrykHandbrakeParked";
    private static final Map<Entity, Parked> PARKED = new ConcurrentHashMap<>();
    private static final Set<Entity> CLIENT_PARKED = ConcurrentHashMap.newKeySet();
    private record Parked(ServerPlayer operator, InteractionHand hand, Level level, Vec3 position, float yaw, float pitch) {}

    Handbrake(Properties properties) { super(properties); }

    public static boolean parked(Entity entity) {
        return entity != null && (entity.level().isClientSide ? CLIENT_PARKED.contains(entity) : PARKED.containsKey(entity));
    }

    public static boolean scooter(Entity entity) {
        return entity != null && SCOOTER.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }

    static boolean held(Player player, InteractionHand hand) {
        return player.getItemInHand(hand).is(HammerMod.HANDBRAKE.get())
            && player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND).isEmpty();
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isPassenger() || player.isSpectator() || !held(player, hand)) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer server) handheld(server, hand);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context,
                                          java.util.List<net.minecraft.network.chat.Component> lines,
                                          net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.brake_hint"));
    }

    static void handheld(ServerPlayer driver, InteractionHand hand) {
        if (driver.isAlive() && !driver.isPassenger() && !driver.isSpectator() && held(driver, hand)) toggle(driver, driver, hand);
    }

    static void vehicle(ServerPlayer driver) {
        Entity mount = driver.getVehicle();
        if (driver.isAlive() && !driver.isSpectator() && mount != null && mount.getFirstPassenger() == driver
            && driver.getMainHandItem().isEmpty() && HandbrakeUpgrade.installed(mount)) toggle(driver, mount, null);
    }

    private static void toggle(ServerPlayer driver, Entity subject, InteractionHand hand) {
        Parked existing = PARKED.get(subject);
        boolean engage = existing == null;
        stop(subject, driver);
        if (engage) {
            PARKED.put(subject, new Parked(hand == null ? null : driver, hand, subject.level(),
                subject.position(), subject.getYRot(), subject.getXRot()));
        } else {
            PARKED.remove(subject);
        }
        if (hand == null) {
            if (engage) subject.getPersistentData().putBoolean(SAVED_PARK, true);
            else subject.getPersistentData().remove(SAVED_PARK);
        }

        update(subject, engage, true);
        HammerMod.sound(subject.level(), subject.position(), (engage ? HammerMod.BRAKE_PULL : HammerMod.BRAKE_RELEASE).get(), .92f, 1);
    }

    private static void stop(Entity subject, ServerPlayer operator) {
        subject.setDeltaMovement(Vec3.ZERO);
        subject.resetFallDistance();
        operator.setDeltaMovement(Vec3.ZERO);
        operator.resetFallDistance();
        if (operator.connection != null) operator.connection.send(new ClientboundSetEntityMotionPacket(subject));
    }

    static void tick(ServerTickEvent.Post event) {
        var iterator = PARKED.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Entity subject = entry.getKey();
            if (subject.level().getServer() != event.getServer()) continue;
            Parked lock = entry.getValue();
            ServerPlayer driver = lock.operator;
            boolean vehicle = lock.hand == null;
            boolean valid = !subject.isRemoved() && subject.level() == lock.level
                && (vehicle ? HandbrakeUpgrade.installed(subject)
                    : driver.isAlive() && !driver.isSpectator() && !driver.isPassenger()
                        && driver.getInventory().contains(stack -> stack.is(HammerMod.HANDBRAKE.get())));
            if (!valid || subject.position().distanceToSqr(lock.position) > 4) {
                iterator.remove();
                if (vehicle) subject.getPersistentData().remove(SAVED_PARK);
                if (!subject.isRemoved()) update(subject, false, false);
                continue;
            }
            if (!subject.position().equals(lock.position)) subject.setPos(lock.position);
            subject.resetFallDistance();
            if (vehicle) {
                for (Entity rider : subject.getPassengers()) rider.resetFallDistance();
                subject.setYRot(lock.yaw);
                subject.setXRot(lock.pitch);
            }
        }
    }

    static void joinLevel(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel().isClientSide || !entity.getPersistentData().getBoolean(SAVED_PARK)
            || !HandbrakeUpgrade.installed(entity)) return;
        entity.setDeltaMovement(Vec3.ZERO);
        entity.resetFallDistance();
        PARKED.put(entity, new Parked(null, null, entity.level(), entity.position(), entity.getYRot(), entity.getXRot()));
    }

    static void leaveLevel(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) CLIENT_PARKED.remove(event.getEntity());
        else PARKED.remove(event.getEntity());
    }

    static void stopServer(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        PARKED.keySet().removeIf(entity -> entity.level().getServer() == event.getServer());
    }

    static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)) return;
        var lock = PARKED.get(event.getTarget());
        if (lock != null) PacketDistributor.sendToPlayer(viewer, state(event.getTarget(), true, false));
    }

    private static HandbrakePackets.State state(Entity entity, boolean parked, boolean animate) {
        int flags = (parked ? 1 : 0) | (animate ? 2 : 0);
        return new HandbrakePackets.State(entity.getId(), flags, entity.position(), entity.getYRot(), entity.getXRot());
    }

    private static void update(Entity subject, boolean parked, boolean animate) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(subject, state(subject, parked, animate));
    }

    static void clientState(Entity subject, HandbrakePackets.State state) {
        subject.setDeltaMovement(Vec3.ZERO);
        subject.resetFallDistance();
        if (state.engaged()) {
            CLIENT_PARKED.add(subject);
            if (subject instanceof Player || scooter(subject)) {
                subject.setPos(state.pos());
            }
            if (scooter(subject)) {
                subject.setYRot(state.yaw());
                subject.setXRot(state.pitch());
                subject.yRotO = state.yaw();
                subject.xRotO = state.pitch();
            }
        } else CLIENT_PARKED.remove(subject);
    }
}
