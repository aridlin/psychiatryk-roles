package pl.aridlin.psychiatrykroles.adminmixins;


import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets="pl.aridlin.psychiatrykroles.PsychiatrykRoles", remap=false)
public interface RolesAdminHooks {
    @Invoker("audit") static void audit(MinecraftServer server,String actor,String action,String detail) { throw new AssertionError(); }
    @Invoker("syncMemberRank") static void syncMember(ServerPlayer player,boolean active) { throw new AssertionError(); }
    @Invoker("refreshContractor") static void refreshContractor(ServerPlayer player) { throw new AssertionError(); }
    @Invoker("syncCollisionRule") static void syncCollision(ServerPlayer player) { throw new AssertionError(); }
    @Invoker("ensureSignRemover") static void signRemover(ServerPlayer player) { throw new AssertionError(); }
    @Invoker("ensureTravelStaff") static void travelStaff(ServerPlayer player) { throw new AssertionError(); }
    @Invoker("ensureWelcomeBook") static void welcomeBook(ServerPlayer player) { throw new AssertionError(); }

}
