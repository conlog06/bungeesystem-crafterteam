package de.crafterteam.bungeesystem.core;

import de.crafterteam.bungeesystem.util.Text;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.config.Configuration;

import java.util.List;

/**
 * Alle Texte aus der messages.yml. Schlüssel "ban.success" → {prefix} wird durch prefix.ban ersetzt
 * (sonst prefix.default). Listen = mehrere Zeilen.
 */
public final class Messages {

    private final YamlFile file;
    /** Englische Texte (messages_en.yml) – fehlende Schlüssel fallen auf Deutsch zurück */
    private final YamlFile en;
    private final de.crafterteam.bungeesystem.BungeeSystem plugin;
    /** gewählte Sprache pro Spieler: "de", "en" oder fehlt = automatisch (Client-Sprache) */
    private final java.util.Map<java.util.UUID, String> chosen = new java.util.concurrent.ConcurrentHashMap<>();

    public Messages(YamlFile file) {
        this(file, null, null);
    }

    public Messages(YamlFile file, YamlFile en, de.crafterteam.bungeesystem.BungeeSystem plugin) {
        this.file = file;
        this.en = en;
        this.plugin = plugin;
    }

    private Configuration c() {
        return file.get();
    }

    /** Englisch für diesen Empfänger? (Konsole & unbekannt = Deutsch) */
    public boolean english(CommandSender to) {
        if (en == null || plugin == null || !(to instanceof ProxiedPlayer p)) return false;
        Configuration lang = plugin.config().getSection("language");
        if (!lang.getBoolean("enabled", true)) return false;
        String c = chosen.get(p.getUniqueId());
        if ("de".equals(c)) return false;
        if ("en".equals(c)) return true;
        if (!lang.getBoolean("auto-detect", true)) return "en".equalsIgnoreCase(lang.getString("default", "de"));
        java.util.Locale l = p.getLocale();
        if (l == null) return "en".equalsIgnoreCase(lang.getString("default", "de"));
        return !lang.getStringList("german-locales").contains(l.getLanguage().toLowerCase(java.util.Locale.ROOT))
                && !l.getLanguage().equalsIgnoreCase("de");
    }

    public String prefix(String module) {
        return prefix(c(), module);
    }

    private String prefix(Configuration cfg, String module) {
        String p = cfg.getString("prefix." + module, null);
        if (p == null && cfg != c()) p = c().getString("prefix." + module, null);
        return p != null ? p : c().getString("prefix.default", "&8[&bSystem&8] &r");
    }

    /** Roh-Text mit Platzhaltern (ohne Farbumwandlung), Deutsch. */
    public String raw(String key, String... ph) {
        return raw(c(), key, ph);
    }

    /** Roh-Text in der Sprache des Empfängers. */
    public String raw(CommandSender to, String key, String... ph) {
        return raw(english(to) ? en.get() : c(), key, ph);
    }

    private String raw(Configuration cfg, String key, String... ph) {
        Object o = cfg.get(key);
        if (o == null && cfg != c()) {
            o = c().get(key);
            cfg = c();
        }
        String s;
        if (o instanceof List<?> list) s = String.join("\n", list.stream().map(String::valueOf).toList());
        else if (o == null) s = "&cFehlender Text: " + key;
        else s = String.valueOf(o);
        int dot = key.indexOf('.');
        s = s.replace("{prefix}", prefix(cfg, dot > 0 ? key.substring(0, dot) : "default"));
        return Text.replace(s, escapeUser(ph));
    }

    // ---------------------------------------------------------------- Sprache wählen

    public void loadLanguage(ProxiedPlayer p) {
        if (plugin == null || plugin.db() == null) return;
        java.util.UUID id = p.getUniqueId();
        plugin.db().submit(con -> {
            try (java.sql.PreparedStatement ps = con.prepareStatement("select language from bs_players where uuid = ?")) {
                ps.setString(1, id.toString());
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : "";
                }
            }
        }).thenAccept(l -> {
            if (l != null && (l.equals("de") || l.equals("en"))) chosen.put(id, l);
            else chosen.remove(id);
        });
    }

    public void forget(java.util.UUID id) {
        chosen.remove(id);
    }

    public void registerLanguageCommand(de.crafterteam.bungeesystem.BungeeSystem plugin) {
        plugin.command("language", n -> new de.crafterteam.bungeesystem.command.Cmd(plugin, n, null) {
            @Override
            protected void run(CommandSender s, String[] args) {
                ProxiedPlayer p = player(s);
                if (p == null) return;
                String l = args.length == 0 ? "" : args[0].toLowerCase(java.util.Locale.ROOT);
                if (l.startsWith("de")) l = "de";
                else if (l.startsWith("en")) l = "en";
                else if (l.equals("auto")) l = "";
                else {
                    Messages.this.send(p, "language.usage", "cmd", getName(), "current", english(p) ? "English" : "Deutsch");
                    return;
                }
                String value = l;
                if (value.isEmpty()) chosen.remove(p.getUniqueId());
                else chosen.put(p.getUniqueId(), value);
                plugin.db().run(con -> de.crafterteam.bungeesystem.core.Database.exec(con, "update bs_players set language = ? where uuid = ?", value, p.getUniqueId().toString()));
                Messages.this.send(p, "language.changed", "language", english(p) ? "English" : "Deutsch");
            }

            @Override
            protected List<String> complete(CommandSender s, String[] args) {
                return args.length == 1 ? filter(args[0], "de", "en", "auto") : List.of();
            }
        });
    }

    /** Platzhalter mit Spieler-Text dürfen keine Farbcodes oder Klick-Buttons einschleusen. */
    private static final java.util.Set<String> USER_KEYS = java.util.Set.of("message", "reason");

    private static String[] escapeUser(String[] ph) {
        String[] out = ph.clone();
        for (int i = 0; i + 1 < out.length; i += 2) {
            if (USER_KEYS.contains(out[i]) && out[i + 1] != null) out[i + 1] = escape(out[i + 1]);
        }
        return out;
    }

    public static String escape(String s) {
        return s.replace("&", "&​").replace("](", "]​(").replace("\n", " ");
    }

    public boolean has(String key) {
        return c().contains(key) && !String.valueOf(c().get(key)).isEmpty();
    }

    /** Fertiger Text für einen Empfänger (in seiner Sprache) als Legacy-String. */
    public String legacy(CommandSender to, String key, String... ph) {
        return Text.color(raw(to, key, ph));
    }

    /** Fertiger Text als Legacy-String (z. B. für Kick-Screens). */
    public String legacy(String key, String... ph) {
        return Text.color(raw(key, ph));
    }

    public BaseComponent[] component(String key, String... ph) {
        return Text.parse(raw(key, ph));
    }

    public void send(CommandSender to, String key, String... ph) {
        if (to == null || !has(key)) return;
        sendRaw(to, raw(to, key, ph));
    }

    /** Text (mit Zeilenumbrüchen) direkt senden. */
    public static void sendRaw(CommandSender to, String text) {
        if (to == null || text == null || text.isEmpty()) return;
        for (String line : text.split("\n", -1)) to.sendMessage(Text.parse(line));
    }

    public void actionbar(ProxiedPlayer p, String key, String... ph) {
        if (p == null || !has(key)) return;
        p.sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(Text.color(raw(p, key, ph))));
    }
}
