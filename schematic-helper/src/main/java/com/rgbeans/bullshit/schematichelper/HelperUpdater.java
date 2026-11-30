package com.rgbeans.bullshit.schematichelper;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.Function;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

final class HelperUpdater {
    private static final String MOD_ID = "bullshitadditions_schematic_helper";
    private static final String PROJECT = "rgbeans/bullshitadditions";
    private static final URI RELEASE = URI.create("https://api.github.com/repos/" + PROJECT + "/releases/latest");
    private static final String DOWNLOADS = "https://github.com/" + PROJECT + "/releases/download/";
    private static final String VERSION = "[0-9]+\\.[0-9]+(?:\\.[0-9]+)?";
    private static final Pattern ASSET = Pattern.compile("bullshitadditions-schematic-helper-(" + VERSION + ")\\.jar");
    private static final String USER_AGENT = "BullshitAdditions-SchematicHelper";
    private static final int MAX_JAR_BYTES = 16 * 1024 * 1024;
    private static final Set<String> DOWNLOAD_HOSTS = Set.of("github.com", "release-assets.githubusercontent.com",
            "objects.githubusercontent.com");
    private static final System.Logger LOG = System.getLogger(MOD_ID);
    private static final SystemToast.SystemToastId UPDATE_TOAST = new SystemToast.SystemToastId(12_000);

    record Asset(Version version, URI url, int bytes, String digest) {}

    private HelperUpdater() {}

    static void start(Minecraft client) {
        var loader = FabricLoader.getInstance();
        if (loader.isDevelopmentEnvironment()) return;
        loader.getModContainer(MOD_ID).ifPresent(mod -> Thread.ofVirtual().name("Schematic Helper update check")
                .start(() -> check(client, loader, mod)));
    }

    private static void check(Minecraft client, FabricLoader loader, ModContainer mod) {
        try {
            var release = parse(read(RELEASE, 1024 * 1024, Set.of(RELEASE.getHost()), "application/vnd.github+json"));
            Version installedVersion = mod.getMetadata().getVersion();
            Asset update = newestAsset(release, installedVersion);
            if (update == null) return;
            try {
                Path current = installedJar(loader, mod);
                if (current == null) {
                    notify(client, "Schematic Helper update available", "Update it through your launcher or GitHub.");
                    return;
                }
                if (stage(update, current, installedVersion,
                        id -> loader.getModContainer(id).map(dependency -> dependency.getMetadata().getVersion()).orElse(null))) {
                    notify(client, "Schematic Helper " + update.version.getFriendlyString() + " downloaded",
                            "Quit and relaunch Minecraft to apply the update.");
                }
            } catch (IOException | VersionParsingException | RuntimeException failure) {
                LOG.log(System.Logger.Level.WARNING, "Could not stage the Schematic Helper update", failure);
                notify(client, "Schematic Helper update failed", "You can download the update from GitHub Releases.");
            }
        } catch (IOException | VersionParsingException | RuntimeException failure) {
            LOG.log(System.Logger.Level.DEBUG, "Could not check for Schematic Helper updates", failure);
        }
    }

    static Asset newestAsset(JsonObject release, Version installed) throws VersionParsingException {
        if (release.get("draft").getAsBoolean() || release.get("prerelease").getAsBoolean()) return null;
        String tag = release.get("tag_name").getAsString();
        if (!tag.matches("v" + VERSION)) return null;

        Asset best = null;
        for (JsonElement value : release.getAsJsonArray("assets")) {
            JsonObject asset = value.getAsJsonObject();
            String name = asset.get("name").getAsString();
            var matcher = ASSET.matcher(name);
            if (!matcher.matches() || !"uploaded".equals(asset.get("state").getAsString())) continue;
            Version version = Version.parse(matcher.group(1));
            if (version.compareTo(installed) <= 0 || best != null && version.compareTo(best.version) <= 0) continue;
            var digest = asset.get("digest");
            String url = DOWNLOADS + tag + "/" + name;
            long size = asset.get("size").getAsLong();
            if (size <= 0 || size > MAX_JAR_BYTES || digest == null || digest.isJsonNull()
                    || !digest.getAsString().matches("sha256:[0-9a-f]{64}")
                    || !url.equals(asset.get("browser_download_url").getAsString())) continue;
            best = new Asset(version, URI.create(url), (int) size, digest.getAsString().substring("sha256:".length()));
        }
        return best;
    }

    private static Path installedJar(FabricLoader loader, ModContainer mod) throws IOException {
        var origin = mod.getOrigin();
        if (origin.getKind() != ModOrigin.Kind.PATH || origin.getPaths().size() != 1) return null;
        Path current = origin.getPaths().getFirst();
        if (!current.toString().endsWith(".jar") || !Files.isRegularFile(current, LinkOption.NOFOLLOW_LINKS)) return null;
        Path mods = Path.of(System.getProperty("fabric.modsFolder", "mods"));
        if (!mods.isAbsolute()) mods = loader.getGameDir().resolve(mods);
        if (!Files.isDirectory(mods)) return null;
        Path jar = current.toRealPath();
        return jar.startsWith(mods.toRealPath()) ? jar : null;
    }

    private static boolean stage(Asset update, Path current, Version installed, Function<String, Version> dependencies)
            throws IOException, VersionParsingException {
        String originalDigest = HelperUpdateInstaller.digest(current);
        if (!matchesMod(metadata(current), installed)) return false;

        Path staged = Files.createTempFile(current.getParent(), ".bsa-helper-update-", ".tmp");
        boolean scheduled = false;
        try {
            byte[] bytes = read(update.url, update.bytes, DOWNLOAD_HOSTS, "application/octet-stream");
            Files.write(staged, bytes);
            if (bytes.length != update.bytes || !HelperUpdateInstaller.digest(staged).equals(update.digest)) {
                throw new IOException("The update does not match its GitHub release checksum");
            }

            JsonObject mod = metadata(staged);
            if (!matchesMod(mod, update.version) || !"client".equals(mod.get("environment").getAsString())) {
                throw new IOException("The download is not the expected client helper version");
            }
            if (!compatible(mod.getAsJsonObject("depends"), dependencies)) {
                LOG.log(System.Logger.Level.INFO, "The latest Schematic Helper needs a different game or dependency version");
                return false;
            }
            HelperUpdateInstaller.schedule(current, staged, originalDigest, update.digest);
            scheduled = true;
            return true;
        } finally {
            if (!scheduled) Files.deleteIfExists(staged);
        }
    }

    private static boolean matchesMod(JsonObject metadata, Version version) throws VersionParsingException {
        return MOD_ID.equals(metadata.get("id").getAsString())
                && version.compareTo(Version.parse(metadata.get("version").getAsString())) == 0;
    }

    static boolean compatible(JsonObject depends, Function<String, Version> installed) throws VersionParsingException {
        if (depends == null || !depends.has("minecraft")) return false;
        for (var dependency : depends.entrySet()) {
            Version version = installed.apply(dependency.getKey());
            if (version == null || !matchesDependency(dependency.getValue(), version)) return false;
        }
        return true;
    }

    private static boolean matchesDependency(JsonElement requirement, Version version) throws VersionParsingException {
        if (requirement.isJsonPrimitive()) return VersionPredicate.parse(requirement.getAsString()).test(version);
        for (JsonElement alternative : requirement.getAsJsonArray()) {
            if (VersionPredicate.parse(alternative.getAsString()).test(version)) return true;
        }
        return false;
    }

    private static JsonObject metadata(Path jar) throws IOException {
        try (var archive = new JarFile(jar.toFile())) {
            var entry = archive.getJarEntry("fabric.mod.json");
            if (entry == null) throw new IOException("No Fabric mod metadata in the helper JAR");
            try (var stream = archive.getInputStream(entry)) {
                return parse(readLimited(stream, 64 * 1024));
            }
        }
    }

    private static JsonObject parse(byte[] json) {
        return JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static byte[] read(URI uri, int limit, Set<String> allowedHosts, String accept) throws IOException {
        for (int redirect = 0; redirect <= 4; redirect++) {
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || !allowedHosts.contains(uri.getHost())
                    || uri.getUserInfo() != null || uri.getPort() != -1 && uri.getPort() != 443) {
                throw new IOException("Unexpected GitHub update host");
            }
            var connection = (HttpURLConnection) uri.toURL().openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(8000);
                connection.setRequestProperty("User-Agent", USER_AGENT);
                connection.setRequestProperty("Accept", accept);
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_OK) {
                    try (var stream = connection.getInputStream()) {
                        return readLimited(stream, limit);
                    }
                }
                String location = connection.getHeaderField("Location");
                if (location == null || status != 301 && status != 302 && status != 303 && status != 307 && status != 308) {
                    throw new IOException("GitHub returned HTTP " + status);
                }
                uri = uri.resolve(location);
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many GitHub update redirects");
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        byte[] bytes = input.readNBytes(limit + 1);
        if (bytes.length > limit) throw new IOException("GitHub update response exceeds its size limit");
        return bytes;
    }

    private static void notify(Minecraft client, String title, String instruction) {
        LOG.log(System.Logger.Level.INFO, title + ". " + instruction);
        client.execute(() -> {
            SystemToast.addOrUpdate(client.getToastManager(), UPDATE_TOAST, Component.literal(title), Component.literal(instruction));
            if (client.player != null) client.gui.getChat().addClientSystemMessage(Component.literal(title + ". " + instruction));
        });
    }
}
