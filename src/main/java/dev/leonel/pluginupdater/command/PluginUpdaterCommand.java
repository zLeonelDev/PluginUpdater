package dev.leonel.pluginupdater.command;

import dev.leonel.pluginupdater.PluginUpdater;
import dev.leonel.pluginupdater.model.UpdateResult;
import dev.leonel.pluginupdater.service.UpdateService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class PluginUpdaterCommand implements org.bukkit.command.CommandExecutor, TabCompleter {

    private static final String PREFIX = "§8[§bPluginUpdater§8] §f";

    private final PluginUpdater plugin;
    private final UpdateService service;

    public PluginUpdaterCommand(PluginUpdater plugin, UpdateService service) {
        this.plugin = plugin;
        this.service = service;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("pluginupdater.command")) {
            sender.sendMessage(PREFIX + "§cNo tienes permiso para usar este comando.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender, label);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "check" -> handleCheck(sender, label);
            case "list" -> handleList(sender, label);
            case "update" -> handleUpdate(sender, label, args);
            case "restore" -> handleRestore(sender, label, args);
            default -> sendHelp(sender, label);
        }
        return true;
    }

    private void handleCheck(CommandSender sender, String label) {
        if (!sender.hasPermission("pluginupdater.check")) {
            noPermission(sender);
            return;
        }
        sender.sendMessage(PREFIX + "§7Verificando actualizaciones en Modrinth (Minecraft §f"
                + service.detectServerGameVersion() + "§7)...");
        service.refresh(true).thenAccept(count ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (count < 0) {
                        sender.sendMessage(PREFIX + "§eYa hay una verificacion en curso.");
                        return;
                    }
                    sender.sendMessage(PREFIX + "§a" + count + " actualizacion(es) disponible(s).");
                    sendUpdateList(sender);
                }));
    }

    private void handleList(CommandSender sender, String label) {
        if (!sender.hasPermission("pluginupdater.check")) {
            noPermission(sender);
            return;
        }
        if (!service.isFresh()) {
            sender.sendMessage(PREFIX + "§7Ejecuta §f/" + label + " check§7 primero.");
            return;
        }
        sendUpdateList(sender);
    }

    private void handleUpdate(CommandSender sender, String label, String[] args) {
        if (!sender.hasPermission("pluginupdater.update")) {
            noPermission(sender);
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(PREFIX + "§cUso: /" + label + " update <plugin|all>");
            return;
        }

        if (args[1].equalsIgnoreCase("all")) {
            sender.sendMessage(PREFIX + "§7Actualizando todos los plugins con actualizaciones disponibles...");
            // El servicio reporta el progreso plugin por plugin.
            service.updateAll(sender).thenAccept(message -> respond(sender, message));
        } else {
            sender.sendMessage(PREFIX + "§7Actualizando §f" + args[1] + "§7...");
            service.update(sender, args[1]).thenAccept(message -> respond(sender, message));
        }
    }

    private void handleRestore(CommandSender sender, String label, String[] args) {
        if (!sender.hasPermission("pluginupdater.restore")) {
            noPermission(sender);
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(PREFIX + "§cUso: /" + label + " restore <plugin>");
            return;
        }
        service.restore(sender, args[1]).thenAccept(message -> respond(sender, message));
    }

    private void respond(CommandSender sender, String message) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            for (String line : message.split("\n")) {
                sender.sendMessage(PREFIX + line);
            }
        });
    }

    private void sendUpdateList(CommandSender sender) {
        List<UpdateResult> updates = service.getAvailableUpdates();
        if (updates.isEmpty()) {
            sender.sendMessage(PREFIX + "§aNo hay actualizaciones disponibles.");
            return;
        }
        sender.sendMessage(PREFIX + "§6Actualizaciones disponibles (§f" + updates.size() + "§6):");
        for (UpdateResult result : updates) {
            String newVersion = result.hasUpdate() && result.latestVersion().versionNumber() != null
                    ? result.latestVersion().versionNumber() : "?";
            String current = result.localVersion() != null ? result.localVersion() : "desconocida";
            sender.sendMessage(PREFIX + "§7- §f" + result.pluginName()
                    + " §8(§7" + current + "§8) §8→ §a" + newVersion);
        }
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(PREFIX + "§6Comandos:");
        sender.sendMessage(PREFIX + "§7/" + label + " check §f- verificar actualizaciones");
        sender.sendMessage(PREFIX + "§7/" + label + " list §f- listar actualizaciones disponibles");
        sender.sendMessage(PREFIX + "§7/" + label + " update <plugin|all> §f- actualizar uno o todos");
        sender.sendMessage(PREFIX + "§7/" + label + " restore <plugin> §f- restaurar respaldo");
        sender.sendMessage(PREFIX + "§8Alias: §7/pu§8, §7/pupdate");
    }

    private void noPermission(CommandSender sender) {
        sender.sendMessage(PREFIX + "§cNo tienes permiso para usar este subcomando.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("pluginupdater.command")) return List.of();

        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("check", "list", "update", "restore"));
            if (!sender.hasPermission("pluginupdater.check")) {
                subs.remove("check");
                subs.remove("list");
            }
            if (!sender.hasPermission("pluginupdater.update")) subs.remove("update");
            if (!sender.hasPermission("pluginupdater.restore")) subs.remove("restore");
            return StringUtil.copyPartialMatches(args[0], subs, new ArrayList<>());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("update")
                && sender.hasPermission("pluginupdater.update")) {
            List<String> names = new ArrayList<>(service.getAvailableUpdateNames());
            names.add("all");
            return StringUtil.copyPartialMatches(args[1], names, new ArrayList<>());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("restore")
                && sender.hasPermission("pluginupdater.restore")) {
            Set<String> names = service.getBackupPlugins();
            return StringUtil.copyPartialMatches(args[1], new ArrayList<>(names), new ArrayList<>());
        }

        return List.of();
    }
}
