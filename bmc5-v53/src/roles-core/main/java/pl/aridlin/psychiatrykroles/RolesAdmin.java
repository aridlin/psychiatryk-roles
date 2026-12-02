package pl.aridlin.psychiatrykroles;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import pl.aridlin.psychiatrykroles.adminmixins.RolesAdminHooks;
import pl.aridlin.psychiatrykroles.adminmixins.Patients;

@EventBusSubscriber(modid="psychiatryk_roles")
public final class RolesAdmin {
    private static final String DEMOTED = "GoplanskaPatientDemoted";
    enum Role {
        KONSULTANT("Konsultant"), PACJENT("Pacjent"), KONTRAKTOR("Kontraktor"), ORDYNATOR("Ordynator");
        final String label;
        Role(String label) { this.label = label; }
    }

    private RolesAdmin() {}

    static boolean allowed(ServerPlayer player) {
        return player.getServer().getPlayerList().isOp(player.getGameProfile());
    }

    public static boolean suppressLegacyPatient(ServerPlayer player) {
        return Wiesniuk.data(player).getBoolean(DEMOTED) && !RoleData.get(player.getServer()).isPatient(player.getUUID());
    }

    private static Role role(ServerPlayer player) {
        if (allowed(player)) return Role.ORDYNATOR;
        if (PsychiatrykRoles.testingPatient(player)) return Role.PACJENT;
        if (RoleData.get(player.getServer()).contractorRule(player.getUUID()) != null) return Role.KONTRAKTOR;
        return Role.KONSULTANT;
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("roles")
            .requires(source -> source.getEntity() instanceof ServerPlayer player && allowed(player))
            .executes(ctx -> {
                update(ctx.getSource().getPlayerOrException(), true, "");
                return 1;
            }));
    }

    private static void update(ServerPlayer admin, boolean open, String result) {
        var list = admin.getServer().getPlayerList().getPlayers().stream()
            .sorted(Comparator.comparing(player -> player.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER))
            .limit(1024)
            .map(player -> new Entry(player.getUUID(), player.getGameProfile().getName(), role(player), Wiesniuk.is(player)))
            .toList();
        PacketDistributor.sendToPlayer(admin, new Roster(list, admin.hasPermissions(3), open, result));
    }

    private static void change(ServerPlayer admin, Change request) {
        if (!allowed(admin)) return;
        var player = admin.getServer().getPlayerList().getPlayer(request.id);
        if (request.action == -1) {
            update(admin, false, "");
            return;
        }
        if (player == null) {
            update(admin, false, "Ten gracz jest offline.");
            return;
        }
        if (request.action == 4 || request.action == 5) {
            Wiesniuk.set(player, request.action == 5);
            RolesAdminHooks.audit(admin.getServer(), admin.getGameProfile().getName(), "CLASS_UPDATE",
                player.getGameProfile().getName() + ": " + (request.action == 5 ? "Wieśniuk" : "brak"));
        } else if (request.action >= 0 && request.action < Role.values().length) {
            var next = Role.values()[request.action];
            var prior = role(player);
            if (next != prior && !setRole(admin, player, prior, next)) {
                update(admin, false, "Brak uprawnień do zmiany Ordynatora.");
                return;
            }
        }
        update(admin, false, "Zapisano");
    }

    private static boolean setRole(ServerPlayer admin, ServerPlayer player, Role prior, Role next) {
        var players = admin.getServer().getPlayerList();
        if (prior == Role.ORDYNATOR || next == Role.ORDYNATOR) {
            if (!admin.hasPermissions(3) || player == admin) return false;
            if (prior == Role.ORDYNATOR) players.deop(player.getGameProfile());
            else players.op(player.getGameProfile());
        }
        var data = RoleData.get(admin.getServer());
        boolean wasPatient = PsychiatrykRoles.testingPatient(player);
        if (next == Role.PACJENT) {
            data.addPatient(player.getUUID());
            Wiesniuk.data(player).remove(DEMOTED);
        } else if (next != Role.ORDYNATOR) {
            if (((Patients)(Object)data).roles$patients().remove(player.getUUID())) data.setDirty();
            Wiesniuk.data(player).putBoolean(DEMOTED, true);
        }
        if (next == Role.KONTRAKTOR) {
            data.setContractor(player.getUUID(), new RoleData.ContractorRule("always", null, 0));
        } else if (next != Role.ORDYNATOR) {
            data.removeContractor(player.getUUID());
        }
        boolean patient = PsychiatrykRoles.testingPatient(player);
        if (wasPatient != patient) RolesAdminHooks.syncMember(player, patient);
        RolesAdminHooks.refreshContractor(player);
        RolesAdminHooks.syncCollision(player);
        player.refreshDisplayName();
        player.refreshTabListName();
        if (next == Role.KONSULTANT && PsychiatrykRoles.isConsultant(player)) {
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            RolesAdminHooks.signRemover(player);
            RolesAdminHooks.travelStaff(player);
            RolesAdminHooks.welcomeBook(player);
        }
        player.sendSystemMessage(Component.literal("Rola: " + next.label));
        RolesAdminHooks.audit(admin.getServer(), admin.getGameProfile().getName(), "ROLE_UPDATE",
            player.getGameProfile().getName() + ": " + prior.label + " -> " + next.label);
        return true;
    }

    @EventBusSubscriber(modid="psychiatryk_roles", bus=EventBusSubscriber.Bus.MOD)
    public static final class Network {
        @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
            var registrar = event.registrar("1");
            registrar.playToClient(Roster.TYPE, Roster.CODEC, (payload, context) -> RolesAdminScreen.receive(payload));
            registrar.playToServer(Change.TYPE, Change.CODEC, (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) change(player, payload);
            });
        }
    }

    record Entry(UUID id, String name, Role role, boolean wiesniuk) {}

    record Roster(List<Entry> players, boolean operators, boolean open, String result) implements CustomPacketPayload {
        static final Type<Roster> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("psychiatryk_roles","role_roster"));
        static final StreamCodec<RegistryFriendlyByteBuf,Roster> CODEC = StreamCodec.of((buf, roster) -> {
            buf.writeBoolean(roster.operators).writeBoolean(roster.open);
            buf.writeUtf(roster.result,120);
            buf.writeVarInt(roster.players.size());
            for (var entry : roster.players) {
                buf.writeUUID(entry.id);
                buf.writeUtf(entry.name,16);
                buf.writeEnum(entry.role);
                buf.writeBoolean(entry.wiesniuk);
            }
        }, buf -> {
            boolean operators=buf.readBoolean(), open=buf.readBoolean();
            String result=buf.readUtf(120);
            int size=buf.readVarInt();
            if (size<0 || size>1024) throw new IllegalArgumentException("Invalid role roster");
            var list=new ArrayList<Entry>(size);
            for (int i=0;i<size;i++) list.add(new Entry(buf.readUUID(),buf.readUtf(16),buf.readEnum(Role.class),buf.readBoolean()));
            return new Roster(List.copyOf(list),operators,open,result);
        });
        @Override public Type<Roster> type() { return TYPE; }
    }

    record Change(UUID id, int action) implements CustomPacketPayload {
        static final Type<Change> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("psychiatryk_roles","role_change"));
        static final StreamCodec<RegistryFriendlyByteBuf,Change> CODEC = StreamCodec.of(
            (buf, query) -> { buf.writeUUID(query.id); buf.writeByte(query.action); },
            buf -> new Change(buf.readUUID(),buf.readByte()));
        @Override public Type<Change> type() { return TYPE; }
    }
}
