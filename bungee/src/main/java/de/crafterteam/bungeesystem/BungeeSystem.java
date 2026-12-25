package de.crafterteam.bungeesystem;

import de.crafterteam.bungeesystem.bridge.Bridge;
import de.crafterteam.bungeesystem.bridge.Guis;
import de.crafterteam.bungeesystem.chat.ChatModule;
import de.crafterteam.bungeesystem.command.Cmd;
import de.crafterteam.bungeesystem.core.ConnectionListener;
import de.crafterteam.bungeesystem.core.Database;
import de.crafterteam.bungeesystem.core.Messages;
import de.crafterteam.bungeesystem.core.PlayerManager;
import de.crafterteam.bungeesystem.core.YamlFile;
import de.crafterteam.bungeesystem.core.Settings;
import de.crafterteam.bungeesystem.community.CommunityTools;
import de.crafterteam.bungeesystem.community.PollModule;
import de.crafterteam.bungeesystem.external.DiscordModule;
import de.crafterteam.bungeesystem.external.TeamSpeakModule;
import de.crafterteam.bungeesystem.network.NetworkModule;
import de.crafterteam.bungeesystem.team.SupportModule;
import de.crafterteam.bungeesystem.team.TeamTools;
import de.crafterteam.bungeesystem.team.WarnModule;
import de.crafterteam.bungeesystem.notify.NotifyManager;
import de.crafterteam.bungeesystem.onlinetime.OnlineTimeCommands;
import de.crafterteam.bungeesystem.punish.PunishCommands;
import de.crafterteam.bungeesystem.punish.PunishManager;
import de.crafterteam.bungeesystem.report.ReportManager;
import de.crafterteam.bungeesystem.social.ClanManager;
import de.crafterteam.bungeesystem.social.FriendManager;
import de.crafterteam.bungeesystem.social.PartyManager;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.config.Configuration;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.logging.Level;

/**
 * BungeeSystem – Ban/Mute/Report, Freunde/Party/Clan, Onlinezeit, Chat & CMDBlock für BungeeCord.
 * Arbeitet mit derselben MySQL-Datenbank wie LobbySystem & MissileWars.
 */
public final class BungeeSystem extends Plugin {

    /** Standard-Befehlsnamen (überschreibbar in config.yml → commands). */
    private static final Map<String, List<String>> DEFAULT_COMMANDS = new HashMap<>();

    static {
        DEFAULT_COMMANDS.put("ban", List.of("ban", "tempban", "tban"));
        DEFAULT_COMMANDS.put("skyblock", List.of("skyblock", "sb"));
        DEFAULT_COMMANDS.put("citybuild", List.of("citybuild", "cb"));
        DEFAULT_COMMANDS.put("worldevolution", List.of("worldevolution", "wev"));
        DEFAULT_COMMANDS.put("mute", List.of("mute", "tempmute"));
        DEFAULT_COMMANDS.put("unban", List.of("unban", "pardon"));
        DEFAULT_COMMANDS.put("unmute", List.of("unmute"));
        DEFAULT_COMMANDS.put("kick", List.of("kick"));
        DEFAULT_COMMANDS.put("check", List.of("check", "baninfo"));
        DEFAULT_COMMANDS.put("history", List.of("history", "strafen"));
        DEFAULT_COMMANDS.put("punish", List.of("punish", "bansystem", "bs"));
        DEFAULT_COMMANDS.put("banreasons", List.of("banreasons", "gründe"));
        DEFAULT_COMMANDS.put("report", List.of("report", "melden"));
        DEFAULT_COMMANDS.put("reports", List.of("reports"));
        DEFAULT_COMMANDS.put("notify", List.of("notify"));
        DEFAULT_COMMANDS.put("friend", List.of("friend", "f", "freunde", "friends"));
        DEFAULT_COMMANDS.put("msg", List.of("msg", "tell", "w", "whisper"));
        DEFAULT_COMMANDS.put("reply", List.of("r", "reply"));
        DEFAULT_COMMANDS.put("party", List.of("party", "p"));
        DEFAULT_COMMANDS.put("partychat", List.of("pc", "partychat"));
        DEFAULT_COMMANDS.put("clan", List.of("clan", "clans"));
        DEFAULT_COMMANDS.put("clanchat", List.of("cc", "clanchat"));
        DEFAULT_COMMANDS.put("onlinetime", List.of("onlinetime", "onlinezeit", "ot", "playtime"));
        DEFAULT_COMMANDS.put("globalmute", List.of("globalmute", "gmute"));
        DEFAULT_COMMANDS.put("chatclear", List.of("chatclear", "cc-all", "clearchat"));
        DEFAULT_COMMANDS.put("chat", List.of("chat", "togglechat"));
        DEFAULT_COMMANDS.put("teamchat", List.of("teamchat", "tc"));
        DEFAULT_COMMANDS.put("adminchat", List.of("adminchat", "ac"));
        DEFAULT_COMMANDS.put("teamonline", List.of("teamonline", "teaminfo"));
        DEFAULT_COMMANDS.put("jointo", List.of("jointo", "goto"));
        DEFAULT_COMMANDS.put("whereis", List.of("whereis", "find"));
        DEFAULT_COMMANDS.put("staffstats", List.of("staff", "staffstats"));
        DEFAULT_COMMANDS.put("warn", List.of("warn", "warns"));
        DEFAULT_COMMANDS.put("exemption", List.of("exemption", "ea"));
        DEFAULT_COMMANDS.put("support", List.of("support"));
        DEFAULT_COMMANDS.put("bugreport", List.of("bugreport", "bug"));
        DEFAULT_COMMANDS.put("ticket", List.of("ticket", "tickets"));
        DEFAULT_COMMANDS.put("2fa", List.of("2fa", "login"));
        DEFAULT_COMMANDS.put("discordlink", List.of("link", "verify", "verknuepfen"));
        DEFAULT_COMMANDS.put("store", List.of("store", "shop", "buy"));
        DEFAULT_COMMANDS.put("language", List.of("language", "sprache", "lang"));
        DEFAULT_COMMANDS.put("rejoin", List.of("rejoin", "zurück", "zurueck"));
        DEFAULT_COMMANDS.put("serverstatus", List.of("serverstatus", "servers"));
        DEFAULT_COMMANDS.put("maintenance", List.of("maintenance", "wartung"));
        DEFAULT_COMMANDS.put("motd", List.of("motd"));
        DEFAULT_COMMANDS.put("hub", List.of("hub", "lobby", "l"));
        DEFAULT_COMMANDS.put("broadcast", List.of("broadcast", "bc"));
        DEFAULT_COMMANDS.put("help", List.of("help", "hilfe"));
        DEFAULT_COMMANDS.put("ping", List.of("ping"));
        DEFAULT_COMMANDS.put("online", List.of("online"));
        DEFAULT_COMMANDS.put("whereami", List.of("whereami"));
        DEFAULT_COMMANDS.put("debugreset", List.of("debugreset"));
        DEFAULT_COMMANDS.put("poll", List.of("poll", "umfrage"));
        DEFAULT_COMMANDS.put("joinme", List.of("joinme"));
        DEFAULT_COMMANDS.put("advert", List.of("advert", "geworben"));
        DEFAULT_COMMANDS.put("coins", List.of("coins"));
        DEFAULT_COMMANDS.put("rankinfo", List.of("rankinfo"));
        DEFAULT_COMMANDS.put("tsbot", List.of("tsbot"));
        DEFAULT_COMMANDS.put("tsverify", List.of("tsverify"));
        DEFAULT_COMMANDS.put("admin", List.of("bungeesystem", "bsys"));
    }

    private YamlFile configFile, messagesFile;
    private final java.util.Map<String, YamlFile> translationFiles = new java.util.LinkedHashMap<>();
    private Messages messages;
    private Database db;
    private PlayerManager players;
    private Bridge bridge;
    private Guis guis;
    private NotifyManager notifier;
    private PunishManager punish;
    private ReportManager reports;
    private FriendManager friends;
    private PartyManager parties;
    private ClanManager clans;
    private ChatModule chat;
    private Settings settings;
    private SupportModule support;
    private NetworkModule network;
    private PollModule poll;
    private DiscordModule discord;
    private de.crafterteam.bungeesystem.external.DiscordLinkModule discordLink;
    private TeamSpeakModule teamspeak;
    private de.crafterteam.bungeesystem.team.TicketModule tickets;
    private de.crafterteam.bungeesystem.team.TwoFactorModule twoFactor;
    private de.crafterteam.bungeesystem.web.WebPanel webPanel;
    private final Map<String, String> commandNames = new ConcurrentHashMap<>();
    /** Module, die beim Start geladen wurden bzw. per /bungeesystem modules disable kurz aus sind. */
    private final Set<String> loadedModules = ConcurrentHashMap.newKeySet();
    private final Set<String> pausedModules = ConcurrentHashMap.newKeySet();
    private volatile String currentModule;
    private final Set<String> ownCommands = ConcurrentHashMap.newKeySet();

    @Override
    public void onEnable() {
        configFile = new YamlFile(this, "config.yml");
        messagesFile = new YamlFile(this, "messages.yml");
        for (String code : List.of("en", "it", "zh")) translationFiles.put(code, new YamlFile(this, "messages_" + code + ".yml"));
        // LuckPerms-Vorlage für /bungeesystem lpsetup bereitlegen
        try {
            java.io.File lp = new java.io.File(getDataFolder(), "luckperms-vorlage.txt");
            if (!lp.exists()) {
                getDataFolder().mkdirs();
                try (java.io.InputStream in = getResourceAsStream("luckperms-vorlage.txt")) {
                    if (in != null) java.nio.file.Files.copy(in, lp.toPath());
                }
            }
        } catch (Exception ignored) {
        }
        configFile.load();
        messagesFile.load();
        translationFiles.values().forEach(YamlFile::load);
        messages = new Messages(messagesFile, translationFiles, this);

        db = new Database(this, config().getSection("mysql"));
        try {
            db.createTables();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Keine Verbindung zur MySQL-Datenbank – bitte plugins/BungeeSystem/config.yml prüfen! "
                    + "Das BungeeSystem bleibt deaktiviert.", e);
            return;
        }
        getLogger().info("MySQL verbunden.");
        messages.loadAll();

        players = new PlayerManager(this);
        bridge = new Bridge(this);
        guis = new Guis(this);
        notifier = new NotifyManager(this);
        ProxyServer.getInstance().registerChannel(Bridge.CHANNEL);
        var pm = getProxy().getPluginManager();
        pm.registerListener(this, bridge);
        pm.registerListener(this, new ConnectionListener(this));
        if (pm.getPlugin("NuVotifier") != null) {
            pm.registerListener(this, new de.crafterteam.bungeesystem.external.VoteListener());
            getLogger().info("NuVotifier gefunden – Votes gehen direkt an den Discord-Bot.");
        }

        settings = new Settings(this);
        settings.load();

        punish = new PunishManager(this); // auch ohne Modul für Mute-Prüfungen im Chat (dann leer)
        load("punish", () -> {
            punish.loadReasons();
            punish.reload().join();
            PunishCommands.register(this);
            getLogger().info("Ban-/Mute-Modul: " + punish.allReasons().size() + " Vorlagen.");
        });
        load("report", () -> {
            reports = new ReportManager(this);
            ReportManager.register(this);
        });
        load("notify", () -> command("notify", n -> new NotifyCmd(this, n)));
        load("friends", () -> {
            friends = new FriendManager(this);
            FriendManager.register(this);
        });
        load("party", () -> {
            parties = new PartyManager(this);
            PartyManager.register(this);
        });
        load("clan", () -> {
            clans = new ClanManager(this);
            ClanManager.register(this);
        });
        load("onlinetime", () -> OnlineTimeCommands.register(this));
        if (module("chat") || module("cmdblock")) {
            chat = new ChatModule(this);
            pm.registerListener(this, chat);
            load("chat", () -> ChatModule.register(this));
        }
        // ---- Team-Tools
        load("teamchat", () -> TeamTools.registerTeamChat(this));
        load("adminchat", () -> TeamTools.registerAdminChat(this));
        load("teamonline", () -> TeamTools.registerTeamOnline(this));
        load("jointo", () -> TeamTools.registerJoinTo(this));
        load("whereis", () -> TeamTools.registerWhereIs(this));
        load("staffstats", () -> TeamTools.registerStaffStats(this));
        load("warn", () -> WarnModule.registerWarn(this));
        load("exemption", () -> WarnModule.registerExemption(this));
        load("support", () -> {
            support = new SupportModule(this);
            support.registerSupport();
        });
        load("bugreport", () -> SupportModule.registerBugReport(this));
        load("tickets", () -> {
            tickets = new de.crafterteam.bungeesystem.team.TicketModule(this);
            tickets.register();
        });
        load("twofactor", () -> {
            twoFactor = new de.crafterteam.bungeesystem.team.TwoFactorModule(this);
            getProxy().getPluginManager().registerListener(this, twoFactor);
            twoFactor.register();
        });
        load("store", () -> new de.crafterteam.bungeesystem.community.StoreModule(this).register());
        load("language", () -> messages.registerLanguageCommand(this));
        // ---- Netzwerk
        network = new NetworkModule(this);
        pm.registerListener(this, network);
        load("maintenance", network::registerMaintenance);
        load("motd", network::registerMotd);
        load("hub", network::registerHub);
        load("routing", () -> {
            de.crafterteam.bungeesystem.network.ServerRouting routing = new de.crafterteam.bungeesystem.network.ServerRouting(this);
            pm.registerListener(this, routing);
            routing.start();
        });
        load("worldevolution", () -> new de.crafterteam.bungeesystem.network.WorldEvolutionModule(this).register());
        load("servers", network::registerServers);
        load("broadcast", network::registerBroadcast);
        load("autobroadcast", network::startAutoBroadcast);
        load("help", network::registerHelp);
        load("links", network::registerLinks);
        load("ping", network::registerPing);
        load("online", network::registerOnline);
        load("whereami", network::registerWhereAmI);
        load("debug", network::registerDebug);
        // ---- Community
        load("poll", () -> {
            poll = new PollModule(this);
            poll.register();
        });
        load("joinme", () -> CommunityTools.registerJoinMe(this));
        load("advert", () -> CommunityTools.registerAdvert(this));
        load("coins", () -> CommunityTools.registerCoins(this));
        load("rankinfo", () -> CommunityTools.registerRankInfo(this));
        // ---- Extern
        load("discordlink", () -> {
            discordLink = new de.crafterteam.bungeesystem.external.DiscordLinkModule(this);
            getProxy().getPluginManager().registerListener(this, discordLink);
            discordLink.register();
        });
        load("discord", () -> {
            discord = new DiscordModule(this);
            discord.start();
        });
        load("teamspeak", () -> {
            teamspeak = new TeamSpeakModule(this);
            teamspeak.start();
        });
        load("webpanel", () -> {
            webPanel = new de.crafterteam.bungeesystem.web.WebPanel(this);
            webPanel.start();
        });
        currentModule = null;
        command("admin", n -> new AdminCmd(this, n));
        bridge.allow(ownCommands);

        if (!getProxy().getConfig().isIpForward()) {
            getLogger().severe("ip_forward ist in der BungeeCord-config.yml AUS – die Spielserver sehen dann andere UUIDs als der Proxy. "
                    + "Coins, Freunde, Party & Clans passen so nicht zusammen! Bitte 'ip_forward: true' setzen und auf den Paper-Servern "
                    + "'settings.bungeecord: true' (spigot.yml).");
        }
        startTasks();
        // Reload-sicher: bereits verbundene Spieler übernehmen
        for (ProxiedPlayer p : getProxy().getPlayers()) {
            players.join(p);
            if (clans != null) clans.refresh(p.getUniqueId());
        }
        getLogger().info("BungeeSystem v" + getDescription().getVersion() + " gestartet – Module: " + modules());
    }

    private void startTasks() {
        var s = getProxy().getScheduler();
        s.schedule(this, () -> {
            if (punish != null && loadedModules.contains("punish")) punish.reload();
            settings.load();
        }, 60, 60, TimeUnit.SECONDS);
        s.schedule(this, players::flushAll, 5, 5, TimeUnit.MINUTES);
        if (module("onlinetime")) s.schedule(this, () -> OnlineTimeCommands.push(this), 60, 60, TimeUnit.SECONDS);
        if (parties != null) s.schedule(this, parties::cleanup, 2, 5, TimeUnit.MINUTES);
        if (config().getBoolean("sync-server-status", true)) s.schedule(this, this::syncServers, 5, 10, TimeUnit.SECONDS);
        updater = new de.crafterteam.bungeesystem.core.AutoUpdater(this);
        updater.start();
        // Versions-Übersicht der Lobby (/lobbysystem versionen)
        s.schedule(this, this::reportVersion, 1, 1, TimeUnit.MINUTES);
    }

    private void reportVersion() {
        String version = getDescription().getVersion(), waiting = updater == null ? "" : updater.pending();
        long now = System.currentTimeMillis();
        db.submit(con -> {
            try (var st = con.createStatement()) {
                st.executeUpdate("create table if not exists ls_plugins (server varchar(64) not null, plugin varchar(64) not null, "
                        + "version varchar(32) not null, pending varchar(32) not null default '', updated bigint not null default 0, primary key (server, plugin))");
            }
            if (de.crafterteam.bungeesystem.core.Database.exec(con, "update ls_plugins set version = ?, pending = ?, updated = ? where server = 'Proxy' and plugin = 'BungeeSystem'",
                    version, waiting, now) == 0) {
                de.crafterteam.bungeesystem.core.Database.exec(con, "insert into ls_plugins (server, plugin, version, pending, updated) values ('Proxy', 'BungeeSystem', ?, ?, ?)",
                        version, waiting, now);
            }
            return null;
        });
    }

    private de.crafterteam.bungeesystem.core.AutoUpdater updater;

    /** Spielerzahlen aller Server mit Spielern in ls_servers – so sehen Freunde in der Lobby jeden Server als online. */
    private void syncServers() {
        List<Object[]> rows = new ArrayList<>();
        for (ServerInfo s : getProxy().getServers().values()) {
            if (!s.getPlayers().isEmpty()) rows.add(new Object[]{s.getName(), s.getPlayers().size()});
        }
        // leere Server anpingen – sind sie erreichbar, erscheinen sie im Navigator als "Online" (0 Spieler)
        for (ServerInfo s : getProxy().getServers().values()) {
            if (!s.getPlayers().isEmpty()) continue;
            s.ping((ping, err) -> {
                if (err != null || ping == null) return;
                int max = ping.getPlayers() == null ? 0 : ping.getPlayers().getMax();
                String name = s.getName();
                long t = System.currentTimeMillis();
                db.run(con -> Database.exec(con, "insert into ls_servers (name, online, max_players, updated) values (?, 0, ?, ?) "
                        + "on duplicate key update online = 0, max_players = if(max_players = 0, values(max_players), max_players), updated = values(updated)",
                        name, max, t));
            });
        }
        if (rows.isEmpty()) return;
        long now = System.currentTimeMillis();
        db.run(con -> {
            try (PreparedStatement ps = con.prepareStatement("insert into ls_servers (name, online, max_players, updated) values (?, ?, 0, ?) "
                    + "on duplicate key update online = values(online), updated = values(updated)")) {
                for (Object[] r : rows) {
                    ps.setString(1, (String) r[0]);
                    ps.setInt(2, (Integer) r[1]);
                    ps.setLong(3, now);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    @Override
    public void onDisable() {
        if (webPanel != null) webPanel.stop();
        if (teamspeak != null) teamspeak.stop();
        if (discord != null) discord.stop();
        if (players != null) {
            players.flushAll();
        }
        if (db != null) db.shutdown();
        if (updater != null) updater.apply();
    }

    public void reload() {
        configFile.load();
        messagesFile.load();
        translationFiles.values().forEach(YamlFile::load);
        if (punish != null) punish.loadReasons();
    }

    // ---------------------------------------------------------------- Module

    /** Alle Module in Anzeige-Reihenfolge. */
    public static final List<String> MODULES = List.of("punish", "report", "notify", "friends", "party", "clan", "onlinetime", "chat", "cmdblock",
            "teamchat", "adminchat", "teamonline", "jointo", "whereis", "staffstats", "warn", "exemption", "support", "bugreport", "tickets",
            "maintenance", "motd", "hub", "servers", "broadcast", "autobroadcast", "help", "links", "ping", "online", "whereami", "debug",
            "poll", "joinme", "advert", "coins", "rankinfo", "discord", "teamspeak", "webpanel", "routing", "twofactor", "store", "language", "discordlink", "worldevolution");

    private void load(String module, Runnable init) {
        if (!module(module)) return;
        currentModule = module;
        try {
            init.run();
            loadedModules.add(module);
        } catch (RuntimeException e) {
            getLogger().log(Level.WARNING, "Modul " + module + " konnte nicht geladen werden", e);
        } finally {
            currentModule = null;
        }
    }

    public String currentModule() {
        return currentModule;
    }

    /** Modul geladen und nicht pausiert. */
    public boolean moduleActive(String module) {
        return loadedModules.contains(module) && !pausedModules.contains(module) || module.equals("cmdblock") && module("cmdblock") && !pausedModules.contains(module);
    }

    public Set<String> loadedModules() {
        return loadedModules;
    }

    public Set<String> pausedModules() {
        return pausedModules;
    }

    // ---------------------------------------------------------------- Befehle

    /** Befehl mit Namen aus config.yml → commands.&lt;key&gt; registrieren (leere Liste = deaktiviert). */
    public void command(String key, Function<String[], Cmd> factory) {
        List<String> names = config().contains("commands." + key) ? config().getStringList("commands." + key) : DEFAULT_COMMANDS.get(key);
        if (names == null || names.isEmpty()) return;
        String[] arr = names.stream().map(n -> n.toLowerCase(Locale.ROOT).replaceFirst("^/", "")).toArray(String[]::new);
        commandNames.put(key, arr[0]);
        for (String n : arr) ownCommands.add(n);
        getProxy().getPluginManager().registerCommand(this, factory.apply(arr));
    }

    /** Befehl mit fest vorgegebenen Namen (z. B. aus einer Liste in der config) registrieren. */
    public void command(String key, List<String> names, Function<String[], Cmd> factory) {
        if (names == null || names.isEmpty()) return;
        String[] arr = names.stream().map(n -> n.toLowerCase(Locale.ROOT).replaceFirst("^/", "")).toArray(String[]::new);
        commandNames.putIfAbsent(key, arr[0]);
        for (String n : arr) ownCommands.add(n);
        getProxy().getPluginManager().registerCommand(this, factory.apply(arr));
    }

    public String commandName(String key) {
        String n = commandNames.get(key);
        if (n != null) return n;
        List<String> d = DEFAULT_COMMANDS.get(key);
        return d == null ? key : d.get(0);
    }

    /** "host:port/datenbank" der eigenen MySQL-Verbindung (für den Abgleich mit den Spielservern). */
    public String databaseId() {
        Configuration m = config().getSection("mysql");
        return m.getString("host", "localhost") + ":" + m.getInt("port", 3306) + "/" + m.getString("database", "lobby");
    }

    public boolean isOwnCommand(String label) {
        return ownCommands.contains(label.toLowerCase(Locale.ROOT));
    }

    // ---------------------------------------------------------------- Helfer

    public boolean module(String name) {
        return config().getBoolean("modules." + name, !name.equals("discord") && !name.equals("teamspeak"));
    }

    public String modules() {
        List<String> on = new ArrayList<>();
        for (String m : MODULES) if (moduleActive(m)) on.add(m);
        return String.join(",", on);
    }

    /** Servername passt auf eines der Muster ("MissileWars*", "*-Event", "Lobby-1"). */
    public boolean matches(String server, List<String> patterns) {
        if (server == null) return false;
        String s = server.toLowerCase(Locale.ROOT);
        for (String p : patterns) {
            String x = p.toLowerCase(Locale.ROOT);
            if (x.equals("*")) return true;
            if (x.startsWith("*") && x.endsWith("*") && x.length() > 2 && s.contains(x.substring(1, x.length() - 1))) return true;
            if (x.endsWith("*") && s.startsWith(x.substring(0, x.length() - 1))) return true;
            if (x.startsWith("*") && s.endsWith(x.substring(1))) return true;
            if (s.equals(x)) return true;
        }
        return false;
    }

    public Configuration config() {
        return configFile.get();
    }

    public Messages messages() {
        return messages;
    }

    public Database db() {
        return db;
    }

    public PlayerManager players() {
        return players;
    }

    public Bridge bridge() {
        return bridge;
    }

    public Guis guis() {
        return guis;
    }

    public NotifyManager notifier() {
        return notifier;
    }

    public PunishManager punish() {
        return punish;
    }

    public ReportManager reports() {
        return reports;
    }

    public FriendManager friends() {
        return friends;
    }

    public PartyManager parties() {
        return parties;
    }

    public ClanManager clans() {
        return clans;
    }

    public ChatModule chat() {
        return chat;
    }

    public Settings settings() {
        return settings;
    }

    public SupportModule support() {
        return support;
    }

    public NetworkModule network() {
        return network;
    }

    public PollModule poll() {
        return poll;
    }

    public de.crafterteam.bungeesystem.team.TwoFactorModule twoFactor() {
        return twoFactor;
    }

    public de.crafterteam.bungeesystem.team.TicketModule tickets() {
        return tickets;
    }

    public de.crafterteam.bungeesystem.web.WebPanel webPanel() {
        return webPanel;
    }

    public de.crafterteam.bungeesystem.external.DiscordLinkModule discordLink() {
        return discordLink;
    }

    public DiscordModule discord() {
        return discord;
    }

    public TeamSpeakModule teamspeak() {
        return teamspeak;
    }

    public YamlFile configFile() {
        return configFile;
    }

    // ================================================================ /notify & /bungeesystem

    static final class NotifyCmd extends Cmd {
        NotifyCmd(BungeeSystem plugin, String[] names) {
            super(plugin, names, "bungeesystem.notify");
        }

        @Override
        protected void run(CommandSender s, String[] args) {
            ProxiedPlayer p = player(s);
            if (p == null) return;
            if (args.length == 0) {
                m().send(p, "notify.header");
                for (String t : NotifyManager.TYPES) {
                    if (!p.hasPermission("bungeesystem.notify." + t) && !p.hasPermission("bungeesystem.notify.*")) continue;
                    m().send(p, "notify.entry", "type", t, "state", m().raw(plugin.notifier().receives(p, t) ? "general.on" : "general.off"),
                            "cmd", getName());
                }
                return;
            }
            String type = args[0].toLowerCase(Locale.ROOT);
            if (!type.equals("all") && !NotifyManager.TYPES.contains(type)) {
                m().send(p, "notify.usage", "cmd", getName(), "types", String.join(", ", NotifyManager.TYPES));
                return;
            }
            plugin.notifier().toggle(p, type);
        }

        @Override
        protected List<String> complete(CommandSender s, String[] args) {
            if (args.length != 1) return List.of();
            List<String> out = new ArrayList<>(NotifyManager.TYPES);
            out.add("all");
            return filter(args[0], out);
        }
    }

    static final class AdminCmd extends Cmd {
        AdminCmd(BungeeSystem plugin, String[] names) {
            super(plugin, names, "bungeesystem.admin");
        }

        @Override
        protected void run(CommandSender s, String[] args) {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                plugin.reload();
                m().send(s, "general.reloaded");
                return;
            }
            if (args.length > 0 && args[0].equalsIgnoreCase("lpsetup")) {
                lpSetup(s);
                return;
            }
            if (args.length > 0 && args[0].equalsIgnoreCase("web")) {
                if (plugin.webPanel == null) m().send(s, "general.web-off");
                else m().send(s, "general.web-link", "url", plugin.webPanel.url());
                return;
            }
            if (args.length > 0 && args[0].equalsIgnoreCase("debug")) {
                m().send(s, "general.debug-header", "db", plugin.databaseId());
                for (ServerInfo info : ProxyServer.getInstance().getServers().values()) {
                    Bridge.ServerReport r = plugin.bridge.reports().get(info.getName());
                    if (r == null && info.getPlayers().isEmpty()) continue;
                    m().send(s, "general.debug-server", "server", info.getName(), "players", Integer.toString(info.getPlayers().size()),
                            "plugin", r == null ? "-" : r.plugin() + " " + r.version(), "storage", r == null ? "-" : r.storage() + " " + r.database(),
                            "chat", r == null ? "Proxy" : r.ownChat() ? "eigenes Format" : "Proxy");
                }
                ProxiedPlayer target = args.length > 1 ? ProxyServer.getInstance().getPlayer(args[1]) : s instanceof ProxiedPlayer p ? p : null;
                if (target != null) {
                    plugin.db().submit(con -> Database.longValue(con, "select coins from ls_players where uuid = ?", -1, target.getUniqueId().toString()))
                            .thenCombine(plugin.bridge.coins(target.getUniqueId()), (dbCoins, live) ->
                                    m().raw("general.debug-coins", "player", target.getName(), "db", Long.toString(dbCoins), "live", Long.toString(live)))
                            .thenAccept(t -> Messages.sendRaw(s, t));
                }
                return;
            }
            if (args.length > 0 && args[0].equalsIgnoreCase("modules")) {
                String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
                String mod = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : null;
                switch (sub) {
                    case "enable" -> {
                        if (mod == null || !plugin.loadedModules.contains(mod)) {
                            m().send(s, "general.module-not-loaded", "module", String.valueOf(mod));
                            return;
                        }
                        plugin.pausedModules.remove(mod);
                        m().send(s, "general.module-enabled", "module", mod);
                    }
                    case "disable" -> {
                        if (mod == null || !MODULES.contains(mod)) {
                            m().send(s, "general.module-not-loaded", "module", String.valueOf(mod));
                            return;
                        }
                        plugin.pausedModules.add(mod);
                        m().send(s, "general.module-disabled-temp", "module", mod);
                    }
                    case "reload" -> {
                        plugin.reload();
                        m().send(s, "general.reloaded");
                    }
                    default -> {
                        m().send(s, "general.modules-header", "count", Integer.toString(plugin.loadedModules.size()));
                        for (String x : MODULES) {
                            String state = plugin.pausedModules.contains(x) ? "general.module-state-paused"
                                    : plugin.moduleActive(x) ? "general.module-state-on" : "general.module-state-off";
                            m().send(s, "general.modules-entry", "module", x, "state", m().raw(state), "cmd", getName());
                        }
                    }
                }
                return;
            }
            m().send(s, "general.info", "version", plugin.getDescription().getVersion(), "modules", plugin.modules(),
                    "players", Integer.toString(ProxyServer.getInstance().getOnlineCount()));
        }

        /**
         * LuckPerms-Vorlage (plugins/BungeeSystem/luckperms-vorlage.txt) auf dem Proxy ausführen.
         * Nur Konsole oder Spieler mit luckperms.* – die Befehle laufen als Konsole.
         */
        private void lpSetup(CommandSender s) {
            if (s instanceof ProxiedPlayer p && !p.hasPermission("luckperms.*")) {
                m().send(s, "general.no-permission");
                return;
            }
            if (ProxyServer.getInstance().getPluginManager().getPlugin("LuckPerms") == null) {
                Messages.sendRaw(s, "&cLuckPerms ist auf dem Proxy nicht installiert (LuckPerms-Bungee).");
                return;
            }
            java.io.File file = new java.io.File(plugin.getDataFolder(), "luckperms-vorlage.txt");
            try {
                if (!file.exists()) {
                    plugin.getDataFolder().mkdirs();
                    try (java.io.InputStream in = plugin.getResourceAsStream("luckperms-vorlage.txt")) {
                        java.nio.file.Files.copy(in, file.toPath());
                    }
                }
                List<String> lines = java.nio.file.Files.readAllLines(file.toPath(), java.nio.charset.StandardCharsets.UTF_8);
                int n = 0;
                for (String line : lines) {
                    String l = line.trim();
                    if (l.isEmpty() || l.startsWith("#")) continue;
                    if (l.startsWith("lpb ")) l = l.substring(4);
                    else if (l.startsWith("lp ")) l = l.substring(3);
                    ProxyServer.getInstance().getPluginManager().dispatchCommand(ProxyServer.getInstance().getConsole(), "lpb " + l);
                    n++;
                }
                Messages.sendRaw(s, "&aLuckPerms-Vorlage ausgeführt: &f" + n + " &aBefehle. &7Datei: plugins/BungeeSystem/luckperms-vorlage.txt");
            } catch (Exception e) {
                Messages.sendRaw(s, "&cVorlage konnte nicht ausgeführt werden: " + e.getMessage());
            }
        }

        @Override
        protected List<String> complete(CommandSender s, String[] args) {
            if (args.length == 1) return filter(args[0], "reload", "info", "modules", "debug", "web", "lpsetup");
            if (args.length == 2 && args[0].equalsIgnoreCase("modules")) return filter(args[1], "list", "enable", "disable", "reload");
            if (args.length == 3 && args[0].equalsIgnoreCase("modules")) return filter(args[2], MODULES);
            return List.of();
        }
    }
}
