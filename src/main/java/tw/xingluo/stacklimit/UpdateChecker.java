package tw.xingluo.stacklimit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarInputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Checks GitHub Releases and stages a verified update for the next Paper restart. */
final class UpdateChecker {
    private static final String JAR_ASSET = "StackLimit.jar";
    private static final String CHECKSUM_ASSET = "StackLimit.jar.sha256";
    private static final Pattern VERSION_PATTERN = Pattern.compile("^v?(\\d+(?:\\.\\d+){1,3})(?:[-+].*)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DESCRIPTOR_VERSION = Pattern.compile("(?m)^version:\\s*['\\\"]?([^'\\\"\\r\\n#]+)");

    private final StackLimitPlugin plugin;
    private final HttpClient http;
    private final AtomicBoolean checking = new AtomicBoolean(false);
    private BukkitTask scheduledTask;
    private volatile boolean stopped = true;

    UpdateChecker(StackLimitPlugin plugin) {
        this.plugin = plugin;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    void start() {
        stop();
        stopped = false;
        if (!plugin.getConfig().getBoolean("updates.enabled", true)) {
            return;
        }

        long hours = Math.max(1L, Math.min(720L,
                plugin.getConfig().getLong("updates.check-interval-hours", 12L)));
        long periodTicks = hours * 60L * 60L * 20L;

        // Timer only dispatches the worker. All Bukkit configuration access is captured
        // on the server thread before the asynchronous HTTP work starts.
        scheduledTask = Bukkit.getScheduler().runTaskTimer(
                plugin, () -> check(false), 20L, periodTicks);
        check(false);
    }

    void restart() {
        start();
    }

    void stop() {
        stopped = true;
        if (scheduledTask != null) {
            scheduledTask.cancel();
            scheduledTask = null;
        }
    }

    void checkNow() {
        if (!plugin.getConfig().getBoolean("updates.enabled", true)) {
            plugin.notifyUpdateAdmins("update.disabled");
            return;
        }
        check(true);
    }

    private void check(boolean manual) {
        if (stopped || !plugin.isEnabled()) {
            return;
        }
        if (!checking.compareAndSet(false, true)) {
            if (manual) plugin.notifyUpdateAdmins("update.check-running");
            return;
        }

        String configuredRepository = plugin.getConfig().getString(
                "updates.github-repository", "johnnyyang57/Stacklimit");
        final String repository = configuredRepository == null
                ? "johnnyyang57/Stacklimit" : configuredRepository.trim();
        String currentVersion = plugin.getPluginMeta().getVersion();
        boolean autoDownload = plugin.getConfig().getBoolean("updates.auto-download", false);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean downloadStarted = false;
            try {
                checkNotStopped();
                if (!repository.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
                    throw new IOException("Invalid updates.github-repository setting");
                }

                String apiUrl = "https://api.github.com/repos/" + repository + "/releases/latest";
                HttpResponse<String> response = sendText(apiUrl);
                if (response.statusCode() == 404) {
                    if (manual) plugin.notifyUpdateAdmins("update.no-release");
                    return;
                }
                if (response.statusCode() != 200) {
                    throw new IOException("GitHub API returned HTTP " + response.statusCode());
                }

                JsonObject release = JsonParser.parseString(response.body()).getAsJsonObject();
                String latestTag = getString(release, "tag_name");
                if (latestTag.isBlank()) {
                    throw new IOException("GitHub Release has no tag_name");
                }
                if (!isNewer(latestTag, currentVersion)) {
                    if (manual) plugin.notifyUpdateAdmins("update.up-to-date", "version", currentVersion);
                    return;
                }

                plugin.notifyUpdateAdmins("update.available", "current", currentVersion, "latest", latestTag);
                if (!autoDownload) return;

                String jarUrl = null;
                String checksumUrl = null;
                JsonArray assets = release.has("assets") ? release.getAsJsonArray("assets") : new JsonArray();
                for (JsonElement element : assets) {
                    if (!element.isJsonObject()) continue;
                    JsonObject asset = element.getAsJsonObject();
                    String name = getString(asset, "name");
                    String url = getString(asset, "browser_download_url");
                    if (JAR_ASSET.equals(name)) jarUrl = url;
                    if (CHECKSUM_ASSET.equals(name)) checksumUrl = url;
                }
                if (jarUrl == null || checksumUrl == null) {
                    if (jarUrl == null) plugin.notifyUpdateAdmins("update.asset-missing", "latest", latestTag);
                    else plugin.notifyUpdateAdmins("update.checksum-missing", "latest", latestTag);
                    return;
                }

                downloadStarted = true;
                byte[] jarBytes = downloadBytes(jarUrl);
                checkNotStopped();

                HttpResponse<String> checksumResponse = sendText(checksumUrl);
                if (checksumResponse.statusCode() != 200) {
                    throw new IOException("Checksum asset returned HTTP " + checksumResponse.statusCode());
                }
                Matcher matcher = Pattern.compile("(?i)\\b([0-9a-f]{64})\\b")
                        .matcher(checksumResponse.body());
                if (!matcher.find()) {
                    throw new IOException("Release checksum asset is malformed");
                }
                String expectedHash = matcher.group(1).toLowerCase(Locale.ROOT);
                String actualHash = sha256(jarBytes);
                if (!MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.US_ASCII),
                        actualHash.getBytes(StandardCharsets.US_ASCII))) {
                    throw new IOException("SHA-256 verification failed");
                }
                validatePluginJar(jarBytes, latestTag);
                checkNotStopped();

                Path pluginsDirectory = plugin.getDataFolder().toPath().getParent();
                if (pluginsDirectory == null) throw new IOException("Cannot locate plugins directory");
                Path updateDirectory = pluginsDirectory.resolve("update");
                Files.createDirectories(updateDirectory);
                Path target = updateDirectory.resolve(JAR_ASSET);
                Path temporary = updateDirectory.resolve(JAR_ASSET + ".download");
                Files.deleteIfExists(temporary);
                Files.write(temporary, jarBytes);
                try {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
                plugin.notifyUpdateAdmins("update.downloaded", "latest", latestTag,
                        "file", target.toAbsolutePath());
            } catch (Exception exception) {
                plugin.getLogger().warning("GitHub update check failed: " + exception.getMessage());
                if (manual || downloadStarted) {
                    plugin.notifyUpdateAdmins(downloadStarted ? "update.download-failed" : "update.check-failed",
                            "error", exception.getMessage());
                }
            } finally {
                checking.set(false);
            }
        });
    }

    private void checkNotStopped() throws IOException {
        if (stopped || !plugin.isEnabled()) throw new IOException("Plugin is stopping; update cancelled");
    }

    private HttpResponse<String> sendText(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(25))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "StackLimit-Updater")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private byte[] downloadBytes(String url) throws IOException, InterruptedException {
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost())) {
            throw new IOException("Release asset URL must be HTTPS on github.com");
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(90))
                .header("User-Agent", "StackLimit-Updater")
                .GET().build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IOException("Release asset download returned HTTP " + response.statusCode());
        }
        if (response.body().length < 1024 || response.body().length > 50L * 1024L * 1024L) {
            throw new IOException("Downloaded JAR size is outside the accepted range");
        }
        return response.body();
    }

    private void validatePluginJar(byte[] bytes, String expectedVersion) throws IOException {
        try (JarInputStream jar = new JarInputStream(new ByteArrayInputStream(bytes))) {
            String descriptor = null;
            boolean mainClassFound = false;
            java.util.jar.JarEntry entry;
            while ((entry = jar.getNextJarEntry()) != null) {
                if ("plugin.yml".equals(entry.getName())) {
                    descriptor = new String(jar.readAllBytes(), StandardCharsets.UTF_8);
                } else if ("tw/xingluo/stacklimit/StackLimitPlugin.class".equals(entry.getName())) {
                    mainClassFound = true;
                }
            }
            if (descriptor == null
                    || !Pattern.compile("(?m)^name:\\s*['\\\"]?StackLimit['\\\"]?\\s*$").matcher(descriptor).find()
                    || !mainClassFound) {
                throw new IOException("Downloaded JAR is not a valid StackLimit plugin");
            }
            Matcher matcher = DESCRIPTOR_VERSION.matcher(descriptor);
            if (!matcher.find() || !sameVersion(matcher.group(1).trim(), expectedVersion)) {
                throw new IOException("JAR plugin.yml version does not match the GitHub Release tag");
            }
        } catch (IllegalArgumentException exception) {
            throw new IOException("Downloaded JAR is invalid", exception);
        }
    }

    private String sha256(byte[] bytes) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder result = new StringBuilder(hash.length * 2);
        for (byte value : hash) result.append(String.format("%02x", value));
        return result.toString();
    }

    private boolean isNewer(String latest, String current) {
        int comparison = compareVersions(latest, current);
        return comparison > 0;
    }

    private boolean sameVersion(String a, String b) {
        return versionParts(a) != null && versionParts(b) != null && compareVersions(a, b) == 0;
    }

    private int compareVersions(String a, String b) {
        int[] first = versionParts(a);
        int[] second = versionParts(b);
        if (first == null || second == null) return Integer.MIN_VALUE;
        for (int i = 0; i < Math.max(first.length, second.length); i++) {
            int left = i < first.length ? first[i] : 0;
            int right = i < second.length ? second[i] : 0;
            if (left != right) return Integer.compare(left, right);
        }
        return 0;
    }

    private int[] versionParts(String version) {
        if (version == null) return null;
        Matcher matcher = VERSION_PATTERN.matcher(version.trim());
        if (!matcher.matches()) return null;
        String[] parts = matcher.group(1).split("\\.");
        int[] numbers = new int[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) numbers[i] = Integer.parseInt(parts[i]);
            return numbers;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String getString(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }
}
