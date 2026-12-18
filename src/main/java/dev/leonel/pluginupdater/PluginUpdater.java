package dev.leonel.pluginupdater;

import dev.leonel.pluginupdater.command.PluginUpdaterCommand;
import dev.leonel.pluginupdater.modrinth.ModrinthClient;
import dev.leonel.pluginupdater.service.UpdateService;
import org.bukkit.plugin.java.JavaPlugin;

public final class PluginUpdater extends JavaPlugin {

    private UpdateService updateService;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        try {
            java.nio.file.Files.createDirectories(getDataFolder().toPath().resolve("backups"));
        } catch (java.io.IOException e) {
            getLogger().warning("No se pudo crear la carpeta de respaldos: " + e.getMessage());
        }

        ModrinthClient client = new ModrinthClient(this);
        this.updateService = new UpdateService(this, client);

        PluginUpdaterCommand command = new PluginUpdaterCommand(this, updateService);
        if (getCommand("pluginupdater") != null) {
            getCommand("pluginupdater").setExecutor(command);
            getCommand("pluginupdater").setTabCompleter(command);
        } else {
            getLogger().severe("Command 'pluginupdater' is missing from plugin.yml.");
        }

        getLogger().info("PluginUpdater habilitado. Usa /pu check para buscar actualizaciones.");
    }

    public UpdateService getUpdateService() {
        return updateService;
    }
}
