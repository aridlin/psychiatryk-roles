package pl.aridlin.hammer;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;

public enum StickerEffects {
    FLAME(0, "fire", true),
    LANDING(1, "landing", false),
    GRIP(56, "grip", false),
    REEF(63, "reef", false),
    OVEN(64, "oven", false),
    BRAMBLE(65, "bramble", false),
    FROST(66, "frost", false),
    IMPACT(67, "impact", false),
    SPARK(68, "spark", false),
    SEARCHLIGHT(69, "searchlight", true),
    COLD_TAG(70, "cold_tag", true),
    ABSORBER(71, "absorber", true),
    SOFT_LAND(97, "soft_land", false),
    CLEAR_LENS(98, "clear_lens", false),
    RIVET_BITE(99, "rivet_bite", true),
    SOFT_DROP(117, "soft_drop", false),
    GILL_CLOCK(118, "gill_clock", false),
    BREACH_BELL(119, "breach_bell", true),
    KERB_PAD(137, "kerb_pad", false),
    AIR_SIP(138, "air_sip", false),
    SECOND_BITE(139, "second_bite", true),
    SOFT_STEP(157, "soft_step", false),
    SNOW_SEAL(158, "snow_seal", false),
    CINDER_EDGE(159, "cinder_edge", true),
    RAIL_WAX(177, "rail_wax", false),
    AIR_TAB(178, "air_tab", false),
    BACKBEAT(179, "backbeat", true),
    SNOW_SHOE(197, "snow_shoe", false),
    COAL_METER(198, "coal_meter", false),
    RUSH_HOUR(199, "rush_hour", true),
    ICE_TREAD(217, "ice_tread", false),
    DRY_WRAP(218, "dry_wrap", false),
    COUNTERWEIGHT(219, "counterweight", true),
    STEADY_STEP(237, "steady_step", false),
    EMBER_LINER(238, "ember_liner", false),
    DEEP_CUT(239, "deep_cut", true);

    private static final StickerEffects[] BY_DESIGN = new StickerEffects[StickerCatalog.DESIGNS.size()];
    final int design;
    final String name;
    final boolean strong;

    static {
        for (var effect : values()) BY_DESIGN[effect.design] = effect;
    }

    StickerEffects(int design, String name, boolean strong) {
        this.design = design;
        this.name = name;
        this.strong = strong;
    }

    static StickerEffects forDesign(int design) {
        return design >= 0 && design < BY_DESIGN.length ? BY_DESIGN[design] : null;
    }

    String key() { return "sticker.pneumatic_hammer." + name; }

    public boolean present(ItemStack stack) {
        return stack != null && StickerData.list(stack).stream().anyMatch(d -> d.id() / StickerCatalog.COLORS == design);
    }

    public boolean worn(LivingEntity entity, EquipmentSlot slot) { return present(entity.getItemBySlot(slot)); }

    static void install() {
        NeoForge.EVENT_BUS.addListener(StickerEffects::attack);
        NeoForge.EVENT_BUS.addListener(StickerEffects::protect);
        NeoForge.EVENT_BUS.addListener(StickerEffects::land);
        NeoForge.EVENT_BUS.addListener(StickerEffects::grip);
        BatchStickerEffects.install();
    }

    public static boolean moreAir(net.minecraft.world.entity.player.Player player) {
        return GILL_CLOCK.worn(player, EquipmentSlot.HEAD) || AIR_SIP.worn(player, EquipmentSlot.HEAD);
    }

    private static void attack(LivingDamageEvent.Post event) {
        var victim = event.getEntity();
        if (event.getNewDamage() <= 0 || !event.getSource().is(DamageTypes.PLAYER_ATTACK)) return;
        var item = event.getSource().getWeaponItem();
        if (!StickerData.present(item == null ? ItemStack.EMPTY : item)) return;
        if (FLAME.present(item)) victim.igniteForSeconds(4);
        if (SEARCHLIGHT.present(item)) victim.addEffect(new MobEffectInstance(MobEffects.GLOWING, 140));
        if (COLD_TAG.present(item)) victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60));
    }

    private static void protect(LivingDamageEvent.Pre event) {
        var source = event.getSource();
        var victim = event.getEntity();
        float reduction = 0;
        if (source.is(DamageTypeTags.IS_DROWNING) && REEF.worn(victim, EquipmentSlot.HEAD)) reduction = .25F;
        if (source.is(DamageTypeTags.IS_FIRE) && OVEN.worn(victim, EquipmentSlot.CHEST)) reduction = .15F;
        if ((source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH))
            && BRAMBLE.worn(victim, EquipmentSlot.LEGS)) reduction = .30F;
        if (source.is(DamageTypeTags.IS_FREEZING) && FROST.worn(victim, EquipmentSlot.CHEST)) reduction = .30F;
        if ((source.is(DamageTypes.FALLING_BLOCK) || source.is(DamageTypes.FALLING_ANVIL))
            && IMPACT.worn(victim, EquipmentSlot.HEAD)) reduction = .35F;
        if (source.is(DamageTypeTags.IS_LIGHTNING) && SPARK.worn(victim, EquipmentSlot.FEET)) reduction = .30F;
        if (reduction > 0) event.setNewDamage(event.getNewDamage() * (1 - reduction));
    }

    private static void land(LivingFallEvent event) {
        var boots = event.getEntity().getItemBySlot(EquipmentSlot.FEET);
        if (ABSORBER.present(boots)) event.setDamageMultiplier(event.getDamageMultiplier() * .5F);
        else if (LANDING.present(boots)) event.setDamageMultiplier(event.getDamageMultiplier() * .8F);
    }

    private static void grip(LivingKnockBackEvent event) {
        if (GRIP.worn(event.getEntity(), EquipmentSlot.FEET)) event.setStrength(event.getStrength() * .85F);
    }
}
