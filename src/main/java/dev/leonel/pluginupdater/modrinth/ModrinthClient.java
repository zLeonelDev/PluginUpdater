package dev.leonel.pluginupdater.modrinth;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.leonel.pluginupdater.PluginUpdater;
import dev.leonel.pluginupdater.model.UpdateResult;
import dev.leonel.pluginupdater.model.UpdateResult.ModrinthFile;
import dev.leonel.pluginupdater.model.UpdateResult.ModrinthVersion;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public class ModrinthClient {

    private static final String USER_AGENT = "PluginUpdater/1.0.0 (Minecraft server plugin)";
    private static final String BASE_URL = "https://api.modrinth.com/v2";

    private final PluginUpdater plugin;
    private final HttpClient httpClient;
    private final Gson gson = new Gson();

    public ModrinthClient(PluginUpdater plugin) {
        this.plugin = plugin;
        int timeout = Math.max(5, plugin.getConfig().getInt("timeout-seconds", 15));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeout))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Returns the latest compatible version for the given file hash, or null when
     * Modrinth reports no newer version (HTTP 204/404).
     */
    public ModrinthVersion checkUpdateBySha512(String hash, String gameVersion, List<String> loaders,
                                                boolean stableOnly) throws Exception {
        JsonObject body = new JsonObject();
        JsonArray loaderArray = new JsonArray();
        loaders.forEach(loaderArray::add);
        body.add("loaders", loaderArray);

        JsonArray gameVersions = new JsonArray();
        gameVersions.add(gameVersion);
        body.add("game_versions", gameVersions);

        if (stableOnly) {
            JsonArray versionTypes = new JsonArray();
            versionTypes.add("release");
            body.add("version_types", versionTypes);
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/version_file/" + encode(hash)
                        + "/update?algorithm=sha512"))
                .timeout(requestTimeout())
                .header("Content-Type", "application/json")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = send(request);
        int status = response.statusCode();
        String responseBody = response.body();

        if (status == 204 || status == 404 || responseBody == null || responseBody.isBlank()) {
            return null;
        }
        if (status < 200 || status >= 300) {
            throw new IOException("Modrinth returned HTTP " + status
                    + (extractError(responseBody).isEmpty() ? "" : ": " + extractError(responseBody)));
        }

        return parseVersion(responseBody);
    }

    public ModrinthVersion getVersionById(String versionId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/version/" + encode(versionId)))
                .timeout(requestTimeout())
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .GET()
                .build();

        HttpResponse<String> response = send(request);
        if (response.statusCode() != 200) {
            throw new IOException("Modrinth returned HTTP " + response.statusCode()
                    + " while fetching version " + versionId);
        }
        return parseVersion(response.body());
    }

    public byte[] downloadFile(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(downloadTimeout())
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();

        HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Download failed with HTTP " + response.statusCode());
        }
        return response.body();
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private Duration requestTimeout() {
        return Duration.ofSeconds(Math.max(5, plugin.getConfig().getInt("timeout-seconds", 15)));
    }

    private Duration downloadTimeout() {
        return Duration.ofSeconds(Math.max(30, plugin.getConfig().getInt("timeout-seconds", 15) * 4));
    }

    private ModrinthVersion parseVersion(String json) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        String id = getString(object, "id");
        String versionNumber = getString(object, "version_number");
        String name = getString(object, "name");
        String versionType = getString(object, "version_type");
        List<String> gameVersions = stringList(object.getAsJsonArray("game_versions"));
        List<String> loaders = stringList(object.getAsJsonArray("loaders"));
        List<ModrinthFile> files = new ArrayList<>();

        JsonArray filesArray = object.getAsJsonArray("files");
        if (filesArray != null) {
            for (JsonElement element : filesArray) {
                JsonObject file = element.getAsJsonObject();
                JsonObject hashes = file.getAsJsonObject("hashes");
                files.add(new ModrinthFile(
                        getString(file, "filename"),
                        getString(file, "url"),
                        hashes != null ? getString(hashes, "sha1") : null,
                        hashes != null ? getString(hashes, "sha512") : null,
                        file.has("primary") && file.get("primary").getAsBoolean()
                ));
            }
        }

        return new ModrinthVersion(
                id,
                versionNumber,
                name,
                versionType,
                gameVersions,
                loaders,
                files,
                getString(object, "changelog")
        );
    }

    private List<String> stringList(JsonArray array) {
        List<String> values = new ArrayList<>();
        if (array == null) return values;
        for (JsonElement element : array) {
            if (element.isJsonPrimitive()) values.add(element.getAsString());
        }
        return values;
    }

    private String getString(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && !element.isJsonNull() ? element.getAsString() : null;
    }

    private String extractError(String body) {
        try {
            JsonObject object = JsonParser.parseString(body).getAsJsonObject();
            String error = getString(object, "error");
            String description = getString(object, "description");
            if (error == null) return description == null ? "" : description;
            return description == null ? error : error + " - " + description;
        } catch (Exception ignored) {
            return body.length() > 300 ? body.substring(0, 300) : body;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
