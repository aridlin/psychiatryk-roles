package pl.aridlin.evidence;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

final class ForkReturns extends SavedData {
    private static final Factory<ForkReturns> FACTORY = new Factory<>(ForkReturns::new, ForkReturns::load);
    private final Map<UUID, Return> pending = new HashMap<>();

    private record Return(UUID throwId, long readyAt, ItemStack stack) {}

    static ForkReturns get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "evidence_camera_fork_returns");
    }

    boolean pending(UUID owner) {
        return pending.containsKey(owner);
    }

    void take(ServerPlayer owner, UUID throwId, ItemStack stack, int flightTicks) {
        long now = owner.server.overworld().getGameTime();
        pending.put(owner.getUUID(), new Return(throwId, now + flightTicks, stack));
        setDirty();
    }

    boolean landed(MinecraftServer server, UUID owner, UUID throwId, int duration) {
        Return entry = pending.get(owner);
        long now = server.overworld().getGameTime();
        if (entry == null || !entry.throwId.equals(throwId) || now >= entry.readyAt) return false;
        pending.put(owner, new Return(throwId, now + duration, entry.stack));
        setDirty();
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) player.getCooldowns().addCooldown(ForkItem.ITEM.get(), duration);
        return true;
    }

    void recall(ServerPlayer owner) {
        if (!owner.isAlive() || owner.isSpectator() || !owner.isShiftKeyDown() || !owner.getMainHandItem().isEmpty()) return;
        Return entry = pending.get(owner.getUUID());
        if (entry == null) return;
        for (var world : owner.server.getAllLevels()) {
            if (world.getEntity(entry.throwId) instanceof ForkItem.Projectile projectile) projectile.discard();
            ForkFields.close(world, entry.throwId);
        }
        if (deliverTo(owner, entry.stack)) {
            pending.remove(owner.getUUID());
        } else {
            pending.put(owner.getUUID(), new Return(entry.throwId, owner.server.overworld().getGameTime(), entry.stack));
        }
        setDirty();
    }

    void deliver(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        var entries = pending.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            Return value = entry.getValue();
            if (now < value.readyAt) continue;
            if (!deliverTo(server.getPlayerList().getPlayer(entry.getKey()), value.stack)) continue;
            entries.remove();
            setDirty();
        }
    }

    private static boolean deliverTo(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return true;
        // A rewind could overwrite the returned stack while restoring a captured inventory.
        if (player == null || !player.isAlive() || CaptureSessions.tracksInventory(player.getUUID())) return false;
        var inventory = player.getInventory();
        int slot = inventory.getFreeSlot();
        if (slot < 0) return false;
        inventory.setItem(slot, stack);
        inventory.setChanged();
        return true;
    }

    private static ForkReturns load(CompoundTag tag, HolderLookup.Provider registries) {
        var saved = new ForkReturns();
        for (Tag raw : tag.getList("Pending", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag)raw;
            if (!entry.hasUUID("Owner") || !entry.hasUUID("Throw")) continue;
            saved.pending.put(entry.getUUID("Owner"), new Return(entry.getUUID("Throw"), entry.getLong("Ready"),
                ItemStack.parseOptional(registries, entry.getCompound("Item"))));
        }
        return saved;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var entries = new ListTag();
        pending.forEach((owner, value) -> {
            var entry = new CompoundTag();
            entry.putUUID("Owner", owner);
            entry.putUUID("Throw", value.throwId);
            entry.putLong("Ready", value.readyAt);
            entry.put("Item", value.stack.saveOptional(registries));
            entries.add(entry);
        });
        tag.put("Pending", entries);
        return tag;
    }
}
