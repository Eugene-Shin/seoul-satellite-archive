package com.all4land.seoulsatellitearchive.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.all4land.seoulsatellitearchive.archive.ArchiveDownloader.Source;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// localhost가 127.0.0.1로 리다이렉트한다. 토큰은 localhost에만 보내도록 해서 다른 호스트로 넘어갈 때 빠지는지 본다
class ArchiveDownloaderTest {

    private static final byte[] BODY = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);
    private static final String ETAG = "\"v1\"";

    @TempDir
    Path root;

    private final ArchiveDownloader downloader = new ArchiveDownloader();
    private final Map<String, String> authorization = new ConcurrentHashMap<>();
    private HttpServer server;
    private String contentType;
    private String receivedRange;

    @BeforeEach
    void setUp() throws IOException {
        contentType = "image/tiff";
        // 모든 주소에 열어야 localhost와 127.0.0.1로 둘 다 들어온다
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/start", exchange -> {
            record(exchange);
            exchange.getResponseHeaders().set("Location", "http://127.0.0.1:" + port() + "/file");
            exchange.sendResponseHeaders(303, -1);
            exchange.close();
        });
        server.createContext("/file", this::file);
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void followsRedirectAndDropsTokenForOtherHost() throws IOException {
        Path target = root.resolve("a.tif");

        downloader.download(source(null), target, null, etag -> {});

        assertThat(authorization).containsEntry("/start", "Bearer secret").containsEntry("/file", "-");
        assertThat(Files.readAllBytes(target)).isEqualTo(BODY);
    }

    @Test
    void resumesThroughRedirect() throws IOException {
        Path target = root.resolve("a.tif");
        Files.write(root.resolve("a.tif.part"), Arrays.copyOf(BODY, 4));

        downloader.download(source(null), target, ETAG, etag -> {});

        assertThat(receivedRange).isEqualTo("bytes=4-");
        assertThat(Files.readAllBytes(target)).isEqualTo(BODY);
    }

    // 로그인 페이지를 파일로 저장하지 않고, 받다 만 .part도 그대로 둔다
    @Test
    void failsOnHtmlAndKeepsPart() throws IOException {
        contentType = "text/html; charset=utf-8";
        Path part = root.resolve("a.tif.part");
        Files.write(part, Arrays.copyOf(BODY, 4));

        assertThatThrownBy(() -> downloader.download(source(null), root.resolve("a.tif"), null, etag -> {}))
                .isInstanceOf(ArchiveDownloadException.class)
                .hasMessageContaining("HTML");
        assertThat(Files.readAllBytes(part)).isEqualTo(Arrays.copyOf(BODY, 4));
        assertThat(root.resolve("a.tif")).doesNotExist();
    }

    @Test
    void savesHtmlWhenSourceSaysHtml() throws IOException {
        contentType = "text/html";
        Path target = root.resolve("index.html");

        downloader.download(source("text/html"), target, null, etag -> {});

        assertThat(target).exists();
    }

    private Source source(String mediaType) {
        return new Source(
                "http://localhost:" + port() + "/start",
                mediaType,
                uri -> "localhost".equals(uri.getHost()) ? Optional.of("secret") : Optional.empty());
    }

    private void file(HttpExchange exchange) throws IOException {
        try (exchange) {
            record(exchange);
            receivedRange = exchange.getRequestHeaders().getFirst("Range");
            exchange.getResponseHeaders().set("ETag", ETAG);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            byte[] body = BODY;
            int code = 200;
            if (receivedRange != null
                    && ETAG.equals(exchange.getRequestHeaders().getFirst("If-Range"))) {
                int from = Integer.parseInt(receivedRange.substring("bytes=".length(), receivedRange.indexOf('-')));
                body = Arrays.copyOfRange(BODY, from, BODY.length);
                code = 206;
            }
            exchange.sendResponseHeaders(code, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    private void record(HttpExchange exchange) {
        String value = exchange.getRequestHeaders().getFirst("Authorization");
        authorization.put(exchange.getRequestURI().getPath(), value == null ? "-" : value);
    }

    private int port() {
        return server.getAddress().getPort();
    }
}
