import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.Executors;

import org.mpxj.ProjectFile;
import org.mpxj.reader.UniversalProjectReader;
import org.mpxj.writer.FileFormat;
import org.mpxj.writer.UniversalProjectWriter;

/**
 * Keystone MPP -> MSPDI XML converter.
 *
 * A tiny dependency-free HTTP service (JDK built-in HttpServer) that wraps MPXJ.
 * POST any supported schedule file (.mpp, .mpx, MSPDI .xml, Primavera XER/PMXML, etc.)
 * to /convert and it returns Microsoft Project MSPDI XML, which the Keystone app imports.
 */
public class Converter {

    private static final long MAX_BYTES = 25L * 1024 * 1024; // 25 MB

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/convert", new ConvertHandler());
        server.createContext("/", exchange -> {
            addCors(exchange);
            byte[] body = "Keystone MPP->XML converter is running. POST a schedule file to /convert."
                    .getBytes(StandardCharsets.UTF_8);
            send(exchange, 200, "text/plain; charset=utf-8", body);
        });

        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();
        System.out.println("Keystone converter listening on port " + port);
    }

    static class ConvertHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            addCors(exchange);
            String method = exchange.getRequestMethod();

            if ("OPTIONS".equalsIgnoreCase(method)) { // CORS preflight
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }
            if (!"POST".equalsIgnoreCase(method)) {
                send(exchange, 405, "text/plain", "POST a schedule file to this endpoint.".getBytes());
                return;
            }

            File in = null;
            File out = null;
            try {
                byte[] data = exchange.getRequestBody().readAllBytes();
                if (data.length == 0) {
                    send(exchange, 400, "text/plain", "Empty request body.".getBytes());
                    return;
                }
                if (data.length > MAX_BYTES) {
                    send(exchange, 413, "text/plain", "File too large (max 25 MB).".getBytes());
                    return;
                }

                in = File.createTempFile("keystone-in-", ".dat");
                Files.write(in.toPath(), data);

                ProjectFile project = new UniversalProjectReader().read(in);
                if (project == null) {
                    send(exchange, 422, "text/plain",
                            "Could not recognize this file as a supported schedule format.".getBytes());
                    return;
                }

                out = File.createTempFile("keystone-out-", ".xml");
                new UniversalProjectWriter(FileFormat.MSPDI).write(project, out.getAbsolutePath());

                byte[] xml = Files.readAllBytes(out.toPath());
                send(exchange, 200, "application/xml; charset=utf-8", xml);
            } catch (Exception e) {
                String msg = "Conversion failed: " + (e.getMessage() == null ? e.toString() : e.getMessage());
                send(exchange, 500, "text/plain", msg.getBytes(StandardCharsets.UTF_8));
            } finally {
                if (in != null) in.delete();
                if (out != null) out.delete();
            }
        }
    }

    private static void addCors(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
        exchange.close();
    }
}
