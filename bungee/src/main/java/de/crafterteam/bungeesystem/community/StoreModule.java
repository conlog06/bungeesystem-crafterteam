package de.crafterteam.bungeesystem.community;

import de.crafterteam.bungeesystem.BungeeSystem;
import de.crafterteam.bungeesystem.command.Cmd;
import de.crafterteam.bungeesystem.core.Database;
import de.crafterteam.bungeesystem.core.Messages;
import de.crafterteam.bungeesystem.punish.PunishCommands;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.config.Configuration;

import java.util.Arrays;
import java.util.List;

/**
 * Shop-Anbindung (Tebex o. ä.): Der Shop führt nach dem Kauf Befehle auf dem Proxy aus, z. B.
 * {@code store coins {username} 10000} · {@code store rank {username} vip 30} · {@code store announce {username} VIP (30 Tage)}.
 * Spieler: /store → Link zum Shop. Alle Käufe landen in bs_store_log.
 */
public final class StoreModule {

    private final BungeeSystem plugin;

    public StoreModule(BungeeSystem plugin) {
        this.plugin = plugin;
    }

    private Configuration cfg() {
        return plugin.config().getSection("store");
    }

    private Messages m() {
        return plugin.messages();
    }

    public void register() {
        plugin.command("store", n -> new Cmd(plugin, n, null) {
            @Override
            protected void run(CommandSender s, String[] args) {
                boolean admin = s.hasPermission("bungeesystem.store.admin");
                if (args.length == 0 || !admin) {
                    m().send(s, "store.link", "url", cfg().getString("url", "https://store.crafterteam.de"));
                    return;
                }
                switch (args[0].toLowerCase()) {
                    case "coins" -> {
                        if (args.length < 3 || !args[2].matches("\\d{1,12}")) {
                            m().send(s, "store.usage", "cmd", getName());
                            return;
                        }
                        long amount = Long.parseLong(args[2]);
                        PunishCommands.resolve(plugin, s, args[1], t -> plugin.bridge().addCoins(t.uuid(), amount).thenAccept(ok -> {
                            log(t.name(), "coins", Long.toString(amount));
                            m().send(s, "store.coins-given", "player", t.name(), "amount", Long.toString(amount));
                            ProxiedPlayer p = ProxyServer.getInstance().getPlayer(t.uuid());
                            if (p != null) m().send(p, "store.coins-received", "amount", Long.toString(amount));
                        }));
                    }
                    case "rank" -> {
                        if (args.length < 3 || !args[2].matches("[A-Za-z0-9_-]{1,32}") || args.length > 3 && !args[3].matches("\\d{1,4}")) {
                            m().send(s, "store.usage", "cmd", getName());
                            return;
                        }
                        String rank = args[2].toLowerCase();
                        int days = args.length > 3 ? Integer.parseInt(args[3]) : 0;
                        PunishCommands.resolve(plugin, s, args[1], t -> {
                            String template = days > 0 ? cfg().getString("rank-command-temp", "lpb user {player} parent addtemp {rank} {days}d")
                                    : cfg().getString("rank-command", "lpb user {player} parent add {rank}");
                            String cmd = template.replace("{player}", t.name()).replace("{uuid}", t.uuid().toString())
                                    .replace("{rank}", rank).replace("{days}", Integer.toString(days));
                            ProxyServer.getInstance().getPluginManager().dispatchCommand(ProxyServer.getInstance().getConsole(), cmd);
                            log(t.name(), "rank", rank + (days > 0 ? " " + days + "d" : ""));
                            m().send(s, "store.rank-given", "player", t.name(), "rank", rank, "days", days > 0 ? days + " Tage" : "permanent");
                            ProxiedPlayer p = ProxyServer.getInstance().getPlayer(t.uuid());
                            if (p != null) m().send(p, "store.rank-received", "rank", rank, "days", days > 0 ? days + " Tage" : "permanent");
                        });
                    }
                    case "announce" -> {
                        if (args.length < 3) {
                            m().send(s, "store.usage", "cmd", getName());
                            return;
                        }
                        String product = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                        log(args[1], "purchase", product);
                        if (!cfg().getBoolean("announce", true)) return;
                        String text = m().raw("store.announce", "player", args[1], "product", product, "url", cfg().getString("url", ""));
                        for (ProxiedPlayer p : ProxyServer.getInstance().getPlayers()) Messages.sendRaw(p, text);
                        if (plugin.discord() != null) plugin.discord().onNotify("store", args[1] + " hat " + product + " gekauft – danke!");
                    }
                    default -> m().send(s, "store.usage", "cmd", getName());
                }
            }

            @Override
            protected List<String> complete(CommandSender s, String[] args) {
                return args.length == 1 && s.hasPermission("bungeesystem.store.admin") ? filter(args[0], "coins", "rank", "announce") : List.of();
            }
        });
    }

    private void log(String player, String action, String value) {
        plugin.db().run(con -> Database.exec(con, "insert into bs_store_log (player_name, action, value, created) values (?, ?, ?, ?)",
                player.length() > 16 ? player.substring(0, 16) : player, action, value.length() > 128 ? value.substring(0, 128) : value, System.currentTimeMillis()));
    }
}
