package de.crafterteam.bungeesystem.network;

import de.crafterteam.bungeesystem.BungeeSystem;
import de.crafterteam.bungeesystem.command.Cmd;
import de.crafterteam.bungeesystem.core.Messages;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.LoginEvent;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.ServerConnectEvent;
import net.md_5.bungee.api.event.ServerConnectedEvent;
import net.md_5.bungee.api.event.ServerKickEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.config.Configuration;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Server-Routing:
 * - Beim Betreten des Netzwerks immer in die (leerste) Lobby – außer der Spieler hat im LobbySystem "Direkt auf WorldEvolution" an
 *   und der Server ist online.
 * - Wird ein Server gestoppt oder man wird von einem Spielserver gekickt → Lobby statt Verbindungsabbruch.
 * - Ist der Server wieder da: Hinweis mit [Zurück]-Button (/rejoin) oder automatische Rückkehr.
 * - Team-Meldung (+ Discord), wenn ein Server ausfällt oder wieder online ist; /serverstatus.
 */
public final class ServerRouting implements Listener {

    private record Pending(String server, long since) {
    }

    private final BungeeSystem plugin;
    /** Server → erreichbar (null = noch unbekannt) */
    private final Map<String, Boolean> online = new ConcurrentHashMap<>();
    private final Map<String, Integer> maxPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, String> joinPreference = new ConcurrentHashMap<>();
    private final Map<UUID, Pending> pendingReturn = new ConcurrentHashMap<>();
    private boolean firstRound = true;

    public ServerRouting(BungeeSystem plugin) {
        this.plugin = plugin;
    }

    private Configuration cfg() {
        return plugin.config().getSection("routing");
    }

    private Messages m() {
        return plugin.messages();
    }

    public void start() {
        ProxyServer.getInstance().getScheduler().schedule(plugin, this::check, 1, Math.max(2, cfg().getInt("check-seconds", 5)), TimeUnit.SECONDS);
        plugin.command("rejoin", n -> new Cmd(plugin, n, null) {
            @Override
            protected void run(CommandSender s, String[] args) {
                ProxiedPlayer p = player(s);
                if (p == null) return;
                Pending pr = pendingReturn.get(p.getUniqueId());
                ServerInfo target = pr == null ? null : ProxyServer.getInstance().getServerInfo(pr.server());
                if (target == null) {
                    m().send(p, "routing.rejoin-none");
                    return;
                }
                if (!Boolean.TRUE.equals(online.get(target.getName()))) {
                    m().send(p, "routing.rejoin-offline", "server", target.getName());
                    return;
                }
                pendingReturn.remove(p.getUniqueId());
                m().send(p, "routing.rejoin-connecting", "server", target.getName());
                p.connect(target);
            }

            @Override
            protected List<String> complete(CommandSender s, String[] args) {
                return List.of();
            }
        });
        plugin.command("serverstatus", n -> new Cmd(plugin, n, "bungeesystem.serverstatus") {
            @Override
            protected void run(CommandSender s, String[] args) {
                List<ServerInfo> list = new ArrayList<>(ProxyServer.getInstance().getServers().values());
                list.sort(Comparator.comparing(ServerInfo::getName));
                m().send(s, "routing.status-header", "count", Integer.toString(list.size()));
                for (ServerInfo i : list) {
                    Boolean on = online.get(i.getName());
                    int max = maxPlayers.getOrDefault(i.getName(), 0);
                    m().send(s, on == null ? "routing.status-unknown" : on ? "routing.status-online" : "routing.status-offline",
                            "server", i.getName(), "players", Integer.toString(i.getPlayers().size()), "max", max > 0 ? Integer.toString(max) : "?");
                }
            }

            @Override
            protected List<String> complete(CommandSender s, String[] args) {
                return List.of();
            }
        });
    }

    // ---------------------------------------------------------------- Status

    private void check() {
        List<ServerInfo> servers = new ArrayList<>(ProxyServer.getInstance().getServers().values());
        boolean first = firstRound;
        firstRound = false;
        for (ServerInfo s : servers) {
            s.ping((ping, err) -> {
                boolean up = err == null && ping != null;
                if (up && ping.getPlayers() != null) maxPlayers.put(s.getName(), ping.getPlayers().getMax());
                Boolean before = online.put(s.getName(), up);
                if (before == null || before == up) return;
                if (!first) statusChanged(s, up);
            });
        }
        long ttl = cfg().getInt("return-minutes", 10) * 60_000L;
        pendingReturn.values().removeIf(p -> System.currentTimeMillis() - p.since() > ttl);
    }

    private void statusChanged(ServerInfo s, boolean up) {
        if (cfg().getBoolean("notify-team", true)) {
            String text = m().raw(up ? "routing.team-online" : "routing.team-offline", "server", s.getName());
            for (ProxiedPlayer p : ProxyServer.getInstance().getPlayers()) {
                if (p.hasPermission("bungeesystem.serverstatus")) Messages.sendRaw(p, text);
            }
            if (plugin.discord() != null) plugin.discord().onNotify("server", "Server " + s.getName() + (up ? " ist wieder online." : " ist offline!"));
        }
        if (!up) return;
        // zurückgeschickte Spieler über den Neustart informieren
        boolean auto = cfg().getBoolean("auto-return", false);
        for (Map.Entry<UUID, Pending> e : pendingReturn.entrySet()) {
            if (!e.getValue().server().equals(s.getName())) continue;
            ProxiedPlayer p = ProxyServer.getInstance().getPlayer(e.getKey());
            if (p == null || p.getServer() == null || !isLobby(p.getServer().getInfo())) continue;
            if (auto) {
                pendingReturn.remove(e.getKey());
                m().send(p, "routing.rejoin-connecting", "server", s.getName());
                // kurz warten, bis der Server Spieler annimmt
                ProxyServer.getInstance().getScheduler().schedule(plugin, () -> {
                    if (p.isConnected()) p.connect(s);
                }, 3, TimeUnit.SECONDS);
            } else {
                m().send(p, "routing.back-online", "server", s.getName(), "cmd", plugin.commandName("rejoin"));
            }
        }
    }

    private void markOffline(ServerInfo s) {
        Boolean before = online.put(s.getName(), false);
        if (Boolean.TRUE.equals(before)) statusChanged(s, false);
    }

    private boolean isLobby(ServerInfo s) {
        return plugin.matches(s.getName(), plugin.config().getSection("hub").getStringList("servers"));
    }

    private boolean usable(ServerInfo s) {
        if (Boolean.FALSE.equals(online.get(s.getName()))) return false;
        int max = maxPlayers.getOrDefault(s.getName(), 0);
        return max <= 0 || s.getPlayers().size() < max;
    }

    /** leerster erreichbarer Server aus den Mustern (ohne exclude) */
    private ServerInfo best(List<String> patterns, ServerInfo exclude, boolean requireKnownOnline) {
        ServerInfo best = null;
        for (ServerInfo s : ProxyServer.getInstance().getServers().values()) {
            if (s.equals(exclude) || !plugin.matches(s.getName(), patterns) || !usable(s)) continue;
            if (requireKnownOnline && !Boolean.TRUE.equals(online.get(s.getName()))) continue;
            if (best == null || s.getPlayers().size() < best.getPlayers().size()) best = s;
        }
        return best;
    }

    private ServerInfo lobby(ServerInfo exclude) {
        return best(plugin.config().getSection("hub").getStringList("servers"), exclude, false);
    }

    // ---------------------------------------------------------------- Betreten des Netzwerks

    @EventHandler
    public void onLogin(LoginEvent e) {
        if (e.isCancelled() || !cfg().getBoolean("auto-join.enabled", true)) return;
        UUID id = e.getConnection().getUniqueId();
        if (id == null) return;
        e.registerIntent(plugin);
        plugin.db().submit(con -> {
            try (PreparedStatement ps = con.prepareStatement("select settings from ls_players where uuid = ?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || rs.getString(1) == null) return "";
                    for (String part : rs.getString(1).split(";")) if (part.startsWith("join=")) return part.substring(5).trim().toLowerCase(Locale.ROOT);
                }
            }
            return "";
        }).whenComplete((group, err) -> {
            if (group != null && !group.isEmpty()) joinPreference.put(id, group);
            else joinPreference.remove(id);
            e.completeIntent(plugin);
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onConnect(ServerConnectEvent e) {
        if (e.isCancelled()) return;
        ProxiedPlayer p = e.getPlayer();
        if (e.getReason() == ServerConnectEvent.Reason.SERVER_DOWN_REDIRECT && cfg().getBoolean("kick-fallback", true)) {
            // Server abgestürzt (Verbindung weg) → BungeeCord leitet um; wir wählen die leerste Lobby & merken uns den Server
            ServerInfo from = p.getServer() == null ? null : p.getServer().getInfo();
            ServerInfo target = lobby(from);
            if (target != null) e.setTarget(target);
            if (from != null && !isLobby(from)) {
                pendingReturn.put(p.getUniqueId(), new Pending(from.getName(), System.currentTimeMillis()));
                markOffline(from);
            }
            return;
        }
        if (e.getReason() != ServerConnectEvent.Reason.JOIN_PROXY) return;
        String group = joinPreference.remove(p.getUniqueId());
        if (group != null && cfg().getSection("auto-join.groups").contains(group)) {
            ServerInfo target = best(cfg().getSection("auto-join.groups." + group).getStringList("servers"), null, true);
            if (target != null) {
                e.setTarget(target);
                return;
            }
            String name = cfg().getSection("auto-join.groups." + group).getString("name", group);
            ProxyServer.getInstance().getScheduler().schedule(plugin, () -> {
                if (p.isConnected()) m().send(p, "routing.auto-join-offline", "server", name);
            }, 2, TimeUnit.SECONDS);
        }
        if (!cfg().getBoolean("always-lobby", true)) return;
        ServerInfo lobby = lobby(null);
        if (lobby != null) e.setTarget(lobby);
    }

    @EventHandler
    public void onConnected(ServerConnectedEvent e) {
        Pending pr = pendingReturn.get(e.getPlayer().getUniqueId());
        if (pr != null && pr.server().equals(e.getServer().getInfo().getName())) pendingReturn.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerDisconnectEvent e) {
        pendingReturn.remove(e.getPlayer().getUniqueId());
        joinPreference.remove(e.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- Fallback statt Kick

    @EventHandler(priority = EventPriority.HIGH)
    public void onKick(ServerKickEvent e) {
        if (!cfg().getBoolean("kick-fallback", true)) return;
        ProxiedPlayer p = e.getPlayer();
        if (!p.isConnected()) return;
        ServerInfo from = e.getKickedFrom();
        // Wechsel auf einen anderen Server ist fehlgeschlagen → Spieler bleibt sowieso, wo er ist
        if (e.getState() == ServerKickEvent.State.CONNECTING && p.getServer() != null) return;
        String reason = BaseComponent.toPlainText(e.getKickReasonComponent() == null ? new BaseComponent[0] : e.getKickReasonComponent());
        String lower = reason.toLowerCase(Locale.ROOT);
        for (String ignore : cfg().getStringList("kick-ignore")) {
            if (!ignore.isBlank() && lower.contains(ignore.toLowerCase(Locale.ROOT))) return;
        }
        ServerInfo target = lobby(from);
        if (target == null) return;
        e.setCancelled(true);
        e.setCancelServer(target);
        boolean wasLobby = isLobby(from);
        if (!wasLobby && e.getState() == ServerKickEvent.State.CONNECTED) pendingReturn.put(p.getUniqueId(), new Pending(from.getName(), System.currentTimeMillis()));
        String shown = reason.isBlank() ? m().raw("routing.no-reason") : reason.length() > 120 ? reason.substring(0, 120) + "…" : reason;
        ProxyServer.getInstance().getScheduler().schedule(plugin, () -> {
            if (p.isConnected()) m().send(p, "routing.moved", "server", from.getName(), "reason", shown, "lobby", target.getName());
        }, 1, TimeUnit.SECONDS);
        // Server sofort als offline prüfen (für die Rückkehr-Meldung)
        from.ping((ping, err) -> {
            if (err != null || ping == null) markOffline(from);
        });
    }
}
