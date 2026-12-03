package pl.aridlin.hammer;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.DyedItemColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

final class HammerPaint {
    static void install(IEventBus bus) {
        bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() ->
            ItemProperties.register(HammerMod.HAMMER.get(),HammerMod.id("dyed"),
                (stack,level,entity,seed) -> stack.has(DataComponents.DYED_COLOR)?1:0)));
        bus.addListener((RegisterColorHandlersEvent.Item event) ->
            event.register((item, layer) -> layer==0?DyedItemColor.getOrDefault(item,0xffca8c30):-1,
                HammerMod.HAMMER.get()));
    }
}
