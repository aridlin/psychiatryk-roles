package pl.aridlin.kukirin;

import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PsychiatrykCreative {
    private static final DeferredRegister<CreativeModeTab> TABS =
        DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "goplanska_kukirin");
    private static final List<String> ROLE_NAMESPACES = List.of(
        "psychiatryk_roles", "psychiatryk_peeb", "pneumatic_hammer", "evidence_camera",
        "psychiatryk_train", "psychiatryk_confetti", "psychiatryk_bass", "gravity_anchor", "emergency_goose"
    );
    private static final Set<ResourceLocation> RECORDINGS = Set.of(
        ResourceLocation.parse("evidence_camera:clip"),
        ResourceLocation.parse("psychiatryk_bass:sample")
    );

    static {
        TABS.register("scooters", PsychiatrykCreative::createTab);
    }

    private PsychiatrykCreative() {}

    public static void register(IEventBus bus) {
        TABS.register(bus);
    }

    private static CreativeModeTab createTab() {
        boolean combined = ModList.get().isLoaded("psychiatryk_roles");
        return CreativeModeTab.builder()
            .title(Component.translatable(combined ? "itemGroup.psychiatryk_roles" : "itemGroup.goplanska_kukirin"))
            .icon(() -> new ItemStack(Kukirin.ITEM.get()))
            .displayItems((parameters, output) -> {
                if (combined) {
                    addRoleItems(output);
                    addChronicleCamera(parameters, output);
                }
                output.accept(Kukirin.ITEM.get());
                output.accept(Kukirin.DISMANTLER_ITEM.get());
                ScooterPresets.create(parameters.holders()).forEach(output::accept);
                ScooterRental.presets().forEach(output::accept);
            })
            .build();
    }

    private static void addChronicleCamera(CreativeModeTab.ItemDisplayParameters parameters, CreativeModeTab.Output output) {
        var key = ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse("evidence_camera:chronicle"));
        var camera = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("evidence_camera:gopro"));
        var enchantment = parameters.holders().lookup(Registries.ENCHANTMENT).flatMap(lookup -> lookup.get(key));
        if (camera.isEmpty() || enchantment.isEmpty()) return;
        var stack = new ItemStack(camera.get());
        stack.enchant(enchantment.get(), 1);
        output.accept(stack);
    }

    private static void addRoleItems(CreativeModeTab.Output output) {
        var items = BuiltInRegistries.ITEM;
        for (String namespace : ROLE_NAMESPACES) {
            items.keySet().stream()
                .filter(id -> id.getNamespace().equals(namespace) && !RECORDINGS.contains(id))
                .sorted()
                .map(items::get)
                .forEach(output::accept);
        }
    }
}
