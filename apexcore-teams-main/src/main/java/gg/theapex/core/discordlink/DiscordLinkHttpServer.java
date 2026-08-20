package gg.theapex.core.discordlink;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.theapex.core.ApexCore;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/**
 * Minimal HTTP server for the Discord bot's Phase-2 verification (see apex-discordbot linkApi.js).
 */
public final class DiscordLinkHttpServer {

    private final ApexCore plugin;
    private final DiscordLinkManager manager;
    private final String apiSecret;
    private HttpServer server;

    public DiscordLinkHttpServer(ApexCore plugin, DiscordLinkManager manager, String apiSecret) {
        this.plugin = plugin;
        this.manager = manager;
        this.apiSecret = apiSecret == null ? "" : apiSecret;
    }

    public void start(String host, int port) throws IOException {
        stop();
        InetSocketAddress addr = new InetSocketAddress(host, port);
        server = HttpServer.create(addr, 0);
        server.createContext("/links", new LinksHandler());
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(2));
        server.start();
        plugin.getLogger().info("[DiscordLink] HTTP API listening on http://" + host + ":" + port + "/links");
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            plugin.getLogger().info("[DiscordLink] HTTP API stopped.");
        }
    }

    private boolean authorize(HttpExchange ex) {
        String secret = ex.getRequestHeaders().getFirst("X-Api-Secret");
        if (apiSecret.isEmpty()) return false;
        return apiSecret.equals(secret);
    }

    private void send(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        OutputStream os = ex.getResponseBody();
        os.write(bytes);
        os.close();
    }

    private final class LinksHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange ex) throws IOException {
            try {
                if (!authorize(ex)) {
                    send(ex, 401, "{\"error\":\"unauthorized\"}");
                    return;
                }
                String method = ex.getRequestMethod();
                if ("POST".equalsIgnoreCase(method)) {
                    handlePost(ex);
                } else if ("GET".equalsIgnoreCase(method)) {
                    handleGet(ex);
                } else {
                    send(ex, 405, "{\"error\":\"method not allowed\"}");
                }
            } catch (Exception e) {
                plugin.getLogger().warning("[DiscordLink] HTTP error: " + e.getMessage());
                send(ex, 500, "{\"error\":\"internal\"}");
            }
        }

        private void handlePost(HttpExchange ex) throws IOException {
            String raw = readBody(ex);
            JsonObject json;
            try {
                json = new JsonParser().parse(raw).getAsJsonObject();
            } catch (Exception e) {
                send(ex, 400, "{\"error\":\"invalid json\"}");
                return;
            }
            if (!json.has("discordId")) {
                send(ex, 400, "{\"error\":\"missing discordId\"}");
                return;
            }
            String discordId = json.get("discordId").getAsString();
            if (discordId == null || discordId.isEmpty()) {
                send(ex, 400, "{\"error\":\"invalid discordId\"}");
                return;
            }
            String[] created = manager.createLink(discordId);
            String code = created[0];
            String expiresAt = created[1];
            send(ex, 201, "{\"code\":\"" + code + "\",\"expiresAt\":" + expiresAt + "}");
        }

        private void handleGet(HttpExchange ex) throws IOException {
            String query = ex.getRequestURI().getQuery();
            if (query == null || !query.contains("discordId=")) {
                send(ex, 400, "{\"error\":\"missing discordId\"}");
                return;
            }
            String discordId = null;
            for (String pair : query.split("&")) {
                int i = pair.indexOf('=');
                if (i > 0 && "discordId".equals(pair.substring(0, i))) {
                    discordId = java.net.URLDecoder.decode(pair.substring(i + 1), "UTF-8");
                    break;
                }
            }
            if (discordId == null || discordId.isEmpty()) {
                send(ex, 400, "{\"error\":\"invalid discordId\"}");
                return;
            }
            String body = manager.jsonStatusForDiscordId(discordId);
            if (body == null) {
                send(ex, 404, "{\"error\":\"not found\"}");
            } else {
                send(ex, 200, body);
            }
        }

        private String readBody(HttpExchange ex) throws IOException {
            java.io.InputStream is = ex.getRequestBody();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[512];
            int n;
            while ((n = is.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toString("UTF-8");
        }
    }
}
