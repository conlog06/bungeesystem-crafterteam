package de.crafterteam.bungeesystem.team;

import de.crafterteam.bungeesystem.BungeeSystem;
import de.crafterteam.bungeesystem.command.Cmd;
import de.crafterteam.bungeesystem.core.Database;
import de.crafterteam.bungeesystem.core.Messages;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.ChatEvent;
import net.md_5.bungee.api.event.PermissionCheckEvent;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.event.ServerConnectEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.config.Configuration;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Zwei-Faktor-Login fürs Team (TOTP – Google Authenticator, Authy, 2FAS …).
 * Wer bungeesystem.2fa.required hat, ist nach dem Login gesperrt (keine Befehle, kein Chat, keine Proxy-Rechte,
 * kein Serverwechsel), bis /2fa <Code> eingegeben wurde. Bekannte IP + Code innerhalb von trust-days = kein Code nötig.
 */
public final class TwoFactorModule implements Listener {

    private enum State { SETUP, LOCKED }

    private final BungeeSystem plugin;
    /** gesperrte Spieler (fehlt = frei) */
    private final Map<UUID, State> locked = new ConcurrentHashMap<>();
    /** Secret während der Einrichtung (noch nicht bestätigt) */
    private final Map<UUID, String> pendingSecret = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> fails = new ConcurrentHashMap<>();

    public TwoFactorModule(BungeeSystem plugin) {
        this.plugin = plugin;
    }

    private Configuration cfg() {
        return plugin.config().getSection("twofactor");
    }

    private Messages m() {
        return plugin.messages();
    }

    public boolean locked(UUID id) {
        return locked.containsKey(id);
    }

    public void register() {
        plugin.command("2fa", n -> new Cmd(plugin, n, null) {
            @Override
            protected void run(CommandSender s, String[] args) {
                if (args.length >= 2 && args[0].equalsIgnoreCase("reset")) {
                    if (!s.hasPermission("bungeesystem.2fa.reset")) {
                        m().send(s, "general.no-permission");
                        return;
                    }
                    plugin.db().submit(con -> Database.exec(con, "delete from bs_staff_auth where uuid = (select uuid from bs_players where lower(name) = lower(?) limit 1)", args[1]))
                            .thenAccept(n -> m().send(s, "twofactor.reset", "player", args[1]));
                    return;
                }
                ProxiedPlayer p = player(s);
                if (p == null) return;
                String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("setup")) {
                    setup(p);
                } else if (sub.matches("\\d{6}")) {
                    verify(p, sub);
                } else if (args.length == 2 && sub.equals("code") && args[1].matches("\\d{6}")) {
                    verify(p, args[1]);
                } else {
                    m().send(p, locked.get(p.getUniqueId()) == State.SETUP ? "twofactor.need-setup" : "twofactor.help", "cmd", getName());
                }
            }

            @Override
            protected List<String> complete(CommandSender s, String[] args) {
                return args.length == 1 ? filter(args[0], "setup", "reset") : List.of();
            }
        });
    }

    // ---------------------------------------------------------------- Login

    @EventHandler(priority = EventPriority.HIGH)
    public void onPostLogin(PostLoginEvent e) {
        ProxiedPlayer p = e.getPlayer();
        if (!p.hasPermission("bungeesystem.2fa.required")) return;
        UUID id = p.getUniqueId();
        String ip = ip(p);
        locked.put(id, State.LOCKED); // sofort sperren, bis die Datenbank antwortet
        plugin.db().submit(con -> {
            try (PreparedStatement ps = con.prepareStatement("select secret, last_ip, last_verified from bs_staff_auth where uuid = ?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? new Object[]{rs.getString(1), rs.getString(2), rs.getLong(3)} : null;
                }
            }
        }).whenComplete((row, err) -> {
            if (err != null) {
                plugin.getLogger().warning("2FA: Datenbankfehler für " + p.getName() + " – bleibt gesperrt: " + err.getMessage());
                return;
            }
            if (row == null) {
                locked.put(id, State.SETUP);
                remind(p);
                return;
            }
            long trust = cfg().getInt("trust-days", 7) * 86_400_000L;
            if (trust > 0 && ip.equals(row[1]) && System.currentTimeMillis() - (Long) row[2] < trust) {
                locked.remove(id);
                return;
            }
            remind(p);
        });
        int timeout = cfg().getInt("timeout-seconds", 180);
        if (timeout > 0) ProxyServer.getInstance().getScheduler().schedule(plugin, () -> {
            if (p.isConnected() && locked.get(id) == State.LOCKED) p.disconnect(TextComponent.fromLegacyText(m().legacy("twofactor.timeout")));
        }, timeout, TimeUnit.SECONDS);
    }

    private void remind(ProxiedPlayer p) {
        ProxyServer.getInstance().getScheduler().schedule(plugin, () -> {
            State st = locked.get(p.getUniqueId());
            if (!p.isConnected() || st == null) return;
            m().send(p, st == State.SETUP ? "twofactor.need-setup" : "twofactor.need-code", "cmd", plugin.commandName("2fa"));
        }, 1500, TimeUnit.MILLISECONDS);
    }

    private static String ip(ProxiedPlayer p) {
        return p.getSocketAddress() instanceof InetSocketAddress a ? a.getAddress().getHostAddress() : "";
    }

    // ---------------------------------------------------------------- Einrichten & Prüfen

    private void setup(ProxiedPlayer p) {
        if (locked.get(p.getUniqueId()) != State.SETUP && !p.hasPermission("bungeesystem.2fa.required")) {
            m().send(p, "general.no-permission");
            return;
        }
        if (locked.get(p.getUniqueId()) == State.LOCKED) {
            m().send(p, "twofactor.already");
            return;
        }
        String secret = pendingSecret.computeIfAbsent(p.getUniqueId(), k -> newSecret());
        // Secret wird bewusst an keinen externen Dienst (QR-Generator) geschickt – nur abtippen/kopieren
        m().send(p, "twofactor.setup", "secret", secret.replaceAll("(.{4})", "$1 ").trim(), "raw", secret,
                "issuer", cfg().getString("issuer", "CrafterTeam"), "cmd", plugin.commandName("2fa"));
    }

    private void verify(ProxiedPlayer p, String code) {
        UUID id = p.getUniqueId();
        State st = locked.get(id);
        String pending = pendingSecret.get(id);
        if (st == null && pending == null) {
            m().send(p, "twofactor.not-needed");
            return;
        }
        String ip = ip(p);
        plugin.db().submit(con -> {
            String secret = pending;
            if (secret == null) {
                try (PreparedStatement ps = con.prepareStatement("select secret from bs_staff_auth where uuid = ?")) {
                    ps.setString(1, id.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        secret = rs.next() ? rs.getString(1) : null;
                    }
                }
            }
            if (secret == null || !check(secret, code)) return false;
            long now = System.currentTimeMillis();
            if (Database.exec(con, "update bs_staff_auth set last_ip = ?, last_verified = ? where uuid = ?", ip, now, id.toString()) == 0) {
                Database.exec(con, "insert into bs_staff_auth (uuid, secret, last_ip, last_verified, created) values (?, ?, ?, ?, ?)", id.toString(), secret, ip, now, now);
            }
            return true;
        }).thenAccept(ok -> {
            if (!ok) {
                int f = fails.merge(id, 1, Integer::sum);
                m().send(p, "twofactor.wrong", "left", Integer.toString(Math.max(0, 5 - f)));
                if (f >= 5) p.disconnect(TextComponent.fromLegacyText(m().legacy("twofactor.too-many")));
                return;
            }
            fails.remove(id);
            boolean wasSetup = pending != null;
            pendingSecret.remove(id);
            locked.remove(id);
            m().send(p, wasSetup ? "twofactor.enabled" : "twofactor.ok");
        });
    }

    // ---------------------------------------------------------------- Sperren

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(ChatEvent e) {
        if (!(e.getSender() instanceof ProxiedPlayer p) || !locked.containsKey(p.getUniqueId())) return;
        String msg = e.getMessage().trim();
        if (e.isCommand()) {
            String label = msg.substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
            if (label.equals(plugin.commandName("2fa")) || label.equals("2fa") || label.equals("login")) return;
        }
        e.setCancelled(true);
        m().send(p, locked.get(p.getUniqueId()) == State.SETUP ? "twofactor.need-setup" : "twofactor.need-code", "cmd", plugin.commandName("2fa"));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPermission(PermissionCheckEvent e) {
        if (!(e.getSender() instanceof ProxiedPlayer p) || !locked.containsKey(p.getUniqueId())) return;
        String perm = e.getPermission();
        if (perm.equals("bungeesystem.2fa.required")) return;
        e.setHasPermission(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSwitch(ServerConnectEvent e) {
        if (e.getReason() == ServerConnectEvent.Reason.JOIN_PROXY || !locked.containsKey(e.getPlayer().getUniqueId())) return;
        if (e.getPlayer().getServer() == null) return;
        e.setCancelled(true);
        m().send(e.getPlayer(), "twofactor.need-code", "cmd", plugin.commandName("2fa"));
    }

    @EventHandler
    public void onQuit(PlayerDisconnectEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        locked.remove(id);
        pendingSecret.remove(id);
        fails.remove(id);
    }

    // ---------------------------------------------------------------- TOTP (RFC 6238)

    private static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private static String newSecret() {
        byte[] b = new byte[20];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte x : b) {
            buffer = (buffer << 8) | (x & 0xff);
            bits += 8;
            while (bits >= 5) {
                sb.append(B32.charAt((buffer >> (bits - 5)) & 31));
                bits -= 5;
            }
        }
        if (bits > 0) sb.append(B32.charAt((buffer << (5 - bits)) & 31));
        return sb.toString();
    }

    private static byte[] decode(String s) {
        s = s.replace(" ", "").toUpperCase(Locale.ROOT);
        ByteBuffer out = ByteBuffer.allocate(s.length() * 5 / 8 + 1);
        int buffer = 0, bits = 0;
        for (char c : s.toCharArray()) {
            int v = B32.indexOf(c);
            if (v < 0) continue;
            buffer = (buffer << 5) | v;
            bits += 5;
            if (bits >= 8) {
                out.put((byte) (buffer >> (bits - 8)));
                bits -= 8;
            }
        }
        byte[] r = new byte[out.position()];
        out.flip();
        out.get(r);
        return r;
    }

    static int totp(byte[] key, long step) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(key, "HmacSHA1"));
        byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
        int o = h[h.length - 1] & 0xf;
        int bin = ((h[o] & 0x7f) << 24) | ((h[o + 1] & 0xff) << 16) | ((h[o + 2] & 0xff) << 8) | (h[o + 3] & 0xff);
        return bin % 1_000_000;
    }

    /** Code prüfen (±30 s Toleranz für ungenaue Handy-Uhren) */
    static boolean check(String secret, String code) {
        try {
            int c = Integer.parseInt(code);
            byte[] key = decode(secret);
            long step = System.currentTimeMillis() / 30_000L;
            for (long d = -1; d <= 1; d++) if (totp(key, step + d) == c) return true;
        } catch (Exception ignored) {
        }
        return false;
    }

}
