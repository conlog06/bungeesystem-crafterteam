package com.vexsoftware.votifier.bungee.events;

import com.vexsoftware.votifier.model.Vote;

/** Nur zum Kompilieren – zur Laufzeit liefert NuVotifier die echte Klasse. Landet NICHT im Plugin-Jar. */
public class VotifierEvent extends net.md_5.bungee.api.plugin.Event {
    public Vote getVote() { return null; }
}
