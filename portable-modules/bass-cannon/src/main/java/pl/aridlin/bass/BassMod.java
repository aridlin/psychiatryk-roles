package pl.aridlin.bass;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(BassMod.ID)
public final class BassMod {
    public static final String ID = "psychiatryk_bass";

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, ID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ID);
    static final Supplier<SimpleParticleType> DROPLET = PARTICLES.register("droplet", () -> new SimpleParticleType(false));
    static final Supplier<SoundEvent> GRINDER_SOUND = SOUNDS.register("grinder_loop", () -> SoundEvent.createVariableRangeEvent(id("grinder_loop")));
    static final Supplier<BoomboxBlock> BOOMBOX = BLOCKS.register("boombox",
        () -> new BoomboxBlock(BlockBehaviour.Properties.of().strength(2.5f).noOcclusion()));
    static final Supplier<Item> BOX_ITEM = ITEMS.register("boombox", () -> new BlockItem(BOOMBOX.get(), new Item.Properties()));
    static final Supplier<Item> SCISSORS = ITEMS.register("scissors", SoundScissors::new);
    static final Supplier<Item> SAMPLE = ITEMS.register("sample", SoundSample::new);
    static final Supplier<BlockEntityType<BoomboxEntity>> BOX_ENTITY = ENTITIES.register("boombox",
        () -> BlockEntityType.Builder.of(BoomboxEntity::new, BOOMBOX.get()).build(null));
    static final Supplier<RecipeSerializer<BoomboxUpgrade>> UPGRADE = RECIPES.register("scooter_upgrade", BoomboxUpgrade.Serializer::new);

    public BassMod(IEventBus bus, Dist dist) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        RECIPES.register(bus);
        PARTICLES.register(bus);
        SOUNDS.register(bus);
        bus.addListener(BassNet::register);
        bus.addListener(this::capabilities);
        bus.addListener(this::creativeTab);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RecentSounds::position);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RecentSounds::entity);
        NeoForge.EVENT_BUS.addListener(BoomboxUpgrade::tooltip);
        NeoForge.EVENT_BUS.addListener(BassBlast::tick);
        NeoForge.EVENT_BUS.addListener(BassBlast::stopping);
        NeoForge.EVENT_BUS.addListener(BassBlast::stop);
        if (dist == Dist.CLIENT) {
            BassClient.register(bus);
            BassArt.register(bus);
        }
    }

    private void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(SCISSORS.get());
            event.accept(BOX_ITEM.get());
        }
    }

    private void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BOX_ENTITY.get(),
            (boombox, side) -> side != net.minecraft.core.Direction.DOWN ? boombox.samples : null);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
