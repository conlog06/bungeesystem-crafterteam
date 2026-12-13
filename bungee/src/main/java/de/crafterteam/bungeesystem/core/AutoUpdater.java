package de.crafterteam.bungeesystem.core;

import de.crafterteam.bungeesystem.BungeeSystem;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Automatische Updates für BungeeSystem von GitHub: neue JAR wird als "&lt;jar&gt;.update" geladen
 * und beim Herunterfahren des Proxys über die alte JAR geschoben (Proxy startet nie von selbst neu).
 */
public final class AutoUpdater {

    private static final String REPO = "conlog06/bungeesystem-crafterteam";
    private final BungeeSystem plugin;
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10)).build();
    private volatile String pending;

    public AutoUpdater(BungeeSystem plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!plugin.config().getBoolean("auto-update.enabled", true)) return;
        long minutes = Math.max(10, plugin.config().getInt("auto-update.check-minutes", 30));
        plugin.getProxy().getScheduler().schedule(plugin, this::check, 1, minutes, TimeUnit.MINUTES);
    }

    private File jar() {
        try {
            File f = new File(plugin.getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
            return f.isFile() ? f : null;
        } catch (Exception e) {
            return null;
        }
    }

    public void check() {
        try {
            File jar = jar();
            if (jar == null) return;
            String current = plugin.getDescription().getVersion();
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + REPO + "/releases?per_page=10"))
                    .timeout(Duration.ofSeconds(20)).header("Accept", "application/vnd.github+json").header("User-Agent", "BungeeSystem-Updater");
            String token = plugin.config().getString("auto-update.github-token", "");
            if (!token.isBlank()) req.header("Authorization", "Bearer " + token);
            HttpResponse<String> res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return;
            // ohne JSON-Bibliothek: alle Asset-Namen + URLs herausziehen
            Matcher m = Pattern.compile("\"browser_download_url\"\\s*:\\s*\"([^\"]*/(BungeeSystem-(\\d+(?:\\.\\d+)*)\\.jar))\"").matcher(res.body());
            String bestVer = null, bestUrl = null;
            while (m.find()) {
                if (bestVer == null || compare(m.group(3), bestVer) > 0) {
                    bestVer = m.group(3);
                    bestUrl = m.group(1);
                }
            }
            if (bestVer == null || compare(bestVer, current) <= 0 || bestVer.equals(pending)) return;
            Path target = jar.toPath().resolveSibling(jar.getName() + ".update");
            Path tmp = jar.toPath().resolveSibling(jar.getName() + ".part");
            HttpResponse<Path> dl = http.send(HttpRequest.newBuilder(URI.create(bestUrl)).timeout(Duration.ofMinutes(3))
                    .header("User-Agent", "BungeeSystem-Updater").build(), HttpResponse.BodyHandlers.ofFile(tmp));
            if (dl.statusCode() != 200 || Files.size(tmp) < 10_000 || !isJar(tmp)) {
                Files.deleteIfExists(tmp);
                return;
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            pending = bestVer;
            plugin.getLogger().info("Update geladen: BungeeSystem " + current + " → " + bestVer + " (wird beim nächsten Proxy-Neustart installiert)");
            String msg = ChatColor.GREEN + "[BungeeSystem] Update " + current + " → " + bestVer + " geladen – wird beim nächsten Proxy-Neustart installiert.";
            for (ProxiedPlayer p : plugin.getProxy().getPlayers())
                if (p.hasPermission("bungeesystem.update")) p.sendMessage(new TextComponent(msg));
        } catch (Exception e) {
            plugin.getLogger().warning("Update-Prüfung fehlgeschlagen: " + e.getMessage());
        }
    }

    /** Beim Herunterfahren: geladenes Update über die laufende JAR schieben. */
    public void apply() {
        File jar = jar();
        if (jar == null) return;
        Path upd = jar.toPath().resolveSibling(jar.getName() + ".update");
        if (!Files.isRegularFile(upd)) return;
        try {
            Files.move(upd, jar.toPath(), StandardCopyOption.REPLACE_EXISTING);
            plugin.getLogger().info("Update installiert – aktiv nach dem Neustart.");
        } catch (IOException e) {
            plugin.getLogger().warning("Update konnte nicht installiert werden: " + e.getMessage());
        }
    }

    private static boolean isJar(Path p) throws IOException {
        try (var in = Files.newInputStream(p)) {
            byte[] b = in.readNBytes(2);
            return b.length == 2 && b[0] == 'P' && b[1] == 'K';
        }
    }

    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int u = i < x.length ? Integer.parseInt(x[i]) : 0, v = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (u != v) return Integer.compare(u, v);
        }
        return 0;
    }
}
