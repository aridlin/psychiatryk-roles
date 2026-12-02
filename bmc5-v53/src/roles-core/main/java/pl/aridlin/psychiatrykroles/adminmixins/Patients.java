package pl.aridlin.psychiatrykroles.adminmixins;

import java.util.Set;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets="pl.aridlin.psychiatrykroles.RoleData", remap=false)
public interface Patients {
    @Accessor("patients") Set<UUID> roles$patients();
}
