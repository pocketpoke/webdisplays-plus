package com.cinemamod.webdisplays;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

// One dedicated Brave profile per instance. CDP is carried over anonymous pipes only.
final class BraveRuntime {
    private static BraveRuntime instance;
    private final Thread shutdownHook = new Thread(this::shutdown, "WebDisplays Brave shutdown");
    private static long retryAfter;
    private static final Gson JSON = new Gson();
    private final Process host;
    private final BlockingQueue<String> output = new LinkedBlockingQueue<>();
    private final Map<Integer,Consumer<JsonObject>> replies = new ConcurrentHashMap<>();
    final Map<String,BravePage> pages = new ConcurrentHashMap<>();
    private int sequence;
    volatile boolean failed;
    private volatile String userAgent;
    private volatile JsonObject userAgentMetadata;
    private boolean identityDone;
    private final List<Runnable> identityWaiters = new ArrayList<>();

    static synchronized BraveRuntime get() {
        if (instance != null && instance.host.isAlive() && !instance.failed) return instance;
        if (System.nanoTime() < retryAfter) return null;
        try {
            instance = new BraveRuntime();
            return instance;
        } catch (IOException e) {
            retryAfter = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            LoggerFactory.getLogger("WebDisplays").error("Could not start Brave", e);
            return null;
        }
    }

    private BraveRuntime() throws IOException {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("webdisplays-brave").toAbsolutePath();
        Path exe = null;
        for (String key : List.of("LOCALAPPDATA","ProgramFiles","ProgramFiles(x86)")) {
            String root = System.getenv(key);
            if (root == null) continue;
            Path candidate = Path.of(root,"BraveSoftware","Brave-Browser","Application","brave.exe");
            if (Files.isRegularFile(candidate)) { exe = candidate; break; }
        }
        if (exe == null) throw new IOException("Install Brave Browser for Windows");
        Path profile = dir.resolve("profile");
        host = new ProcessBuilder(dir.resolve("BraveHost.exe").toString(), exe.toString(),
                profile.toString(), Long.toString(ProcessHandle.current().pid()))
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        send(null,"Target.setDiscoverTargets",Map.of("discover",true),null);
        Runtime.getRuntime().addShutdownHook(shutdownHook);
        Thread writer = Thread.ofPlatform().daemon().name("Brave commands").start(() -> {
            try (var sink = host.getOutputStream()) {
                while (true) {
                    sink.write(output.take().getBytes(StandardCharsets.UTF_8));
                    sink.flush();
                }
            } catch (IOException | InterruptedException ignored) { failed = true; }
        });
        Thread.ofPlatform().daemon().name("Brave events").start(() -> {
            try (var in = host.inputReader(StandardCharsets.UTF_8)) {
                char[] buf = new char[32768];
                var message = new StringBuilder();
                for (int n; (n = in.read(buf)) != -1;) {
                    int start = 0;
                    for (int i=0; i<n; i++) if (buf[i]==0) {
                        message.append(buf,start,i-start);
                        dispatch(JsonParser.parseString(message.toString()).getAsJsonObject());
                        message.setLength(0);
                        start=i+1;
                    }
                    message.append(buf,start,n-start);
                }
            } catch (Exception e) {
                LoggerFactory.getLogger("WebDisplays").error("Brave connection failed", e);
            } finally {
                failed=true;
                writer.interrupt();
                replies.clear();
                pages.clear();
            }
        });
        resolveIdentity();
    }

    // Brave advertises itself as HeadlessChrome over the debugging pipe. Read the running
    // browser's real user agent and Client Hints from a throwaway secure page, then hand the
    // desktop values to every display page before its first navigation.
    private void resolveIdentity() {
        Thread.ofPlatform().daemon().name("WebDisplays Brave identity").start(() -> {
            String targetId = null;
            try {
                JsonObject created = call(null, "Target.createTarget", Map.of("url", "chrome://version/"), 3);
                if (created == null || !created.has("targetId")) return;
                targetId = created.get("targetId").getAsString();
                JsonObject attached = call(null, "Target.attachToTarget", Map.of("targetId", targetId, "flatten", true), 3);
                if (attached == null || !attached.has("sessionId")) return;
                String session = attached.get("sessionId").getAsString();
                String expression = "(async()=>{const d=navigator.userAgentData;if(!d)return '';"
                        + "const h=await d.getHighEntropyValues(['architecture','bitness','brands','fullVersionList',"
                        + "'mobile','model','platform','platformVersion','uaFullVersion','wow64','formFactors']);"
                        + "return JSON.stringify({ua:navigator.userAgent,high:h});})()";
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
                while (!failed && System.nanoTime() < deadline) {
                    JsonObject reply = call(session, "Runtime.evaluate", Map.of("expression", expression,
                            "awaitPromise", true, "returnByValue", true), 1);
                    String json = evaluateString(reply);
                    if (!json.isEmpty()) {
                        JsonObject meta = JsonParser.parseString(json).getAsJsonObject();
                        JsonObject hints = meta.getAsJsonObject("high");
                        JsonObject data = new JsonObject();
                        for (String key : List.of("brands", "fullVersionList", "platform", "platformVersion",
                                "architecture", "model", "mobile", "bitness", "wow64", "formFactors"))
                            if (hints.has(key)) data.add(key, hints.get(key));
                        userAgent = meta.get("ua").getAsString().replace("HeadlessChrome/", "Chrome/");
                        userAgentMetadata = data;
                        return;
                    }
                    Thread.sleep(100);
                }
                LoggerFactory.getLogger("WebDisplays").warn("Could not read Brave user agent metadata");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                LoggerFactory.getLogger("WebDisplays").warn("Could not read Brave user agent metadata", e);
            } finally {
                if (targetId != null) send(null, "Target.closeTarget", Map.of("targetId", targetId), null);
                finishIdentity();
            }
        });
    }

    private JsonObject call(String session, String method, Map<String,?> params, long timeoutSeconds) {
        CompletableFuture<JsonObject> reply = new CompletableFuture<>();
        send(session, method, params, reply::complete);
        try {
            return reply.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | TimeoutException e) {
            return null;
        }
    }

    private static String evaluateString(JsonObject reply) {
        if (reply == null || !reply.has("result")) return "";
        JsonObject result = reply.getAsJsonObject("result");
        if (result == null || !result.has("value") || !result.get("value").isJsonPrimitive()) return "";
        return result.get("value").getAsString();
    }

    void whenIdentityReady(Runnable action) {
        boolean ready;
        synchronized (this) {
            ready = identityDone;
            if (!ready) identityWaiters.add(action);
        }
        if (ready) action.run();
    }

    private void finishIdentity() {
        List<Runnable> waiters;
        synchronized (this) {
            identityDone = true;
            waiters = new ArrayList<>(identityWaiters);
            identityWaiters.clear();
        }
        for (Runnable action : waiters) {
            try { action.run(); }
            catch (RuntimeException e) { LoggerFactory.getLogger("WebDisplays").error("Could not start Brave page", e); }
        }
    }

    String desktopUserAgent() { return userAgent; }
    JsonObject userAgentMetadata() { return userAgentMetadata; }

    private void shutdown() {
        if (!host.isAlive()) return;
        try {
            send(null,"Browser.close",Map.of(),null);
            if (!host.waitFor(2500,TimeUnit.MILLISECONDS))
                host.children().forEach(ProcessHandle::destroy);
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    synchronized void send(String session, String method, Map<String,?> params, Consumer<JsonObject> reply) {
        if (failed) return;
        int id = ++sequence;
        JsonObject request = new JsonObject();
        request.addProperty("id",id);
        if (session != null) request.addProperty("sessionId",session);
        request.addProperty("method",method);
        request.add("params",JSON.toJsonTree(params));
        if (reply != null) replies.put(id,reply);
        output.add(JSON.toJson(request) + '\0');
    }

    private void dispatch(JsonObject msg) {
        if (msg.has("id")) {
            var callback = replies.remove(msg.get("id").getAsInt());
            if (callback != null) callback.accept(msg.getAsJsonObject("result"));
        } else if ("Target.targetCreated".equals(msg.get("method").getAsString())) {
            // No invisible popup windows playing after their owning tab has closed.
            var info = msg.getAsJsonObject("params").getAsJsonObject("targetInfo");
            if (info.has("openerId") && "page".equals(info.get("type").getAsString()))
                send(null,"Target.closeTarget",Map.of("targetId",info.get("targetId").getAsString()),null);
        } else if (msg.has("sessionId")) {
            var page = pages.get(msg.get("sessionId").getAsString());
            if (page != null) page.event(msg.get("method").getAsString(),msg.getAsJsonObject("params"));
        }
    }
}
