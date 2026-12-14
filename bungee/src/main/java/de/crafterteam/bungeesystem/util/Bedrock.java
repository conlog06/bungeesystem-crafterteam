package de.crafterteam.bungeesystem.util;

import java.lang.reflect.Method;
import java.util.UUID;

/** Bedrock-Spieler (Geyser/Floodgate) erkennen – mit Floodgate-API, sonst an der Floodgate-UUID (00000000-0000-0000-…). */
public final class Bedrock {

    private static Object api;
    private static Method isFloodgate;

    static {
        try {
            Class<?> c = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            api = c.getMethod("getInstance").invoke(null);
            isFloodgate = c.getMethod("isFloodgatePlayer", UUID.class);
        } catch (Throwable ignored) {
            api = null;
        }
    }

    private Bedrock() {
    }

    public static boolean is(UUID id) {
        if (id == null) return false;
        if (api != null) {
            try {
                return (Boolean) isFloodgate.invoke(api, id);
            } catch (Throwable ignored) {
            }
        }
        return id.getMostSignificantBits() == 0L;
    }
}
