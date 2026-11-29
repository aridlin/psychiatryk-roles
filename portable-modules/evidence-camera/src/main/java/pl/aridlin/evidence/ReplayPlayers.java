package pl.aridlin.evidence;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import com.mojang.authlib.GameProfile;

final class ReplayPlayers {
    private static final Map<UUID, Actor> ACTORS = new HashMap<>();
    private static ClientLevel currentStage;
    private static int nextId = -42_000;

    static void apply(CompoundTag snapshot) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || !level.dimension().equals(EvidenceCamera.PLAYBACK)) return;
        if (level != currentStage) clear();
        currentStage = level;
        var present = new HashSet<UUID>();
        var actors = snapshot.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < actors.size(); i++) {
            var state = actors.getCompound(i);
            var uuid = state.getUUID("id");
            present.add(uuid);
            Actor actor = ACTORS.get(uuid);
            var position = new Vec3(state.getDouble("x"), state.getDouble("y"), state.getDouble("z"));
            if (actor == null) {
                var head = ItemStack.parseOptional(level.registryAccess(), state.getCompound("profile"));
                var profile = head.get(DataComponents.PROFILE);
                if (profile == null) continue;
                actor = new Actor(level, profile.gameProfile());
                actor.moveTo(position, state.getFloat("yaw"), state.getFloat("pitch"));
                actor.setOldPosAndRot();
                actor.setUUID(UUID.nameUUIDFromBytes(("evidence_replay_" + uuid).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                actor.setId(nextId--);
                level.addEntity(actor);
                ACTORS.put(uuid, actor);
            }
            actor.vehicleId = state.getInt("stageVehicle");
            actor.lerpTo(position.x, position.y, position.z, state.getFloat("yaw"), state.getFloat("pitch"), 2);
            actor.yBodyRot = state.getFloat("body");
            actor.yHeadRot = state.getFloat("head");
            var flags = ReplayEntityData.decode(actor, state.getByteArray("synced"));
            if (!flags.isEmpty()) actor.getEntityData().assignValues(flags);
            if (state.contains("pose")) {
                try { actor.setPose(Pose.valueOf(state.getString("pose"))); }
                catch (IllegalArgumentException ignored) { }
            }
            actor.swinging = state.getBoolean("swinging");
            actor.swingTime = state.getInt("swingTime");
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (slot == EquipmentSlot.BODY) continue;
                ItemStack gear = ItemStack.parseOptional(level.registryAccess(), state.getCompound(slot.getName()));
                if (!ItemStack.matches(gear, actor.getItemBySlot(slot))) actor.setItemSlot(slot, gear);
            }
        }
        ACTORS.entrySet().removeIf(entry -> {
            if (present.contains(entry.getKey())) return false;
            level.removeEntity(entry.getValue().getId(), Entity.RemovalReason.DISCARDED);
            return true;
        });
    }

    static void clear() {
        if (currentStage != null) {
            ACTORS.values().forEach(actor -> currentStage.removeEntity(actor.getId(), Entity.RemovalReason.DISCARDED));
        }
        ACTORS.clear();
        currentStage = null;
    }

    private static final class Actor extends RemotePlayer {
        int vehicleId;
        private final java.util.function.Supplier<PlayerSkin> skin;

        Actor(ClientLevel level, GameProfile profile) {
            super(level, profile);
            skin = Minecraft.getInstance().getSkinManager().lookupInsecure(profile);
            setNoGravity(true);
        }

        @Override public PlayerSkin getSkin() { return skin == null ? super.getSkin() : skin.get(); }
        @Override public Entity getVehicle() { return vehicleId == 0 ? null : ((ClientLevel)level()).getEntity(vehicleId); }
        @Override public boolean isPassenger() { return getVehicle() != null; }
    }
}
