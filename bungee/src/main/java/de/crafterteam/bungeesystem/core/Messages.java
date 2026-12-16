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

    /** Unterstützte Sprachen (Code → Anzeigename). "de" ist die Hauptsprache (messages.yml). */
    public static final java.util.Map<String, String> LANGUAGES = new java.util.LinkedHashMap<>();

    static {
        LANGUAGES.put("de", "Deutsch");
        LANGUAGES.put("en", "English");
        LANGUAGES.put("it", "Italiano");
        LANGUAGES.put("zh", "中文");
    }

    private final YamlFile file;
    /** Übersetzungen (messages_en.yml, messages_it.yml, messages_zh.yml). Fehlende Schlüssel → Englisch → Deutsch */
    private final java.util.Map<String, YamlFile> translations;
    private final de.crafterteam.bungeesystem.BungeeSystem plugin;
    /** gewählte Sprache pro Spieler (bleibt auch nach dem Verlassen für Kick-/Ban-Bildschirme) */
    private final java.util.Map<java.util.UUID, String> chosen = new java.util.concurrent.ConcurrentHashMap<>();
    /** zuletzt erkannte Client-Sprache pro Spieler (für Ban-Bildschirme beim nächsten Login) */
    private final java.util.Map<java.util.UUID, String> detected = new java.util.concurrent.ConcurrentHashMap<>();

    public Messages(YamlFile file) {
        this(file, java.util.Map.of(), null);
    }

    public Messages(YamlFile file, java.util.Map<String, YamlFile> translations, de.crafterteam.bungeesystem.BungeeSystem plugin) {
        this.file = file;
        this.translations = translations;
        this.plugin = plugin;
    }

    private Configuration c() {
        return file.get();
    }

    private Configuration lang() {
        return plugin == null ? null : plugin.config().getSection("language");
    }

    /** Sprachcode aus einer Locale (zh_CN, zh_TW → zh; it_IT → it; nicht unterstützt → Standard) */
    public String fromLocale(java.util.Locale l) {
        if (l == null) return null;
        String code = l.getLanguage().toLowerCase(java.util.Locale.ROOT);
        if (lang() != null && lang().getStringList("german-locales").contains(code)) return "de";
        if (LANGUAGES.containsKey(code) && (code.equals("de") || translations.containsKey(code))) return code;
        return lang() == null ? "de" : lang().getString("fallback", "en");
    }

    /** Sprache für diesen Empfänger: gewählt (/language) → Client-Sprache → Standard. Konsole = Deutsch. */
    public String language(CommandSender to) {
        if (plugin == null || !(to instanceof ProxiedPlayer p)) return "de";
        if (!lang().getBoolean("enabled", true)) return "de";
        String c = chosen.get(p.getUniqueId());
        if (c != null && (c.equals("de") || translations.containsKey(c))) return c;
        if (lang().getBoolean("auto-detect", true)) {
            String d = fromLocale(p.getLocale());
            if (d != null) {
                if (!d.equals(detected.get(p.getUniqueId()))) rememberDetected(p.getUniqueId(), d);
                return d;
            }
            // Client hat seine Sprache noch nicht gemeldet (direkt nach dem Login) → zuletzt erkannte
            String last = detected.get(p.getUniqueId());
            if (last != null) return last;
        }
        return lang().getString("default", "de");
    }

    /** Sprache für eine UUID ohne Verbindung (Ban-Bildschirm beim Login) */
    public String language(java.util.UUID id) {
        if (plugin == null || id == null || !lang().getBoolean("enabled", true)) return "de";
        String c = chosen.get(id);
        if (c != null) return c;
        String d = detected.get(id);
        return d != null ? d : lang().getString("default", "de");
    }

    /** Kompatibilität: true, wenn nicht Deutsch */
    public boolean english(CommandSender to) {
        return !language(to).equals("de");
    }

    private void rememberDetected(java.util.UUID id, String code) {
        detected.put(id, code);
        if (plugin.db() != null) plugin.db().run(con -> Database.exec(con, "update bs_players set client_language = ? where uuid = ?", code, id.toString()));
    }

    /** Beim Start: gewählte & erkannte Sprachen aller Spieler laden (klein, nur Einträge mit Sprache) */
    public void loadAll() {
        if (plugin == null || plugin.db() == null) return;
        plugin.db().submit(con -> {
            try (java.sql.PreparedStatement ps = con.prepareStatement("select uuid, language, client_language from bs_players where language <> '' or client_language <> ''");
                 java.sql.ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    java.util.UUID id = java.util.UUID.fromString(rs.getString(1));
                    String l = rs.getString(2), d = rs.getString(3);
                    if (l != null && LANGUAGES.containsKey(l)) chosen.put(id, l);
                    if (d != null && LANGUAGES.containsKey(d)) detected.put(id, d);
                }
            }
            return null;
        });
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
        return rawIn("de", key, ph);
    }

    /** Roh-Text in der Sprache des Empfängers. */
    public String raw(CommandSender to, String key, String... ph) {
        return rawIn(language(to), key, ph);
    }

    /** Roh-Text in einer bestimmten Sprache – fehlt der Schlüssel: Englisch, dann Deutsch. */
    public String rawIn(String language, String key, String... ph) {
        Configuration cfg = c();
        Object o = null;
        if (!"de".equals(language)) {
            YamlFile t = translations.get(language);
            if (t != null && (o = t.get().get(key)) != null) cfg = t.get();
            if (o == null && !"en".equals(language) && (t = translations.get("en")) != null && (o = t.get().get(key)) != null) cfg = t.get();
        }
        if (o == null) {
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

    /** An mehrere Spieler senden – jeder in seiner Sprache. */
    public void broadcast(java.util.function.Predicate<ProxiedPlayer> filter, String key, String... ph) {
        if (!has(key)) return;
        for (ProxiedPlayer p : net.md_5.bungee.api.ProxyServer.getInstance().getPlayers()) {
            if (filter == null || filter.test(p)) sendRaw(p, raw(p, key, ph));
        }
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
            if (l != null && LANGUAGES.containsKey(l)) chosen.put(id, l);
            else chosen.remove(id);
            if (plugin.bridge() != null) plugin.bridge().language(p);
        });
    }

    /** Beim Verlassen: nichts löschen (Sprache wird für den Ban-Bildschirm gebraucht) */
    public void forget(java.util.UUID id) {
    }

    public void registerLanguageCommand(de.crafterteam.bungeesystem.BungeeSystem plugin) {
        plugin.command("language", n -> new de.crafterteam.bungeesystem.command.Cmd(plugin, n, null) {
            @Override
            protected void run(CommandSender s, String[] args) {
                ProxiedPlayer p = player(s);
                if (p == null) return;
                String l = args.length == 0 ? "" : args[0].toLowerCase(java.util.Locale.ROOT);
                String code = switch (l) {
                    case "de", "deutsch", "german" -> "de";
                    case "en", "english", "englisch" -> "en";
                    case "it", "italiano", "italienisch", "italian" -> "it";
                    case "zh", "cn", "chinese", "chinesisch", "中文" -> "zh";
                    case "auto", "automatisch" -> "";
                    default -> null;
                };
                if (code == null || !code.isEmpty() && !code.equals("de") && !translations.containsKey(code)) {
                    Messages.this.send(p, "language.usage", "cmd", getName(), "current", LANGUAGES.get(language(p)),
                            "languages", String.join(", ", available()));
                    return;
                }
                if (code.isEmpty()) chosen.remove(p.getUniqueId());
                else chosen.put(p.getUniqueId(), code);
                plugin.db().run(con -> Database.exec(con, "update bs_players set language = ? where uuid = ?", code, p.getUniqueId().toString()));
                if (plugin.bridge() != null) plugin.bridge().language(p);
                Messages.this.send(p, "language.changed", "language", LANGUAGES.get(language(p)) + (code.isEmpty() ? " (auto)" : ""));
            }

            @Override
            protected List<String> complete(CommandSender s, String[] args) {
                java.util.List<String> opts = new java.util.ArrayList<>(available());
                opts.add("auto");
                return args.length == 1 ? filter(args[0], opts.toArray(new String[0])) : List.of();
            }
        });
    }

    public java.util.List<String> available() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String code : LANGUAGES.keySet()) if (code.equals("de") || translations.containsKey(code)) out.add(code);
        return out;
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

    /** Fertiger Text in einer bestimmten Sprache (z. B. Ban-Bildschirm beim Login). */
    public String legacyIn(String language, String key, String... ph) {
        return Text.color(rawIn(language, key, ph));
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
