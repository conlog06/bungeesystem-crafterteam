package de.crafterteam.bungeesystem.util;

import de.crafterteam.bungeesystem.BungeeSystem;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Pingt alle Backend-Server alle 30 Sekunden (echter Status-Ping, funktioniert auch ohne Spieler auf dem Server).
 * Ein Server gilt erst nach 3 fehlgeschlagenen Pings in Folge als offline (ca. 90 s) – kurze Hänger lösen keinen Alarm aus.
 */
public final class ServerPinger {

    private static final Map<String, Integer> FAILS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> UP = new ConcurrentHashMap<>();
    private static boolean started;

    private ServerPinger() { }

    public static synchronized void start(BungeeSystem plugin) {
        if (started) return;
        started = true;
        ProxyServer.getInstance().getScheduler().schedule(plugin, ServerPinger::pingAll, 5, 30, TimeUnit.SECONDS);
    }

    private static void pingAll() {
        for (ServerInfo info : ProxyServer.getInstance().getServers().values()) {
            String name = info.getName();
            try {
                info.ping((result, error) -> {
                    if (error == null && result != null) {
                        FAILS.put(name, 0);
                        UP.put(name, true);
                    } else {
                        int f = FAILS.merge(name, 1, Integer::sum);
                        if (f >= 3) UP.put(name, false);
                    }
                });
            } catch (Exception e) {
                int f = FAILS.merge(name, 1, Integer::sum);
                if (f >= 3) UP.put(name, false);
            }
        }
    }

    /** null = noch nicht gepingt */
    public static Boolean up(String server) {
        return UP.get(server);
    }
}
