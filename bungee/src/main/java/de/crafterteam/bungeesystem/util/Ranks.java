package de.crafterteam.bungeesystem.util;

import de.crafterteam.bungeesystem.BungeeSystem;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.config.Configuration;

import java.lang.reflect.Method;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Alle Ränge des Netzwerks – aus LuckPerms (alle Gruppen, nach Gewicht sortiert) oder, ohne LuckPerms,
 * aus discordlink.groups / chat.format.groups. Mit Anzeigename und Farben aus dem Prefix (für den Discord-Bot).
 */
public final class Ranks {

    public record Rank(String name, String display, int weight, List<String> colors) { }

    private static final Map<Character, String> LEGACY = Map.ofEntries(
            Map.entry('0', "#000000"), Map.entry('1', "#0000AA"), Map.entry('2', "#00AA00"), Map.entry('3', "#00AAAA"),
            Map.entry('4', "#AA0000"), Map.entry('5', "#AA00AA"), Map.entry('6', "#FFAA00"), Map.entry('7', "#AAAAAA"),
            Map.entry('8', "#555555"), Map.entry('9', "#5555FF"), Map.entry('a', "#55FF55"), Map.entry('b', "#55FFFF"),
            Map.entry('c', "#FF5555"), Map.entry('d', "#FF55FF"), Map.entry('e', "#FFFF55"), Map.entry('f', "#FFFFFF"));
    private static final Map<String, String> NAMED = Map.ofEntries(
            Map.entry("black", "#000000"), Map.entry("dark_blue", "#0000AA"), Map.entry("dark_green", "#00AA00"),
            Map.entry("dark_aqua", "#00AAAA"), Map.entry("dark_red", "#AA0000"), Map.entry("dark_purple", "#AA00AA"),
            Map.entry("gold", "#FFAA00"), Map.entry("gray", "#AAAAAA"), Map.entry("dark_gray", "#555555"),
            Map.entry("blue", "#5555FF"), Map.entry("green", "#55FF55"), Map.entry("aqua", "#55FFFF"), Map.entry("red", "#FF5555"),
            Map.entry("light_purple", "#FF55FF"), Map.entry("yellow", "#FFFF55"), Map.entry("white", "#FFFFFF"));
    private static final Pattern COLOR = Pattern.compile(
            "[&§]#([0-9a-fA-F]{6})|[&§]x(?:[&§]([0-9a-fA-F])){6}|[&§]([0-9a-fA-F])|#([0-9a-fA-F]{6})|<(black|dark_blue|dark_green|dark_aqua|dark_red|dark_purple|gold|gray|dark_gray|blue|green|aqua|red|light_purple|yellow|white)>");
    private static final Pattern HEX_X = Pattern.compile("[&§]x((?:[&§][0-9a-fA-F]){6})");

    private Ranks() { }

    /** Alle Ränge, höchster zuerst. default/Spieler wird weggelassen. */
    public static List<Rank> all(BungeeSystem plugin) {
        List<Rank> out = fromLuckPerms();
        if (out == null) {
            out = new ArrayList<>();
            Configuration chat = plugin.config().getSection("chat.format.groups");
            Set<String> names = new LinkedHashSet<>();
            for (String g : plugin.config().getStringList("discordlink.groups")) names.add(g.toLowerCase(Locale.ROOT));
            for (String g : chat.getKeys()) names.add(g.toLowerCase(Locale.ROOT));
            int w = names.size();
            for (String n : names) {
                String prefix = chat.contains(n) ? chat.getString(n + ".prefix", "") : "";
                out.add(new Rank(n, display(n, null, prefix), w--, colors(prefix)));
            }
        }
        out.removeIf(r -> r.name().equals("default"));
        return out;
    }

    /** Rang-Namen für die Discord-Rollen: discordlink.groups, sonst alle Ränge */
    public static List<String> names(BungeeSystem plugin) {
        List<String> out = new ArrayList<>();
        for (Rank r : all(plugin)) out.add(r.name());
        return out;
    }

    private static List<Rank> fromLuckPerms() {
        if (ProxyServer.getInstance().getPluginManager().getPlugin("LuckPerms") == null) return null;
        try {
            Object lp = Class.forName("net.luckperms.api.LuckPermsProvider").getMethod("get").invoke(null);
            Object gm = call(lp, "getGroupManager");
            List<Rank> out = new ArrayList<>();
            for (Object g : (Collection<?>) call(gm, "getLoadedGroups")) {
                String name = (String) call(g, "getName");
                Object meta = call(call(g, "getCachedData"), "getMetaData");
                String prefix = Objects.toString(call(meta, "getPrefix"), "");
                OptionalInt weight = (OptionalInt) call(g, "getWeight");
                out.add(new Rank(name, display(name, (String) call(g, "getDisplayName"), prefix),
                        weight.orElse(0), colors(prefix)));
            }
            out.sort(Comparator.comparingInt(Rank::weight).reversed().thenComparing(Rank::name));
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Anzeigename: LuckPerms-Displayname, sonst Text des Prefix vor „•“/„┃“/„|“/„»“, sonst Gruppenname */
    static String display(String name, String displayName, String prefix) {
        String d = rawDisplay(name, displayName, prefix);
        return switch (d.toLowerCase(Locale.ROOT)) {
            case "youtuber" -> "YouTuber";
            case "kek" -> "Kek";
            default -> d;
        };
    }

    private static String rawDisplay(String name, String displayName, String prefix) {
        if (displayName != null && !displayName.isBlank() && !displayName.equalsIgnoreCase(name))
            return strip(displayName).replace('_', ' ').trim();
        String cap = name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
        String text = strip(prefix).split("[•┃|»:\\]●▪]", 2)[0].replace("[", "").trim();
        if (text.isBlank() || text.length() > 24) return cap;
        String lower = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9+äöü]", "");
        // Kürzel wie SUP/MOD/DEV → voller Gruppenname (Supporter, Moderator, Developer)
        if (!lower.equals(name) && name.startsWith(lower) && !lower.endsWith("+")) return cap;
        // GROSSBUCHSTABEN → Normalschreibung (VIP bleibt VIP)
        if (text.equals(text.toUpperCase(Locale.ROOT)) && text.replaceAll("[^A-ZÄÖÜ]", "").length() > 3) {
            StringBuilder sb = new StringBuilder();
            for (String w : text.toLowerCase(Locale.ROOT).split(" ")) {
                if (!w.isEmpty()) sb.append(sb.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
            return sb.toString();
        }
        return text;
    }

    static String strip(String s) {
        return s == null ? "" : s.replaceAll("<[^>]*>", "").replaceAll("[&§]#[0-9a-fA-F]{6}", "")
                .replaceAll("[&§]x([&§][0-9a-fA-F]){6}", "").replaceAll("[&§][0-9a-fk-orA-FK-OR]", "").trim();
    }

    /** Farben im Prefix (max. 2, ohne Grau/Schwarz-Trenner) */
    static List<String> colors(String prefix) {
        List<String> out = new ArrayList<>();
        if (prefix == null) return out;
        String p = HEX_X.matcher(prefix).replaceAll(m -> "&#" + m.group(1).replaceAll("[&§]", ""));
        Matcher m = COLOR.matcher(p);
        while (m.find() && out.size() < 2) {
            String hex = m.group(1) != null ? "#" + m.group(1) : m.group(3) != null ? LEGACY.get(Character.toLowerCase(m.group(3).charAt(0)))
                    : m.group(4) != null ? "#" + m.group(4) : m.group(5) != null ? NAMED.get(m.group(5)) : null;
            if (hex == null) continue;
            hex = hex.toUpperCase(Locale.ROOT);
            if (hex.equals("#555555") || hex.equals("#000000") || hex.equals("#AAAAAA") && !out.isEmpty()) continue;
            if (!out.contains(hex)) out.add(hex);
        }
        return out;
    }

    private static Object call(Object target, String method, Object... args) throws Exception {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(method) && m.getParameterCount() == args.length) {
                m.setAccessible(true);
                return m.invoke(target, args);
            }
        }
        throw new NoSuchMethodException(method);
    }
}
