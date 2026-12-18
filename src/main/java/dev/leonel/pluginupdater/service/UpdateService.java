package dev.leonel.pluginupdater.service;

import dev.leonel.pluginupdater.PluginUpdater;
import dev.leonel.pluginupdater.modrinth.ModrinthClient;
import dev.leonel.pluginupdater.model.UpdateResult;
import dev.leonel.pluginupdater.util.HashUtil;
import dev.leonel.pluginupdater.util.PluginMetaUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Servicio principal: descubre plugins instalados, consulta Modrinth por hash SHA-512,
 * y aplica las actualizaciones respaldando los jars anteriores.
 */
public class UpdateService {

    private static final DateTimeFormatter BACKUP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final PluginUpdater plugin;
    private final ModrinthClient client;

    /** nombre de archivo sin extension (lowercase) -> ruta del jar en plugins/ */
    private final Map<String, Path> pluginJars = new ConcurrentHashMap<>();
    /** nombre visible del plugin (lowercase) -> nombre de archivo sin extension */
    private final Map<String, String> pluginFileToName = new ConcurrentHashMap<>();
    /** nombre visible del plugin (lowercase) -> resultado del ultimo escaneo */
    private final Map<String, UpdateResult> results = new ConcurrentHashMap<>();
    /** nombres visibles (lowercase) con actualizacion en curso */
    private final Set<String> updatesInProgress = ConcurrentHashMap.newKeySet();

    private volatile boolean scanning = false;
    private volatile long lastScan = 0L;

    public UpdateService(PluginUpdater plugin, ModrinthClient client) {
        this.plugin = plugin;
        this.client = client;
    }

    // ------------------------------------------------------------------
    // Configuracion / deteccion
    // ------------------------------------------------------------------

    public String detectServerGameVersion() {
        String configured = plugin.getConfig().getString("game-version", "");
        if (configured != null && !configured.isBlank()) return configured.trim();

        String version = Bukkit.getMinecraftVersion();
        if (version == null || version.isBlank()) {
            version = Bukkit.getBukkitVersion().split("-")[0];
        }
        if (version == null) return null;

        version = version.trim().split("[-\\s]")[0].trim();
        if (!version.startsWith("1.") && !version.matches("\\d+\\.\\d+")) {
            plugin.getLogger().warning("No se pudo detectar la version del juego ('" + Bukkit.getBukkitVersion()
                    + "'). Usando '1.20.4'. Puedes ajustarlo en config.yml (game-version).");
            return "1.20.4";
        }
        return version;
    }

    public List<String> loaders() {
        List<String> configured = plugin.getConfig().getStringList("loaders");
        return configured.isEmpty() ? List.of("paper", "spigot", "bukkit") : configured;
    }

    public boolean stableOnly() {
        return plugin.getConfig().getBoolean("stable-only", true);
    }

    public Path pluginsFolder() {
        return plugin.getDataFolder().getParentFile().toPath();
    }

    public Path backupsFolder() {
        return plugin.getDataFolder().toPath().resolve("backups");
    }

    // ------------------------------------------------------------------
    // Escaneo
    // ------------------------------------------------------------------

    /**
     * Escanea todos los jars de plugins/ y consulta Modrinth.
     * Solo se logean resultados relevantes (actualizaciones y errores), no cada plugin.
     *
     * @return numero de actualizaciones disponibles, o -1 si ya hay un escaneo en curso
     */
    public CompletableFuture<Integer> refresh(boolean force) {
        if (scanning) {
            return CompletableFuture.completedFuture(-1);
        }
        scanning = true;
        return CompletableFuture.supplyAsync(() -> {
            try {
                discoverPluginJars();
                List<Path> jars = new ArrayList<>(pluginJars.values());
                String gameVersion = detectServerGameVersion();
                List<String> loaders = loaders();
                boolean stableOnly = stableOnly();

                plugin.getLogger().info("Verificando " + jars.size() + " plugin(s) contra Modrinth"
                        + " (Minecraft " + gameVersion + ", loaders: " + String.join(", ", loaders) + ")");

                Map<String, UpdateResult> fresh = new LinkedHashMap<>();
                int updateCount = 0;
                int errorCount = 0;

                for (Path jar : jars) {
                    String fileName = jar.getFileName().toString();
                    String displayName = displayNameFor(jar);
                    String localVersion = null;
                    String localHash = null;

                    try {
                        localHash = HashUtil.sha512Hex(jar);
                        localVersion = PluginMetaUtil.readVersion(jar);

                        UpdateResult.ModrinthVersion version = client.checkUpdateBySha512(
                                localHash, gameVersion, loaders, stableOnly);

                        if (version == null) {
                            fresh.put(displayName, UpdateResult.upToDate(displayName, fileName,
                                    localVersion, localHash));
                            continue;
                        }

                        // Modrinth puede devolver la MISMA version que ya tienes instalada.
                        // Se compara el hash del archivo remoto con el local para descartarlo.
                        UpdateResult candidate = UpdateResult.updated(displayName, fileName,
                                localVersion, localHash, version);

                        if (!candidate.remoteFileDiffers()) {
                            fresh.put(displayName, UpdateResult.upToDate(displayName, fileName,
                                    localVersion, localHash));
                            continue;
                        }

                        updateCount++;
                        fresh.put(displayName, candidate);
                        plugin.getLogger().info("Actualizacion disponible: " + displayName + " -> "
                                + version.versionNumber()
                                + (localVersion != null ? " (actual: " + localVersion + ")" : ""));
                    } catch (Exception e) {
                        errorCount++;
                        String message = e.getMessage() == null ? e.toString() : e.getMessage();
                        fresh.put(displayName, UpdateResult.error(displayName, fileName,
                                localVersion, localHash, message));
                        plugin.getLogger().warning("No se pudo verificar " + displayName + ": " + message);
                    }
                }

                results.clear();
                results.putAll(fresh);
                lastScan = System.currentTimeMillis();

                plugin.getLogger().info("Verificacion finalizada: " + updateCount + " actualizacion(es), "
                        + errorCount + " error(es) de " + jars.size() + " plugin(s).");
                return updateCount;
            } finally {
                scanning = false;
            }
        });
    }

    private void discoverPluginJars() {
        pluginJars.clear();
        pluginFileToName.clear();

        Path pluginsFolder = pluginsFolder();
        try (var stream = Files.list(pluginsFolder)) {
            stream.filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().equalsIgnoreCase("PluginUpdater.jar"))
                    .forEach(path -> {
                        String nameWithoutExt = stripJarSuffix(path.getFileName().toString());
                        pluginJars.put(nameWithoutExt.toLowerCase(Locale.ROOT), path);
                        pluginFileToName.put(displayNameFor(path).toLowerCase(Locale.ROOT), nameWithoutExt);
                    });
        } catch (IOException e) {
            plugin.getLogger().warning("No se pudieron listar los jars en plugins/: " + e.getMessage());
        }
    }

    private String displayNameFor(Path jar) {
        String fileName = stripJarSuffix(jar.getFileName().toString());
        Plugin bukkitPlugin = findPluginByJar(fileName);
        if (bukkitPlugin != null) return bukkitPlugin.getName();
        return pluginNameFromJar(fileName);
    }

    private Plugin findPluginByJar(String jarName) {
        for (Plugin candidate : Bukkit.getPluginManager().getPlugins()) {
            if (candidate.getName().equalsIgnoreCase(jarName)
                    || candidate.getName().equalsIgnoreCase(pluginNameFromJar(jarName))) {
                return candidate;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Consultas de resultados
    // ------------------------------------------------------------------

    public List<UpdateResult> getAvailableUpdates() {
        return results.values().stream()
                .filter(UpdateResult::isCompatible)
                .filter(UpdateResult::hasUpdate)
                .sorted(Comparator.comparing(UpdateResult::pluginName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public List<String> getAvailableUpdateNames() {
        return getAvailableUpdates().stream().map(UpdateResult::pluginName).toList();
    }

    public boolean isFresh() {
        return lastScan > 0 && System.currentTimeMillis() - lastScan < 5 * 60 * 1000L;
    }

    public UpdateResult findResult(String input) {
        for (UpdateResult result : results.values()) {
            if (result.pluginName().equalsIgnoreCase(input)
                    || result.jarFileName().equalsIgnoreCase(input)
                    || stripJarSuffix(result.jarFileName()).equalsIgnoreCase(input)
                    || pluginNameFromJar(stripJarSuffix(result.jarFileName())).equalsIgnoreCase(input)) {
                return result;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Actualizacion
    // ------------------------------------------------------------------

    public CompletableFuture<String> update(CommandSender sender, String input) {
        if (!isFresh()) {
            return refresh(false).thenCompose(ignored -> update(sender, input));
        }

        UpdateResult result = findResult(input);
        if (result == null) {
            return CompletableFuture.completedFuture("§cNo se encontro el plugin '" + input + "'.");
        }
        if (!result.isCompatible()) {
            if (result.error() != null) {
                return CompletableFuture.completedFuture("§cError al verificar " + result.pluginName()
                        + ": " + result.error());
            }
            return CompletableFuture.completedFuture("§e" + result.pluginName()
                    + " no tiene una version estable compatible con " + detectServerGameVersion() + ".");
        }
        if (!result.hasUpdate()) {
            return CompletableFuture.completedFuture("§a" + result.pluginName() + " ya esta actualizado.");
        }

        String key = result.pluginName().toLowerCase(Locale.ROOT);
        if (!updatesInProgress.add(key)) {
            return CompletableFuture.completedFuture("§eYa se esta actualizando " + result.pluginName() + ".");
        }

        plugin.getLogger().info("Iniciando actualizacion de " + result.pluginName() + "...");
        return applyUpdate(result)
                .whenComplete((message, error) -> updatesInProgress.remove(key));
    }

    /**
     * Actualiza todos los plugins con actualizacion disponible, uno a uno y en orden,
     * reportando el progreso plugin por plugin (a traves del CommandSender y de la consola).
     */
    public CompletableFuture<String> updateAll(CommandSender sender) {
        if (!isFresh()) {
            sender.sendMessage("§e[PluginUpdate] Cache desactualizado, verificando...");
            return refresh(false).thenCompose(ignored -> updateAll(sender));
        }

        List<UpdateResult> updates = getAvailableUpdates();
        if (updates.isEmpty()) {
            return CompletableFuture.completedFuture("§aNo hay actualizaciones disponibles.");
        }

        int total = updates.size();
        plugin.getLogger().info("Actualizando " + total + " plugin(s)...");

        List<String> outcomes = Collections.synchronizedList(new ArrayList<>());

        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (int i = 0; i < updates.size(); i++) {
            UpdateResult result = updates.get(i);
            int position = i + 1;

            chain = chain.thenCompose(ignored -> {
                String key = result.pluginName().toLowerCase(Locale.ROOT);
                if (!updatesInProgress.add(key)) {
                    String msg = "§e(" + position + "/" + total + ") " + result.pluginName()
                            + ": ya se estaba actualizando.";
                    outcomes.add(msg);
                    notify(sender, msg);
                    return CompletableFuture.completedFuture(null);
                }

                try {
                    plugin.getLogger().info("(" + position + "/" + total + ") Actualizando "
                            + result.pluginName() + "...");
                    notify(sender, "§7(" + position + "/" + total + ") Actualizando §f"
                            + result.pluginName() + "§7...");

                    return applyUpdate(result).thenAccept(message -> {
                        outcomes.add(message);
                        notify(sender, message);
                        plugin.getLogger().info("(" + position + "/" + total + ") "
                                + stripColors(message));
                    }).exceptionally(error -> {
                        String msg = "§c(" + position + "/" + total + ") " + result.pluginName()
                                + ": error inesperado " + error;
                        outcomes.add(msg);
                        notify(sender, msg);
                        plugin.getLogger().warning(stripColors(msg));
                        return null;
                    });
                } finally {
                    updatesInProgress.remove(key);
                }
            });
        }

        return chain.thenApply(ignored -> {
            long ok = outcomes.stream().filter(msg -> msg.startsWith("§a")).count();
            long failed = outcomes.stream().filter(msg -> msg.startsWith("§c")).count();

            List<String> updated = outcomes.stream()
                    .filter(msg -> msg.startsWith("§a"))
                    .map(msg -> msg.split(" ")[1])
                    .toList();

            plugin.getLogger().info("Actualizacion completada: " + ok + " exitoso(s), "
                    + failed + " fallido(s) de " + total + " plugin(s).");
            if (!updated.isEmpty()) {
                plugin.getLogger().info("Plugins actualizados: " + String.join(", ", updated));
            }

            StringBuilder summary = new StringBuilder();
            summary.append("§aActualizacion completada: §f").append(ok).append("§a/").append(total)
                    .append(" plugin(s) actualizados.");
            if (!updated.isEmpty()) {
                summary.append("\n§7Actualizados: §f").append(String.join("§7, §f", updated));
            }
            if (failed > 0) {
                summary.append("\n§c").append(failed).append(" plugin(s) fallaron.");
            }
            summary.append("\n§e§l!Reinicia el servidor para aplicar los cambios!");
            return summary.toString();
        });
    }

    private String stripColors(String message) {
        return message.replaceAll("§[0-9a-fk-orA-FK-OR]", "");
    }

    private void notify(CommandSender sender, String message) {
        if (sender == null) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            for (String line : message.split("\n")) {
                sender.sendMessage(line);
            }
        });
    }

    /**
     * Aplica la actualizacion de un plugin:
     * 1. Mueve el jar viejo a plugins/PluginUpdater/backups/<plugin>/
     * 2. Descarga el jar nuevo desde Modrinth
     * 3. Lo deja directamente en plugins/ (listo para el proximo arranque)
     */
    private CompletableFuture<String> applyUpdate(UpdateResult result) {
        return CompletableFuture.supplyAsync(() -> {
            String key = result.pluginName().toLowerCase(Locale.ROOT);
            String jarName = pluginFileToName.get(key);
            if (jarName == null) jarName = stripJarSuffix(result.jarFileName());

            Path oldJar = pluginJars.get(jarName.toLowerCase(Locale.ROOT));
            if (oldJar == null) {
                return "§cNo se encontro el jar de " + result.pluginName() + " en plugins/.";
            }

            UpdateResult.ModrinthVersion version = result.latestVersion();
            UpdateResult.ModrinthFile file = version.primaryFile();
            if (file == null || file.url() == null) {
                return "§cLa version " + version.versionNumber() + " no tiene un archivo descargable.";
            }

            byte[] bytes;
            try {
                bytes = client.downloadFile(file.url());
            } catch (Exception e) {
                return "§cFallo la descarga de " + file.filename() + ": " + e.getMessage();
            }

            Path backupDir = backupsFolder().resolve(safeName(result.pluginName()));
            Path target = pluginsFolder().resolve(sanitizeFileName(file.filename()));

            try {
                Files.createDirectories(backupDir);

                // 1) Respaldar (mover) el jar viejo fuera de plugins/
                String timestamp = LocalDateTime.now().format(BACKUP_FORMAT);
                Path backup = backupDir.resolve(stripJarSuffix(result.jarFileName()) + "-" + timestamp + ".jar");
                Files.move(oldJar, backup, StandardCopyOption.REPLACE_EXISTING);
                pruneBackups(backupDir);
                plugin.getLogger().info("Respaldo creado: " + backup.getFileName());

                // 2) Escribir el jar nuevo en plugins/
                Files.write(target, bytes);
                plugin.getLogger().info("Nuevo jar escrito en plugins/: " + target.getFileName());

                // 3) Limpiar caches
                pluginJars.remove(jarName.toLowerCase(Locale.ROOT));
                pluginFileToName.remove(key);
                results.remove(key);

                String versionLabel = version.versionNumber() == null ? "?" : version.versionNumber();
                String fromLabel = result.localVersion() != null ? result.localVersion() : "desconocida";
                return "§a" + result.pluginName() + " actualizado: §7" + fromLabel + " §8→ §a" + versionLabel
                        + "\n§7  Respaldo: §fplugins/" + plugin.getName() + "/backups/"
                        + safeName(result.pluginName()) + "/" + backup.getFileName()
                        + "\n§7  Nuevo jar: §fplugins/" + target.getFileName()
                        + "\n§e§l!Reinicia el servidor para aplicar los cambios!";
            } catch (IOException e) {
                return "§cError al aplicar la actualizacion de " + result.pluginName() + ": " + e.getMessage();
            }
        });
    }

    private void pruneBackups(Path backupDir) throws IOException {
        int keep = plugin.getConfig().getInt("backups-to-keep", 5);
        if (keep < 0) return;
        try (var stream = Files.list(backupDir)) {
            List<Path> backups = stream.filter(Files::isRegularFile)
                    .sorted(Comparator.comparingLong(path -> {
                        try {
                            return Files.getLastModifiedTime((Path) path).toMillis();
                        } catch (IOException e) {
                            return 0L;
                        }
                    }).reversed())
                    .skip(keep)
                    .toList();

            for (Path old : backups) {
                try {
                    Files.deleteIfExists(old);
                } catch (IOException ignored) {
                    plugin.getLogger().warning("No se pudo eliminar respaldo antiguo: " + old.getFileName());
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Restauracion
    // ------------------------------------------------------------------

    public CompletableFuture<String> restore(CommandSender sender, String input) {
        Path backupDir = backupsFolder().resolve(safeName(input));
        if (!Files.isDirectory(backupDir)) {
            // Intentar localizar el directorio por nombre de plugin
            backupDir = getBackupPlugins().stream()
                    .filter(name -> name.equalsIgnoreCase(input))
                    .findFirst()
                    .map(name -> backupsFolder().resolve(name))
                    .orElse(null);
        }
        if (backupDir == null || !Files.isDirectory(backupDir)) {
            return CompletableFuture.completedFuture("§cNo hay respaldos para '" + input + "'.");
        }

        List<Path> backups;
        try (var stream = Files.list(backupDir)) {
            backups = stream.filter(Files::isRegularFile)
                    .sorted(Comparator.comparingLong(path -> {
                        try {
                            return Files.getLastModifiedTime((Path) path).toMillis();
                        } catch (IOException e) {
                            return 0L;
                        }
                    }).reversed())
                    .toList();
        } catch (IOException e) {
            return CompletableFuture.completedFuture("§cNo se pudieron leer los respaldos: " + e.getMessage());
        }

        if (backups.isEmpty()) {
            return CompletableFuture.completedFuture("§cNo hay respaldos para '" + input + "'.");
        }

        Path latest = backups.get(0);
        try {
            Path target = pluginsFolder().resolve(latest.getFileName());
            Files.copy(latest, target, StandardCopyOption.REPLACE_EXISTING);
            plugin.getLogger().info("Restaurado " + latest.getFileName() + " en plugins/");
            return CompletableFuture.completedFuture("§aRestaurado " + latest.getFileName()
                    + " en plugins/. Reinicia el servidor para aplicar el cambio.");
        } catch (IOException e) {
            return CompletableFuture.completedFuture("§cError al restaurar: " + e.getMessage());
        }
    }

    public Set<String> getBackupPlugins() {
        Path root = backupsFolder();
        if (!Files.isDirectory(root)) return Set.of();
        try (var stream = Files.list(root)) {
            return stream.filter(Files::isDirectory)
                    .map(path -> path.getFileName().toString())
                    .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
        } catch (IOException e) {
            return Collections.emptySet();
        }
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private String pluginNameFromJar(String fileName) {
        String base = stripJarSuffix(fileName);
        return base.replaceAll("[\\-_]v?[\\d\\.]+$", "");
    }

    private String stripJarSuffix(String fileName) {
        return fileName.endsWith(".jar")
                ? fileName.substring(0, fileName.length() - 4)
                : fileName;
    }

    private String safeName(String name) {
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private String sanitizeFileName(String name) {
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
