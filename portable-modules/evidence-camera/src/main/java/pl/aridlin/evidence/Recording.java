package pl.aridlin.evidence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Recording {
    static final int MAX_RADIUS = 12;
    static final int TICKS = 15 * 20;
    static final int SAMPLE_INTERVAL = 2;
    final int sampleInterval;
    static final int MAX_ACTORS = 32;
    final BlockPos center;
    final int radius;
    final Vec3 camera;
    final float yaw;
    final float pitch;
    final AABB bounds;
    final boolean sphere;
    final List<BlockState> palette = new ArrayList<>();
    final List<CompoundTag> frames = new ArrayList<>();
    final Map<BlockState, Integer> entries = new HashMap<>();
    final int[] previous;

    Recording(BlockPos center, int radius, Vec3 camera, float yaw, float pitch, boolean sphere) {
        this(center, radius, camera, yaw, pitch, sphere, SAMPLE_INTERVAL);
    }

    private Recording(BlockPos center, int radius, Vec3 camera, float yaw, float pitch, boolean sphere, int sampleInterval) {
        this.sampleInterval = sampleInterval;
        this.center = center;
        this.sphere = sphere;
        this.radius = radius;
        this.camera = camera;
        this.yaw = yaw;
        this.pitch = pitch;
        this.bounds = new AABB(Vec3.atLowerCornerOf(center.offset(-radius, -radius, -radius)), Vec3.atLowerCornerOf(center.offset(radius + 1, radius + 1, radius + 1)));
        this.previous = new int[width() * width() * width()];
        java.util.Arrays.fill(previous, -1);
    }

    Vec3 fieldCenter() { return Vec3.atCenterOf(center); }

    boolean contains(Vec3 pos) {
        return sphere ? fieldCenter().distanceToSqr(pos) <= radius * radius : bounds.contains(pos);
    }

    private int width() { return 2 * radius + 1; }

    BlockPos relative(int index) {
        int w = width();
        return new BlockPos(index % w - radius, index / w % w - radius, index / (w * w) - radius);
    }

    boolean loaded(ServerLevel level) {
        return level.isInWorldBounds(center)
            && level.hasChunksAt(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius));
    }

    void sample(ServerLevel level) {
        var changes = new it.unimi.dsi.fastutil.ints.IntArrayList();
        boolean updateBlocks = frames.size() % 2 == 0;
        for (int i = 0; updateBlocks && i < previous.length; i++) {
            BlockPos pos = center.offset(relative(i));
            BlockState state = contains(Vec3.atCenterOf(pos)) ? level.getBlockState(pos)
                : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            int id = entries.computeIfAbsent(state, s -> {
                palette.add(s);
                return palette.size() - 1;
            });
            if (previous[i] != id) {
                previous[i] = id;
                changes.add(i);
                changes.add(id);
            }
        }
        ListTag actors = new ListTag();
        for (Entity actor : level.getEntitiesOfClass(Entity.class, bounds, e -> !e.isRemoved() && contains(e.position())
            && !(e instanceof EvidenceCamera.ThrownCamera))) {
            if (actors.size() >= MAX_ACTORS) break;
            CompoundTag state = new CompoundTag();
            state.putUUID("id", actor.getUUID());
            state.putString("type", BuiltInRegistries.ENTITY_TYPE.getKey(actor.getType()).toString());
            state.putDouble("x", actor.getX() - center.getX());
            state.putDouble("y", actor.getY() - center.getY());
            state.putDouble("z", actor.getZ() - center.getZ());
            state.putByteArray("synced", ReplayEntityData.save(actor));
            if (actor.getVehicle() != null) state.putUUID("vehicle", actor.getVehicle().getUUID());
            state.putFloat("vx", (float)actor.getDeltaMovement().x);
            state.putFloat("vy", (float)actor.getDeltaMovement().y);
            state.putFloat("vz", (float)actor.getDeltaMovement().z);
            state.putFloat("yaw", actor.getYRot());
            state.putFloat("pitch", actor.getXRot());
            if (actor instanceof LivingEntity living) {
                state.putFloat("body", living.yBodyRot);
                state.putFloat("head", living.yHeadRot);
                state.putBoolean("crouching", living.isCrouching());
                state.putBoolean("swinging", living.swinging);
                state.putInt("swingTime", living.swingTime);
                state.putString("pose", living.getPose().name());
                if (actor instanceof Player player) {
                    state.putString("name", player.getScoreboardName());
                    var head = new ItemStack(Items.PLAYER_HEAD);
                    head.set(DataComponents.PROFILE, new ResolvableProfile(player.getGameProfile()));
                    state.put("profile", head.save(level.registryAccess()));
                }
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    ItemStack item = living.getItemBySlot(slot);
                    if (!item.isEmpty()) state.put(slot.getName(), item.save(level.registryAccess()));
                }
            }
            actors.add(state);
        }
        CompoundTag frame = new CompoundTag();
        frame.putIntArray("blocks", changes.toIntArray());
        frame.put("actors", actors);
        frames.add(frame);
    }

    private CompoundTag encode() {
        CompoundTag document = new CompoundTag();
        document.putInt("version", 1);
        document.putInt("radius", radius);
        document.putBoolean("sphere", sphere);
        document.putInt("interval", sampleInterval);
        document.putDouble("x", camera.x - center.getX());
        document.putDouble("y", camera.y - center.getY());
        document.putDouble("z", camera.z - center.getZ());
        document.putFloat("yaw", yaw);
        document.putFloat("pitch", pitch);
        ListTag states = new ListTag();
        palette.forEach(state -> states.add(NbtUtils.writeBlockState(state)));
        document.put("palette", states);
        ListTag track = new ListTag();
        track.addAll(frames);
        document.put("frames", track);
        return document;
    }

    void save(ServerLevel level, UUID key) throws IOException {
        Path file = path(level, key);
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "recording-", ".tmp");
        try {
            NbtIo.writeCompressed(encode(), temp);
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static Recording load(ServerLevel level, UUID key) throws IOException {
        CompoundTag document = NbtIo.readCompressed(path(level, key), NbtAccounter.create(44L * 1024 * 1024));
        int radius = document.getInt("radius");
        if (document.getInt("version") != 1 || radius < 1 || radius > MAX_RADIUS) throw new IOException("Invalid clip format");
        int interval = document.contains("interval") ? document.getInt("interval") : 4;
        if (interval != SAMPLE_INTERVAL && interval != 4) throw new IOException("Invalid sampling interval");
        var result = new Recording(BlockPos.ZERO, radius, new Vec3(document.getDouble("x"), document.getDouble("y"), document.getDouble("z")),
            document.getFloat("yaw"), document.getFloat("pitch"), document.getBoolean("sphere"), interval);
        var states = document.getList("palette", Tag.TAG_COMPOUND);
        for (int i = 0; i < states.size(); i++) {
            result.palette.add(NbtUtils.readBlockState(level.holderLookup(net.minecraft.core.registries.Registries.BLOCK), states.getCompound(i)));
        }
        var frames = document.getList("frames", Tag.TAG_COMPOUND);
        if (frames.isEmpty() || frames.size() > TICKS / result.sampleInterval + 1) throw new IOException("Invalid clip duration");
        for (int i = 0; i < frames.size(); i++) result.frames.add(frames.getCompound(i));
        return result;
    }

    private static Path path(ServerLevel level, UUID key) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve("evidence_camera").resolve(key + ".nbt");
    }
}
