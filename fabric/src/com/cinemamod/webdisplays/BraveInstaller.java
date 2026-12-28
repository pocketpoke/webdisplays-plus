package com.cinemamod.webdisplays;

import com.google.gson.JsonParser;
import java.io.*;
import java.net.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipInputStream;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** A single, asynchronous Windows runtime install shared by tablets and walls. */
final class BraveInstaller {
    private static final String API = "https://api.github.com/repos/brave/brave-browser/releases/latest";
    private static final String RELEASES = "https://github.com/brave/brave-browser/releases/download/";
    private static final int MIB = 1024 * 1024;
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger("WebDisplays");
    private static volatile String status = "Preparing Brave…";
    private static CompletableFuture<Installation> task;
    record Installation(Path launcher, Path browser) {}
    record Release(String tag, long size, String sha) {
        String name() { return "brave-" + tag + "-win32-x64.zip"; }
        String url() { return RELEASES + tag + "/" + name(); }
    }
    private static final String VERSION_DIR = "v[0-9]+[.][0-9]+[.][0-9]+-[a-f0-9]{12}";
    // Bootstrap even when the unauthenticated GitHub API rate limit is exhausted.
    private static final Release BASE = new Release("v1.101.68", 264151070,
            "3b0d195a71f5264e5bd22195adc22cd7d97ec1189b217d6e9c1a7b1dab6db891");

    static synchronized Installation poll() {
        if (task == null) {
            status = "Preparing Brave…";
            var pending = new CompletableFuture<Installation>();
            task = pending;
            Thread.ofPlatform().daemon().name("WebDisplays Brave installer").start(() -> {
                try {
                    pending.complete(install(FabricLoader.getInstance().getGameDir()
                            .resolve("webdisplays-runtime").resolve("win64").toAbsolutePath().normalize()));
                } catch (Exception e) {
                    LOG.error("Brave setup failed", e);
                    status = "Brave setup failed · R to retry · See latest.log";
                    pending.completeExceptionally(e);
                }
            });
        }
        return !task.isDone() || task.isCompletedExceptionally() ? null : task.join();
    }

    static String status() { return status; }
    static synchronized void retry() {
        if (task != null && task.isCompletedExceptionally()) task = null;
    }

    static Installation install(Path root) throws IOException {
        if (!System.getProperty("os.name").startsWith("Windows")
                || !Set.of("amd64","x86_64").contains(System.getProperty("os.arch")))
            throw new IOException("WebDisplays requires Windows x64");
        Files.createDirectories(root);
        try (var channel = FileChannel.open(root.resolve("install.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.tryLock()) {
            if (lock == null) throw new IOException("Another instance is installing Brave");
            Path launcher = launcher(root);
            Path current = root.resolve("current");
            Path cached = null;
            if (Files.isRegularFile(current)) {
                String name = Files.readString(current).strip();
                if (name.matches(VERSION_DIR)) {
                    Path dir = root.resolve(name);
                    if (complete(dir)) cached = dir;
                }
            }
            if (cached != null && Files.getLastModifiedTime(current).toInstant()
                    .isAfter(Instant.now().minus(Duration.ofDays(1))))
                return new Installation(launcher, cached.resolve("brave.exe"));

            Release release;
            status = "Checking for Brave updates…";
            try {
                release = latest();
            } catch (IOException | RuntimeException e) {
                if (cached != null) {
                    LOG.warn("Update check failed, using cached Brave",e);
                    return new Installation(launcher,cached.resolve("brave.exe"));
                }
                LOG.warn("Cannot check Brave releases, using bundled download reference",e);
                release = BASE;
            }
            try {
                if (cached != null && compare(release.tag, cached.getFileName().toString().split("-")[0]) <= 0) {
                    Files.setLastModifiedTime(current, java.nio.file.attribute.FileTime.from(Instant.now()));
                    return new Installation(launcher,cached.resolve("brave.exe"));
                }
                Path installed = download(root,release);
                Path tmp = root.resolve("current.tmp");
                Files.writeString(tmp,installed.getFileName().toString());
                Files.move(tmp,current,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
                LOG.info("Installed Brave {} in {}",release.tag,installed);
                prune(root, installed, cached);
                return new Installation(launcher,installed.resolve("brave.exe"));
            } catch (IOException | RuntimeException e) {
                if (cached == null) throw e;
                LOG.warn("Brave update failed, keeping cached version",e);
                return new Installation(launcher,cached.resolve("brave.exe"));
            }
        }
    }

    // Only after publishing the new runtime, retain it and the last working version.
    private static void prune(Path root, Path installed, Path previous) {
        try (var dirs = Files.newDirectoryStream(root)) {
            for (Path dir : dirs) {
                if (dir.equals(installed) || dir.equals(previous)
                        || !dir.getFileName().toString().matches(VERSION_DIR)
                        || !Files.isRegularFile(dir.resolve("files.properties"), LinkOption.NOFOLLOW_LINKS)) continue;
                clean(dir);
            }
        } catch (IOException | DirectoryIteratorException e) {
            LOG.warn("Could not list old Brave versions", e);
        }
    }

    private static void clean(Path dir) {
        try (var paths = Files.walk(dir)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException | UncheckedIOException e) {
            LOG.warn("Could not clean Brave directory {}",dir,e);
        }
    }

    private static Path launcher(Path root) throws IOException {
        try (var stream = BraveInstaller.class.getResourceAsStream("/webdisplays/native/win64/BraveHost.exe")) {
            if (stream == null) throw new IOException("Missing BraveHost in mod jar");
            byte[] bytes = stream.readAllBytes();
            String id = HexFormat.of().formatHex(sha256().digest(bytes));
            Path host = root.resolve("BraveHost-" + id.substring(0,12) + ".exe");
            if (!Files.isRegularFile(host) || Files.size(host)!=bytes.length || !Arrays.equals(bytes,Files.readAllBytes(host))) {
                Path tmp = Files.createTempFile(root,"host-",".tmp");
                try {
                    Files.write(tmp,bytes);
                    Files.move(tmp,host,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
                } finally { Files.deleteIfExists(tmp); }
            }
            return host;
        }
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private static InputStream open(String address, int timeout) throws IOException {
        var connection = (javax.net.ssl.HttpsURLConnection)URI.create(address).toURL().openConnection();
        connection.setRequestProperty("User-Agent","WebDisplays-Fabric");
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(timeout);
        connection.setUseCaches(false);
        return new BufferedInputStream(connection.getInputStream(),64*1024);
    }

    private static int compare(String a,String b) {
        return Arrays.compare(parts(a), parts(b));
    }

    private static int[] parts(String tag) {
        return Arrays.stream(tag.substring(1).split("[.]")).mapToInt(Integer::parseInt).toArray();
    }

    private static Release latest() throws IOException {
        try (var stream = open(API, 8000)) {
            var json = JsonParser.parseString(new String(stream.readNBytes(4*MIB),StandardCharsets.UTF_8)).getAsJsonObject();
            String tag = json.get("tag_name").getAsString();
            if (!tag.matches("v[0-9]+[.][0-9]+[.][0-9]+") || json.get("prerelease").getAsBoolean()
                    || json.get("draft").getAsBoolean() || compare(tag,BASE.tag)<0)
                throw new IOException("Unexpected Brave release");
            for (var entry : json.getAsJsonArray("assets")) {
                var asset = entry.getAsJsonObject();
                if (!asset.get("name").getAsString().equals("brave-"+tag+"-win32-x64.zip")) continue;
                String hash = asset.get("digest").getAsString();
                long size = asset.get("size").getAsLong();
                if (!hash.matches("sha256:[0-9a-f]{64}") || size <= 0 || size > 768L*MIB)
                    throw new IOException("Invalid Brave asset metadata");
                Release release = new Release(tag,size,hash.substring(7));
                if (tag.equals(BASE.tag) && !release.equals(BASE)) throw new IOException("Pinned Brave release changed");
                return release;
            }
        }
        throw new IOException("Windows x64 Brave archive missing");
    }

    static Path download(Path root, Release release) throws IOException {
        // The install lock ensures that no other download here is active.
        try (var stages = Files.newDirectoryStream(root, "stage-*")) {
            for (Path path : stages)
                if (path.getFileName().toString().matches("stage-[0-9]+") &&
                        Files.isRegularFile(path.resolve("brave.zip"), LinkOption.NOFOLLOW_LINKS)) clean(path);
        }
        Path work = Files.createTempDirectory(root,"stage-");
        try {
            Path archive = work.resolve("brave.zip");
            var digest = sha256();
            long count = 0;
            status = "Downloading Brave…";
            try (var input = open(release.url(),30000); var output = Files.newOutputStream(archive)) {
                byte[] buf = new byte[128*1024];
                int last = -1;
                for (int n; (n=input.read(buf))!=-1;) {
                    count+=n;
                    if (count>release.size) throw new IOException("Brave download too large");
                    digest.update(buf,0,n);
                    output.write(buf,0,n);
                    int percent = (int)(100*count/release.size);
                    if (percent!=last) {
                        last=percent;
                        status="Downloading Brave · "+percent+"% of "+((release.size+MIB/2)/MIB)+" MiB";
                    }
                }
            }
            if (count!=release.size || !HexFormat.of().formatHex(digest.digest()).equals(release.sha))
                throw new IOException("Brave archive size or SHA-256 mismatch");
            status="Unpacking Brave…";
            Path dir = Files.createDirectory(work.resolve("browser"));
            unpack(archive,dir);
            if (!complete(dir)) throw new IOException("Incomplete Brave archive");
            Path destination = root.resolve(release.tag+"-"+UUID.randomUUID().toString().replace("-","").substring(0,12));
            return Files.move(dir,destination,StandardCopyOption.ATOMIC_MOVE);
        } finally {
            clean(work);
        }
    }

    static void unpack(Path archive, Path dir) throws IOException {
        long remaining = 3L*1024*MIB;
        int entries = 0;
        Properties sizes = new Properties();
        try (var zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(archive)))) {
            byte[] buf = new byte[128*1024];
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                String name = entry.getName();
                Path file = dir.resolve(name).normalize();
                if (!file.startsWith(dir) || file.equals(dir) || name.contains(":") || ++entries>20000)
                    throw new IOException("Invalid archive entry");
                if (entry.isDirectory()) { Files.createDirectories(file); continue; }
                Files.createDirectories(file.getParent());
                try (var out = Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                    for (int n; (n=zip.read(buf))!=-1;) {
                        remaining-=n;
                        if (remaining<0) throw new IOException("Brave extraction size exceeded");
                        out.write(buf,0,n);
                    }
                }
                sizes.setProperty(name,Long.toString(Files.size(file)));
            }
        }
        try (var out = Files.newOutputStream(dir.resolve("files.properties"),StandardOpenOption.CREATE_NEW)) {
            sizes.store(out,"WebDisplays Brave installation");
        }
    }

    private static boolean complete(Path dir) {
        try (var stream = Files.newInputStream(dir.resolve("files.properties"))) {
            Properties sizes = new Properties();
            sizes.load(stream);
            if (!sizes.containsKey("brave.exe") || sizes.stringPropertyNames().stream().noneMatch(n -> n.endsWith("/chrome.dll") || n.equals("chrome.dll"))) return false;
            for (String name : sizes.stringPropertyNames()) {
                Path file = dir.resolve(name).normalize();
                if (!file.startsWith(dir) || !Files.isRegularFile(file)
                        || Files.size(file)!=Long.parseLong(sizes.getProperty(name))) return false;
            }
            return true;
        } catch (IOException | IllegalArgumentException e) { return false; }
    }
}
