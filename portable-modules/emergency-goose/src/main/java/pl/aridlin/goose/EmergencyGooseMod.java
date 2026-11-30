package pl.aridlin.goose;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameRules;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(EmergencyGooseMod.ID)
public final class EmergencyGooseMod {
    static final String ID = "emergency_goose";
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ID);
    static final java.util.function.Supplier<EntityType<EmergencyGoose>> GOOSE = ENTITIES.register("goose",
        () -> EntityType.Builder.of(EmergencyGoose::new, MobCategory.CREATURE).sized(.60F, 1.02F)
            .clientTrackingRange(8).build(ID + ":goose"));
    static final GameRules.Key<GameRules.BooleanValue> PRIVATE_ASSETS = GameRules.register(
        "emergencyGoosePrivateAudio", GameRules.Category.MOBS, GameRules.BooleanValue.create(false));
    private static final java.util.function.Supplier<Item> KIT = ITEMS.register("kit", DeploymentKit::new);

    public EmergencyGooseMod(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        GooseSound.values();
        SOUNDS.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(GOOSE.get(), EmergencyGoose.attributes().build()));
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(KIT.get());
        });
        if (FMLEnvironment.dist == Dist.CLIENT) GooseClient.install(bus);
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }

    private static final class DeploymentKit extends Item {
        DeploymentKit() { super(new Properties().stacksTo(16)); }

        @Override public InteractionResult useOn(UseOnContext context) {
            Player player = context.getPlayer();
            if (player == null) return InteractionResult.PASS;
            if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            var pos = context.getClickedPos().relative(context.getClickedFace());
            if (!player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand())) return InteractionResult.FAIL;
            var goose = GOOSE.get().create(level);
            if (goose == null) return InteractionResult.FAIL;
            goose.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, player.getYRot(), 0);
            if (!level.noCollision(goose)) return InteractionResult.FAIL;
            goose.tame(player);
            goose.setPersistenceRequired();
            if (!level.addFreshEntity(goose)) return InteractionResult.FAIL;
            if (!player.getAbilities().instabuild) context.getItemInHand().shrink(1);
            goose.honk();
            return InteractionResult.CONSUME;
        }
    }
}
