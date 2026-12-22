package de.crafterteam.bungeesystem.bridge;

import de.crafterteam.bungeesystem.BungeeSystem;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Plugin-Messaging zwischen Proxy und Paper-Servern (LobbySystem, MissileWars, BungeeSystem-Addon).
 * Kanal: {@value #CHANNEL}. Jede Nachricht: writeUTF(typ) + Felder.
 *
 * <pre>
 * Proxy → Server:  HELLO(version, module) · ONLINETIME(uuid, ms) · CLANTAG(uuid, tag) · FRIEND_SETTINGS(uuid, settings)
 *                  FRIEND_REFRESH(uuid) · COINS_TAKE(id, uuid, betrag) · GUI_REPORTS(…) · GUI_PUNISH(…)
 * Server → Proxy:  RUN(uuid, befehl) · COINS_RESULT(id, ok) · ADDON(version) · PARTY_REQUEST(uuid) → PARTY(uuid, leader, n, mitglieder…)
 * </pre>
 * Nachrichten von Clients auf diesem Kanal werden verworfen.
 */
public final class Bridge implements Listener {

    public static final String CHANNEL = "crafterteam:bungee";
    public static final int VERSION = 1;

    private final BungeeSystem plugin;
    private final Map<Integer, CompletableFuture<Boolean>> coinRequests = new ConcurrentHashMap<>();
    private final Map<Integer, CompletableFuture<Long>> valueRequests = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger();
    /** Server, auf denen das Addon (GUIs) läuft. */
    private final Set<String> addonServers = ConcurrentHashMap.newKeySet();
    /** Befehle, die ein Server im Namen eines Spielers ausführen darf (z. B. Klick in einer GUI). */
    private final Set<String> allowed = ConcurrentHashMap.newKeySet();

    public Bridge(BungeeSystem plugin) {
        this.plugin = plugin;
    }

    public void allow(java.util.Collection<String> commands) {
        for (String c : commands) allowed.add(c.toLowerCase());
    }

    /** Was ein Spielserver über sich meldet (Antwort auf HELLO). */
    public record ServerReport(String plugin, String version, boolean ownChat, String storage, String database, long time) {
    }

    private final Map<String, ServerReport> reports = new ConcurrentHashMap<>();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    public Map<String, ServerReport> reports() {
        return reports;
    }

    /** Server formatiert den Chat selbst (LobbySystem mit Rang-Badges, MissileWars-Teamchat). */
    public boolean ownChat(String server) {
        ServerReport r = server == null ? null : reports.get(server);
        return r != null && r.ownChat();
    }

    /** Prüft, ob der Server dieselbe Datenbank nutzt – sonst Warnung (Coins/Freunde/Clans wären getrennt). */
    private void checkDatabase(String server, ServerReport r, ProxiedPlayer via) {
        String mine = plugin.databaseId();
        boolean ok = "mysql".equalsIgnoreCase(r.storage()) && (r.database().isBlank() || sameDb(mine, r.database()));
        if (ok) {
            warned.remove(server);
            return;
        }
        if (!warned.add(server)) return;
        String reason = "mysql".equalsIgnoreCase(r.storage()) ? "andere Datenbank (" + r.database() + " statt " + mine + ")" : "keine MySQL (" + r.storage() + ")";
        plugin.getLogger().warning("ACHTUNG: " + r.plugin() + " auf " + server + " nutzt " + reason
                + " – Coins, Freunde, Party & Clans sind dort NICHT mit dem Proxy geteilt!");
        for (ProxiedPlayer p : ProxyServer.getInstance().getPlayers()) {
            if (p.hasPermission("bungeesystem.admin")) plugin.messages().send(p, "general.db-warning", "plugin", r.plugin(), "server", server, "reason", reason);
        }
    }

    /** Hostnamen wie localhost/127.0.0.1 gelten als gleich, verglichen wird v. a. der Datenbankname. */
    static boolean sameDb(String a, String b) {
        String da = a.substring(a.lastIndexOf('/') + 1).toLowerCase(), db = b.substring(b.lastIndexOf('/') + 1).toLowerCase();
        return da.equals(db);
    }

    // ---------------------------------------------------------------- Ressourcenpaket

    private volatile String lobbyPackUrl = "", lobbyPackSha = "";

    /** URL & SHA-1 des Netzwerk-Packs: aus config.yml oder vom LobbySystem gemeldet. */
    public String[] packInfo() {
        var c = plugin.config().getSection("resourcepack");
        String url = c.getString("url", "").trim(), sha = c.getString("sha1", "").trim().toLowerCase();
        if (!url.isEmpty() && sha.matches("[0-9a-f]{40}")) return new String[]{url, sha};
        return new String[]{lobbyPackUrl, lobbyPackSha};
    }

    /** Nach dem Serverwechsel: Server sagen, ob er das Pack schicken soll (nur einmal pro Sitzung). */
    public void pack(ProxiedPlayer p) {
        var c = plugin.config().getSection("resourcepack");
        if (!c.getBoolean("enabled", true)) return;
        // Bedrock (Geyser) kann keine Java-Ressourcenpakete laden
        if (de.crafterteam.bungeesystem.util.Bedrock.is(p.getUniqueId())) return;
        var session = plugin.players().session(p.getUniqueId());
        boolean loaded = session != null && session.packLoaded;
        String[] info = packInfo();
        boolean required = c.getBoolean("required", false);
        String prompt = plugin.messages().legacy("general.pack-prompt");
        send(p, "PACK", out -> {
            out.writeUTF(p.getUniqueId().toString());
            out.writeUTF(info[0]);
            out.writeUTF(info[1]);
            out.writeBoolean(required);
            out.writeUTF(prompt);
            out.writeBoolean(loaded);
        });
    }

    public boolean hasAddon(ProxiedPlayer p) {
        return p.getServer() != null && addonServers.contains(p.getServer().getInfo().getName());
    }

    // ---------------------------------------------------------------- Senden

    @FunctionalInterface
    public interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    public static byte[] build(String type, Writer w) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF(type);
            if (w != null) w.write(out);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An den Server des Spielers (queue=true: wird zugestellt, sobald dort jemand online ist). */
    public void send(ProxiedPlayer p, String type, Writer w) {
        if (p == null || p.getServer() == null) return;
        p.getServer().sendData(CHANNEL, build(type, w));
    }

    public void send(ServerInfo server, String type, Writer w) {
        if (server == null || server.getPlayers().isEmpty()) return;
        server.sendData(CHANNEL, build(type, w), false);
    }

    /** An alle Server mit Spielern. */
    public void broadcast(String type, Writer w) {
        byte[] data = build(type, w);
        for (ServerInfo s : ProxyServer.getInstance().getServers().values()) {
            if (!s.getPlayers().isEmpty()) s.sendData(CHANNEL, data, false);
        }
    }

    public void hello(ProxiedPlayer p) {
        String modules = plugin.modules();
        StringBuilder cmds = new StringBuilder();
        for (String key : new String[]{"friend", "party", "clan", "report", "onlinetime", "discordlink"}) {
            cmds.append(cmds.isEmpty() ? "" : ";").append(key).append('=').append(plugin.commandName(key));
        }
        String commands = cmds.toString();
        String server = p.getServer() == null ? "" : p.getServer().getInfo().getName();
        send(p, "HELLO", out -> {
            out.writeInt(VERSION);
            out.writeUTF(modules);
            out.writeUTF(commands);
            out.writeUTF(server); // echter Servername aus der Proxy-Config
        });
    }

    /** LANG(uuid, code) – Sprache des Spielers (gewählt oder erkannt) an seinen Server, damit Lobby & Co. dieselbe nutzen. */
    public void language(ProxiedPlayer p) {
        String code = plugin.messages().language(p);
        send(p, "LANG", out -> {
            out.writeUTF(p.getUniqueId().toString());
            out.writeUTF(code);
        });
    }

    public void onlineTime(ProxiedPlayer p, long ms) {
        send(p, "ONLINETIME", out -> {
            out.writeUTF(p.getUniqueId().toString());
            out.writeLong(ms);
        });
    }

    /** CLANTAG(uuid, tag, farbe) – die Farbe (MiniMessage, z. B. "yellow" / "#00c6ff") lesen ältere Server einfach nicht. */
    public void clanTag(UUID uuid, String tag, String color) {
        broadcast("CLANTAG", out -> {
            out.writeUTF(uuid.toString());
            out.writeUTF(tag == null ? "" : tag);
            out.writeUTF(color == null ? "" : color);
        });
    }

    public void friendRefresh(UUID uuid) {
        ProxiedPlayer p = ProxyServer.getInstance().getPlayer(uuid);
        if (p != null) send(p, "FRIEND_REFRESH", out -> out.writeUTF(uuid.toString()));
    }

    public void friendSettings(UUID uuid, String settings) {
        ProxiedPlayer p = ProxyServer.getInstance().getPlayer(uuid);
        if (p != null) send(p, "FRIEND_SETTINGS", out -> {
            out.writeUTF(uuid.toString());
            out.writeUTF(settings);
        });
    }

    /**
     * Coins abziehen. Zuerst fragt der Proxy den Server des Spielers (LobbySystem/MissileWars halten das Guthaben im Cache);
     * antwortet keiner, wird direkt in ls_players abgebucht.
     */
    public CompletableFuture<Boolean> takeCoins(UUID uuid, long amount) {
        if (amount <= 0) return CompletableFuture.completedFuture(true);
        ProxiedPlayer p = ProxyServer.getInstance().getPlayer(uuid);
        if (p == null || p.getServer() == null) return takeCoinsDb(uuid, amount);
        int id = ids.incrementAndGet();
        CompletableFuture<Boolean> answer = new CompletableFuture<>();
        coinRequests.put(id, answer);
        send(p, "COINS_TAKE", out -> {
            out.writeInt(id);
            out.writeUTF(uuid.toString());
            out.writeLong(amount);
        });
        return answer.completeOnTimeout(null, 3, TimeUnit.SECONDS).thenCompose(ok -> {
            coinRequests.remove(id);
            return ok == null ? takeCoinsDb(uuid, amount) : CompletableFuture.completedFuture(ok);
        });
    }

    /** Coins gutschreiben (über den Server des Spielers, sonst direkt in der DB). */
    public CompletableFuture<Boolean> addCoins(UUID uuid, long amount) {
        if (amount <= 0) return takeCoins(uuid, -amount);
        ProxiedPlayer p = ProxyServer.getInstance().getPlayer(uuid);
        if (p == null || p.getServer() == null) return addCoinsDb(uuid, amount);
        int id = ids.incrementAndGet();
        CompletableFuture<Boolean> answer = new CompletableFuture<>();
        coinRequests.put(id, answer);
        send(p, "COINS_ADD", out -> {
            out.writeInt(id);
            out.writeUTF(uuid.toString());
            out.writeLong(amount);
        });
        return answer.completeOnTimeout(null, 3, TimeUnit.SECONDS).thenCompose(ok -> {
            coinRequests.remove(id);
            return ok == null ? addCoinsDb(uuid, amount) : CompletableFuture.completedFuture(ok);
        });
    }

    private CompletableFuture<Boolean> addCoinsDb(UUID uuid, long amount) {
        return plugin.db().submit(con -> de.crafterteam.bungeesystem.core.Database.exec(con,
                "update ls_players set coins = coins + ? where uuid = ?", amount, uuid.toString()) > 0);
    }

    /** Guthaben lesen (DB-Stand; Server-Caches können kurzzeitig abweichen). */
    public CompletableFuture<Long> coins(UUID uuid) {
        ProxiedPlayer p = ProxyServer.getInstance().getPlayer(uuid);
        if (p != null && p.getServer() != null) {
            int id = ids.incrementAndGet();
            CompletableFuture<Long> answer = new CompletableFuture<>();
            valueRequests.put(id, answer);
            send(p, "COINS_GET", out -> {
                out.writeInt(id);
                out.writeUTF(uuid.toString());
            });
            return answer.completeOnTimeout(null, 2, TimeUnit.SECONDS).thenCompose(v -> {
                valueRequests.remove(id);
                return v != null && v >= 0 ? CompletableFuture.completedFuture(v) : coinsDb(uuid);
            });
        }
        return coinsDb(uuid);
    }

    private CompletableFuture<Long> coinsDb(UUID uuid) {
        return plugin.db().submit(con -> de.crafterteam.bungeesystem.core.Database.longValue(con,
                "select coins from ls_players where uuid = ?", -1, uuid.toString()));
    }

    private CompletableFuture<Boolean> takeCoinsDb(UUID uuid, long amount) {
        return plugin.db().submit(con -> de.crafterteam.bungeesystem.core.Database.exec(con,
                "update ls_players set coins = coins - ? where uuid = ? and coins >= ?", amount, uuid.toString(), amount) > 0);
    }

    /** Leistungswerte eines Spielservers (vom Addon, alle 10 s) */
    public record ServerStats(double tps, double mspt, long usedMb, long maxMb, int chunks, int entities, long at) {
        public boolean fresh() {
            return System.currentTimeMillis() - at < 30_000L;
        }
    }

    private final java.util.Map<String, ServerStats> stats = new java.util.concurrent.ConcurrentHashMap<>();

    /** null = Server hat nie Statistiken geschickt (kein Addon), sonst ob er gerade antwortet */
    public Boolean alive(String server) {
        ServerStats s = stats.get(server);
        return s == null ? null : s.fresh();
    }

    public ServerStats stats(String server) {
        ServerStats s = stats.get(server);
        return s != null && s.fresh() ? s : null;
    }

    // ---------------------------------------------------------------- Empfangen

    @EventHandler
    public void onMessage(PluginMessageEvent e) {
        if (!CHANNEL.equals(e.getTag())) return;
        e.setCancelled(true); // nie an den Client / anderen Server weiterreichen
        if (!(e.getSender() instanceof Server server)) return; // gefälschte Client-Nachrichten ignorieren
        if (!(e.getReceiver() instanceof ProxiedPlayer player)) return;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(e.getData()))) {
            String type = in.readUTF();
            switch (type) {
                case "ADDON" -> addonServers.add(server.getInfo().getName());
                case "VOTE" -> de.crafterteam.bungeesystem.web.WebEvents.vote(in.readUTF(), in.readUTF());
                case "STATS" -> stats.put(server.getInfo().getName(), new ServerStats(in.readDouble(), in.readDouble(), in.readLong(), in.readLong(),
                        in.readInt(), in.readInt(), System.currentTimeMillis()));
                case "SERVER_INFO" -> {
                    String name = server.getInfo().getName();
                    ServerReport r = new ServerReport(in.readUTF(), in.readUTF(), in.readBoolean(), in.readUTF(), in.readUTF(), System.currentTimeMillis());
                    reports.put(name, r);
                    checkDatabase(name, r, player);
                    // UUID-Abgleich: sieht der Server denselben Spieler wie der Proxy? (sonst ip_forward/bungeecord aus)
                    if (in.available() > 0) {
                        String seen = in.readUTF();
                        if (in.available() > 0) {
                            // LobbySystem meldet sein selbst gehostetes Pack → wird netzwerkweit verteilt
                            String url = in.readUTF(), sha = in.available() > 0 ? in.readUTF() : "";
                            if (!url.isBlank() && sha.matches("[0-9a-fA-F]{40}")) {
                                if (!url.equals(lobbyPackUrl)) plugin.getLogger().info("Ressourcenpaket von " + name + " wird netzwerkweit genutzt: " + url);
                                lobbyPackUrl = url;
                                lobbyPackSha = sha.toLowerCase();
                            }
                        }
                        if (!seen.equalsIgnoreCase(player.getUniqueId().toString()) && warned.add("uuid:" + name)) {
                            plugin.getLogger().severe("UUID-FEHLER auf " + name + ": Server sieht " + player.getName() + " als " + seen
                                    + ", der Proxy als " + player.getUniqueId() + ". In der BungeeCord-config.yml 'ip_forward: true' und auf dem Server "
                                    + "'settings.bungeecord: true' (spigot.yml) setzen – sonst sind Coins, Freunde & Clans getrennt!");
                            for (ProxiedPlayer p : ProxyServer.getInstance().getPlayers()) {
                                if (p.hasPermission("bungeesystem.admin")) plugin.messages().send(p, "general.uuid-warning", "server", name);
                            }
                        }
                    }
                }
                case "RUN" -> {
                    UUID uuid = UUID.fromString(in.readUTF());
                    String line = in.readUTF().trim();
                    if (line.startsWith("/")) line = line.substring(1);
                    // nur im Namen des Spielers, über dessen Verbindung die Nachricht kam
                    if (!uuid.equals(player.getUniqueId())) return;
                    // Team-2FA noch nicht bestätigt → keine Befehle über GUIs der Spielserver
                    if (plugin.twoFactor() != null && plugin.twoFactor().locked(uuid)) return;
                    ProxiedPlayer target = player;
                    String cmd = line.split(" ", 2)[0].toLowerCase();
                    if (!allowed.contains(cmd)) {
                        plugin.getLogger().warning("Server " + server.getInfo().getName() + " wollte nicht erlaubten Befehl ausführen: /" + cmd);
                        return;
                    }
                    String run = line;
                    ProxyServer.getInstance().getScheduler().runAsync(plugin,
                            () -> ProxyServer.getInstance().getPluginManager().dispatchCommand(target, run));
                }
                case "PARTY_REQUEST" -> {
                    // Spielserver (z. B. MarioParty) fragt die Party eines Spielers ab → PARTY(uuid, leader, n, mitglieder…)
                    UUID uuid = UUID.fromString(in.readUTF());
                    if (!uuid.equals(player.getUniqueId()) || plugin.parties() == null) return;
                    plugin.parties().party(uuid).thenAccept(party -> send(server.getInfo(), "PARTY", out -> {
                        out.writeUTF(uuid.toString());
                        out.writeUTF(party == null ? "" : party.leader().toString());
                        java.util.List<UUID> members = party == null ? java.util.List.of() : party.members();
                        out.writeInt(members.size());
                        for (UUID m : members) out.writeUTF(m.toString());
                    }));
                }
                case "PACK_STATUS" -> {
                    UUID uuid = UUID.fromString(in.readUTF());
                    boolean ok = in.readBoolean();
                    var session = plugin.players().session(uuid);
                    if (session != null && uuid.equals(player.getUniqueId())) session.packLoaded = ok;
                }
                case "COINS_VALUE" -> {
                    int id = in.readInt();
                    long v = in.readLong();
                    CompletableFuture<Long> f = valueRequests.remove(id);
                    if (f != null) f.complete(v);
                }
                case "COINS_RESULT" -> {
                    int id = in.readInt();
                    boolean ok = in.readBoolean();
                    CompletableFuture<Boolean> f = coinRequests.remove(id);
                    if (f != null) f.complete(ok);
                }
                default -> {
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            plugin.getLogger().warning("Ungültige Plugin-Nachricht von " + server.getInfo().getName() + ": " + ex.getMessage());
        }
    }

    public void serverEmpty(String name) {
        addonServers.remove(name);
    }
}
