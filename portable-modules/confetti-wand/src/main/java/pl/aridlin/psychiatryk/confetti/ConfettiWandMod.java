package pl.aridlin.psychiatryk.confetti;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredItem;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

@Mod(ConfettiWandMod.ID)
public final class ConfettiWandMod {
    public static final String ID = "psychiatryk_confetti";
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredItem<Item> WAND = ITEMS.register("aids_wand", () -> new Item(new Item.Properties().durability(768).rarity(Rarity.EPIC)) {
        @Override public int getEnchantmentValue() { return 12; }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<Component> lines,
                                              net.minecraft.world.item.TooltipFlag flag) {
            lines.add(Component.translatable("psychiatryk_confetti.creative_only"));
        }
    });
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ID);
    public static final java.util.function.Supplier<SoundEvent> FANFARE = SOUNDS.register("fanfare", () -> SoundEvent.createVariableRangeEvent(id("fanfare")));
    public static final java.util.function.Supplier<SoundEvent> DOCTOR = SOUNDS.register("doctor", () -> SoundEvent.createVariableRangeEvent(id("doctor")));
    public static final java.util.function.Supplier<SoundEvent> BONK = SOUNDS.register("bonk", () -> SoundEvent.createVariableRangeEvent(id("bonk")));
    private static ConfettiWandMod instance;
    private final ConfettiTimeline timeline = new ConfettiTimeline();
    private final Map<UUID, LivingEntity> targets = new HashMap<>();
    private long tick;
    public ConfettiWandMod(IEventBus bus) {
        instance = this;
        ITEMS.register(bus); SOUNDS.register(bus);
        bus.addListener(this::network);
        bus.addListener(this::creative);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, this::attack);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::logout);
        NeoForge.EVENT_BUS.addListener(this::stop);
        if (FMLEnvironment.dist == Dist.CLIENT) WandClient.install();
    }
    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }
    private void creative(BuildCreativeModeTabContentsEvent e) { if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(WAND); }
    private void network(RegisterPayloadHandlersEvent e) {
        e.registrar("2").playToServer(MissRequest.TYPE, MissRequest.CODEC, (packet, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) miss(player);
        }));
        e.registrar("2").playToClient(WandEffect.TYPE, WandEffect.CODEC, (packet, ctx) -> {
            if (FMLEnvironment.dist == Dist.CLIENT) ctx.enqueueWork(() -> WandClient.receive(packet));
        });
    }
    private void attack(AttackEntityEvent e) {
        if (!e.getEntity().getMainHandItem().is(WAND.get()) || !(e.getTarget() instanceof LivingEntity target)) return;
        // Prevent the ordinary melee hit killing the patient before the scheduled effect.
        e.setCanceled(true);
        if (!(e.getEntity() instanceof ServerPlayer attacker) || !attacker.isAlive() || attacker.isSpectator()
            || !target.isAlive() || (target instanceof ServerPlayer player && (!attacker.canHarmPlayer(player) || player.getAbilities().invulnerable))) return;
        arm(attacker, target, false);
    }
    private void miss(ServerPlayer player) {
        if (!player.getMainHandItem().is(WAND.get()) || !player.isAlive() || player.isSpectator() || player.getCooldowns().isOnCooldown(WAND.get())) return;
        double range = player.entityInteractionRange();
        if (player.pick(range, 0, false).getType() != net.minecraft.world.phys.HitResult.Type.MISS) return;
        var from = player.getEyePosition();
        var delta = player.getViewVector(0).scale(range);
        var entity = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, from, from.add(delta), player.getBoundingBox().expandTowards(delta).inflate(1), e -> e.isPickable() && !e.isSpectator(), range * range);
        if (entity == null) arm(player, player, true);
    }
    private void arm(ServerPlayer attacker, LivingEntity target, boolean missed) {
        if (!attacker.getCooldowns().isOnCooldown(WAND.get()) && arm(target, missed)) {
            attacker.getCooldowns().addCooldown(WAND.get(), 10);
            attacker.getMainHandItem().hurtAndBreak(1,attacker,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        }
    }

    /** Applies the wand hit sequence to the operator after a validated Chronicle vote. */
    public static void applyChronicleVote(ServerPlayer target) {
        if (target.isAlive()) instance.arm(target, false);
    }

    private boolean arm(LivingEntity target, boolean missed) {
        if (!(target.level() instanceof ServerLevel level) || !timeline.arm(target.getUUID(), tick)) return false;
        targets.put(target.getUUID(), target);
        level.playSound(null, target.blockPosition(), FANFARE.get(), SoundSource.PLAYERS, 1F, 1F);
        for (ServerPlayer observer : level.players()) if (observer.distanceToSqr(target) <= 32 * 32 || observer == target) {
            PacketDistributor.sendToPlayer(observer, new WandEffect(target.getUUID(), missed ? 3 : 0, target.getName().getString()));
            observer.sendSystemMessage(rainbow(observer == target ? "You've got AIDS!" : target.getName().getString() + " has got AIDS!"));
        }
        return true;
    }
    private void serverTick(ServerTickEvent.Post e) {
        tick++;
        for (UUID id : timeline.due(tick)) {
            LivingEntity target = targets.remove(id);
            if (target == null || target.isRemoved() || !target.isAlive() || !(target.level() instanceof ServerLevel level)) continue;
            var origin = target.position().add(0, target.getBbHeight() * 0.56, 0);
            level.sendParticles(ParticleTypes.FIREWORK, origin.x, origin.y, origin.z, 36, .4, .45, .4, .14);
            level.playSound(null, target.blockPosition(), net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 1F, 1.2F);
            for (ServerPlayer observer : level.players()) {
                if (observer.distanceToSqr(target) <= 64 * 64) {
                    PacketDistributor.sendToPlayer(observer, new WandEffect(id, 2, "", origin));
                }
            }
            target.kill();
            // Do not open a fake death scene when another mod prevented the kill.
            if (target instanceof ServerPlayer player && !player.isAlive()) PacketDistributor.sendToPlayer(player,new WandEffect(id,1,target.getName().getString()));
        }
    }
    private void logout(PlayerEvent.PlayerLoggedOutEvent e) { UUID id=e.getEntity().getUUID();timeline.cancel(id);targets.remove(id); }
    private void stop(ServerStoppedEvent e) {timeline.clear();targets.clear();tick=0;}
    public static final int[] PALETTE = {0xff4b70,0xff9d36,0xffe34c,0x6bea65,0x4de0f3,0x8d7bff,0xf17cfc};
    public static MutableComponent rainbow(String text) {
        MutableComponent result=Component.empty();
        for(int i=0;i<text.length();i++) {final int c=PALETTE[i%PALETTE.length];result.append(Component.literal(text.substring(i,i+1)).withStyle(s->s.withColor(c).withBold(true)));}
        return result;
    }
}
