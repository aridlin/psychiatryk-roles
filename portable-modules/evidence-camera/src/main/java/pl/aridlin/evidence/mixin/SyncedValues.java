package pl.aridlin.evidence.mixin;

import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SynchedEntityData.class)
public interface SyncedValues {
    @Accessor("itemsById")
    SynchedEntityData.DataItem<?>[] evidence$getItems();
}
