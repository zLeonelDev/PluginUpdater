package dev.leonel.pluginupdater.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Lee metadatos de plugins de Bukkit/Paper directamente desde el jar del disco.
 * Se usa para saber la version local declarada en plugin.yml / paper-plugin.yml.
 */
public final class PluginMetaUtil {

    private PluginMetaUtil() {}

    /**
     * @return la version declarada en plugin.yml (o paper-plugin.yml) del jar, o null si no se pudo leer.
     */
    public static String readVersion(Path jar) {
        try (JarFile jarFile = new JarFile(jar.toFile())) {
            String version = readVersionFromEntry(jarFile, "plugin.yml");
            if (version != null) return version;
            return readVersionFromEntry(jarFile, "paper-plugin.yml");
        } catch (IOException ignored) {
            return null;
        }
    }

    /**
     * @return el nombre declarado en plugin.yml (o paper-plugin.yml) del jar, o null si no se pudo leer.
     */
    public static String readName(Path jar) {
        try (JarFile jarFile = new JarFile(jar.toFile())) {
            String name = readNameFromEntry(jarFile, "plugin.yml");
            if (name != null) return name;
            return readNameFromEntry(jarFile, "paper-plugin.yml");
        } catch (IOException ignored) {
            return null;
        }
    }

    private static String readVersionFromEntry(JarFile jarFile, String entryName) {
        String content = readEntry(jarFile, entryName);
        if (content == null) return null;
        return extractYamlValue(content, "version");
    }

    private static String readNameFromEntry(JarFile jarFile, String entryName) {
        String content = readEntry(jarFile, entryName);
        if (content == null) return null;
        return extractYamlValue(content, "name");
    }

    private static String readEntry(JarFile jarFile, String entryName) {
        JarEntry entry = jarFile.getJarEntry(entryName);
        if (entry == null) return null;
        try (InputStream input = jarFile.getInputStream(entry)) {
            return new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Extrae un valor escalar simple de un YAML plano (sin soporte de YAML completo).
     * Solo maneja claves de primer nivel, suficiente para 'name' y 'version' de plugin.yml.
     */
    private static String extractYamlValue(String yaml, String key) {
        for (String line : yaml.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("#") || trimmed.isEmpty()) continue;
            // Solo claves de primer nivel (sin indentacion)
            if (!line.equals(trimmed)) continue;
            if (!trimmed.startsWith(key + ":")) continue;

            String value = trimmed.substring(key.length() + 1).trim();
            if (value.isEmpty()) return null;
            // Quitar comillas simples o dobles
            if ((value.startsWith("'") && value.endsWith("'") && value.length() > 1)
                    || (value.startsWith("\"") && value.endsWith("\"") && value.length() > 1)) {
                value = value.substring(1, value.length() - 1);
            }
            // Ignorar valores que sean referencias a otras claves o bloques
            if (value.startsWith("&") || value.startsWith("*") || value.startsWith("!")) return null;
            return value;
        }
        return null;
    }
}
