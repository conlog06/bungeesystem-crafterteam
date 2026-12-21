package de.crafterteam.bungeesystem.web;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ereignisse für das externe Dashboard bzw. den Discord-Bot (Chat-Brücke, Team-Chat, Votes).
 * Werden beim nächsten Push mitgeschickt; ohne Dashboard bleibt die Warteschlange klein.
 */
public final class WebEvents {

    private static final int MAX = 300;
    private static final ConcurrentLinkedQueue<String> QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger SIZE = new AtomicInteger();
    static volatile boolean enabled;

    private WebEvents() { }

    private static void add(String json) {
        if (!enabled) return;
        QUEUE.add(json);
        if (SIZE.incrementAndGet() > MAX && QUEUE.poll() != null) SIZE.decrementAndGet();
    }

    public static void chat(String name, String server, String message) {
        add("{\"type\":\"chat\",\"name\":" + WebPanel.q(name) + ",\"server\":" + WebPanel.q(server)
                + ",\"message\":" + WebPanel.q(message) + ",\"at\":" + System.currentTimeMillis() + "}");
    }

    /** Team-/Admin-Chat (channel = teamchat | adminchat) */
    public static void staff(String channel, String name, String message) {
        add("{\"type\":" + WebPanel.q(channel) + ",\"name\":" + WebPanel.q(name)
                + ",\"message\":" + WebPanel.q(message) + ",\"at\":" + System.currentTimeMillis() + "}");
    }

    public static void vote(String name, String service) {
        add("{\"type\":\"vote\",\"name\":" + WebPanel.q(name) + ",\"service\":" + WebPanel.q(service)
                + ",\"at\":" + System.currentTimeMillis() + "}");
    }

    /** Shop-Kauf (Tebex → /store announce) */
    public static void store(String name, String product) {
        add("{\"type\":\"store\",\"name\":" + WebPanel.q(name) + ",\"product\":" + WebPanel.q(product) + ",\"at\":" + System.currentTimeMillis() + "}");
    }

    static List<String> drain() {
        List<String> out = new ArrayList<>();
        String s;
        while ((s = QUEUE.poll()) != null) {
            SIZE.decrementAndGet();
            out.add(s);
        }
        return out;
    }

    static void requeue(List<String> events) {
        for (String e : events) {
            if (SIZE.get() >= MAX) break;
            QUEUE.add(e);
            SIZE.incrementAndGet();
        }
    }
}
