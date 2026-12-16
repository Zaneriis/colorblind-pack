package com.zaneriis.colorblindpack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

public final class PackService {

    private static final String USER_AGENT = "ColorblindPack-Plugin";
    private static final String SUMS_ASSET = "SHA1SUMS.txt";

    private final ColorblindPackPlugin plugin;
    private final HttpClient http;
    private final Map<String, CompletableFuture<ResolvedPack>> cache = new ConcurrentHashMap<>();
    private volatile CompletableFuture<ReleaseInfo> releaseFuture;

    public PackService(ColorblindPackPlugin plugin) {
        this.plugin = plugin;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public void reload() {
        cache.clear();
        releaseFuture = null;
    }

    public CompletableFuture<ResolvedPack> resolve(String packId) {
        CompletableFuture<ResolvedPack> existing = cache.get(packId);
        if (existing != null) {
            return existing;
        }
        CompletableFuture<ResolvedPack> created = resolveUncached(packId);
        CompletableFuture<ResolvedPack> previous = cache.putIfAbsent(packId, created);
        if (previous != null) {
            return previous;
        }
        created.whenComplete((pack, error) -> {
            if (error != null) {
                cache.remove(packId, created);
            }
        });
        return created;
    }

    private CompletableFuture<ResolvedPack> resolveUncached(String packId) {
        String overrideUrl = plugin.getConfig().getString("packs." + packId + ".url", "").trim();
        String overrideHash = plugin.getConfig().getString("packs." + packId + ".sha1", "").trim();
        if (!overrideUrl.isEmpty()) {
            if (!overrideHash.isEmpty()) {
                return CompletableFuture.completedFuture(new ResolvedPack(overrideUrl, parseSha1(overrideHash)));
            }
            return downloadSha1(overrideUrl).thenApply(hash -> new ResolvedPack(overrideUrl, hash));
        }

        return latestRelease().thenCompose(release -> {
            String prefix = "colorblind-" + packId + "-v";
            Map.Entry<String, String> asset = release.assets().entrySet().stream()
                    .filter(entry -> entry.getKey().startsWith(prefix) && entry.getKey().endsWith(".zip"))
                    .findFirst()
                    .orElseThrow(() -> new CompletionException(new IOException(
                            "Aucun asset " + prefix + "*.zip dans la release " + release.tag())));

            String filename = asset.getKey();
            String assetUrl = asset.getValue();
            String sumsUrl = release.assets().get(SUMS_ASSET);
            if (sumsUrl == null) {
                return downloadSha1(assetUrl).thenApply(hash -> new ResolvedPack(assetUrl, hash));
            }

            return fetchText(sumsUrl)
                    .thenApply(text -> parseSha1(parseSum(text, filename)))
                    .exceptionally(error -> null)
                    .thenCompose(hash -> hash != null
                            ? CompletableFuture.completedFuture(new ResolvedPack(assetUrl, hash))
                            : downloadSha1(assetUrl).thenApply(downloaded -> new ResolvedPack(assetUrl, downloaded)));
        });
    }

    private CompletableFuture<ReleaseInfo> latestRelease() {
        CompletableFuture<ReleaseInfo> existing = releaseFuture;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (releaseFuture == null) {
                CompletableFuture<ReleaseInfo> created = fetchLatestRelease();
                created.whenComplete((release, error) -> {
                    if (error != null) {
                        synchronized (this) {
                            releaseFuture = null;
                        }
                    }
                });
                releaseFuture = created;
            }
            return releaseFuture;
        }
    }

    private CompletableFuture<ReleaseInfo> fetchLatestRelease() {
        String repository = plugin.getConfig().getString("github.repository", "").trim();
        if (repository.isEmpty()) {
            return CompletableFuture.failedFuture(new IOException("github.repository n'est pas configure"));
        }
        String apiUrl = plugin.getConfig().getString("github.api-url", "https://api.github.com").trim();
        String url = stripTrailingSlash(apiUrl) + "/repos/" + repository + "/releases/latest";

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", USER_AGENT)
                .GET();
        String token = plugin.getConfig().getString("github.token", "").trim();
        if (!token.isEmpty()) {
            builder.header("Authorization", "Bearer " + token);
        }

        return http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            if (response.statusCode() != 200) {
                throw new CompletionException(new IOException(
                        "API GitHub HTTP " + response.statusCode() + " pour " + repository));
            }
            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            String tag = json.has("tag_name") ? json.get("tag_name").getAsString() : "unknown";
            Map<String, String> assets = new LinkedHashMap<>();
            JsonArray assetsArray = json.has("assets") ? json.getAsJsonArray("assets") : new JsonArray();
            for (JsonElement element : assetsArray) {
                JsonObject asset = element.getAsJsonObject();
                if (asset.has("name") && asset.has("browser_download_url")) {
                    assets.put(asset.get("name").getAsString(), asset.get("browser_download_url").getAsString());
                }
            }
            return new ReleaseInfo(tag, assets);
        });
    }

    private CompletableFuture<String> fetchText(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            if (response.statusCode() != 200) {
                throw new CompletionException(new IOException("HTTP " + response.statusCode() + " pour " + url));
            }
            return response.body();
        });
    }

    private CompletableFuture<byte[]> downloadSha1(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).thenApply(response -> {
            if (response.statusCode() != 200) {
                throw new CompletionException(new IOException("HTTP " + response.statusCode() + " pour " + url));
            }
            try {
                return MessageDigest.getInstance("SHA-1").digest(response.body());
            } catch (NoSuchAlgorithmException exception) {
                throw new CompletionException(exception);
            }
        });
    }

    private static String parseSum(String text, String filename) {
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int separator = trimmed.indexOf("  ");
            if (separator < 0) {
                separator = trimmed.indexOf(' ');
            }
            if (separator < 0) {
                continue;
            }
            String hash = trimmed.substring(0, separator).trim();
            String name = trimmed.substring(separator).trim();
            if (name.startsWith("*")) {
                name = name.substring(1);
            }
            if (name.equals(filename) || name.endsWith("/" + filename)) {
                return hash;
            }
        }
        return null;
    }

    private static byte[] parseSha1(String hex) {
        String clean = hex == null ? "" : hex.trim();
        if (!clean.matches("[0-9a-fA-F]{40}")) {
            throw new CompletionException(new IOException("SHA-1 invalide : " + clean));
        }
        return HexFormat.of().parseHex(clean);
    }

    private static String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private record ReleaseInfo(String tag, Map<String, String> assets) {
    }
}
