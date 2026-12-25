package de.crafterteam.bungeesystem.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.crafterteam.bungeesystem.BungeeSystem;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.config.Configuration;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Web-Dashboard (nur lesend): Spieler & Server live, Verlauf der letzten 24 h, letzte Strafen, offene Reports & Tickets.
 * Zugriff nur mit Token (config.yml → webpanel.token, wird beim ersten Start erzeugt).
 */
public final class WebPanel {

    private final BungeeSystem plugin;
    private HttpServer server;
    /** Spielerzahl pro Minute, letzte 24 h (für das Diagramm). */
    private final Deque<int[]> history = new ArrayDeque<>();
    private final Map<String, long[]> rate = new ConcurrentHashMap<>();
    private volatile String cachedJson = "{}";
    private volatile long cachedAt;

    public WebPanel(BungeeSystem plugin) {
        this.plugin = plugin;
    }

    private Configuration cfg() {
        return plugin.config().getSection("webpanel");
    }

    public String token() {
        return cfg().getString("token", "");
    }

    public String url() {
        return "http://" + cfg().getString("public-host", "localhost") + ":" + cfg().getInt("port", 8166) + "/?token=" + token();
    }

    public void start() {
        de.crafterteam.bungeesystem.util.ServerPinger.start(plugin);
        ProxyServer.getInstance().getScheduler().schedule(plugin, this::sample, 0, 1, TimeUnit.MINUTES);
        if (cfg().getBoolean("remote.enabled", false)) startRemote();
        if (!cfg().getBoolean("local-server", true)) return;
        if (token().length() < 16) {
            byte[] b = new byte[18];
            new SecureRandom().nextBytes(b);
            plugin.config().set("webpanel.token", HexFormat.of().formatHex(b));
            plugin.configFile().save();
        }
        try {
            server = HttpServer.create(new InetSocketAddress(cfg().getString("host", "0.0.0.0"), cfg().getInt("port", 8166)), 0);
        } catch (IOException e) {
            plugin.getLogger().warning("Web-Dashboard: Port " + cfg().getInt("port", 8166) + " nicht frei – " + e.getMessage());
            return;
        }
        server.setExecutor(Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "BungeeSystem-Web");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/", this::handle);
        server.start();
        plugin.getLogger().info("Web-Dashboard: " + url());
    }

    public void stop() {
        remoteRunning = false;
        if (server != null) server.stop(0);
    }

    // ---------------------------------------------------------------- Externes Dashboard (z. B. Render)

    private volatile boolean remoteRunning;
    private final java.util.List<String> pendingResults = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile boolean remoteWarned;

    /**
     * Meldet sich regelmäßig beim externen Dashboard (dashboard-ct), schickt die Übersicht und holt Aktionen ab.
     * Nur ausgehende HTTPS-Verbindungen – kein offener Port nötig.
     */
    private void startRemote() {
        String base = cfg().getString("remote.url", "").replaceAll("/+$", "");
        String key = cfg().getString("remote.key", "");
        if (!base.startsWith("https://") && !base.startsWith("http://") || key.isBlank()) {
            plugin.getLogger().warning("Web-Dashboard (extern): webpanel.remote.url und webpanel.remote.key in der config.yml eintragen.");
            return;
        }
        remoteRunning = true;
        WebEvents.enabled = true;
        java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(10)).build();
        int interval = Math.max(2, cfg().getInt("remote.interval-seconds", 4));
        Thread t = new Thread(() -> {
            long sleep = interval * 1000L;
            while (remoteRunning) {
                try {
                    StringBuilder body = new StringBuilder("{\"snapshot\":").append(overview()).append(",\"results\":[");
                    List<String> res = new ArrayList<>(pendingResults);
                    pendingResults.removeAll(res);
                    body.append(String.join(",", res)).append("],\"links\":[");
                    if (plugin.discordLink() != null) {
                        int li = 0;
                        for (var l : plugin.discordLink().pending()) {
                            if (li++ > 0) body.append(',');
                            body.append("{\"code\":").append(q(l.code())).append(",\"name\":").append(q(l.name())).append('}');
                        }
                    }
                    List<String> events = WebEvents.drain();
                    body.append("],\"events\":[").append(String.join(",", events)).append("]}");
                    var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/proxy/sync"))
                            .timeout(java.time.Duration.ofSeconds(20))
                            .header("Content-Type", "application/json").header("X-Proxy-Key", key)
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
                    var resp = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    if (resp.statusCode() == 401) {
                        if (!remoteWarned) plugin.getLogger().warning("Web-Dashboard (extern): Schlüssel falsch – webpanel.remote.key muss dem PROXY_KEY bei Render entsprechen.");
                        remoteWarned = true;
                        pendingResults.addAll(0, res);
                        WebEvents.requeue(events);
                        Thread.sleep(30_000L);
                        continue;
                    }
                    if (resp.statusCode() != 200) {
                        pendingResults.addAll(0, res);
                        WebEvents.requeue(events);
                        Thread.sleep(10_000L);
                        continue;
                    }
                    if (remoteWarned || sleep > interval * 1000L) plugin.getLogger().info("Web-Dashboard (extern): verbunden mit " + base);
                    remoteWarned = false;
                    var json = com.google.gson.JsonParser.parseString(resp.body()).getAsJsonObject();
                    boolean any = false;
                    for (var el : json.getAsJsonArray("actions")) {
                        var a = el.getAsJsonObject();
                        Map<String, String> form = new java.util.HashMap<>();
                        form.put("action", str(a, "action"));
                        form.put("player", str(a, "player"));
                        form.put("args", str(a, "args"));
                        form.put("id", str(a, "id_ref"));
                        form.put("text", str(a, "text"));
                        String account = str(a, "account");
                        if (account.isBlank() || account.length() > 16) account = "Web";
                        String result = action(account, form);
                        cachedAt = 0;
                        // {"ok":..,"output":[..]} → mit ID für das Dashboard
                        pendingResults.add("{\"id\":" + q(str(a, "id")) + "," + result.substring(1));
                        any = true;
                    }
                    // nach Aktionen sofort zurückmelden, sonst normaler Takt
                    sleep = interval * 1000L;
                    if (!any) Thread.sleep(sleep);
                } catch (InterruptedException e) {
                    return;
                } catch (Exception e) {
                    if (!remoteWarned) plugin.getLogger().warning("Web-Dashboard (extern) nicht erreichbar: " + e.getMessage() + " – versuche es weiter.");
                    remoteWarned = true;
                    sleep = Math.min(60_000L, sleep * 2);
                    try {
                        Thread.sleep(sleep);
                    } catch (InterruptedException ie) {
                        return;
                    }
                }
            }
        }, "BungeeSystem-Dashboard");
        t.setDaemon(true);
        t.start();
        plugin.getLogger().info("Web-Dashboard (extern): melde mich alle " + interval + " s bei " + base);
    }

    private static String str(com.google.gson.JsonObject o, String k) {
        var e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private void sample() {
        synchronized (history) {
            history.addLast(new int[]{(int) (System.currentTimeMillis() / 60_000L), ProxyServer.getInstance().getOnlineCount()});
            while (history.size() > 24 * 60) history.pollFirst();
        }
    }

    // ---------------------------------------------------------------- HTTP

    private void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            String ip = ex.getRemoteAddress().getAddress().getHostAddress();
            long[] r = rate.computeIfAbsent(ip, k -> new long[]{System.currentTimeMillis(), 0});
            synchronized (r) {
                if (System.currentTimeMillis() - r[0] > 60_000L) {
                    r[0] = System.currentTimeMillis();
                    r[1] = 0;
                }
                if (++r[1] > 120) {
                    send(ex, 429, "text/plain", "Zu viele Anfragen");
                    return;
                }
            }
            if (path.equals("/") || path.equals("/index.html")) {
                try (InputStream in = plugin.getResourceAsStream("web/index.html")) {
                    send(ex, 200, "text/html; charset=utf-8", new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
                return;
            }
            if (path.equals("/api/overview")) {
                String account = account(ex);
                if (account == null) {
                    send(ex, 401, "application/json", "{\"error\":\"Token ungültig\"}");
                    return;
                }
                String json = overview();
                send(ex, 200, "application/json; charset=utf-8", "{\"me\":" + q(account) + "," + json.substring(1));
                return;
            }
            if (path.equals("/api/action")) {
                String account = account(ex);
                if (account == null) {
                    send(ex, 401, "application/json", "{\"error\":\"Token ungültig\"}");
                    return;
                }
                if (!"POST".equals(ex.getRequestMethod())) {
                    send(ex, 405, "text/plain", "POST erwartet");
                    return;
                }
                if (!cfg().getBoolean("actions", true)) {
                    send(ex, 403, "application/json", "{\"ok\":false,\"output\":[\"Aktionen sind in der config.yml deaktiviert (webpanel.actions)\"]}");
                    return;
                }
                byte[] body = ex.getRequestBody().readNBytes(8192);
                Map<String, String> form = new java.util.HashMap<>();
                for (String part : new String(body, StandardCharsets.UTF_8).split("&")) {
                    int eq = part.indexOf('=');
                    if (eq > 0) form.put(URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8), URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
                }
                send(ex, 200, "application/json; charset=utf-8", action(account, form));
                cachedAt = 0; // Übersicht sofort neu laden
                return;
            }
            send(ex, 404, "text/plain", "Nicht gefunden");
        } catch (Exception e) {
            send(ex, 500, "text/plain", "Fehler");
        }
    }

    /** Konto zum Token: Haupt-Token = "Admin", sonst webpanel.accounts (Name: Token). null = kein Zugriff. */
    private String account(HttpExchange ex) {
        String given = given(ex);
        if (given == null || given.isBlank()) return null;
        byte[] g = given.getBytes(StandardCharsets.UTF_8);
        if (MessageDigest.isEqual(g, token().getBytes(StandardCharsets.UTF_8))) return cfg().getString("admin-name", "Admin");
        Configuration acc = cfg().getSection("accounts");
        for (String name : acc.getKeys()) {
            String t = acc.getString(name, "");
            if (t.length() >= 16 && MessageDigest.isEqual(g, t.getBytes(StandardCharsets.UTF_8))) return name;
        }
        return null;
    }

    private String given(HttpExchange ex) {
        String given = ex.getRequestHeaders().getFirst("X-Token");
        if (given == null) {
            String q = ex.getRequestURI().getRawQuery();
            if (q != null) for (String part : q.split("&")) {
                if (part.startsWith("token=")) given = URLDecoder.decode(part.substring(6), StandardCharsets.UTF_8);
            }
        }
        return given;
    }

    // ---------------------------------------------------------------- Aktionen

    private static final java.util.Set<String> COMMANDS = java.util.Set.of("ban", "mute", "unban", "unmute", "kick", "warn");

    private String action(String account, Map<String, String> f) {
        String type = f.getOrDefault("action", "");
        String player = f.getOrDefault("player", "").trim();
        if (!player.isEmpty() && !player.matches("[.*]?[A-Za-z0-9_]{1,16}")) return result(false, List.of("Ungültiger Spielername"));
        plugin.getLogger().info("Web-Dashboard: " + account + " → " + type + " " + player + " " + f.getOrDefault("args", "") + f.getOrDefault("id", ""));
        try {
            if (COMMANDS.contains(type)) {
                if (player.isEmpty()) return result(false, List.of("Kein Spieler angegeben"));
                String args = f.getOrDefault("args", "").replace("\n", " ").trim();
                WebSender sender = new WebSender(account);
                String line = type.equals("warn") ? plugin.commandName("warn") + " add " + player + " " + (args.isEmpty() ? "Verwarnung" : args)
                        : plugin.commandName(type) + " " + player + (args.isEmpty() ? "" : " " + args);
                ProxyServer.getInstance().getPluginManager().dispatchCommand(sender, line);
                // Antworten kommen teils asynchron (Datenbank) – kurz warten
                for (int i = 0; i < 20 && sender.output.isEmpty(); i++) Thread.sleep(100);
                Thread.sleep(300);
                return result(true, sender.output.isEmpty() ? List.of("Ausgeführt: /" + line) : sender.output);
            }
            int id = type.startsWith("link") || type.equals("unlink") || type.endsWith("-send") || type.endsWith("-add") || type.endsWith("-info") || type.endsWith("-report") || type.equals("top") || type.equals("maintenance") || type.equals("onlinetime-all") ? 0 : Integer.parseInt(f.getOrDefault("id", "0"));
            switch (type) {
                case "ticket-reply" -> {
                    String text = f.getOrDefault("text", "").trim();
                    if (text.isEmpty() || plugin.tickets() == null) return result(false, List.of("Kein Text / Ticket-Modul aus"));
                    plugin.tickets().webReply(id, account, text.length() > 1000 ? text.substring(0, 1000) : text);
                    return result(true, List.of("Antwort zu Ticket #" + id + " gespeichert"));
                }
                case "ticket-close" -> {
                    if (plugin.tickets() == null) return result(false, List.of("Ticket-Modul aus"));
                    plugin.tickets().webClose(id, account);
                    return result(true, List.of("Ticket #" + id + " geschlossen"));
                }
                case "link-confirm", "link-info", "unlink" -> {
                    var dl = plugin.discordLink();
                    if (dl == null) return result(false, List.of("Modul discordlink ist aus"));
                    String discordId = f.getOrDefault("text", "");
                    try {
                        if (type.equals("unlink")) {
                            dl.unlink(discordId);
                            return result(true, List.of("ok"));
                        }
                        return result(true, type.equals("link-confirm") ? dl.confirm(f.getOrDefault("id", ""), discordId) : dl.info(discordId));
                    } catch (IllegalStateException e) {
                        return result(false, List.of(e.getMessage()));
                    }
                }
                case "chat-send" -> {
                    // Nachricht aus Discord ins Netzwerk: args = global | teamchat | adminchat
                    String text = f.getOrDefault("text", "").replace("\n", " ").replace('§', ' ').trim();
                    if (text.isEmpty()) return result(false, List.of("Kein Text"));
                    if (text.length() > 256) text = text.substring(0, 256);
                    String where = f.getOrDefault("args", "global");
                    String name = account.replaceAll("[§&]", "");
                    if (where.equals("teamchat") || where.equals("adminchat")) {
                        String perm = where.equals("adminchat") ? "bungeesystem.adminchat" : "bungeesystem.teamchat";
                        String line = plugin.messages().raw(where + ".format", "player", "&9" + name, "message", text, "server", "Discord");
                        for (ProxiedPlayer p : ProxyServer.getInstance().getPlayers()) if (p.hasPermission(perm)) de.crafterteam.bungeesystem.core.Messages.sendRaw(p, line);
                    } else {
                        String fmt = cfg().getString("discord-chat-format", "&9&lDISCORD &8• &7{name}&8: &f{message}");
                        String line = fmt.replace("{name}", name).replace("{message}", text);
                        for (ProxiedPlayer p : ProxyServer.getInstance().getPlayers()) de.crafterteam.bungeesystem.core.Messages.sendRaw(p, line);
                    }
                    return result(true, List.of("gesendet"));
                }
                case "coins-add" -> {
                    if (player.isEmpty()) return result(false, List.of("Kein Spieler angegeben"));
                    long amount = Long.parseLong(f.getOrDefault("args", "0").trim());
                    if (amount <= 0 || amount > 1_000_000) return result(false, List.of("Ungültige Menge"));
                    WebSender sender = new WebSender(account);
                    ProxyServer.getInstance().getPluginManager().dispatchCommand(sender, plugin.commandName("coins") + " add " + player + " " + amount);
                    for (int i = 0; i < 30 && sender.output.isEmpty(); i++) Thread.sleep(100);
                    return result(true, sender.output.isEmpty() ? List.of(amount + " Coins an " + player) : sender.output);
                }
                case "rank-add" -> {
                    // args = "<gruppe> [dauer]" – über LuckPerms (lpb) als Konsole
                    if (player.isEmpty()) return result(false, List.of("Kein Spieler angegeben"));
                    if (ProxyServer.getInstance().getPluginManager().getPlugin("LuckPerms") == null) return result(false, List.of("LuckPerms fehlt auf dem Proxy"));
                    String[] a = f.getOrDefault("args", "").trim().split("\\s+");
                    String group = a[0].toLowerCase(java.util.Locale.ROOT);
                    if (!group.matches("[a-z0-9_-]{1,32}") || group.equals("default")) return result(false, List.of("Ungültige Gruppe"));
                    boolean known = de.crafterteam.bungeesystem.util.Ranks.all(plugin).stream().anyMatch(r -> r.name().equalsIgnoreCase(group));
                    if (!known) return result(false, List.of("Gruppe " + group + " gibt es nicht"));
                    String dur = a.length > 1 && a[1].matches("[0-9]+[smhdwy]|[0-9]+mo") ? a[1] : null;
                    String line = "lpb user " + player + " parent " + (dur == null ? "add " + group : "addtemp " + group + " " + dur);
                    ProxyServer.getInstance().getPluginManager().dispatchCommand(ProxyServer.getInstance().getConsole(), line);
                    return result(true, List.of(player + " → " + group + (dur == null ? "" : " (" + dur + ")")));
                }
                case "player-info" -> {
                    // Profil für /stats im Discord: key=value-Zeilen
                    if (player.isEmpty()) return result(false, List.of("Kein Spieler angegeben"));
                    String who = player;
                    List<String> out = plugin.db().submit(con -> {
                        List<String> lines = new ArrayList<>();
                        String uuid;
                        try (PreparedStatement ps = con.prepareStatement("select uuid, name, onlinetime, first_join, last_join, language from bs_players where name = ? order by last_join desc limit 1")) {
                            ps.setString(1, who);
                            try (ResultSet rs = ps.executeQuery()) {
                                if (!rs.next()) return lines;
                                uuid = rs.getString(1);
                                lines.add("uuid=" + uuid);
                                lines.add("name=" + rs.getString(2));
                                lines.add("onlinetime=" + rs.getLong(3));
                                lines.add("firstJoin=" + rs.getLong(4));
                                lines.add("lastJoin=" + rs.getLong(5));
                                lines.add("language=" + rs.getString(6));
                            }
                        }
                        ProxiedPlayer online = ProxyServer.getInstance().getPlayer(java.util.UUID.fromString(uuid));
                        if (online != null && online.getServer() != null) lines.add("server=" + online.getServer().getInfo().getName());
                        try (PreparedStatement ps = con.prepareStatement("select coins, xp, extra from ls_players where uuid = ?")) {
                            ps.setString(1, uuid);
                            try (ResultSet rs = ps.executeQuery()) {
                                if (rs.next()) {
                                    lines.add("coins=" + rs.getLong(1));
                                    lines.add("xp=" + rs.getLong(2));
                                    String extra = rs.getString(3);
                                    lines.add("achievements=" + (extra == null ? 0 : extra.split("ach\\.", -1).length - 1));
                                }
                            }
                        } catch (Exception ignored) { }
                        try (PreparedStatement ps = con.prepareStatement("select game, wins, kills, deaths, games, elo from ls_game_stats where uuid = ?")) {
                            ps.setString(1, uuid);
                            try (ResultSet rs = ps.executeQuery()) {
                                while (rs.next()) lines.add("game." + rs.getString(1) + "=" + rs.getInt(2) + "," + rs.getInt(3) + "," + rs.getInt(4) + "," + rs.getInt(5) + "," + rs.getInt(6));
                            }
                        } catch (Exception ignored) { }
                        try (PreparedStatement ps = con.prepareStatement("select c.name, c.tag from ls_clan_members m join ls_clans c on c.id = m.clan_id where m.uuid = ?")) {
                            ps.setString(1, uuid);
                            try (ResultSet rs = ps.executeQuery()) {
                                if (rs.next()) { lines.add("clan=" + rs.getString(1)); lines.add("clanTag=" + rs.getString(2)); }
                            }
                        } catch (Exception ignored) { }
                        return lines;
                    }).get(5, TimeUnit.SECONDS);
                    return result(!out.isEmpty(), out.isEmpty() ? List.of("Spieler nicht gefunden") : out);
                }
                case "top" -> {
                    // Bestenlisten: args = onlinetime | coins | level | elo | wins  →  name=wert
                    String kind = f.getOrDefault("args", "onlinetime");
                    String sql = switch (kind) {
                        case "coins" -> "select name, coins from ls_players order by coins desc limit 10";
                        case "level" -> "select name, xp from ls_players order by xp desc limit 10";
                        case "elo" -> "select name, elo from ls_game_stats where game = 'duels' and elo > 0 order by elo desc limit 10";
                        case "wins" -> "select max(name), sum(wins) w from ls_game_stats group by uuid order by w desc limit 10";
                        default -> "select name, onlinetime from bs_players order by onlinetime desc limit 10";
                    };
                    List<String> out = plugin.db().submit(con -> {
                        List<String> lines = new ArrayList<>();
                        try (PreparedStatement ps = con.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) lines.add(rs.getString(1) + "=" + rs.getLong(2));
                        } catch (Exception ignored) { }
                        return lines;
                    }).get(5, TimeUnit.SECONDS);
                    return result(true, out);
                }
                case "maintenance" -> {
                    // Wartung an/aus vom Discord-Bot: args = on | off
                    boolean on = f.getOrDefault("args", "").trim().equalsIgnoreCase("on");
                    if (plugin.network() == null || !plugin.network().setMaintenance(on)) return result(false, List.of("Modul maintenance ist aus"));
                    return result(true, List.of(on ? "Wartung an" : "Wartung aus"));
                }
                case "onlinetime-all" -> {
                    // Saison-Wertung im Discord: Onlinezeit (ms) aller Spieler, die seit args (ms) online waren → name=wert
                    long since = Long.parseLong(f.getOrDefault("args", "0").trim());
                    List<String> out = plugin.db().submit(con -> {
                        List<String> lines = new ArrayList<>();
                        try (PreparedStatement ps = con.prepareStatement("select name, onlinetime from bs_players where last_join >= ? order by onlinetime desc limit 5000")) {
                            ps.setLong(1, since);
                            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) lines.add(rs.getString(1) + "=" + rs.getLong(2)); }
                        } catch (Exception ignored) { }
                        return lines;
                    }).get(10, TimeUnit.SECONDS);
                    return result(true, out);
                }
                case "month-report" -> {
                    // Monatsbericht: args = "von bis" (Millisekunden) → key=value
                    String[] a = f.getOrDefault("args", "").trim().split("\\s+");
                    if (a.length < 2) return result(false, List.of("args: von bis"));
                    long from = Long.parseLong(a[0]), to = Long.parseLong(a[1]);
                    List<String> out = plugin.db().submit(con -> {
                        List<String> lines = new ArrayList<>();
                        String[][] q = {
                            {"newPlayers", "select count(*) from bs_players where first_join >= ? and first_join < ?"},
                            {"activePlayers", "select count(*) from bs_players where last_join >= ? and last_join < ?"},
                            {"bans", "select count(*) from bs_bans where banned_at >= ? and banned_at < ?"},
                            {"mutes", "select count(*) from bs_mutes where muted_at >= ? and muted_at < ?"},
                            {"kicks", "select count(*) from bs_kicks where kicked_at >= ? and kicked_at < ?"},
                            {"warns", "select count(*) from bs_warns where created >= ? and created < ?"},
                            {"reports", "select count(*) from bs_reports where created >= ? and created < ?"},
                            {"tickets", "select count(*) from bs_tickets where created >= ? and created < ?"},
                            {"storeSales", "select count(*) from bs_store_log where created >= ? and created < ?"}};
                        for (String[] e : q) {
                            try (PreparedStatement ps = con.prepareStatement(e[1])) {
                                ps.setLong(1, from);
                                ps.setLong(2, to);
                                try (ResultSet rs = ps.executeQuery()) { if (rs.next()) lines.add(e[0] + "=" + rs.getLong(1)); }
                            } catch (Exception ignored) { }
                        }
                        return lines;
                    }).get(10, TimeUnit.SECONDS);
                    return result(true, out);
                }
                case "ban-info" -> {
                    // aktiver Ban eines Spielers (für Entbannungsanträge): BAN|grund|bis|von|seit oder leer
                    if (player.isEmpty()) return result(false, List.of("Kein Spieler angegeben"));
                    String name = player;
                    String row = plugin.db().submit(con -> {
                        try (PreparedStatement ps = con.prepareStatement("select reason, until_time, staff_name, banned_at, player_name from bs_bans "
                                + "where player_name = ? and active = 1 and (until_time < 0 or until_time > ?) order by id desc limit 1")) {
                            ps.setString(1, name);
                            ps.setLong(2, System.currentTimeMillis());
                            try (ResultSet rs = ps.executeQuery()) {
                                return rs.next() ? rs.getString(1) + "\u0001" + rs.getLong(2) + "\u0001" + rs.getString(3) + "\u0001" + rs.getLong(4) + "\u0001" + rs.getString(5) : "";
                            }
                        }
                    }).get(5, TimeUnit.SECONDS);
                    return result(true, row.isEmpty() ? List.of() : List.of(row.split("\u0001")));
                }
                case "report-close" -> {
                    int n = plugin.db().submit(con -> de.crafterteam.bungeesystem.core.Database.exec(con,
                            "update bs_reports set status = 'CLOSED', handler = ?, handled_at = ? where id = ? and status <> 'CLOSED'",
                            account, System.currentTimeMillis(), id)).get(5, TimeUnit.SECONDS);
                    return result(n > 0, List.of(n > 0 ? "Report #" + id + " geschlossen" : "Report nicht gefunden"));
                }
                default -> {
                    return result(false, List.of("Unbekannte Aktion"));
                }
            }
        } catch (Exception e) {
            return result(false, List.of("Fehler: " + e.getMessage()));
        }
    }

    private static String result(boolean ok, List<String> out) {
        StringBuilder sb = new StringBuilder("{\"ok\":").append(ok).append(",\"output\":[");
        for (int i = 0; i < out.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(q(out.get(i)));
        }
        return sb.append("]}").toString();
    }

    private static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(b);
        }
    }

    // ---------------------------------------------------------------- Daten

    /** JSON für das Dashboard – max. alle 5 s neu gebaut (Performance bei mehreren offenen Tabs). */
    private String overview() throws Exception {
        if (System.currentTimeMillis() - cachedAt < 5000L) return cachedJson;
        ProxyServer proxy = ProxyServer.getInstance();
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"online\":").append(proxy.getOnlineCount()).append(',');
        sb.append("\"max\":").append(proxy.getConfig().getPlayerLimit()).append(',');
        sb.append("\"maintenance\":").append(plugin.network() != null && plugin.network().maintenance()).append(',');
        // Server
        List<ServerInfo> servers = new ArrayList<>(proxy.getServers().values());
        servers.sort(Comparator.comparing(ServerInfo::getName));
        sb.append("\"servers\":[");
        for (int i = 0; i < servers.size(); i++) {
            ServerInfo s = servers.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"name\":").append(q(s.getName())).append(",\"players\":").append(s.getPlayers().size());
            // echter Ping (auch ohne Spieler); Spieler auf dem Server = sicher online
            Boolean alive = de.crafterteam.bungeesystem.util.ServerPinger.up(s.getName());
            if (alive != null || !s.getPlayers().isEmpty()) sb.append(",\"up\":").append(!s.getPlayers().isEmpty() || Boolean.TRUE.equals(alive));
            var st = plugin.bridge() == null ? null : plugin.bridge().stats(s.getName());
            if (st != null) sb.append(",\"tps\":").append(Math.round(st.tps() * 10) / 10.0).append(",\"mspt\":").append(Math.round(st.mspt() * 10) / 10.0)
                    .append(",\"ram\":").append(st.usedMb()).append(",\"ramMax\":").append(st.maxMb())
                    .append(",\"chunks\":").append(st.chunks()).append(",\"entities\":").append(st.entities());
            sb.append('}');
        }
        sb.append("],\"reasons\":[");
        if (plugin.punish() != null) {
            int ri = 0;
            for (var reason : plugin.punish().allReasons()) {
                if (ri++ > 0) sb.append(',');
                sb.append("{\"id\":").append(q(reason.id())).append(",\"name\":").append(q(de.crafterteam.bungeesystem.punish.PunishManager.strip(reason.name())))
                        .append(",\"type\":").append(q(reason.type().name())).append(",\"duration\":").append(q(reason.durationText())).append('}');
            }
        }
        sb.append("],\"ranks\":[");
        int rk = 0;
        for (var r : de.crafterteam.bungeesystem.util.Ranks.all(plugin)) {
            if (rk++ > 0) sb.append(',');
            sb.append("{\"name\":").append(q(r.name())).append(",\"display\":").append(q(r.display()))
                    .append(",\"weight\":").append(r.weight()).append(",\"colors\":[");
            for (int c = 0; c < r.colors().size(); c++) sb.append(c > 0 ? "," : "").append(q(r.colors().get(c)));
            sb.append("]}");
        }
        sb.append("],\"players\":[");
        int i = 0;
        for (ProxiedPlayer p : proxy.getPlayers()) {
            if (i++ > 0) sb.append(',');
            var session = plugin.players().session(p.getUniqueId());
            sb.append("{\"name\":").append(q(p.getName())).append(",\"server\":").append(q(p.getServer() == null ? "-" : p.getServer().getInfo().getName()))
                    .append(",\"ping\":").append(p.getPing()).append(",\"bedrock\":").append(de.crafterteam.bungeesystem.util.Bedrock.is(p.getUniqueId())).append(",\"online\":").append(session == null ? 0 : session.onlineTime() / 60_000L).append('}');
        }
        sb.append("],\"history\":[");
        synchronized (history) {
            int j = 0;
            for (int[] h : history) {
                if (j++ > 0) sb.append(',');
                sb.append('[').append((long) h[0] * 60_000L).append(',').append(h[1]).append(']');
            }
        }
        sb.append("],");
        String rest = plugin.db().submit(con -> {
            StringBuilder d = new StringBuilder();
            d.append("\"bans\":").append(rows(con, "select player_name, staff_name, reason, banned_at, until_time, active from bs_bans order by id desc limit 15",
                    new String[]{"name", "staff", "reason", "created", "until", "active"}));
            d.append(",\"mutes\":").append(rows(con, "select player_name, staff_name, reason, muted_at, until_time, active from bs_mutes order by id desc limit 15",
                    new String[]{"name", "staff", "reason", "created", "until", "active"}));
            // Clans mit verknüpften Mitgliedern (Discord-Bot: Clan-Rollen & -Kanäle) und Sprache verknüpfter Spieler
            d.append(",\"clanLinks\":").append(safeRows(con, "select c.id, c.name, c.tag, p.discord_id from ls_clans c join ls_clan_members m on m.clan_id = c.id "
                    + "join bs_players p on p.uuid = m.uuid where p.discord_id <> '' limit 3000", new String[]{"clan", "name", "tag", "discord"}));
            d.append(",\"discordLangs\":").append(safeRows(con, "select discord_id, language, client_language from bs_players where discord_id <> '' "
                    + "and (language <> '' or client_language <> '') limit 3000", new String[]{"discord", "language", "client"}));
            // Freunde verknüpfter Spieler (Discord-Bot: Freunde-Alarm)
            d.append(",\"friendLinks\":").append(safeRows(con, "select p.discord_id, o.name from ls_friends f join bs_players p on p.uuid = f.uuid "
                    + "join bs_players o on o.uuid = f.friend where p.discord_id <> '' limit 5000", new String[]{"discord", "friend"}));
            // aktive Strafen von Spielern mit verknüpftem Discord (für den Bot: Timeout auf Discord)
            String alive = " and (x.until_time < 0 or x.until_time > " + System.currentTimeMillis() + ")";
            d.append(",\"discordPunish\":").append(rows(con, "select p.discord_id, 'BAN', x.player_name, x.reason, x.until_time from bs_bans x "
                    + "join bs_players p on p.uuid = x.uuid where x.active = 1 and p.discord_id <> ''" + alive
                    + " union all select p.discord_id, 'MUTE', x.player_name, x.reason, x.until_time from bs_mutes x "
                    + "join bs_players p on p.uuid = x.uuid where x.active = 1 and p.discord_id <> ''" + alive + " limit 500",
                    new String[]{"discord", "type", "name", "reason", "until"}));
            d.append(",\"reports\":").append(rows(con, "select id, target_name, reporter_name, reason, server, created, status, handler from bs_reports "
                    + "where status <> 'CLOSED' order by id desc limit 30", new String[]{"id", "target", "reporter", "reason", "server", "created", "status", "handler"}));
            d.append(",\"tickets\":").append(rows(con, "select id, player_name, subject, status, assignee, updated from bs_tickets where status <> 'CLOSED' "
                    + "order by updated desc limit 30", new String[]{"id", "name", "subject", "status", "assignee", "updated"}));
            d.append(",\"totals\":").append(rows(con, "select (select count(*) from bs_players), (select count(*) from bs_bans where active = 1), "
                    + "(select count(*) from bs_mutes where active = 1), (select count(*) from bs_reports where status = 'OPEN'), "
                    + "(select count(*) from bs_tickets where status = 'OPEN')", new String[]{"players", "bans", "mutes", "reports", "tickets"}));
            return d.toString();
        }).get(5, TimeUnit.SECONDS);
        sb.append(rest).append('}');
        cachedJson = sb.toString();
        cachedAt = System.currentTimeMillis();
        return cachedJson;
    }

    /** wie rows(), aber leere Liste, wenn Tabellen (z. B. vom LobbySystem) fehlen */
    private static String safeRows(java.sql.Connection con, String sql, String[] names) {
        try {
            return rows(con, sql, names);
        } catch (Exception e) {
            return "[]";
        }
    }

    private static String rows(java.sql.Connection con, String sql, String[] names) throws java.sql.SQLException {
        StringBuilder sb = new StringBuilder("[");
        try (PreparedStatement ps = con.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            int n = 0;
            while (rs.next()) {
                if (n++ > 0) sb.append(',');
                sb.append('{');
                for (int c = 0; c < names.length; c++) {
                    if (c > 0) sb.append(',');
                    Object v = rs.getObject(c + 1);
                    sb.append(q(names[c])).append(':').append(v instanceof Number num ? num.toString() : v instanceof Boolean b ? b.toString() : v == null ? "null" : q(v.toString()));
                }
                sb.append('}');
            }
        }
        return sb.append(']').toString();
    }

    static String q(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '<' -> sb.append("\\u003c");
                case '>' -> sb.append("\\u003e");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }
}
