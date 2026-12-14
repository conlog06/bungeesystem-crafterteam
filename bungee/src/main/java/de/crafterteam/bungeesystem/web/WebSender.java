package de.crafterteam.bungeesystem.web;

import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.BaseComponent;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Befehle aus dem Web-Dashboard: Name = Dashboard-Konto, Antworten werden gesammelt und im Browser angezeigt. */
final class WebSender implements CommandSender {

    private final String name;
    final List<String> output = new CopyOnWriteArrayList<>();

    WebSender(String name) {
        this.name = name;
    }

    @Override
    public String getName() {
        return name;
    }

    private void add(String s) {
        output.add(s.replaceAll("§[0-9a-fk-orx]", ""));
    }

    @Override
    @Deprecated
    public void sendMessage(String message) {
        add(message);
    }

    @Override
    @Deprecated
    public void sendMessages(String... messages) {
        for (String m : messages) add(m);
    }

    @Override
    public void sendMessage(BaseComponent... message) {
        add(BaseComponent.toPlainText(message));
    }

    @Override
    public void sendMessage(BaseComponent message) {
        add(message.toPlainText());
    }

    @Override
    public Collection<String> getGroups() {
        return List.of("admin");
    }

    @Override
    public void addGroups(String... groups) {
    }

    @Override
    public void removeGroups(String... groups) {
    }

    /** Dashboard-Konten sind Admins (Token = Vollzugriff auf die erlaubten Aktionen). */
    @Override
    public boolean hasPermission(String permission) {
        return true;
    }

    @Override
    public void setPermission(String permission, boolean value) {
    }

    @Override
    public Collection<String> getPermissions() {
        return List.of("*");
    }
}
