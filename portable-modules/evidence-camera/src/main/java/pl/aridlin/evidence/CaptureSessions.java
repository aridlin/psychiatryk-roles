package pl.aridlin.evidence;

import com.mojang.logging.LogUtils;
import pl.aridlin.psychiatryk.confetti.ConfettiWandMod;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class CaptureSessions {
    private static final int MAX_CAPTURES = 2;
    private static final int DECISION_TICKS = 200;
    private static final int VOTE_TICKS = 60;
    private static final int VOTER_PROTECTION_TICKS = 60 * 20;
    private static final BlockPos STAGE = new BlockPos(8, 80, 8);
    private static final int STAGE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final String ESCROW = "evidence_camera_escrow";
    private static final String RETURN = "evidence_camera_return";
    private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();
    private static final Map<UUID, Take> TAKES = new HashMap<>();
    private static final Map<UUID, Integer> VOTER_PROTECTION = new HashMap<>();
    private static Playback playback;

    private record Flight(UUID entity, int expiration) {}

    private static final class Take {
        final ServerLevel level;
        final boolean enchanted;
        final Recording clip;
        final int start;
        final UUID ballot = UUID.randomUUID();
        final Map<UUID, Boolean> voters = new HashMap<>();
        final Set<UUID> consents = new HashSet<>();
        int freezeAt = -1;
        boolean votingClosed;
        WorldCheckpoint checkpoint;

        Take(ServerLevel level, boolean enchanted, Recording clip) {
            this.level = level;
            this.enchanted = enchanted;
            this.clip = clip;
            this.start = level.getServer().getTickCount();
        }
    }

    static boolean canThrow(ServerPlayer owner) {
        return !FLIGHTS.containsKey(owner.getUUID()) && !TAKES.containsKey(owner.getUUID());
    }

    static void inFlight(ServerPlayer owner, UUID entity, ItemStack camera) {
        owner.getPersistentData().put(ESCROW, camera.save(owner.registryAccess()));
        FLIGHTS.put(owner.getUUID(), new Flight(entity, owner.server.getTickCount() + 100));
    }

    static void land(EvidenceCamera.ThrownCamera entity, ServerLevel level, BlockPos center, Vec3 impact) {
        if (!(entity.getOwner() instanceof ServerPlayer owner)) {
            return;
        }
        Flight flight = FLIGHTS.get(owner.getUUID());
        ItemStack item = entity.getItem().copy();
        if (flight == null || !flight.entity().equals(entity.getUUID())) return;
        FLIGHTS.remove(owner.getUUID());
        int power = owner.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
            .getHolder(EvidenceCamera.CHRONICLE).map(enchantment -> EnchantmentHelper.getItemEnchantmentLevel(enchantment, item)).orElse(0);
        int radius = power == 0 ? 3 : 6 + Math.min(3, power) * 2;
        Vec3 mount = impact.add(0, .12, 0);
        Vec3 look = owner.getEyePosition().subtract(mount);
        float yaw = (float)Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float)Math.toDegrees(Math.atan2(-look.y, look.horizontalDistance()));
        Recording clip = new Recording(center, radius, mount, yaw, pitch, power > 0);
        boolean intersects = TAKES.values().stream().anyMatch(other -> other.level == level && other.enchanted
            && other.clip.bounds.inflate(.4).intersects(clip.bounds));
        if (TAKES.size() >= MAX_CAPTURES || !clip.loaded(level) || (power > 0 && intersects)) {
            releaseCamera(owner);
            owner.displayClientMessage(Component.literal("Camera capture needs a loaded area and a free recording slot."), true);
            return;
        }
        boolean protectedPlayer = power > 0 && level.players().stream().anyMatch(player ->
            player != owner && clip.contains(player.position()) && VOTER_PROTECTION.containsKey(player.getUUID()));
        Take take = new Take(level, power > 0 && !protectedPlayer, clip);
        if (protectedPlayer) owner.displayClientMessage(Component.literal("A recent voter is inside. Recording without a sealed dome."), false);
        if (take.enchanted) {
            for (ServerPlayer player : level.players()) {
                if (player.containerMenu != player.inventoryMenu && player.position().distanceToSqr(clip.fieldCenter())
                    <= (radius + 7) * (radius + 7)) player.closeContainer();
            }
        }
        clip.sample(level);
        if (take.enchanted) take.checkpoint = WorldCheckpoint.capture(level, clip);
        TAKES.put(owner.getUUID(), take);
        CameraPackets.effect(level, mount, 4, radius, owner.getUUID());
        if (take.enchanted) CameraPackets.effect(level, clip.fieldCenter(), 1, radius, owner.getUUID());
        owner.displayClientMessage(Component.literal("Recording 15 seconds"), true);
    }

    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int now = server.getTickCount();
        VOTER_PROTECTION.values().removeIf(until -> now >= until);
        FLIGHTS.entrySet().removeIf(entry -> {
            if (now < entry.getValue().expiration()) return false;
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (owner != null) releaseCamera(owner);
            return true;
        });
        Iterator<Map.Entry<UUID, Take>> iterator = TAKES.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Take take = entry.getValue();
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (owner == null || owner.level() != take.level || !take.clip.loaded(take.level)) {
                iterator.remove();
                if (owner != null) releaseCamera(owner);
                endVote(take, entry.getKey());
                continue;
            }
            if (take.checkpoint != null && !take.checkpoint.sameParticipants(take.level, take.clip)) take.checkpoint = null;
            if (take.freezeAt >= 0) {
                if (!take.votingClosed && now >= take.freezeAt + VOTE_TICKS) {
                    take.votingClosed = true;
                    if (!take.consents.containsAll(take.voters.keySet())) {
                        take.consents.addAll(take.voters.keySet());
                        CameraPackets.showDecision(owner, canRestore(take), false);
                    }
                }
                if (now >= take.freezeAt + DECISION_TICKS) {
                    iterator.remove();
                    endVote(take, owner.getUUID());
                    approve(owner, take, take.voters.isEmpty());
                }
                continue;
            }
            int elapsed = now - take.start;
            if (elapsed > 0 && elapsed % Recording.SAMPLE_INTERVAL == 0) take.clip.sample(take.level);
            if (elapsed < Recording.TICKS) continue;
            if (take.enchanted) {
                take.freezeAt = now;
                CameraPackets.effect(take.level, take.clip.fieldCenter(), 2, take.clip.radius, owner.getUUID());
                for (ServerPlayer voter : take.level.players()) {
                    if (voter == owner || !take.clip.contains(voter.position())) continue;
                    voter.closeContainer();
                    boolean swapped = take.level.random.nextInt(4) == 0;
                    take.voters.put(voter.getUUID(), swapped);
                    CameraPackets.prompt(voter, take.ballot, owner.getGameProfile().getName(),
                        swapped, VOTE_TICKS);
                }
                if (!take.voters.isEmpty() && take.checkpoint != null) {
                    owner.displayClientMessage(Component.literal("Players inside have three seconds to vote."), false);
                }
                if (take.clip.contains(owner.position())) owner.closeContainer();
                CameraPackets.showDecision(owner, canRestore(take), take.checkpoint != null && !take.voters.isEmpty());
            } else {
                iterator.remove();
                approve(owner, take, true);
            }
        }
        if (playback != null) playback.tick();
    }

    static boolean nearShell(Recording recording, Vec3 point) {
        return Math.abs(recording.fieldCenter().distanceTo(point) - recording.radius) <= 1.75;
    }

    public static boolean pausedMachine(ServerLevel level, BlockPos pos) {
        if (pausedBlock(level, pos)) return true;
        if (TAKES.isEmpty()) return false;
        Vec3 point = Vec3.atCenterOf(pos);
        for (Take take : TAKES.values()) {
            if (take.enchanted && take.level == level && nearShell(take.clip, point)) return true;
        }
        return false;
    }

    public static boolean pausedBlock(ServerLevel level, BlockPos pos) {
        if (level.dimension().equals(EvidenceCamera.PLAYBACK)) return true;
        for (Take take : TAKES.values()) {
            if (take.freezeAt >= 0 && take.level == level && take.clip.contains(Vec3.atCenterOf(pos))) return true;
        }
        return false;
    }

    public static boolean isStage(ServerLevel level) {
        return level.dimension().equals(EvidenceCamera.PLAYBACK);
    }

    public static boolean boundaryBetween(net.minecraft.world.level.Level level, Vec3 a, Vec3 b) {
        for (Take take : TAKES.values()) {
            if (take.enchanted && take.level == level && take.clip.contains(a) != take.clip.contains(b)) return true;
        }
        return false;
    }

    public static Vec3 limitMovement(Entity actor, Vec3 previous, Vec3 target) {
        if (TAKES.isEmpty() || previous.distanceToSqr(target) < 1e-10 || actor.isRemoved() || !actor.isAddedToLevel()) return target;
        double closest = 1;
        Vec3 delta = target.subtract(previous);
        double a = delta.lengthSqr();
        for (Take take : TAKES.values()) {
            if (!take.enchanted || take.level != actor.level()) continue;
            if (take.freezeAt >= 0 && actor instanceof ServerPlayer && take.clip.contains(previous)) return previous;
            Vec3 relative = previous.subtract(take.clip.fieldCenter());
            double b = relative.dot(delta);
            double c = relative.lengthSqr() - take.clip.radius * take.clip.radius;
            double discriminant = b * b - a * c;
            if (discriminant <= 0) continue;
            double root = Math.sqrt(discriminant);
            double impact = (-b + (c < 0 ? root : -root)) / a;
            if (impact >= 0 && impact < closest) closest = impact;
        }
        if (closest == 1) return target;
        return previous.add(delta.scale(Math.max(0, closest - .018 / Math.sqrt(a))));
    }

    static void protectExplosion(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || TAKES.isEmpty()) return;
        Vec3 center = event.getExplosion().center();
        event.getAffectedBlocks().removeIf(pos -> pausedBlock(level, pos) || boundaryBetween(level, center, Vec3.atCenterOf(pos)));
        event.getAffectedEntities().removeIf(entity -> boundaryBetween(level, center, entity.position()));
    }

    static void protectPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getEntity() == null) return;
        if (pausedBlock(level, event.getPos()) || boundaryBetween(level, event.getEntity().position(), Vec3.atCenterOf(event.getPos()))) {
            event.setCanceled(true);
        }
    }

    public static void checkBlockChange(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (!state.hasBlockEntity() || TAKES.isEmpty()) return;
        Vec3 center = Vec3.atCenterOf(pos);
        for (Take take : TAKES.values()) {
            if (take.checkpoint != null && take.level == level && take.clip.contains(center)
                && (nearShell(take.clip, center) || !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft"))) {
                take.checkpoint = null;
            }
        }
    }

    static void checkActor(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (TAKES.isEmpty() || entity instanceof ServerPlayer || entity instanceof EvidenceCamera.ThrownCamera
            || !WorldCheckpoint.unsupported(entity)) return;
        for (Take take : TAKES.values()) {
            if (take.checkpoint != null && take.level == event.getLevel() && take.clip.contains(entity.position())) {
                take.checkpoint = null;
            }
        }
    }

    static void checkMenu(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player
            && !event.getContainer().getClass().getName().startsWith("net.minecraft.world.inventory.")) {
            invalidateForPlayer(player.getUUID());
        }
    }

    static void checkItemUse(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (pausedBlock(player.serverLevel(), player.blockPosition())) {
            event.setCanceled(true);
        } else if (!BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem()).getNamespace().equals("minecraft")) {
            invalidateForPlayer(player.getUUID());
        }
    }

    static void protectBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level && (pausedBlock(level, event.getPos())
            || boundaryBetween(level, event.getEntity().position(), Vec3.atCenterOf(event.getPos())))) event.setCanceled(true);
    }

    static void protectBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && (pausedBlock(level, event.getPos())
            || boundaryBetween(level, event.getPlayer().position(), Vec3.atCenterOf(event.getPos())))) event.setCanceled(true);
    }

    static void protectEntity(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide() && boundaryBetween(event.getLevel(), event.getEntity().position(), event.getTarget().position())) {
            event.setCanceled(true);
        }
    }

    static void protectDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        var victim = event.getEntity();
        var source = event.getSource().getEntity();
        if (victim.level() instanceof ServerLevel level && (pausedBlock(level, victim.blockPosition())
            || source != null && boundaryBetween(level, source.position(), victim.position()))) event.setCanceled(true);
    }

    static void protectPickup(net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre event) {
        var player = event.getPlayer();
        if (player.level() instanceof ServerLevel level && (pausedBlock(level, player.blockPosition())
            || boundaryBetween(level, player.position(), event.getItemEntity().position()))) {
            event.setCanPickup(net.neoforged.neoforge.common.util.TriState.FALSE);
        }
    }

    static void protectTravel(net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent event) {
        Entity actor = event.getEntity();
        if (playback != null && playback.viewer == actor) return;
        for (Take take : TAKES.values()) {
            if (take.enchanted && take.level == actor.level() && take.clip.contains(actor.position())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    static void protectPiston(net.neoforged.neoforge.event.level.PistonEvent.Pre event) {
        if (TAKES.isEmpty()) return;
        var resolver = event.getStructureHelper();
        if (resolver == null || !resolver.resolve()) return;
        var movement = event.getPistonMoveType() == net.neoforged.neoforge.event.level.PistonEvent.PistonMoveType.EXTEND
            ? event.getDirection() : event.getDirection().getOpposite();
        var level = event.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (pausedBlock(serverLevel, event.getPos()) || resolver.getToPush().stream().anyMatch(pos ->
            boundaryBetween(serverLevel, Vec3.atCenterOf(pos), Vec3.atCenterOf(pos.relative(movement))))) event.setCanceled(true);
    }

    static void pauseActor(EntityTickEvent.Pre event) {
        Entity actor = event.getEntity();
        if (!(actor.level() instanceof ServerLevel level) || actor instanceof ServerPlayer) return;
        if (level.dimension().equals(EvidenceCamera.PLAYBACK)) {
            if (playback != null && playback.ghosts.containsValue(actor)) event.setCanceled(true);
            return;
        }
        if (actor instanceof net.minecraft.world.entity.projectile.Projectile && !TAKES.isEmpty()) {
            Vec3 current = actor.position();
            Vec3 predicted = current.add(actor.getDeltaMovement());
            Vec3 limited = limitMovement(actor, current, predicted);
            if (limited != predicted) actor.setDeltaMovement(limited.subtract(current));
        }
        for (Take take : TAKES.values()) {
            if (take.freezeAt >= 0 && take.level == level && take.clip.contains(actor.position())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static boolean canRestore(Take take) {
        return take.checkpoint != null && take.consents.containsAll(take.voters.keySet());
    }

    private static void endVote(Take take, UUID owner) {
        MinecraftServer server = take.level.getServer();
        for (UUID id : take.voters.keySet()) {
            VOTER_PROTECTION.put(id, server.getTickCount() + VOTER_PROTECTION_TICKS);
            ServerPlayer voter = server.getPlayerList().getPlayer(id);
            if (voter != null) CameraPackets.prompt(voter, take.ballot, "", false, 0);
        }
        CameraPackets.effect(take.level, take.clip.fieldCenter(), 5, 0, owner);
        ServerPlayer operator = server.getPlayerList().getPlayer(owner);
        if (operator != null && (operator.level() != take.level
            || operator.position().distanceToSqr(take.clip.fieldCenter()) > 42 * 42)) {
            CameraPackets.direct(operator, 5);
        }
    }

    static void vote(ServerPlayer voter, UUID ballot, int choice) {
        if (choice < 0 || choice > 1) return;
        for (var entry : TAKES.entrySet()) {
            Take take = entry.getValue();
            if (!take.ballot.equals(ballot) || take.freezeAt < 0 || take.votingClosed || take.level != voter.level()
                || !take.clip.contains(voter.position()) || !take.voters.containsKey(voter.getUUID())
                || take.consents.contains(voter.getUUID())) continue;
            UUID owner = entry.getKey();
            ServerPlayer operator = take.level.getServer().getPlayerList().getPlayer(owner);
            boolean yes = (choice == 0) != take.voters.get(voter.getUUID());
            if (!yes && take.checkpoint != null) {
                take.consents.add(voter.getUUID());
                CameraPackets.prompt(voter, ballot, "", false, 0);
                for (UUID id : take.voters.keySet()) {
                    if (take.consents.contains(id)) continue;
                    ServerPlayer pending = take.level.getServer().getPlayerList().getPlayer(id);
                    if (pending != null) CameraPackets.tally(pending, ballot, take.consents.size());
                }
                if (operator != null && canRestore(take)) CameraPackets.showDecision(operator, true, false);
                return;
            }
            TAKES.remove(owner);
            endVote(take, owner);
            if (operator != null) {
                approve(operator, take, false);
                if (yes) ConfettiWandMod.applyChronicleVote(operator);
            }
            return;
        }
    }

    static void decide(ServerPlayer player, int option) {
        if (option == 2) {
            if (playback != null && playback.viewer == player) playback.finish();
            return;
        }
        Take take = TAKES.get(player.getUUID());
        if (take == null || take.level != player.level() || take.freezeAt < 0) return;
        if (option == 0) {
            if (take.checkpoint != null && !canRestore(take)) return;
            // Remove the barrier for the transaction and for any subsequent spectator transition.
            TAKES.remove(player.getUUID());
            endVote(take, player.getUUID());
            boolean restored = canRestore(take) && take.checkpoint.restore(take.level, take.clip);
            if (restored) {
                player.displayClientMessage(Component.literal("Area rewound."), true);
                releaseCamera(player);
            } else if (!startPlayback(player, take.clip, true, true)) {
                approve(player, take, false);
            }
        } else if (option == 1) {
            TAKES.remove(player.getUUID());
            endVote(take, player.getUUID());
            approve(player, take, true);
        }
    }

    private static void approve(ServerPlayer owner, Take take, boolean openPlayback) {
        UUID key = UUID.randomUUID();
        try {
            take.clip.save(take.level, key);
            deliver(owner, EvidenceCamera.clip(key));
            if (!openPlayback || !startPlayback(owner, take.clip, false, true)) releaseCamera(owner);
            owner.displayClientMessage(Component.literal("Evidence Clip saved. Use it or hang it in an item frame."), true);
        } catch (IOException error) {
            LogUtils.getLogger().error("Could not save Evidence Camera clip", error);
            owner.displayClientMessage(Component.literal("Could not save the recording."), true);
            releaseCamera(owner);
        }
    }

    static void play(ServerPlayer player, UUID key) {
        if (playback != null || TAKES.containsKey(player.getUUID())) {
            player.displayClientMessage(Component.literal("The replay stage is busy."), true);
            return;
        }
        try {
            startPlayback(player, Recording.load(player.serverLevel(), key), false, false);
        } catch (IOException | RuntimeException error) {
            LogUtils.getLogger().warn("Could not open Evidence Camera clip {}", key, error);
            player.displayClientMessage(Component.literal("This recording is unavailable."), true);
        }
    }

    private static boolean startPlayback(ServerPlayer player, Recording recording, boolean reverse, boolean returnCamera) {
        ServerLevel stage = player.server.getLevel(EvidenceCamera.PLAYBACK);
        if (stage == null || playback != null || player.level() == stage) {
            player.displayClientMessage(Component.literal("The replay stage is unavailable or busy."), true);
            return false;
        }
        playback = new Playback(player, stage, recording, reverse, returnCamera);
        playback.start();
        return true;
    }

    private static void releaseCamera(ServerPlayer owner) {
        var persistent = owner.getPersistentData();
        if (!persistent.contains(ESCROW, Tag.TAG_COMPOUND)) return;
        ItemStack item = ItemStack.parseOptional(owner.registryAccess(), persistent.getCompound(ESCROW));
        persistent.remove(ESCROW);
        if (!item.isEmpty()) deliver(owner, item);
    }

    private static void deliver(ServerPlayer owner, ItemStack item) {
        if (!owner.addItem(item)) owner.drop(item, false);
    }

    static void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        invalidateForPlayer(player.getUUID());
        Take take = TAKES.remove(player.getUUID());
        if (take != null) {
            endVote(take, player.getUUID());
            releaseCamera(player);
            player.server.getPlayerList().saveAll();
        }
        if (playback != null && playback.viewer == player) playback.finish();
        FLIGHTS.remove(player.getUUID());
        releaseCamera(player);
    }

    static void clonePlayer(PlayerEvent.Clone event) {
        invalidateForPlayer(event.getOriginal().getUUID());
        var old = event.getOriginal().getPersistentData();
        var replacement = event.getEntity().getPersistentData();
        if (old.contains(ESCROW, Tag.TAG_COMPOUND)) replacement.put(ESCROW, old.getCompound(ESCROW).copy());
    }

    private static void invalidateForPlayer(UUID id) {
        for (Take take : TAKES.values()) {
            if (take.checkpoint != null && take.checkpoint.hasPlayer(id)) take.checkpoint = null;
        }
    }

    static void externalCommand(net.neoforged.neoforge.event.CommandEvent event) {
        if (TAKES.isEmpty()) return;
        var source = event.getParseResults().getContext().getSource();
        for (Take take : TAKES.values()) {
            if (source.getServer() == take.level.getServer()) take.checkpoint = null;
        }
    }

    static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.getPersistentData().contains(RETURN, Tag.TAG_COMPOUND)) restore(player);
        releaseCamera(player);
    }

    static void stop(ServerStoppingEvent event) {
        if (playback != null) playback.finish();
        TAKES.forEach((uuid, take) -> {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            if (player != null) releaseCamera(player);
        });
        TAKES.clear();
        for (UUID id : FLIGHTS.keySet()) {
            ServerPlayer owner = event.getServer().getPlayerList().getPlayer(id);
            if (owner != null) releaseCamera(owner);
        }
        FLIGHTS.clear();
        VOTER_PROTECTION.clear();
    }

    private static void restore(ServerPlayer player) {
        CompoundTag origin = player.getPersistentData().getCompound(RETURN);
        var dim = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
            ResourceLocation.parse(origin.getString("level")));
        ServerLevel level = player.server.getLevel(dim);
        if (level == null) level = player.server.overworld();
        player.teleportTo(level, origin.getDouble("x"), origin.getDouble("y"), origin.getDouble("z"),
            Set.of(), origin.getFloat("yaw"), origin.getFloat("pitch"));
        player.setGameMode(GameType.byId(origin.getInt("mode")));
        player.getPersistentData().remove(RETURN);
    }

    private static final class Playback {
        final ServerPlayer viewer;
        final ServerLevel stage;
        final Recording recording;
        final boolean reverse;
        final boolean returnCamera;
        final int[][] undo;
        final Map<UUID, Entity> ghosts = new HashMap<>();
        int age;
        int next;

        Playback(ServerPlayer viewer, ServerLevel stage, Recording recording, boolean reverse, boolean returnCamera) {
            this.viewer = viewer;
            this.stage = stage;
            this.recording = recording;
            this.reverse = reverse;
            this.returnCamera = returnCamera;
            this.undo = reverse ? makeUndoTrack(recording) : null;
        }

        void start() {
            CompoundTag origin = new CompoundTag();
            origin.putString("level", viewer.level().dimension().location().toString());
            origin.putDouble("x", viewer.getX());
            origin.putDouble("y", viewer.getY());
            origin.putDouble("z", viewer.getZ());
            origin.putFloat("yaw", viewer.getYRot());
            origin.putFloat("pitch", viewer.getXRot());
            origin.putInt("mode", viewer.gameMode.getGameModeForPlayer().getId());
            viewer.getPersistentData().put(RETURN, origin);
            viewer.stopRiding();
            viewer.setGameMode(GameType.SPECTATOR);
            Vec3 camera = recording.camera.subtract(Vec3.atLowerCornerOf(recording.center)).add(Vec3.atLowerCornerOf(STAGE));
            viewer.teleportTo(stage, camera.x, camera.y - viewer.getEyeHeight(), camera.z, Set.of(), recording.yaw, recording.pitch);
            if (reverse) {
                // Fold the sparse changes into one full end state before placing anything.
                int[] end = new int[recording.previous.length * 2];
                for (int i = 0; i < end.length; i += 2) end[i] = i / 2;
                for (CompoundTag frame : recording.frames) {
                    int[] changes = frame.getIntArray("blocks");
                    for (int i = 0; i + 1 < changes.length; i += 2) end[2 * changes[i] + 1] = changes[i + 1];
                }
                applyBlocks(end);
                renderActors(recording.frames.getLast());
                next = recording.frames.size() - 1;
            } else {
                renderFrame(recording.frames.getFirst());
                next = 1;
            }
            CameraPackets.direct(viewer, reverse ? 8 : 6);
        }

        void tick() {
            if (viewer.level() != stage || ++age >= Recording.TICKS + 40) {
                finish();
                return;
            }
            if (age % recording.sampleInterval != 0) return;
            if (reverse && next > 0) {
                applyBlocks(undo[next]);
                renderActors(recording.frames.get(--next));
            } else if (!reverse && next < recording.frames.size()) {
                renderFrame(recording.frames.get(next++));
            }
        }

        static int[][] makeUndoTrack(Recording recording) {
            int[][] reverse = new int[recording.frames.size()][];
            int[] state = new int[recording.previous.length];
            for (int frame = 0; frame < reverse.length; frame++) {
                int[] changes = recording.frames.get(frame).getIntArray("blocks");
                int[] undoFrame = new int[changes.length];
                for (int i = 0; i + 1 < changes.length; i += 2) {
                    int index = changes[i];
                    undoFrame[i] = index;
                    undoFrame[i + 1] = state[index];
                    state[index] = changes[i + 1];
                }
                reverse[frame] = undoFrame;
            }
            return reverse;
        }

        void renderFrame(CompoundTag frame) {
            applyBlocks(frame.getIntArray("blocks"));
            renderActors(frame);
        }

        void applyBlocks(int[] changes) {
            for (int i = 0; i + 1 < changes.length; i += 2) {
                stage.setBlock(STAGE.offset(recording.relative(changes[i])), recording.palette.get(changes[i + 1]), STAGE_FLAGS);
            }
        }

        void renderActors(CompoundTag frame) {
            Set<UUID> visible = new java.util.HashSet<>();
            var actors = frame.getList("actors", Tag.TAG_COMPOUND);
            var players = new net.minecraft.nbt.ListTag();
            for (int i = 0; i < actors.size(); i++) {
                var pose = actors.getCompound(i);
                UUID id = pose.getUUID("id");
                if (pose.contains("profile")) {
                    players.add(pose.copy());
                    continue;
                }
                visible.add(id);
                Entity ghost = ghosts.computeIfAbsent(id, unused -> create(pose));
                if (ghost == null) continue;
                ghost.moveTo(STAGE.getX() + pose.getDouble("x"), STAGE.getY() + pose.getDouble("y"),
                    STAGE.getZ() + pose.getDouble("z"), pose.getFloat("yaw"), pose.getFloat("pitch"));
                var state = ReplayEntityData.decode(ghost, pose.getByteArray("synced"));
                if (!state.isEmpty()) {
                    ghost.getEntityData().assignValues(state);
                    viewer.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(ghost.getId(), state));
                }
                ghost.setDeltaMovement(pose.getFloat("vx"), pose.getFloat("vy"), pose.getFloat("vz"));
                if (ghost instanceof LivingEntity living) {
                    living.yHeadRot = pose.getFloat("head");
                    living.yBodyRot = pose.getFloat("body");
                    living.setPose(pose.getBoolean("crouching") ? Pose.CROUCHING : Pose.STANDING);
                    if (pose.getBoolean("swinging") && !living.swinging) living.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    for (EquipmentSlot slot : EquipmentSlot.values()) {
                        String name = slot == EquipmentSlot.HEAD && pose.contains("profile") ? "profile" : slot.getName();
                        ItemStack gear = ItemStack.parseOptional(stage.registryAccess(), pose.getCompound(name));
                        if (!ItemStack.matches(gear, living.getItemBySlot(slot))) living.setItemSlot(slot, gear);
                    }
                }
            }
            for (int i = 0; i < players.size(); i++) {
                var actor = players.getCompound(i);
                actor.putDouble("x", actor.getDouble("x") + STAGE.getX());
                actor.putDouble("y", actor.getDouble("y") + STAGE.getY());
                actor.putDouble("z", actor.getDouble("z") + STAGE.getZ());
                if (actor.hasUUID("vehicle")) {
                    Entity vehicle = ghosts.get(actor.getUUID("vehicle"));
                    if (vehicle != null) actor.putInt("stageVehicle", vehicle.getId());
                }
            }
            CompoundTag network = new CompoundTag();
            network.put("players", players);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(viewer, new CameraPackets.PlayerTrack(network));
            ghosts.entrySet().removeIf(entry -> {
                if (visible.contains(entry.getKey())) return false;
                entry.getValue().discard();
                return true;
            });
        }

        Entity create(CompoundTag pose) {
            ResourceLocation key = ResourceLocation.parse(pose.getString("type"));
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(key);
            if (type.isEmpty() || (!key.getNamespace().equals("minecraft") && !key.getNamespace().equals("goplanska_kukirin"))) return null;
            Entity ghost = type.get().create(stage);
            if (!(ghost instanceof LivingEntity || ghost instanceof net.minecraft.world.entity.projectile.Projectile
                || ghost instanceof net.minecraft.world.entity.item.ItemEntity
                || ghost instanceof net.minecraft.world.entity.vehicle.VehicleEntity
                || key.getNamespace().equals("goplanska_kukirin"))) return null;
            ghost.setNoGravity(true);
            ghost.setInvulnerable(true);
            ghost.setSilent(true);
            ghost.setPos(STAGE.getX() + pose.getDouble("x"), STAGE.getY() + pose.getDouble("y"), STAGE.getZ() + pose.getDouble("z"));
            if (!stage.addFreshEntity(ghost)) return null;
            return ghost;
        }

        void finish() {
            ghosts.values().forEach(Entity::discard);
            int r = recording.radius;
            for (BlockPos p : BlockPos.betweenClosed(STAGE.offset(-r, -r, -r), STAGE.offset(r, r, r))) {
                if (!stage.isEmptyBlock(p)) stage.setBlock(p, Blocks.AIR.defaultBlockState(), STAGE_FLAGS);
            }
            playback = null;
            restore(viewer);
            if (returnCamera) releaseCamera(viewer);
            CameraPackets.direct(viewer, 7);
        }
    }
}
