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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

final class WorldCheckpoint {
    private static final int MAX_ENTITIES = 64;
    private final Map<BlockPos, CompoundTag> blockEntities = new HashMap<>();
    private final Map<UUID, CompoundTag> actors = new HashMap<>();
    private final Vec3 playerPosition;
    private final float playerYaw;
    private final float playerPitch;
    private final ListTag inventory;
    private final int hotbar;

    private WorldCheckpoint(ServerPlayer owner) {
        playerPosition = owner.position();
        playerYaw = owner.getYRot();
        playerPitch = owner.getXRot();
        inventory = owner.getInventory().save(new ListTag());
        hotbar = owner.getInventory().selected;
    }

    private static boolean eligible(ServerPlayer owner) {
        return owner.server.isSingleplayer() && owner.server.getPlayerList().getPlayerCount() == 1
            && owner.server.isSingleplayerOwner(owner.getGameProfile()) && owner.isCreative() && !owner.isPassenger();
    }

    static WorldCheckpoint capture(ServerPlayer owner, ServerLevel level, Recording recording) {
        if (!eligible(owner) || !recording.contains(owner.position())) return null;
        var originals = entities(level, recording);
        if (originals.size() > MAX_ENTITIES || originals.stream().anyMatch(WorldCheckpoint::unsupported)) return null;
        var state = new WorldCheckpoint(owner);
        for (int i = 0; i < recording.previous.length; i++) {
            BlockPos pos = recording.center.offset(recording.relative(i));
            if (!recording.contains(Vec3.atCenterOf(pos))) continue;
            var entity = level.getBlockEntity(pos);
            if (entity != null) {
                String type = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).getNamespace();
                if (!type.equals("minecraft")) return null;
                state.blockEntities.put(pos, entity.saveWithFullMetadata(level.registryAccess()));
            }
        }
        for (Entity entity : originals) {
            CompoundTag saved = new CompoundTag();
            if (!entity.save(saved)) return null;
            state.actors.put(entity.getUUID(), saved);
        }
        return state;
    }

    boolean restore(ServerPlayer owner, ServerLevel level, Recording recording) {
        if (!eligible(owner) || !recording.loaded(level)) return false;
        var current = entities(level, recording);
        if (current.size() > MAX_ENTITIES || current.stream().anyMatch(WorldCheckpoint::unsupported)) return false;

        // Validate all identities and snapshots before touching the live area.
        List<Entity> toRestore = new ArrayList<>();
        for (var actor : actors.entrySet()) {
            Entity present = level.getEntity(actor.getKey());
            if (present != null && !recording.contains(present.position())) return false;
            Entity restored = EntityType.loadEntityRecursive(actor.getValue().copy(), level, entity -> entity);
            if (restored == null) return false;
            toRestore.add(restored);
        }
        int[] blocks = recording.frames.getFirst().getIntArray("blocks");
        for (int i = 0; i + 1 < blocks.length; i += 2) {
            BlockPos pos = recording.center.offset(recording.relative(blocks[i]));
            if (level.isOutsideBuildHeight(pos) || !recording.contains(Vec3.atCenterOf(pos))) continue;
            var currentEntity = level.getBlockEntity(pos);
            if (currentEntity != null && !BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(currentEntity.getType()).getNamespace().equals("minecraft")) return false;
        }
        for (Entity actor : current) actor.discard();
        for (int i = 0; i + 1 < blocks.length; i += 2) {
            BlockPos pos = recording.center.offset(recording.relative(blocks[i]));
            if (level.isOutsideBuildHeight(pos) || !recording.contains(Vec3.atCenterOf(pos))) continue;
            level.setBlock(pos, recording.palette.get(blocks[i + 1]), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        }
        blockEntities.forEach((pos, data) -> {
            var entity = level.getBlockEntity(pos);
            if (entity == null) return;
            entity.loadWithComponents(data.copy(), level.registryAccess());
            entity.setChanged();
            var block = level.getBlockState(pos);
            level.sendBlockUpdated(pos, block, block, Block.UPDATE_CLIENTS);
        });
        toRestore.forEach(level::addFreshEntity);
        owner.getInventory().load(inventory.copy());
        owner.getInventory().selected = hotbar;
        owner.inventoryMenu.broadcastChanges();
        owner.teleportTo(level, playerPosition.x, playerPosition.y, playerPosition.z, Set.of(), playerYaw, playerPitch);
        owner.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    private static List<Entity> entities(ServerLevel level, Recording recording) {
        return level.getEntitiesOfClass(Entity.class, recording.bounds, entity -> recording.contains(entity.position())
            && !(entity instanceof ServerPlayer) && !(entity instanceof EvidenceCamera.ThrownCamera) && !entity.isRemoved());
    }

    private static boolean unsupported(Entity actor) {
        return !BuiltInRegistries.ENTITY_TYPE.getKey(actor.getType()).getNamespace().equals("minecraft")
            || actor.isPassenger() || actor.isVehicle();
    }
}
