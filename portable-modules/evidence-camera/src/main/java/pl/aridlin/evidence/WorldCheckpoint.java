package pl.aridlin.evidence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

final class WorldCheckpoint {
    private static final int MAX_ENTITIES = 64;

    private final Map<BlockPos, CompoundTag> blockEntities = new HashMap<>();
    private final Map<UUID, CompoundTag> actors = new HashMap<>();
    private final Map<UUID, PlayerState> players = new HashMap<>();
    private CheckpointTicks ticks;

    private record PlayerState(ServerPlayer player, GameType mode, Vec3 position, Vec3 velocity,
                               float yaw, float pitch, ListTag inventory, ListTag enderChest,
                               List<ItemStack> crafting, ItemStack carried, int selected, int xp, int level, float progress, float health,
                               float absorption, float fallDistance, CompoundTag food) {
        static PlayerState capture(ServerPlayer player) {
            CompoundTag food = new CompoundTag();
            player.getFoodData().addAdditionalSaveData(food);
            return new PlayerState(player, player.gameMode.getGameModeForPlayer(),
                player.position(), player.getDeltaMovement(), player.getYRot(), player.getXRot(),
                player.getInventory().save(new ListTag()), player.getEnderChestInventory().createTag(player.registryAccess()),
                player.inventoryMenu.getCraftSlots().getItems().stream().map(ItemStack::copy).toList(),
                player.inventoryMenu.getCarried().copy(), player.getInventory().selected, player.totalExperience, player.experienceLevel,
                player.experienceProgress, player.getHealth(), player.getAbsorptionAmount(), player.fallDistance, food);
        }

        boolean valid(ServerLevel level) {
            return player.server.getPlayerList().getPlayer(player.getUUID()) == player
                && player.level() == level && player.isAlive() && !player.isSpectator() && !player.isPassenger()
                && player.gameMode.getGameModeForPlayer() == mode;
        }

        void restore(ServerLevel world) {
            player.getInventory().load(inventory.copy());
            player.getInventory().selected = selected;
            player.getEnderChestInventory().fromTag(enderChest.copy(), player.registryAccess());
            player.totalExperience = xp;
            player.experienceLevel = level;
            player.experienceProgress = progress;
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetExperiencePacket(progress, xp, level));
            player.setHealth(health);
            player.setAbsorptionAmount(absorption);
            player.getFoodData().readAdditionalSaveData(food);
            player.teleportTo(world, position.x, position.y, position.z, Set.of(), yaw, pitch);
            player.setDeltaMovement(velocity);
            player.hurtMarked = true;
            player.fallDistance = fallDistance;
            var grid = player.inventoryMenu.getCraftSlots();
            for (int slot = 0; slot < crafting.size(); slot++) grid.setItem(slot, crafting.get(slot).copy());
            player.inventoryMenu.setCarried(carried.copy());
            player.inventoryMenu.broadcastFullState();
        }
    }

    static WorldCheckpoint capture(ServerLevel level, Recording recording) {
        WorldCheckpoint state = new WorldCheckpoint();
        for (ServerPlayer player : level.players()) {
            if (!recording.contains(player.position())) continue;
            PlayerState snapshot = PlayerState.capture(player);
            if (!snapshot.valid(level)) return null;
            state.players.put(player.getUUID(), snapshot);
        }
        var originals = entities(level, recording);
        if (originals.size() > MAX_ENTITIES || originals.stream().anyMatch(WorldCheckpoint::unsupported)) return null;
        state.ticks = CheckpointTicks.capture(level, recording);
        if (state.ticks == null || !state.scanBlocks(level, recording, true)) return null;
        for (Entity entity : originals) {
            CompoundTag saved = new CompoundTag();
            if (!entity.save(saved)) return null;
            state.actors.put(entity.getUUID(), saved);
        }
        return state;
    }

    boolean hasPlayer(UUID player) {
        return players.containsKey(player);
    }

    boolean sameParticipants(ServerLevel level, Recording recording) {
        for (PlayerState state : players.values()) {
            if (!state.valid(level) || !recording.contains(state.player().position())) return false;
        }
        return level.players().stream().noneMatch(player ->
            recording.contains(player.position()) && !players.containsKey(player.getUUID()));
    }

    private boolean scanBlocks(ServerLevel level, Recording recording, boolean save) {
        for (int i = 0; i < recording.previous.length; i++) {
            BlockPos pos = recording.center.offset(recording.relative(i));
            if (!recording.contains(Vec3.atCenterOf(pos)) || level.isOutsideBuildHeight(pos)) continue;
            var entity = level.getBlockEntity(pos);
            if (entity == null) continue;
            if (!BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals("minecraft")
                || CaptureSessions.nearShell(recording, Vec3.atCenterOf(pos))) return false;
            if (save) blockEntities.put(pos, entity.saveWithFullMetadata(level.registryAccess()));
        }
        return true;
    }

    boolean restore(ServerLevel level, Recording recording) {
        if (!recording.loaded(level) || !sameParticipants(level, recording)
            || !scanBlocks(level, recording, false)) return false;
        var current = entities(level, recording);
        if (current.size() > MAX_ENTITIES || current.stream().anyMatch(WorldCheckpoint::unsupported)) return false;

        // Prepare all replacements and validate identities before modifying the live area.
        List<Entity> toRestore = new ArrayList<>();
        for (var actor : actors.entrySet()) {
            for (ServerLevel world : level.getServer().getAllLevels()) {
                Entity present = world.getEntity(actor.getKey());
                if (present != null && (world != level || !recording.contains(present.position()))) return false;
            }
            Entity restored = EntityType.loadEntityRecursive(actor.getValue().copy(), level, entity -> entity);
            if (restored == null) return false;
            toRestore.add(restored);
        }

        players.values().forEach(state -> state.player().closeContainer());
        for (Entity actor : entities(level, recording)) actor.discard();
        int[] blocks = recording.frames.getFirst().getIntArray("blocks");
        for (int i = 0; i + 1 < blocks.length; i += 2) {
            BlockPos pos = recording.center.offset(recording.relative(blocks[i]));
            if (level.isOutsideBuildHeight(pos) || !recording.contains(Vec3.atCenterOf(pos))) continue;
            var original = recording.palette.get(blocks[i + 1]);
            var present = level.getBlockState(pos);
            // A replaced container must not spill its current contents during the restore.
            if (present.getBlock() != original.getBlock() && present.hasBlockEntity()) level.removeBlockEntity(pos);
            if (present != original) {
                level.setBlock(pos, original, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        blockEntities.forEach((pos, data) -> {
            var entity = level.getBlockEntity(pos);
            if (entity == null) return;
            entity.loadWithComponents(data.copy(), level.registryAccess());
            entity.setChanged();
            var block = level.getBlockState(pos);
            level.sendBlockUpdated(pos, block, block, Block.UPDATE_CLIENTS);
        });
        ticks.restore(level, recording);
        toRestore.forEach(level::addFreshEntity);
        players.values().forEach(state -> state.restore(level));
        return true;
    }

    private static List<Entity> entities(ServerLevel level, Recording recording) {
        return level.getEntitiesOfClass(Entity.class, recording.bounds, entity -> recording.contains(entity.position())
            && !(entity instanceof ServerPlayer) && !(entity instanceof EvidenceCamera.ThrownCamera) && !entity.isRemoved());
    }

    static boolean unsupported(Entity actor) {
        return !BuiltInRegistries.ENTITY_TYPE.getKey(actor.getType()).getNamespace().equals("minecraft")
            || actor.isPassenger() || actor.isVehicle();
    }
}
