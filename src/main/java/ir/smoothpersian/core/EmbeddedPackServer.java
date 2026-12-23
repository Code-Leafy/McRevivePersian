package ir.smoothpersian.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Shared zero-config HTTP resource pack server reused by Paper/Purpur/Spigot/Bukkit/Folia,
 * Velocity, BungeeCord/Waterfall, and Sponge. Builds SmoothPersianFont.zip in memory
 * straight from SmoothPersianUniversal.jar's own bundled assets/.
 */
public final class EmbeddedPackServer {

    public interface LogCallback {
        void log(String message);
    }

    private static final String[] IP_PROVIDERS = {
        "https://api.ipify.org",
        "https://checkip.amazonaws.com",
        "https://icanhazip.com"
    };

    private HttpServer server;
    private byte[] packBytes;
    private byte[] sha1Bytes;
    private String sha1Hex;
    private int boundPort;
    private volatile String publicUrl;

    public static File resolveOwnJar(Class<?> anchorClass) {
        try {
            URL loc = anchorClass.getProtectionDomain().getCodeSource().getLocation();
            if (loc != null) {
                File f = new File(loc.toURI());
                if (f.isFile()) return f;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public void start(File pluginJar, String bindHost, int startPort, String configuredPublicUrl, final LogCallback logger) throws Exception {
        if (pluginJar == null || !pluginJar.isFile()) {
            throw new IOException("Could not locate SmoothPersianUniversal.jar on disk.");
        }
        buildZipFromJar(pluginJar);

        HttpServer http = bindFirstFreePort(bindHost, startPort);
        this.boundPort = http.getAddress().getPort();

        http.createContext("/SmoothPersianFont.zip", new HttpHandler() {
            @Override
            public void handle(HttpExchange ex) throws IOException {
                ex.getResponseHeaders().set("Content-Type", "application/zip");
                ex.getResponseHeaders().set("ETag", "\"" + sha1Hex + "\"");
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=3600");
                if ("HEAD".equalsIgnoreCase(ex.getRequestMethod())) {
                    ex.sendResponseHeaders(200, -1);
                    ex.close();
                    return;
                }
                ex.sendResponseHeaders(200, packBytes.length);
                OutputStream os = ex.getResponseBody();
                try {
                    os.write(packBytes);
                } finally {
                    os.close();
                }
            }
        });
        http.setExecutor(null);
        http.start();
        this.server = http;

        if (configuredPublicUrl != null && !configuredPublicUrl.trim().isEmpty()) {
            this.publicUrl = configuredPublicUrl.trim();
            emit(logger, "Auto-hosting SmoothPersianFont.zip at " + this.publicUrl
                + " (" + packBytes.length + " B, SHA-1: " + sha1Hex + ")");
        } else {
            this.publicUrl = "http://" + safeLocalIp() + ":" + boundPort + "/SmoothPersianFont.zip";
            final int p = this.boundPort;
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    String ip = detectPublicIp();
                    if (ip != null && !ip.isEmpty() && server != null) {
                        publicUrl = "http://" + ip + ":" + p + "/SmoothPersianFont.zip";
                        emit(logger, "Auto-detected pack URL: " + publicUrl
                            + " (" + packBytes.length + " B, SHA-1: " + sha1Hex + ")");
                    } else {
                        emit(logger, "Using local pack URL: " + publicUrl
                            + " (tip: set pack-public-url if behind NAT/proxy).");
                    }
                }
            }, "SmoothPersian-IPDetect");
            t.setDaemon(true);
            t.start();
        }
    }

    private static void emit(LogCallback logger, String msg) {
        if (logger != null) logger.log(msg);
    }

    private static HttpServer bindFirstFreePort(String bindHost, int startPort) throws IOException {
        IOException last = null;
        for (int port = startPort; port < startPort + 20; port++) {
            try {
                return HttpServer.create(new InetSocketAddress(bindHost, port), 0);
            } catch (IOException e) {
                last = e;
            }
        }
        try {
            return HttpServer.create(new InetSocketAddress(bindHost, 0), 0);
        } catch (IOException e) {
            throw (last != null ? last : e);
        }
    }

    private static String safeLocalIp() {
        try {
            String host = InetAddress.getLocalHost().getHostAddress();
            if (host != null && !host.isEmpty() && host.indexOf(':') == -1) return host;
        } catch (Throwable ignored) {}
        return "127.0.0.1";
    }

    private static String detectPublicIp() {
        for (String endpoint : IP_PROVIDERS) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(endpoint).openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3000);
                conn.setRequestProperty("User-Agent", "SmoothPersianUniversal/2.4");
                if (conn.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                    try {
                        String ip = br.readLine();
                        if (ip != null) {
                            ip = ip.trim();
                            if (ip.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
                                return ip;
                            }
                        }
                    } finally {
                        br.close();
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }

    public void stop() {
        if (server != null) {
            try {
                server.stop(0);
            } catch (Throwable ignored) {}
            server = null;
        }
    }

    public String getPublicUrl() {
        return publicUrl;
    }

    public byte[] getSha1Bytes() {
        return sha1Bytes;
    }

    public String getSha1Hex() {
        return sha1Hex;
    }

    public int getSizeBytes() {
        return packBytes != null ? packBytes.length : 0;
    }

    private void buildZipFromJar(File jarPath) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ZipOutputStream zos = new ZipOutputStream(baos);
        zos.setLevel(Deflater.BEST_COMPRESSION);
        try {
            String mcmeta = "{\n"
                + "  \"pack\": {\n"
                + "    \"description\": \"Smooth Persian Font (Auto-served by SmoothPersianUniversal v2.4)\",\n"
                + "    \"pack_format\": 64,\n"
                + "    \"supported_formats\": { \"min_inclusive\": 1, \"max_inclusive\": 999 },\n"
                + "    \"min_format\": [1, 0],\n"
                + "    \"max_format\": [999, 0]\n"
                + "  }\n"
                + "}\n";
            zos.putNextEntry(new ZipEntry("pack.mcmeta"));
            zos.write(mcmeta.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            JarFile jar = new JarFile(jarPath);
            try {
                byte[] buf = new byte[8192];
                Enumeration<JarEntry> entries = jar.entries();
                while (entries.hasMoreElements()) {
                    JarEntry je = entries.nextElement();
                    if (je.isDirectory() || !je.getName().startsWith("assets/")) {
                        continue;
                    }
                    zos.putNextEntry(new ZipEntry(je.getName()));
                    InputStream is = jar.getInputStream(je);
                    try {
                        int r;
                        while ((r = is.read(buf)) != -1) {
                            zos.write(buf, 0, r);
                        }
                    } finally {
                        is.close();
                    }
                    zos.closeEntry();
                }
            } finally {
                jar.close();
            }
        } finally {
            zos.close();
        }
        this.packBytes = baos.toByteArray();
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        this.sha1Bytes = md.digest(this.packBytes);
        StringBuilder hex = new StringBuilder(this.sha1Bytes.length * 2);
        for (byte b : this.sha1Bytes) {
            hex.append(String.format("%02x", b & 0xFF));
        }
        this.sha1Hex = hex.toString();
    }
}
