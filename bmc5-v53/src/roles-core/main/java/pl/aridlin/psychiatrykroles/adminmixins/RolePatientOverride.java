package pl.aridlin.psychiatrykroles.adminmixins;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.psychiatrykroles.RolesAdmin;

@Mixin(targets="pl.aridlin.psychiatrykroles.PsychiatrykRoles", remap=false)
abstract class RolePatientOverride {
    @Inject(method="isPatient",at=@At("HEAD"),cancellable=true)
    private static void roles$patient(ServerPlayer player,CallbackInfoReturnable<Boolean> result) {
        if (player.getServer()!=null && RolesAdmin.suppressLegacyPatient(player)) result.setReturnValue(false);
    }

}
