package pl.aridlin.hammer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

final class RhythmPipe extends Item {
    static final double REACH = 5.5;
    private static final ResourceKey<DamageType> HIT = ResourceKey.create(Registries.DAMAGE_TYPE, HammerMod.id("rhythm_pipe"));
    private static final PipeChart CHART = PipeChart.BLACK_BETTY;
    private static final Map<UUID, Performance> PLAYING = new HashMap<>();

    RhythmPipe(Properties properties) { super(properties); }

    @Override public int getEnchantmentValue() { return 12; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.rhythm_pipe.controls").withStyle(ChatFormatting.GRAY));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack pipe = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResultHolder.pass(pipe);
        if (player instanceof ServerPlayer owner) toggle(owner, pipe);
        return InteractionResultHolder.sidedSuccess(pipe, level.isClientSide());
    }

    static void toggle(ServerPlayer player, ItemStack pipe) {
        if (player.getMainHandItem() != pipe || !pipe.is(HammerMod.RHYTHM_PIPE.get()) || !player.isAlive()
            || player.isSpectator() || player.getCooldowns().isOnCooldown(pipe.getItem())) return;
        var active = PLAYING.remove(player.getUUID());
        if (active == null || active.pipe != pipe || active.level != player.level()) {
            PLAYING.put(player.getUUID(), new Performance(player, pipe, player.serverLevel(), player.server.getTickCount() + PipeChart.COUNT_IN));
            status(player, HammerNet.PIPE_START, 0);
        } else {
            status(player, HammerNet.PIPE_STOP, 0);
        }
        player.getCooldowns().addCooldown(pipe.getItem(), 4);
    }

    static void cancelVanilla(AttackEntityEvent event) {
        if (event.getEntity().getMainHandItem().is(HammerMod.RHYTHM_PIPE.get())) event.setCanceled(true);
    }

    static void attack(ServerPlayer player) {
        ItemStack pipe = player.getMainHandItem();
        if (!pipe.is(HammerMod.RHYTHM_PIPE.get()) || !player.isAlive() || player.isSpectator()
            || player.isUsingItem() || player.getCooldowns().isOnCooldown(pipe.getItem())) return;
        player.getCooldowns().addCooldown(pipe.getItem(), 4);
        player.swing(InteractionHand.MAIN_HAND, true);
        Performance active = PLAYING.get(player.getUUID());
        if (active == null || active.pipe != pipe || active.level != player.level()) {
            tink(player);
            return;
        }
        long elapsed = active.elapsed(player.server.getTickCount());
        int latency = player.connection == null ? 0 : Math.clamp(player.connection.latency(), 0, 150);
        PipeChart.Timing timing = CHART.grade(elapsed - latency);
        if (timing == null) {
            changeStreak(active, 0);
            tink(player);
            return;
        }
        if (timing.index() <= active.lastCue) {
            tink(player);
            return;
        }
        active.lastCue = timing.index();

        var eye = player.getEyePosition();
        var block = player.pick(REACH, 1, false);
        var end = block.getType() == HitResult.Type.BLOCK ? block.getLocation() : eye.add(player.getLookAngle().scale(REACH));
        var hit = CombatTrace.find(player, eye, end, .25, REACH, target -> CombatTrace.targetable(player, target));
        if (hit == null || !(hit.getEntity() instanceof LivingEntity target)) {
            changeStreak(active, 0);
            tink(player);
            return;
        }
        boolean accent = timing.accent();
        boolean launch = accent && active.streak == 3;
        var type = active.level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(HIT);
        if (!target.hurt(new DamageSource(type, player), launch ? 12F : accent ? 10F : 6F)) {
            changeStreak(active, 0);
            tink(player);
            return;
        }
        changeStreak(active, launch ? 0 : Math.min(3, active.streak + 1));
        var contact = hit.getLocation();
        HammerMod.sound(active.level, contact, SoundEvents.ANVIL_HIT, .88F, accent ? 1.1F : .84F);
        if (accent) {
            HammerMod.sound(active.level, contact, SoundEvents.BELL_BLOCK, .76F, launch ? 1.45F : 1.16F);
            active.level.sendParticles(ParticleTypes.CRIT, contact.x, contact.y, contact.z, launch ? 22 : 10, .12, .17, .12, .23);
            HammerNet.around(player, HammerNet.PIPE_CRIT, contact, target.getId());
        }
        if (launch && target.isAlive()) {
            var facing = player.getLookAngle().multiply(1, 0, 1).normalize();
            target.setDeltaMovement(facing.scale(1.75).add(0, .48, 0));
            target.hurtMarked = true;
        }
        if (accent && target.isAlive()) WinchHitStop.briefImpact(player, target);
        pipe.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
    }

    static void tick(ServerTickEvent.Post event) {
        var entries = PLAYING.values().iterator();
        while (entries.hasNext()) {
            var active = entries.next();
            var player = active.player;
            if (player.server != event.getServer()) continue;
            if (player.isRemoved() || !player.isAlive() || player.level() != active.level || player.getMainHandItem() != active.pipe) {
                if (!player.isRemoved()) status(player, HammerNet.PIPE_STOP, 0);
                entries.remove();
                continue;
            }
            int now = event.getServer().getTickCount();
            long elapsed = active.elapsed(now);
            if (elapsed < 0) {
                if (now == active.start - 7 || now == active.start - 3) {
                    active.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.RECORDS, .28F, 1.15F);
                }
                continue;
            }
            while (true) {
                var note = CHART.notes().get(active.note);
                long time = active.cycle * CHART.period() + note.time();
                if (elapsed < time) break;
                play(active, note);
                if (++active.note == CHART.notes().size()) {
                    active.note = 0;
                    active.cycle++;
                }
            }
        }
    }

    static void stop(ServerStoppedEvent event) {
        PLAYING.values().removeIf(active -> active.player.server == event.getServer());
    }

    private static void play(Performance active, PipeChart.Note note) {
        var player = active.player;
        var sound = switch (note.channel()) {
            case 0 -> SoundEvents.NOTE_BLOCK_GUITAR.value();
            case 9 -> note.pitch() == 36 ? SoundEvents.NOTE_BLOCK_BASEDRUM.value() : SoundEvents.NOTE_BLOCK_SNARE.value();
            default -> null;
        };
        if (sound == null) return;
        float pitch = note.channel() == 0 ? (float)Math.pow(2, (note.pitch() - 50) / 12.0) : .90F;
        active.level.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.RECORDS,
            note.velocity() / (note.channel() == 0 ? 220F : 270F), pitch);
    }

    private static void tink(ServerPlayer player) {
        HammerMod.sound(player.level(), player.getEyePosition(), SoundEvents.ANVIL_HIT, .27F, 1.67F);
    }

    private static void changeStreak(Performance performance, int streak) {
        if (performance.streak == streak) return;
        performance.streak = streak;
        status(performance.player, HammerNet.PIPE_STREAK, streak);
    }

    private static void status(ServerPlayer player, int action, int value) {
        if (player.connection == null) return;
        PacketDistributor.sendToPlayer(player, new HammerNet.Action(player.getUUID(), action, 0, 0, 0, value));
    }

    private static final class Performance {
        final ServerPlayer player;
        final ItemStack pipe;
        final ServerLevel level;
        final int start;
        long lastCue = -1;
        long cycle;
        int streak;
        int note;

        Performance(ServerPlayer player, ItemStack pipe, ServerLevel level, int start) {
            this.player = player;
            this.pipe = pipe;
            this.level = level;
            this.start = start;
        }

        long elapsed(int tick) { return (tick - (long)start) * 50; }
    }
}
