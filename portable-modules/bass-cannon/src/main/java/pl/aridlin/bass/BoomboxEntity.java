package pl.aridlin.bass;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.items.ItemStackHandler;

final class BoomboxEntity extends BlockEntity {
    static final int WINDUP = 5;
    static final int LOADED = 1, ACTIVE = 2, ECHO = 4;
    private static final int GRIND_INTERVAL = 11;
    private static final int GRIND_DAMAGE = 9;
    private static final UUID FALLBACK_OWNER = UUID.fromString("48e863f6-ec30-4347-8fa7-26a8a6854dd0");

    final ItemStackHandler samples = new ItemStackHandler(1) {
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return SoundSample.read(stack) != null;
        }
        @Override protected void onContentsChanged(int slot) {
            setChanged();
            syncVisual();
        }
    };

    private UUID owner;
    private UUID caught;
    private int caughtId = -1;
    private long caughtAt;
    private int caughtDuration;
    private boolean enabled = true;
    private boolean villagerLoop;
    private boolean wasPowered;
    private boolean powerInitialized;
    private int grindAge;
    private int rejectedHits;
    private UUID protectedTarget;
    private long protectUntil;
    private long fireAt = Long.MIN_VALUE;
    private long firedAt = Long.MIN_VALUE;
    private long nextShot;
    private UUID firingPlayer;
    private ItemStack chamber = ItemStack.EMPTY;
    private int clientFlags;
    long clientFireAt = Long.MIN_VALUE, clientFiredAt = Long.MIN_VALUE;
    int clientCaught = -1;
    long clientCaughtAt;
    int clientCaughtDuration;

    boolean hasVisual(int flag) {
        return (clientFlags & flag) != 0;
    }

    private int flags() {
        int loaded = samples.getStackInSlot(0).isEmpty() ? 0 : LOADED;
        return loaded | (enabled && caught != null ? ACTIVE : 0) | (enabled && villagerLoop ? ECHO : 0);
    }

    private void syncVisual() {
        if (level instanceof ServerLevel && level.getBlockState(worldPosition).is(BassMod.BOOMBOX.get())) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("ClientVisual", flags());
        tag.putLong("FireAt", fireAt);
        tag.putLong("FiredAt", firedAt);
        tag.putInt("Caught", caughtId);
        tag.putLong("CaughtAt", caughtAt);
        tag.putInt("CaughtDuration", caughtDuration);
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    BoomboxEntity(BlockPos pos, BlockState state) {
        super(BassMod.BOX_ENTITY.get(), pos, state);
    }

    void placedBy(UUID id) {
        owner = id;
        setChanged();
    }

    private ServerPlayer operator(ServerLevel level) {
        UUID id = owner == null ? FALLBACK_OWNER : owner;
        var online = level.getServer().getPlayerList().getPlayer(id);
        if (online != null && online.level() == level) return online;
        return FakePlayerFactory.get(level, new GameProfile(id, "BassCannon"));
    }

    void toggle(ServerPlayer player) {
        enabled = !enabled;
        if (!enabled) release();
        setChanged();
        syncVisual();
        player.displayClientMessage(Component.translatable(enabled ? "psychiatryk_bass.grinder_on" : "psychiatryk_bass.grinder_off"), true);
    }

    boolean fire(ServerLevel level, ServerPlayer player) {
        if (!chamber.isEmpty() || level.getGameTime() < nextShot) return false;
        if (SoundSample.read(samples.getStackInSlot(0)) == null) {
            if (player != null) player.displayClientMessage(Component.translatable("psychiatryk_bass.empty"), true);
            return false;
        }
        fireAt = level.getGameTime() + WINDUP;
        firingPlayer = player == null ? null : player.getUUID();
        chamber = samples.extractItem(0, 1, false);
        level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.BLOCKS, .22f, .58f);
        setChanged();
        syncVisual();
        return true;
    }

    private void discharge(ServerLevel level, long now) {
        ItemStack reserved = chamber;
        var sample = SoundSample.read(reserved);
        chamber = ItemStack.EMPTY;
        fireAt = Long.MIN_VALUE;
        firedAt = now;
        nextShot = now + 19;
        var actor = firingPlayer == null ? null : level.getPlayerByUUID(firingPlayer);
        firingPlayer = null;
        if (sample != null) {
            var facing = getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
            var direction = Vec3.atLowerCornerOf(facing.getNormal());
            if (!BassBlast.fire(level, actor instanceof ServerPlayer player ? player : operator(level),
                Vec3.atCenterOf(worldPosition).add(direction.scale(.69)), direction, sample, -1)) {
                var remainder = samples.insertItem(0,reserved,false);
                if (!remainder.isEmpty()) Block.popResource(level,worldPosition,remainder);
            }
        }
        setChanged();
        syncVisual();
    }

    ItemStack removeChamber() {
        ItemStack reserved = chamber;
        chamber = ItemStack.EMPTY;
        return reserved;
    }

    static void tick(Level level, BlockPos pos, BlockState state, BoomboxEntity box) {
        if (level instanceof ServerLevel server) box.tick(server);
    }

    void checkPower(ServerLevel level) {
        powerInitialized = true;
        boolean powered = level.hasNeighborSignal(worldPosition);
        if (powered != wasPowered) {
            wasPowered = powered;
            setChanged();
            if (powered) fire(level, null);
        }
    }

    private void tick(ServerLevel level) {
        if (!powerInitialized) checkPower(level);
        long now = level.getGameTime();
        if (!chamber.isEmpty() && now >= fireAt) discharge(level, now);
        Vec3 mouth = Vec3.atBottomCenterOf(worldPosition).add(0, .76, 0);
        int phase = (worldPosition.getX()*31 ^ worldPosition.getZ()*17 ^ worldPosition.getY()*13) & 3;
        if ((now & 3) == phase) {
            AABB intake = new AABB(mouth.add(-.34,-.13,-.34),mouth.add(.34,.49,.34));
            takeLooseSamples(level,intake);
            if (enabled && caught == null) catchTarget(level,mouth,intake);
        }
        if (!enabled) return;
        if (villagerLoop && Math.floorMod(now + worldPosition.asLong(),43) == 0) rasp(level,true);
        if (caught == null) return;
        if (!(level.getEntity(caught) instanceof LivingEntity target) || !eligible(target)
            || target.distanceToSqr(mouth) > 3.8) {
            release();
            return;
        }
        Vec3 pull = mouth.subtract(target.position());
        target.setDeltaMovement(pull.x * .35, -.14, pull.z * .35);
        target.hasImpulse = true;
        if (target instanceof ServerPlayer) target.hurtMarked = true;
        grindAge++;
        if (grindAge % 7 == 0) {
            level.sendParticles(BassMod.DROPLET.get(), mouth.x, mouth.y + .25, mouth.z, 10, .26, .14, .26, .16);
            if (grindAge % 14 == 0) rasp(level, target instanceof Villager);
        }
        if (grindAge >= GRIND_INTERVAL * 2 && grindAge % GRIND_INTERVAL == 0) {
            boolean harmed = target.hurt(level.damageSources().playerAttack(operator(level)), GRIND_DAMAGE);
            rejectedHits = harmed ? 0 : rejectedHits + 1;
            if (rejectedHits >= 3) {
                protectedTarget = caught;
                protectUntil = now + 60;
                release();
                return;
            }
            if (!target.isAlive()) {
                if (target instanceof Villager) {
                    villagerLoop = true;
                    setChanged();
                }
                level.sendParticles(BassMod.DROPLET.get(), mouth.x, mouth.y + .26, mouth.z, 22, .30, .20, .30, .21);
                release();
            }
        }
    }

    private void takeLooseSamples(ServerLevel level, AABB intake) {
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, intake, e -> SoundSample.read(e.getItem()) != null)) {
            var stack = item.getItem();
            var leftover = samples.insertItem(0, stack.copy(), false);
            if (leftover.getCount() == stack.getCount()) continue;
            if (leftover.isEmpty()) item.discard();
            else item.setItem(leftover);
        }
    }

    private void catchTarget(ServerLevel level, Vec3 mouth, AABB intake) {
        for (var target : level.getEntitiesOfClass(LivingEntity.class, intake, BoomboxEntity::eligible)) {
            if (target.getUUID().equals(protectedTarget) && level.getGameTime() < protectUntil) continue;
            if (target.position().subtract(mouth).horizontalDistanceSqr() > .26) continue;
            if (target instanceof ServerPlayer player && !operator(level).canHarmPlayer(player)
                && !player.getUUID().equals(owner)) continue;
            caught = target.getUUID();
            caughtId = target.getId();
            caughtAt = level.getGameTime();
            int expectedHits = (int)Math.ceil(target.getHealth() / GRIND_DAMAGE);
            caughtDuration = Math.clamp((1 + expectedHits) * GRIND_INTERVAL, 22, 88);
            grindAge = 0;
            syncVisual();
            return;
        }
    }

    private static boolean eligible(LivingEntity target) {
        return target.isAlive() && !target.isSpectator() && !target.isInvulnerable()
            && (!(target instanceof ServerPlayer player) || !player.getAbilities().invulnerable);
    }

    private void rasp(ServerLevel level, boolean villager) {
        if (caught != null) level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, .14f, .62f);
        if (villager) {
            level.playSound(null, worldPosition, SoundEvents.VILLAGER_HURT, SoundSource.BLOCKS, .20f, .88f + level.random.nextFloat() * .23f);
        }
    }

    private void release() {
        boolean running = caught != null;
        caught = null;
        caughtId = -1;
        grindAge = 0;
        rejectedHits = 0;
        if (running) syncVisual();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.put("Samples", samples.serializeNBT(registries));
        tag.putBoolean("GrinderDisabled", !enabled);
        tag.putBoolean("VillagerLoop", villagerLoop);
        tag.putBoolean("Powered", wasPowered);
        if (!chamber.isEmpty()) {
            tag.put("Chamber", chamber.save(registries));
            tag.putLong("FireAt", fireAt);
            if (firingPlayer != null) tag.putUUID("FiringPlayer", firingPlayer);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("ClientVisual")) {
            clientFlags = tag.getInt("ClientVisual");
            clientFireAt = tag.getLong("FireAt");
            clientFiredAt = tag.getLong("FiredAt");
            clientCaught = tag.contains("Caught") ? tag.getInt("Caught") : -1;
            clientCaughtAt = tag.getLong("CaughtAt");
            clientCaughtDuration = Math.max(GRIND_INTERVAL * 2, tag.getInt("CaughtDuration"));
            return;
        }
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        samples.deserializeNBT(registries, tag.getCompound("Samples"));
        enabled = !tag.getBoolean("GrinderDisabled");
        villagerLoop = tag.getBoolean("VillagerLoop");
        wasPowered = tag.getBoolean("Powered");
        chamber = ItemStack.parseOptional(registries, tag.getCompound("Chamber"));
        fireAt = chamber.isEmpty() ? Long.MIN_VALUE : tag.getLong("FireAt");
        firingPlayer = tag.hasUUID("FiringPlayer") ? tag.getUUID("FiringPlayer") : null;
    }
}
