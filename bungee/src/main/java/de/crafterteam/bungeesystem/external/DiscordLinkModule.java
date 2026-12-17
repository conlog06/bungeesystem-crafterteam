package de.crafterteam.bungeesystem.external;

import de.crafterteam.bungeesystem.BungeeSystem;
import de.crafterteam.bungeesystem.command.Cmd;
import de.crafterteam.bungeesystem.core.Database;
import de.crafterteam.bungeesystem.core.Messages;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;

import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Discord-Verknüpfung für den CrafterTeam-Bot (über das externe Dashboard):
 * Ingame /link → Code → in Discord /verify <Code>. Rang-Gruppen (LuckPerms group.<name>) werden mitgeschickt,
 * der Bot vergibt die passenden Rollen. Gespeichert in bs_players.discord_id / discord_groups.
 */
public final class DiscordLinkModule implements Listener {

    public record PendingLink(String code, UUID uuid, String name, String groups, long expires) {
    }

    private final BungeeSystem plugin;
    private final Map<String, PendingLink> codes = new ConcurrentHashMap<>();

    public DiscordLinkModule(BungeeSystem plugin) {
        this.plugin = plugin;
    }

    private Messages m() {
        return plugin.messages();
    }

    /** Gruppen des Spielers (Permission group.<name>): discordlink.groups, oder – wenn all-groups: true – alle Ränge des Servers */
    public String groups(ProxiedPlayer p) {
        List<String> out = new ArrayList<>();
        List<String> list = plugin.config().getBoolean("discordlink.all-groups", true)
                ? de.crafterteam.bungeesystem.util.Ranks.names(plugin) : plugin.config().getStringList("discordlink.groups");
        for (String g : list) {
            if (p.hasPermission("group." + g.toLowerCase())) out.add(g.toLowerCase());
        }
        return String.join(",", out);
    }

    public List<PendingLink> pending() {
        long now = System.currentTimeMillis();
        codes.values().removeIf(l -> l.expires() < now);
        return new ArrayList<>(codes.values());
    }

    public void register() {
        plugin.command("discordlink", n -> new Cmd(plugin, n, null) {
            @Override
            protected void run(CommandSender s, String[] args) {
                ProxiedPlayer p = player(s);
                if (p == null) return;
                if (args.length > 0 && args[0].equalsIgnoreCase("unlink")) {
                    plugin.db().run(con -> Database.exec(con, "update bs_players set discord_id = '', discord_groups = '' where uuid = ?", p.getUniqueId().toString()));
                    m().send(p, "discordlink.unlinked");
                    return;
                }
                codes.values().removeIf(l -> l.uuid().equals(p.getUniqueId()));
                String code = code();
                codes.put(code, new PendingLink(code, p.getUniqueId(), p.getName(), groups(p), System.currentTimeMillis() + 10 * 60_000L));
                m().send(p, "discordlink.code", "code", code, "invite", plugin.config().getString("discordlink.invite", "discord.gg/crafterteam"));
            }

            @Override
            protected List<String> complete(CommandSender s, String[] args) {
                return args.length == 1 ? filter(args[0], "unlink") : List.of();
            }
        });
    }

    private static String code() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(chars.charAt(r.nextInt(chars.length())));
        return sb.toString();
    }

    /** Beim Join: Gruppen aktualisieren (der Bot gleicht Rollen damit ab) */
    @EventHandler
    public void onJoin(PostLoginEvent e) {
        ProxiedPlayer p = e.getPlayer();
        ProxyServer.getInstance().getScheduler().schedule(plugin, () -> {
            if (!p.isConnected()) return;
            String g = groups(p);
            plugin.db().run(con -> Database.exec(con, "update bs_players set discord_groups = ? where uuid = ? and discord_id <> ''", g, p.getUniqueId().toString()));
        }, 3, TimeUnit.SECONDS);
    }

    // ---------------------------------------------------------------- Aktionen vom Bot (über das Dashboard)

    /** Code bestätigen: verknüpft und gibt [Name, UUID, Gruppen] zurück */
    public List<String> confirm(String code, String discordId) throws Exception {
        PendingLink l = codes.remove(code.toUpperCase());
        if (l == null || l.expires() < System.currentTimeMillis()) throw new IllegalStateException("Code ungültig oder abgelaufen");
        if (!discordId.matches("\\d{5,24}")) throw new IllegalStateException("Ungültige Discord-ID");
        plugin.db().submit(con -> {
            Database.exec(con, "update bs_players set discord_id = '', discord_groups = '' where discord_id = ?", discordId);
            return Database.exec(con, "update bs_players set discord_id = ?, discord_groups = ? where uuid = ?", discordId, l.groups(), l.uuid().toString());
        }).get(5, TimeUnit.SECONDS);
        ProxiedPlayer p = ProxyServer.getInstance().getPlayer(l.uuid());
        if (p != null) m().send(p, "discordlink.linked");
        return List.of(l.name(), l.uuid().toString(), l.groups());
    }

    /** Infos zu einer Discord-ID: [Name, UUID, Gruppen] (online = frisch geprüft) */
    public List<String> info(String discordId) throws Exception {
        if (!discordId.matches("\\d{5,24}")) throw new IllegalStateException("Ungültige Discord-ID");
        String[] row = plugin.db().submit(con -> {
            try (PreparedStatement ps = con.prepareStatement("select uuid, name, discord_groups from bs_players where discord_id = ? limit 1")) {
                ps.setString(1, discordId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? new String[]{rs.getString(1), rs.getString(2), rs.getString(3)} : null;
                }
            }
        }).get(5, TimeUnit.SECONDS);
        if (row == null) throw new IllegalStateException("Nicht verknüpft");
        ProxiedPlayer p = ProxyServer.getInstance().getPlayer(UUID.fromString(row[0]));
        String groups = p != null ? groups(p) : row[2];
        if (p != null) plugin.db().run(con -> Database.exec(con, "update bs_players set discord_groups = ? where uuid = ?", groups, row[0]));
        return List.of(row[1], row[0], groups == null ? "" : groups);
    }

    public void unlink(String discordId) throws Exception {
        plugin.db().submit(con -> Database.exec(con, "update bs_players set discord_id = '', discord_groups = '' where discord_id = ?", discordId)).get(5, TimeUnit.SECONDS);
    }
}
