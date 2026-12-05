package de.crafterteam.bungeesystem.network;

import de.crafterteam.bungeesystem.BungeeSystem;
import de.crafterteam.bungeesystem.command.Cmd;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.ServerSwitchEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.config.Configuration;
import net.md_5.bungee.event.EventHandler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * WorldEvolution (github.com/conlog06/worldevolution): Skyblock & Citybuild direkt vom Proxy aus.
 * <ul>
 *   <li>{@code /skyblock} ({@code /sb}) · {@code /citybuild} ({@code /cb}) · {@code /worldevolution} ({@code /wev})</li>
 *   <li>Nicht auf WorldEvolution → leersten WE-Server verbinden, danach {@code WE_GOTO(uuid, ziel)} an den Server</li>
 *   <li>Schon auf WorldEvolution → nur {@code WE_GOTO} – das Plugin teleportiert in die richtige Welt
 *       (ohne Profil: Startwahl, gesperrte Welt: Freischalt-Menü)</li>
 *   <li>Das LobbySystem nutzt die Befehle über die Bridge (Navigator → Skyblock/Citybuild)</li>
 * </ul>
 */
public final class WorldEvolutionModule implements Listener {

    private record Pending(String target, long until) {}

    private final BungeeSystem plugin;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    public WorldEvolutionModule(BungeeSystem plugin) {
        this.plugin = plugin;
    }

    private Configuration cfg() {
        return plugin.config().getSection("worldevolution");
    }

    private List<String> patterns() {
        List<String> list = cfg().getStringList("servers");
        return list.isEmpty() ? List.of("WorldEvolution*") : list;
    }

    public void register() {
        plugin.command("skyblock", n -> command(n, "skyblock"));
        plugin.command("citybuild", n -> command(n, "citybuild"));
        plugin.command("worldevolution", n -> command(n, ""));
        ProxyServer.getInstance().getPluginManager().registerListener(plugin, this);
    }

    private Cmd command(String[] names, String target) {
        return new Cmd(plugin, names, null) {
            @Override
            protected void run(CommandSender s, String[] args) {
                ProxiedPlayer p = player(s);
                if (p != null) go(p, target);
            }

            @Override
            protected List<String> complete(CommandSender s, String[] args) {
                return List.of();
            }
        };
    }

    /** Spieler zu WorldEvolution schicken; target = "skyblock" | "citybuild" | "" (weiterspielen). */
    public void go(ProxiedPlayer p, String target) {
        if (p.getServer() != null && plugin.matches(p.getServer().getInfo().getName(), patterns())) {
            send(p, target);
            return;
        }
        List<ServerInfo> servers = new ArrayList<>();
        for (ServerInfo s : ProxyServer.getInstance().getServers().values()) {
            if (plugin.matches(s.getName(), patterns())) servers.add(s);
        }
        if (servers.isEmpty()) {
            plugin.messages().send(p, "worldevolution.offline");
            return;
        }
        servers.sort(Comparator.comparingInt(s -> s.getPlayers().size()));
        pending.put(p.getUniqueId(), new Pending(target, System.currentTimeMillis() + 30_000));
        plugin.messages().send(p, "worldevolution.connecting", "world", label(target));
        tryConnect(p, servers, 0);
    }

    private void tryConnect(ProxiedPlayer p, List<ServerInfo> list, int i) {
        if (i >= list.size()) {
            pending.remove(p.getUniqueId());
            plugin.messages().send(p, "worldevolution.offline");
            return;
        }
        p.connect(list.get(i), (ok, error) -> {
            if (!Boolean.TRUE.equals(ok) && p.isConnected()) tryConnect(p, list, i + 1);
        });
    }

    private String label(String target) {
        return switch (target) {
            case "skyblock" -> plugin.messages().legacy("worldevolution.skyblock");
            case "citybuild" -> plugin.messages().legacy("worldevolution.citybuild");
            default -> "WorldEvolution";
        };
    }

    private void send(ProxiedPlayer p, String target) {
        plugin.bridge().send(p, "WE_GOTO", out -> {
            out.writeUTF(p.getUniqueId().toString());
            out.writeUTF(target);
        });
    }

    @EventHandler
    public void onSwitch(ServerSwitchEvent e) {
        ProxiedPlayer p = e.getPlayer();
        Pending pend = pending.remove(p.getUniqueId());
        if (pend == null || pend.until() < System.currentTimeMillis() || p.getServer() == null) return;
        ServerInfo server = p.getServer().getInfo();
        if (!plugin.matches(server.getName(), patterns())) return;
        // kurz warten, bis der Spieler auf dem Server angekommen ist (Plugin-Nachrichten brauchen die Verbindung)
        ProxyServer.getInstance().getScheduler().schedule(plugin, () -> {
            if (p.isConnected() && p.getServer() != null && p.getServer().getInfo().equals(server)) send(p, pend.target());
        }, 1, TimeUnit.SECONDS);
    }

    @EventHandler
    public void onQuit(PlayerDisconnectEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
    }
}
