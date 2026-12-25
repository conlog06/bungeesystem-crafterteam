# BungeeSystem – CrafterTeam

Netzwerk-System für **BungeeCord** (1.21 – 26.x, Java 21): Ban/Mute/Report, Freunde/Party/Clan, Onlinezeit, Chat & CMDBlock.
Arbeitet mit derselben MySQL-Datenbank wie das [LobbySystem](https://github.com/conlog06/lobbysystem-claude) und
[MissileWars](https://github.com/conlog06/missile-wars).

**Download:** [Releases → latest](https://github.com/conlog06/bungeesystem-crafterteam/releases/tag/latest) (wird bei jedem Push auf `main` gebaut)

| Datei | Wohin |
|---|---|
| `BungeeSystem-x.jar` | `plugins/` des **BungeeCord-Proxys** |
| `BungeeSystemAddon-x.jar` | `plugins/` jedes **Paper-Servers**, auf dem die GUIs (Reports, Strafen) gehen sollen |

## Neu in 1.13.0
- Der Proxy meldet seine Version an die Update-Übersicht der Lobby (`/lobbysystem versionen`, LobbySystem ab 2.37).
- Das Netzwerk-Pack kommt mit LobbySystem 2.37 auch auf Spielservern an – `resourcepack.url` hier einfach leer lassen.

## Neu in 1.12.4 – Discord-Bot
- Bot-Aktion `month-report` (neue/aktive Spieler, Bans, Mutes, Kicks, Warns, Reports, Tickets, Shop-Käufe eines Zeitraums) für den Monatsbericht
- Freundeslisten verknüpfter Spieler gehen an den Bot (Freunde-Alarm per DM)

## Neu in 1.12.3
- **Votes direkt am Proxy:** Ist NuVotifier auf dem BungeeCord installiert, gehen Votes sofort an den Discord-Bot – auch wenn niemand auf der Lobby ist. Doppelte Meldungen (Proxy + Lobby) werden zusammengefasst.

## Neu in 1.12.2
- Server-Status für den Discord-Alarm per echtem Ping (alle 30 s, offline erst nach 3 Fehlversuchen) – leere Server gelten nicht mehr fälschlich als offline

## Neu in 1.12.1
- Versionsnummer korrigiert: enthält alles aus 1.12.0 (Discord-Bot) und 1.11.3 (`/rankinfo` mit Rang-Vorteilen)

## Neu in 1.12.0 – Discord-Bot
- Bot-Aktionen `player-info` (Profil für `/stats`) und `top` (Bestenlisten: Onlinezeit, Coins, Level, Elo, Siege)
- Clans mit verknüpften Mitgliedern und die Sprache verknüpfter Spieler gehen an den Bot (Clan-Rollen, Bot-Sprache)
- Server-Status pro Server (`up`) für den Ausfall-Alarm, Shop-Käufe (`/store announce`) als Ereignis für Discord

## Neu in 1.11.1 – Discord-Bot
- **Chat-Brücke:** Ingame-Chat, Team- und Admin-Chat gehen ans Dashboard (für den Discord-Bot); Nachrichten aus Discord erscheinen ingame (`webpanel.discord-chat-format`)
- **Votes** (vom LobbySystem 2.29.2 gemeldet) gehen an den Bot – für Vote-Erinnerung & Bestenliste
- Neue Bot-Aktionen: `chat-send`, `coins-add` (Gewinnspiele, Discord-Level), `rank-add` (angenommene Bewerbungen, über LuckPerms), `ban-info` (Entbannungsanträge)
- Aktive Bans/Mutes von Spielern mit verknüpftem Discord gehen an den Bot (Discord-Timeout)

## Neu in 1.10.2 (Rang-Namen aus Prefixen wie „&a&lVIP &8• &a“ sauber erkannt)

## Neu in 1.10.1
- **Alle Ränge an den Discord-Bot:** Das Dashboard bekommt alle LuckPerms-Gruppen (Gewicht, Anzeigename, Farben aus dem Prefix). Der Bot legt mit `/rollen-erstellen` für jeden Rang eine Rolle an und vergibt sie bei `/verify` (`discordlink.all-groups: true`)

## Neu in 1.10.0 – Sprachen
- **Italienisch & Chinesisch** neben Deutsch und Englisch (`messages_it.yml`, `messages_zh.yml`), Englisch jetzt vollständig
- **Sprache stabiler:** gewählte Sprache (`/language de|en|it|zh|auto`) gilt jetzt netzwerkweit (wird an Lobby & Spielserver gemeldet), Client-Sprache wird erkannt und gemerkt – auch direkt nach dem Login, bevor der Client seine Sprache meldet
- **Jeder in seiner Sprache:** Team-Meldungen, Party-/Clan-Nachrichten, Broadcasts, Umfragen, JoinMe, Mute-Hinweise und der **Ban-Bildschirm** beim Login
- Fehlende Übersetzungen: Sprache → Englisch → Deutsch; nicht unterstützte Client-Sprachen bekommen Englisch (`language.fallback`)

## Neu in 1.9.0
- **Discord-Verknüpfung** für den CrafterTeam-Bot (`conlog06/discordbot-ct`): ingame `/link` → Code → in Discord `/verify <Code>`. Die LuckPerms-Gruppen aus `discordlink.groups` werden gemeldet, der Bot vergibt passende Rollen. Bot-Befehle (Ban, Mute, Kick …) laufen über das externe Dashboard

## Neu in 1.8.1
- **Externes Dashboard (Render):** Repo `conlog06/dashboard-ct` auf Render deployen, dann `webpanel.remote` in der config.yml ausfüllen – der Proxy meldet sich selbst dort (nur ausgehend, kein offener Port, Datenbank bleibt privat). Team-Login mit Name + Passwort, HTTPS, alle Aktionen wie im lokalen Dashboard

## Neu in 1.8.0
- **Team-2FA (TOTP):** Wer `bungeesystem.2fa.required` hat, muss nach dem Login einen Code aus einer Authenticator-App eingeben (`/2fa setup`, dann `/2fa <Code>`). Bis dahin: keine Befehle, kein Chat, keine Proxy-Rechte, kein Serverwechsel, keine GUI-Befehle. Gleiche IP innerhalb von 7 Tagen = kein Code. Zurücksetzen: `/2fa reset <Spieler>`
- **Web-Dashboard mit Aktionen:** Bannen (mit Vorlagen), Muten, Kicken, Verwarnen, Entbannen/Entmuten, Reports schließen, Tickets beantworten/schließen. Eigene Zugänge pro Teammitglied (`webpanel.accounts`), der Name steht als „Von“ bei der Strafe. Pro Server **TPS, MSPT, RAM, Chunks, Entities** (Addon auf den Spielservern nötig)
- **Shop/Tebex:** `store coins|rank|announce` als Befehle im Tebex-Paket, Rang über LuckPerms-Vorlage, Kaufmeldung im Chat & Discord, Log in `bs_store_log`, `/store` zeigt den Shop-Link
- **Englisch:** Spieler mit nicht-deutscher Client-Sprache bekommen die Texte aus `messages_en.yml` (fehlende → Deutsch), `/language de|en|auto`
- **Bedrock (Geyser/Floodgate):** wird erkannt (mit oder ohne Floodgate-API), bekommt kein Java-Ressourcenpaket, im Dashboard markiert

## Neu in 1.6.0

- **Clan-Farbe** `/clan color <Farbe|#hex>` (Leader): gelb, gold, rot, dunkelrot, pink, lila, blau, dunkelblau, türkis, dunkeltürkis, grün, dunkelgrün, weiß, grau – Hex mit `bungeesystem.clan.hexcolor` bzw. `lobbysystem.clan.hexcolor`. Farbe gilt im Chat, im Tab (Addon/LobbySystem/WorldEvolution) und im Lobby-Scoreboard.
- **Clanbank & Clantresor** `/clan bank` · `/clan tresor` – nur auf WorldEvolution-Servern (dort `/clanbank`, `/clantresor`).
- **Mehr Freund-Einstellungen** `/friend settings`: Anfragen, Party-Einladungen, Online-Meldungen, **Nachrichten von allen**, **Nachspringen erlauben**, **Server sichtbar**, **Clan-Einladungen** (auch im Lobby-Menü).
- **LuckPerms-Vorlage** `plugins/BungeeSystem/luckperms-vorlage.txt` mit allen Gruppen (VIP … Owner, Mallaga, Kek), Gewichtung, Vererbung, Prefixen und allen BungeeSystem-/LobbySystem-Rechten. Ausführen mit `/bungeesystem lpsetup` (LuckPerms-Bungee nötig).

## Funktionen

### Ban / Mute / Report
- **Vorlagen** in der `config.yml` (`/ban <Spieler> <ID>`), eigene Gründe mit `bungeesystem.ban.custom`
  (`/ban <Spieler> <Dauer> <Grund>`, Dauer z. B. `30m`, `12h`, `7d`, `2w`, `1mo`, `perm`)
- **Eskalation:** gleiche Vorlage erneut → doppelte Dauer, ab dem 4. Ban permanent
- **IP-Sperre:** bei einem Ban wird die IP blockiert – kein Umgehen mit Zweitaccount (Team wird benachrichtigt)
- **Alle Nachrichten editierbar** in der `messages.yml` (inkl. Ban-Screen, Klick-Buttons, Hex-Farben)
- **Report-GUI** mit allen offenen Reports (Addon): Linksklick = annehmen & hinspringen, Rechtsklick = schließen,
  Shift-Klick = Straf-GUI. Ohne Addon: klickbare Liste im Chat
- **Straf-GUI** `/punish <Spieler>` mit allen Vorlagen, Entbannen, Entmuten, Kicken, Check & History
- `/check` zeigt Status, Onlinezeit, aktive Strafen, IP & Accounts mit gleicher IP; `/history` alle Bans, Mutes & Kicks
- **Übernimmt das alte BanSystem:** die Tabellen `bs_bans`, `bs_mutes`, `bs_kicks` werden weiterverwendet und nur um neue Spalten ergänzt

### Notify
- `/notify` – Benachrichtigungen für `ban`, `mute`, `kick`, `report`, `chat` einzeln an/aus (wird gespeichert)

### Freunde / Party / Clan
- **Freunde:** Anfragen mit Klick-Buttons, Liste mit Server & Buttons (Nachspringen, Nachricht, Party), Online-/Offline-Meldung,
  `/friend msg`, Anfragen & Meldungen abschaltbar, Limit (Premium mehr)
- **Privatnachrichten:** `/msg`, `/r` (optional nur an Freunde), Spy für das Team
- **Party:** einladen, Leader übergeben, kicken, **Mitglieder folgen dem Leader auf jeden Server**, `/party warp`, Party-Chat `/pc`
- **Clan:** gründen gegen Coins (LobbySystem-Guthaben), Tag, Rollen (Leader/Moderator/Mitglied), Clan-Chat `/cc`,
  **Clantag hinter dem Namen in der Tab-Liste** (Addon bzw. LobbySystem/MissileWars) und im Chat-Format
- Gleiche Tabellen wie im LobbySystem → das Social-Menü in der Lobby zeigt alles weiter an

### Onlinezeit
- `/onlinetime [Spieler]`, `/onlinetime top` – netzwerkweit vom Proxy gezählt
- Im **LobbySystem-Scoreboard**: Platzhalter `{onlinetime}` · PlaceholderAPI `%lobbysystem_onlinetime%` bzw. `%bungeesystem_onlinetime%` (Addon)

### Chat
- **Anti-Spam:** Cooldown + Sperre für Nachrichten, die einer der letzten zu X % ähneln (Levenshtein)
- **Filter:** IPs, Domains (mit Whitelist) und eigene Wörter (auch `h4ck3r`-Schreibweisen) – sperren oder zensieren
- **Caps-Sperre**, **Globalmute** (`/globalmute [Server]`), **Chat leeren** (`/chatclear [Server|global]`)
- **Persönlicher Chat-Schalter** `/chat` (Permission `bungeesystem.chat.toggle`)
- **@Erwähnungen** – der Name wird für den markierten Spieler hervorgehoben + Hinweis in der Actionbar
- **Chat-Format** vollständig anpassbar (`{clan}{prefix}{name}{suffix} » {message}`), Prefix aus **LuckPerms** oder eigenen Gruppen
- **Server-Routing** (`routing`): Beim Betreten immer in die leerste Lobby. Wird ein Server gestoppt, stürzt ab oder kickt einen Spieler → Lobby statt Verbindungsabbruch (Ausnahmen über `kick-ignore`). Ist der Server wieder da, kommt ein [Zurück]-Button (`/rejoin`) oder automatische Rückkehr (`auto-return`). Team & Discord werden bei Ausfall/Neustart informiert, `/serverstatus` zeigt alle Server. Spieler können im LobbySystem „Direkt auf WorldEvolution“ einschalten (offline → Lobby)
- **Auto-Mod:** Verstöße (Filter, Spam, Wiederholung, Caps) geben Punkte – ab `automod.mute-at-points` im Zeitfenster automatischer Mute mit steigender Dauer (10m → 1h → 6h → 1d), Warnung kurz vorher, Team wird benachrichtigt. Bypass: `bungeesystem.automod.bypass`
- **CMDBlock:** einzelne Befehle (`/pl`, `/ver`, `bukkit:…`) sperren, Bypass mit Permission

> **Chat-Format & MissileWars:** Server in `chat.format.ignored-servers` (Standard `MissileWars*`) behalten ihr eigenes Format –
> so funktioniert der Teamchat weiter. Mute, Globalmute, Spam- & Wortfilter gelten trotzdem überall.
> Wer in der Lobby die Rang-Badges aus dem Ressourcenpaket im Chat behalten will, trägt dort `Lobby*` ein.

### Team-Tools
- **TeamChat** `/tc` · **AdminChat** `/ac` · **TeamOnline** `/teamonline` · **JoinTo** `/jointo` · **WhereIs** `/whereis`
- **Warn** `/warn add|remove|list` – ab `warn.max` Verwarnungen automatisch Ban (Vorlage oder Dauer einstellbar)
- **Exemption** `/ea <Spieler> <ban|mute> <50%|7d>` – Bans & Mutes verkürzen
- **StaffStats** `/staff <Name> [7d]` – Bans, Mutes, Kicks, Warns, erledigte Reports eines Teammitglieds
- **Support** `/support [Anliegen]` – Team nimmt an (`/support accept`), beide schreiben im privaten Support-Raum
- **BugReport** `/bugreport <Server> <Text>` – Team: `list`, `info|accept|deny <ID>`; angenommene Bugs bringen Coins
- **Tickets** `/ticket create <Anliegen>` – Verlauf in der Datenbank, Antworten kommen auch an, wenn der Spieler offline war (Hinweis beim Join). Team (`bungeesystem.ticket.manage`): `list all`, `view|claim|reply|close <ID>`
- **Web-Dashboard** (`modules.webpanel: true`) – Browser-Übersicht mit Online-Spielern, Servern, 24-h-Verlauf, letzten Bans/Mutes, offenen Reports & Tickets. Token-geschützt, Link per `/bsys web`. Port (Standard 8166) nur fürs Team freigeben
- `/history <Spieler> clear` löscht erledigte Einträge (aktive Strafen bleiben)

### Netzwerk
- **Wartung** `/wartung on|off|set 10d|add|remove|list` – eigene MOTD, Kick-Screen, Release-Countdown in der Serverliste,
  Zutritt nur über die Whitelist (keine Permission – trag dich selbst ein!)
- **MOTD** `/motd normal|wartung 1|2 <Text>` mit `[>]` » · `[o]` ● · `[*]` ✦ · `[|]` ┃ und Hex-Farben
- **Hub** `/hub`, `/lobby`, `/l` – leerste Lobby; in einer Lobby teleportiert das LobbySystem zum Spawn
- **WorldEvolution** `/skyblock` (`/sb`), `/citybuild` (`/cb`), `/worldevolution` (`/wev`) – verbindet auf den leersten `WorldEvolution*`-Server (`worldevolution.servers`) und schickt das Ziel an das [WorldEvolution-Plugin](https://github.com/conlog06/worldevolution): direkt auf die Insel bzw. aufs Grundstück, ohne Profil die Startwahl, gesperrte Welt → Freischalt-Menü. Auch auf dem WE-Server selbst nutzbar (kein Reconnect)
- **Server-Befehle** (`/bauserver`, `/devserver` … frei in `server-commands`)
- **Broadcast** `/bc` · **AutoBroadcast** (Liste, Intervall, zufällig) · **Help** `/help` (Seiten) · **Links** `/dc`, `/ts`, `/web`, `/forum`
- **Ping** `/ping` · **Online** `/online` · **WhereAmI** `/whereami` · **DebugReset** `/debugreset` (Online-Status nach Absturz bereinigen)
- **Module** `/bsys modules list|enable|disable|reload` – Module bis zum Neustart an-/ausschalten

### Community
- **Umfragen** `/poll create <Sekunden> <Frage>`, Abstimmen per Klick, `/poll close|info`
- **JoinMe** `/joinme` – Nachricht mit dem Kopf des Spielers (8×8 Pixel) und Klick zum Nachjoinen
- **Advert** `/advert <Name>` – wer dich geworben hat bekommt Coins, du auch (IP- & Zeit-Schutz)
- **Coins** `/coins [add|remove|set|get]` – das gemeinsame LobbySystem/MissileWars-Guthaben
- **RankInfo** `/rankinfo [Rang]` – Name, Prefix, Suffix, Gewicht (LuckPerms)
- **Chat-Befehle** `/chat globalmute|clear [Spieler]|filter list|add|remove`

### Discord & TeamSpeak (in der config einschalten)
- **Discord** über Webhooks (kein Bot nötig): Status-Nachricht mit MOTD, Spielerzahl & Servern, die sich selbst aktualisiert,
  und Log-Embeds bei Ban, Mute, Kick (Typen wählbar)
- **TeamSpeak-Supportbot** über ServerQuery: `/tsbot open|close`, im TS per Privatnachricht `!open`, `!close`, `!notify`, `!ruhe`
- **TeamSpeak-Verify** `/tsverify` → Code im TS → `/tsverify <Code>` → Servergruppe + Beschreibung = Minecraft-Name;
  `/tsverify delete`, `/tsverify remove <Spieler>`

### Ressourcenpaket (netzwerkweit)
- Das LobbySystem hostet das Pack (Icons, Rang-Badges, Menü-Items), der Proxy verteilt es: In der Lobby schickt es das LobbySystem,
  auf MissileWars & allen anderen Servern das **Addon** – mit derselben Pack-ID, geladen wird es **nur einmal pro Sitzung**
- Eigene URL möglich: `resourcepack.url` + `sha1` in der `config.yml`; `required: true` = Pflicht (Ablehnen → Kick)
- Leere Server werden angepingt → im Lobby-Navigator „Online" auch ohne Spieler

## Installation

1. `BungeeSystem-x.jar` in den Proxy, `BungeeSystemAddon-x.jar` in alle Paper-Server.
2. Proxy starten → `plugins/BungeeSystem/config.yml`: **MySQL-Daten der Lobby-Datenbank** eintragen.
3. Proxy neu starten. LobbySystem (ab 2.5) und MissileWars (ab 2.10) erkennen das BungeeSystem automatisch.
4. Optional: Gründe, Befehlsnamen (`commands:`), Chat-Format in der `config.yml`, Texte in der `messages.yml` anpassen →
   `/bungeesystem reload`.

## Befehle

| Befehl | Permission | Beschreibung |
|---|---|---|
| `/ban <Spieler> [ID \| Dauer Grund]` | `bungeesystem.ban` | Bannen (ohne ID: GUI / Gründe-Liste) |
| `/mute <Spieler> [ID \| Dauer Grund]` | `bungeesystem.mute` | Muten |
| `/unban`, `/unmute <Spieler>` | `bungeesystem.unban`, `.unmute` | Strafe aufheben |
| `/kick <Spieler> [Grund]` | `bungeesystem.kick` | Kicken |
| `/ticket create\|list\|view\|reply\|close` | – (Team: `bungeesystem.ticket.manage`) | Ticket-System |
| `/bsys web` | `bungeesystem.admin` | Link zum Web-Dashboard |
| `/punish <Spieler>` (`/bansystem`) | `bungeesystem.punish.gui` | Straf-GUI |
| `/check <Spieler>` | `bungeesystem.check` (`.ip` für IP & Alts) | Spieler-Infos |
| `/history <Spieler>` | `bungeesystem.history` | Straf-History |
| `/banreasons` | `bungeesystem.ban` | Vorlagen anzeigen |
| `/report <Spieler> <Grund>` | – | Spieler melden |
| `/reports`, `/report accept\|close <ID>` | `bungeesystem.report.manage` | Reports bearbeiten |
| `/notify [Typ\|all]` | `bungeesystem.notify` + `bungeesystem.notify.<typ>` | Benachrichtigungen |
| `/friend …` (`/f`) | – | Freunde |
| `/msg`, `/r` | – | Privatnachrichten |
| `/party …` (`/p`), `/pc` | – | Party |
| `/clan …`, `/cc` | – | Clan |
| `/onlinetime [Spieler\|top]` | `bungeesystem.onlinetime` (`.others`) | Onlinezeit |
| `/globalmute [Server]` | `bungeesystem.chat.globalmute` | Chat aus/an |
| `/chatclear [Server\|global]` | `bungeesystem.chat.clear` | Chat leeren |
| `/chat` | `bungeesystem.chat.toggle` | Chat für sich selbst aus/an |
| `/bungeesystem reload\|info\|modules …` | `bungeesystem.admin` | Neu laden, Module schalten |
| `/tc`, `/ac` | `bungeesystem.teamchat`, `.adminchat` | Team-/Admin-Chat |
| `/teamonline` | – (`bungeesystem.team` = wird gelistet) | Team online |
| `/jointo`, `/whereis` | `bungeesystem.jointo`, `.whereis` | Nachspringen / finden |
| `/warn …` | `bungeesystem.warn` | Verwarnungen |
| `/ea <Spieler> <ban\|mute> <x%\|Zeit>` | `bungeesystem.exemption` | Strafe verkürzen |
| `/staff <Name> [Zeitraum]` | `bungeesystem.staffstats` | Team-Statistik |
| `/support …` | Team: `bungeesystem.support` | Support-Raum |
| `/bugreport …` | Team: `bungeesystem.bugreport.manage` | Bug melden |
| `/wartung …` | `bungeesystem.maintenance` | Wartung |
| `/motd …` | `bungeesystem.motd` | MOTD ändern |
| `/hub`, `/lobby`, `/l` | – | Zur Lobby |
| `/bc <Text>` | `bungeesystem.broadcast` | Rundnachricht |
| `/help`, `/dc`, `/ts`, `/web`, `/forum` | – | Hilfe & Links |
| `/ping [Spieler]`, `/online`, `/whereami` | `.ping.others`, `.online.servers` für Details | Infos |
| `/debugreset` | `bungeesystem.debug` | Online-Zähler bereinigen |
| `/poll …` | `bungeesystem.poll.create`, `.close` | Umfragen |
| `/joinme` | `bungeesystem.joinme` | JoinMe senden |
| `/advert <Name>` | – | Werber angeben |
| `/coins …` | Verwalten: `bungeesystem.coins.admin` | Coins |
| `/rankinfo [Rang]` | `bungeesystem.rankinfo` | Rang-Infos |
| `/tsbot open\|close` | `bungeesystem.tsbot` | TS-Support |
| `/tsverify …` | `remove`: `bungeesystem.tsverify.manage` | TS-Verify |


Alle Namen & Aliase sind in `config.yml → commands` änderbar (leere Liste = Befehl aus).

**Weitere Permissions:** `bungeesystem.ban.custom` / `.mute.custom` (eigene Gründe), `bungeesystem.ban.permanent`,
`bungeesystem.ban.override` (bestehenden Ban überschreiben), `bungeesystem.punish.protected` (kann nicht bestraft werden) und
`.protected.bypass`, `bungeesystem.report.bypass` (kein Cooldown), `bungeesystem.report.protected`,
`bungeesystem.chat.bypass` (Spam/Caps), `bungeesystem.chat.filter.bypass`, `bungeesystem.chat.color`,
`bungeesystem.chat.globalmute.bypass`, `bungeesystem.chat.clear.bypass`, `bungeesystem.cmdblock.bypass`,
`bungeesystem.msg.spy`, `bungeesystem.msg.bypass`, `bungeesystem.friends.premium`, `bungeesystem.party.premium`,
`bungeesystem.clan.free`, `bungeesystem.friends.jump.bypass`, `bungeesystem.history.clear`, `bungeesystem.chat.filter.manage`,
`bungeesystem.joinme.bypass`, `bungeesystem.server.<name>` (Server-Befehle).

> **Nicht enthalten:** NickModule – dafür müsste das Addon auf jedem Server das Spielerprofil (Name & Skin) umschreiben.
> Das TS-Verify setzt Gruppe & Beschreibung, aber kein Kopf-Icon (dafür bräuchte es den TS-Dateitransfer).

## Technik

- Kanal **`crafterteam:bungee`** (Plugin-Messaging) zwischen Proxy und Servern:
  `HELLO`, `ONLINETIME`, `CLANTAG`, `FRIEND_REFRESH`, `FRIEND_SETTINGS`, `COINS_TAKE`/`COINS_ADD`/`COINS_GET`/`COINS_RESULT`/`COINS_VALUE`, `SPAWN`, `GUI`, `RUN`, `ADDON`.
  Nachrichten von Clients auf diesem Kanal werden verworfen; Server dürfen nur BungeeSystem-Befehle im Namen
  des Spielers ausführen, über dessen Verbindung die Nachricht kam (Permissions werden normal geprüft).
- Coins für Clans: Der Proxy fragt zuerst den Server des Spielers (LobbySystem/MissileWars halten das Guthaben im Cache),
  antwortet keiner, wird direkt in `ls_players` abgebucht.
- Mehrere Proxys möglich: aktive Bans/Mutes werden jede Minute aus der DB synchronisiert.

## Build

```
mvn package
```
