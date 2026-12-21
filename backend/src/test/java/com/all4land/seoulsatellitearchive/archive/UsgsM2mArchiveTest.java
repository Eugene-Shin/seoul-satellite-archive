package com.all4land.seoulsatellitearchive.archive;

import static org.assertj.core.api.Assertions.assertThat;

import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import com.all4land.seoulsatellitearchive.global.config.TestcontainersConfiguration;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// USGS M2M과 파일 서버 대신 JDK 내장 HTTP 서버를 쓴다. fixture 영상 하나를 Landsat 9 영상으로 바꿔 받는다
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
@Sql("/fixtures/search-images.sql")
class UsgsM2mArchiveTest {

    private static final byte[] BODY = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);
    private static final String SCENE = "LC91150342026344LGN00";
    private static final String BAND_FILE = "LC09_L2SP_115034_20261210_20261211_02_T2_SR_B4.TIF";

    private static final HttpServer SERVER = startServer();

    // 로그인할 때마다 새 키를 주고, 이 목록에 있는 키만 받는다. 테스트마다 비워서 앞선 테스트가 받아 둔 키는 만료된 것으로 본다
    private static final Set<String> validKeys = new HashSet<>();
    private static final List<JsonNode> optionsRequests = new ArrayList<>();
    private static int logins;
    private static int authRejections;
    private static int downloadRequests;
    private static boolean preparing;

    @Autowired
    ArchiveService archiveService;

    @Autowired
    ArchiveProperties properties;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager entityManager;

    private long fileId;

    @DynamicPropertySource
    static void usgs(DynamicPropertyRegistry registry) {
        registry.add("app.archive.usgs.api-url", () -> baseUrl() + "/m2m");
        registry.add("PROVIDER_USGS_USERNAME", () -> "user");
        registry.add("PROVIDER_USGS_TOKEN", () -> "secret");
    }

    @BeforeEach
    void setUp() throws IOException {
        validKeys.clear();
        optionsRequests.clear();
        logins = 0;
        authRejections = 0;
        downloadRequests = 0;
        preparing = false;
        deleteRoot();
        jdbc.update("""
                UPDATE satellite_image
                SET collection_id = (SELECT collection_id FROM image_collection WHERE code = 'landsat-c2l2-sr'),
                    satellite = 'LANDSAT-9',
                    raw_metadata = jsonb_build_object('properties', jsonb_build_object('landsat:scene_id', ?))
                WHERE source_id = 'fx-s2-low'
                """, SCENE);
        fileId = jdbc.queryForObject(
                "SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B04.tif'", Long.class);
        linkTo(BAND_FILE);
        jdbc.update(
                "INSERT INTO archive_file (file_id, status, archive_path) VALUES (?, 'QUEUED', 't/B04.TIF')", fileId);
    }

    @AfterEach
    void tearDown() throws IOException {
        deleteRoot();
    }

    // 영상의 데이터셋·영상 번호로 파일 목록을 받고, 이름이 같은 파일의 주소를 받아 키 없이 받는다
    @Test
    void archivesThroughM2m() throws IOException {
        archiveService.processNext();

        assertThat(row()).containsEntry("status", "ARCHIVED");
        assertThat(Files.readAllBytes(properties.root().resolve("t/B04.TIF"))).isEqualTo(BODY);
        assertThat(optionsRequests).singleElement().satisfies(body -> {
            assertThat(body.path("datasetName").asString()).isEqualTo("landsat_ot_c2_l2");
            assertThat(body.path("entityIds").path(0).asString()).isEqualTo(SCENE);
        });
        assertThat(logins).isEqualTo(1);
    }

    // 받아 둔 키가 만료되면 한 번 다시 로그인하고 이어서 받는다
    @Test
    void logsInAgainWhenKeyExpires() {
        archiveService.processNext();
        validKeys.clear();
        logins = 0;
        authRejections = 0;
        // 테스트 트랜잭션 하나로 돌아서, SQL로 되돌리기 전에 JPA가 미뤄 둔 ARCHIVED를 먼저 쓴다
        entityManager.flush();
        jdbc.update("UPDATE archive_file SET status = 'QUEUED' WHERE file_id = ?", fileId);

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "ARCHIVED");
        assertThat(authRejections).isEqualTo(1);
        assertThat(logins).isEqualTo(1);
    }

    // 썸네일처럼 M2M 목록에 없는 파일은 다시 시도하지 않고 실패로 남긴다
    @Test
    void failsWhenFileIsNotInM2m() {
        linkTo("LC09_L2SP_115034_20261210_20261211_02_T2_thumb_small.jpeg");

        archiveService.processNext();

        assertThat(row())
                .containsEntry("status", "FAILED")
                .containsEntry("failure_reason", "USGS M2M에서 받을 수 없는 파일입니다.");
        assertThat(downloadRequests).isZero();
    }

    // USGS가 파일을 준비하는 중이면 재시도 간격만큼 다시 묻고, 그래도 준비 중이면 실패로 남긴다
    @Test
    void retriesWhileUsgsPrepares() {
        preparing = true;

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "FAILED").containsEntry("failure_reason", "USGS가 파일을 준비하고 있습니다.");
        assertThat(downloadRequests).isEqualTo(1 + properties.retryDelays().size());
    }

    // 데이터셋을 정해 두지 않은 위성의 영상은 M2M에 묻지 않는다
    @Test
    void failsWhenSatelliteHasNoDataset() {
        jdbc.update("UPDATE satellite_image SET satellite = 'LANDSAT-1' WHERE source_id = 'fx-s2-low'");

        archiveService.processNext();

        assertThat(row())
                .containsEntry("status", "FAILED")
                .containsEntry("failure_reason", "M2M 데이터셋이 정해지지 않은 위성입니다(LANDSAT-1).");
        assertThat(optionsRequests).isEmpty();
    }

    private void linkTo(String fileName) {
        jdbc.update(
                "UPDATE image_file SET href = ? WHERE file_id = ?",
                "https://landsatlook.usgs.gov/data/collection02/level-2/" + fileName,
                fileId);
    }

    private Map<String, Object> row() {
        entityManager.flush();
        return jdbc.queryForMap("SELECT * FROM archive_file WHERE file_id = ?", fileId);
    }

    private void deleteRoot() throws IOException {
        if (!Files.exists(properties.root())) {
            return;
        }
        try (Stream<Path> paths = Files.walk(properties.root())) {
            paths.sorted(Comparator.reverseOrder())
                    .forEach(path -> path.toFile().delete());
        }
    }

    private static String baseUrl() {
        return "http://localhost:" + SERVER.getAddress().getPort();
    }

    private static HttpServer startServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/m2m/login-token", exchange -> {
                String key = "key-" + ++logins;
                validKeys.add(key);
                respond(exchange, Map.of("data", key));
            });
            server.createContext("/m2m/download-options", exchange -> {
                if (rejectKey(exchange)) {
                    return;
                }
                optionsRequests.add(JsonMapper.shared().readTree(exchange.getRequestBody()));
                Map<String, Object> file =
                        Map.of("id", "p1", "entityId", "L2SR_SR_B4_TIF", "displayId", BAND_FILE, "available", true);
                Map<String, Object> product = Map.of("id", "bundle", "secondaryDownloads", List.of(file));
                respond(exchange, Map.of("data", List.of(product, product)));
            });
            server.createContext("/m2m/download-request", exchange -> {
                if (rejectKey(exchange)) {
                    return;
                }
                downloadRequests++;
                Map<String, Object> data = preparing
                        ? Map.of("availableDownloads", List.of(), "preparingDownloads", List.of(Map.of("url", "x")))
                        : Map.of("availableDownloads", List.of(Map.of("url", baseUrl() + "/file")));
                respond(exchange, Map.of("data", data));
            });
            server.createContext("/file", exchange -> {
                try (exchange) {
                    assertThat(exchange.getRequestHeaders().containsKey("Authorization"))
                            .isFalse();
                    exchange.sendResponseHeaders(200, BODY.length);
                    exchange.getResponseBody().write(BODY);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean rejectKey(HttpExchange exchange) throws IOException {
        if (validKeys.contains(exchange.getRequestHeaders().getFirst("X-Auth-Token"))) {
            return false;
        }
        authRejections++;
        respond(exchange, Map.of("errorCode", "AUTH_KEY_INVALID", "errorMessage", "API key is invalid"));
        return true;
    }

    private static void respond(HttpExchange exchange, Map<String, Object> body) throws IOException {
        try (exchange) {
            byte[] json = JsonMapper.shared().writeValueAsBytes(body);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, json.length);
            exchange.getResponseBody().write(json);
        }
    }
}
