package dev.leonel.pluginupdater.model;

import java.util.List;

public record UpdateResult(
        String pluginName,
        String jarFileName,
        String localVersion,
        String localHash,
        ModrinthVersion latestVersion,
        boolean supported,
        String unsupportedReason,
        String error
) {
    public static UpdateResult updated(String pluginName, String jarFileName, String localVersion,
                                       String localHash, ModrinthVersion latestVersion) {
        return new UpdateResult(pluginName, jarFileName, localVersion, localHash, latestVersion,
                true, null, null);
    }

    public static UpdateResult upToDate(String pluginName, String jarFileName, String localVersion,
                                        String localHash) {
        return new UpdateResult(pluginName, jarFileName, localVersion, localHash, null,
                true, null, null);
    }

    public static UpdateResult unsupported(String pluginName, String jarFileName, String localVersion,
                                            String localHash, String reason) {
        return new UpdateResult(pluginName, jarFileName, localVersion, localHash, null,
                false, reason, null);
    }

    public static UpdateResult error(String pluginName, String jarFileName, String localVersion,
                                     String localHash, String error) {
        return new UpdateResult(pluginName, jarFileName, localVersion, localHash, null,
                false, null, error);
    }

    /** Hay una version nueva disponible en Modrinth. */
    public boolean hasUpdate() {
        return latestVersion != null;
    }

    /** La version encontrada es compatible con el servidor. */
    public boolean isCompatible() {
        return supported;
    }

    /**
     * Compara el hash del jar local con el hash del archivo remoto para confirmar
     * que realmente hay un archivo distinto (evita falsos positivos de Modrinth
     * cuando devuelve la misma version que ya tienes instalada).
     */
    public boolean remoteFileDiffers() {
        if (latestVersion == null || localHash == null) return false;
        ModrinthFile file = latestVersion.primaryFile();
        if (file == null) return false;
        if (file.hashSha512() != null) {
            return !file.hashSha512().equalsIgnoreCase(localHash);
        }
        if (file.hashSha1() != null) {
            return !file.hashSha1().equalsIgnoreCase(localHash);
        }
        // Sin hash remoto no se puede comparar: se asume que si hay version, hay cambio.
        return true;
    }

    public record ModrinthVersion(
            String id,
            String versionNumber,
            String name,
            String versionType,
            List<String> gameVersions,
            List<String> loaders,
            List<ModrinthFile> files,
            String changelog
    ) {
        public ModrinthFile primaryFile() {
            if (files == null) return null;
            for (ModrinthFile file : files) {
                if (file.primary()) return file;
            }
            return files.isEmpty() ? null : files.get(0);
        }
    }

    public record ModrinthFile(String filename, String url, String hashSha1, String hashSha512, boolean primary) {}
}
