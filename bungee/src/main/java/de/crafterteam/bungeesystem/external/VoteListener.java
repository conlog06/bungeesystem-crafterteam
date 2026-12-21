package de.crafterteam.bungeesystem.external;

import com.vexsoftware.votifier.bungee.events.VotifierEvent;
import com.vexsoftware.votifier.model.Vote;
import de.crafterteam.bungeesystem.web.WebEvents;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;

/**
 * Votes direkt am Proxy (NuVotifier auf BungeeCord) – für den Discord-Bot (Vote-Erinnerung, Bestenliste).
 * Wird nur registriert, wenn NuVotifier auf dem Proxy installiert ist.
 */
public final class VoteListener implements Listener {

    @EventHandler
    public void onVote(VotifierEvent e) {
        Vote v = e.getVote();
        if (v == null || v.getUsername() == null) return;
        WebEvents.vote(v.getUsername(), v.getServiceName() == null ? "" : v.getServiceName());
    }
}
