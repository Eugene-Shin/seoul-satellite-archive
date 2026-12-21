package com.all4land.seoulsatellitearchive.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.all4land.seoulsatellitearchive.archive.dto.ArchiveFileResponse;
import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import com.all4land.seoulsatellitearchive.global.config.TestcontainersConfiguration;
import com.all4land.seoulsatellitearchive.global.exception.BusinessException;
import com.all4land.seoulsatellitearchive.global.response.CommonErrorCode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

// 출처 대신 JDK 내장 HTTP 서버로 받는다. 서버는 Range + If-Range(ETag가 같을 때만 206)를 따른다
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
@Sql("/fixtures/search-images.sql")
class ArchiveServiceTest {

    private static final byte[] BODY = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);
    private static final String ETAG = "\"v1\"";

    @Autowired
    ArchiveService archiveService;

    @Autowired
    ArchiveProperties properties;

    @Autowired
    JdbcTemplate jdbc;

    // 테스트 트랜잭션 하나로 돌아서 JPA 변경을 SQL로 읽기 전에 내보낸다
    @Autowired
    EntityManager entityManager;

    private HttpServer server;
    private int status;
    private String errorBody;
    // 처음 몇 번의 요청에 503을 돌려준다(잠깐 멈췄다 살아나는 출처). 그다음 요청부터 파일을 준다
    private int failuresBeforeSuccess;
    private int requests;
    private String contentType;
    private boolean truncate;
    private byte[] source;
    private String receivedRange;
    private long fileId;

    @BeforeEach
    void setUp() throws IOException {
        status = 200;
        errorBody = null;
        failuresBeforeSuccess = 0;
        requests = 0;
        contentType = null;
        truncate = false;
        source = BODY;
        receivedRange = null;
        deleteRoot();
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        fileId = jdbc.queryForObject(
                "SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B04.tif'", Long.class);
        jdbc.update(
                "UPDATE image_file SET href = ? WHERE file_id = ?",
                "http://localhost:" + server.getAddress().getPort() + "/B04",
                fileId);
    }

    @AfterEach
    void tearDown() throws IOException {
        server.stop(0);
        deleteRoot();
    }

    @Test
    void enqueueQueuesFilesWithPathsOnce() {
        long imageId =
                jdbc.queryForObject("SELECT image_id FROM satellite_image WHERE source_id = 'fx_s1'", Long.class);

        assertThat(archiveService.enqueue(imageId)).isEqualTo(1);
        assertThat(archiveService.enqueue(imageId)).isZero();
        assertThat(jdbc.queryForObject("""
                        SELECT a.archive_path FROM archive_file a JOIN image_file f ON f.file_id = a.file_id
                        WHERE f.image_id = ?
                        """, String.class, imageId))
                .isEqualTo("SENTINEL-1/SLC/ASC-127/20260111T093000_fx_s1/original.zip");
    }

    // 출처가 갱신한 영상: 받은·실패한 파일은 다시 받고, 행이 없던 파일은 새로 넣는다
    @Test
    void refreshRequeuesArchivedAndFailedFiles() {
        insertQueued("t/a.tif", ETAG);
        jdbc.update("""
                UPDATE archive_file SET status = 'ARCHIVED', size_bytes = 1, archived_at = now() WHERE file_id = ?
                """, fileId);
        jdbc.update("""
                INSERT INTO archive_file (file_id, status, archive_path, failure_reason)
                SELECT file_id, 'FAILED', 't/b.tif', '출처가 500으로 응답했습니다.'
                FROM image_file WHERE href = 'https://fx.test/s2/B01.tif'
                """);
        long imageId =
                jdbc.queryForObject("SELECT image_id FROM satellite_image WHERE source_id = 'fx-s2-low'", Long.class);

        assertThat(archiveService.refresh(imageId)).isEqualTo(3);
        entityManager.flush();

        assertThat(jdbc.queryForList("""
                        SELECT a.status || ' ' || coalesce(a.failure_reason, '-')
                        FROM archive_file a JOIN image_file f ON f.file_id = a.file_id
                        WHERE f.image_id = ?
                        """, String.class, imageId)).hasSize(5).containsOnly("QUEUED -");
    }

    // 하트비트가 오래 멈춘 파일만 대기열로 되돌린다
    @Test
    void heartbeatRequeuesStaleArchiving() {
        insertQueued("t/a.tif", null);
        jdbc.update("""
                UPDATE archive_file SET status = 'ARCHIVING', heartbeat_at = now() - interval '11 minutes'
                WHERE file_id = ?
                """, fileId);
        jdbc.update("""
                INSERT INTO archive_file (file_id, status, archive_path, heartbeat_at)
                SELECT file_id, 'ARCHIVING', 't/b.tif', now() - interval '1 minute'
                FROM image_file WHERE href = 'https://fx.test/s2/B01.tif'
                """);

        archiveService.heartbeat();

        assertThat(row()).containsEntry("status", "QUEUED");
        assertThat(jdbc.queryForObject("SELECT status FROM archive_file WHERE archive_path = 't/b.tif'", String.class))
                .isEqualTo("ARCHIVING");
    }

    // 영상을 지우면 함께 지워진 행의 파일과 빈 폴더를 지운다
    @Test
    void cleanupDeletesFilesOfDeletedImage() throws IOException {
        insertQueued("t/a.tif", null);
        archiveService.processNext();
        entityManager.flush();
        writePart("t/a.tif", BODY);

        jdbc.update("DELETE FROM satellite_image WHERE source_id = 'fx-s2-low'");
        assertThat(properties.root().resolve("t/a.tif")).exists();
        archiveService.cleanup();

        assertThat(properties.root().resolve("t")).doesNotExist();
        assertThat(trashCount()).isZero();
    }

    // 지운 장면을 다시 수집해 같은 경로를 쓰고 있으면 파일을 남긴다
    @Test
    void cleanupKeepsFileWhenPathIsReused() throws IOException {
        insertQueued("t/a.tif", null);
        jdbc.update("DELETE FROM archive_file WHERE file_id = ?", fileId);
        insertQueued("t/a.tif", null);
        archiveService.processNext();
        entityManager.flush();
        assertThat(trashCount()).isEqualTo(1);

        archiveService.cleanup();

        assertThat(properties.root().resolve("t/a.tif")).exists();
        assertThat(trashCount()).isZero();
    }

    // zip은 목차를 기록한다. 폴더 항목은 빼고 크기는 압축을 푼 크기
    @Test
    void recordsZipEntries() throws IOException {
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(zip)) {
            out.putNextEntry(new ZipEntry("SAFE/"));
            out.putNextEntry(new ZipEntry("SAFE/manifest.safe"));
            out.write(BODY);
            out.putNextEntry(new ZipEntry("SAFE/measurement/iw1-vv.tiff"));
            out.write(new byte[1000]);
        }
        source = zip.toByteArray();
        insertQueued("t/original.zip", null);

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "ARCHIVED");
        assertThat(jdbc.queryForObject(
                        "SELECT entries::text FROM archive_file WHERE file_id = ?", String.class, fileId))
                .isEqualTo("[{\"path\": \"SAFE/manifest.safe\", \"size\": 16},"
                        + " {\"path\": \"SAFE/measurement/iw1-vv.tiff\", \"size\": 1000}]");
        long imageId = jdbc.queryForObject("SELECT image_id FROM image_file WHERE file_id = ?", Long.class, fileId);
        assertThat(archiveService.files(imageId))
                .filteredOn(file -> file.fileId().equals(fileId))
                .singleElement()
                .extracting(ArchiveFileResponse::entries)
                .isEqualTo(List.of(
                        new ArchiveEntry("SAFE/manifest.safe", 16),
                        new ArchiveEntry("SAFE/measurement/iw1-vv.tiff", 1000)));
    }

    // 목차를 못 읽는 zip은 출처 파일이 깨진 것이라 받은 대로 두고 목록만 비운다
    @Test
    void keepsUnreadableZipWithoutEntries() {
        insertQueued("t/original.zip", null);

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "ARCHIVED").containsEntry("entries", null);
    }

    // 이미 받은 파일이 출처와 같으면(304) 다시 받지 않는다
    @Test
    void skipsUnchangedFileOnRedownload() throws IOException {
        insertQueued("t/a.tif", ETAG);
        Path existing = properties.root().resolve("t/a.tif");
        Files.createDirectories(existing.getParent());
        Files.writeString(existing, "OLD");

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "ARCHIVED").containsEntry("size_bytes", 3L);
        assertThat(Files.readString(existing)).isEqualTo("OLD");
    }

    // 이미 정한 경로는 다시 계산하지 않으므로 새 파일이 그 이름을 피한다
    @Test
    void enqueueAvoidsNamesAlreadyTaken() {
        insertQueued("SENTINEL-2/L2A/_/20260108T020000_fx-s2-low/coastal_coastal.tif", null);
        long imageId =
                jdbc.queryForObject("SELECT image_id FROM satellite_image WHERE source_id = 'fx-s2-low'", Long.class);

        archiveService.enqueue(imageId);
        entityManager.flush();

        assertThat(jdbc.queryForObject("""
                        SELECT a.archive_path FROM archive_file a JOIN image_file f ON f.file_id = a.file_id
                        WHERE f.href = 'https://fx.test/s2/B01.tif'
                        """, String.class)).endsWith("/coastal_coastal_2.tif");
    }

    // 받은 파일은 받은 확장자·크기, 요청하지 않은 파일은 링크에서 뽑은 확장자만
    @Test
    void filesListsArchiveStateOfEveryFile() {
        insertQueued("t/B04.jp2", null);
        jdbc.update("""
                UPDATE archive_file SET status = 'ARCHIVED', extension = 'jp2', size_bytes = 16, archived_at = now()
                WHERE file_id = ?
                """, fileId);
        long imageId =
                jdbc.queryForObject("SELECT image_id FROM satellite_image WHERE source_id = 'fx-s2-low'", Long.class);
        long b01 = jdbc.queryForObject(
                "SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B01.tif'", Long.class);

        assertThat(archiveService.files(imageId))
                .hasSize(5)
                .contains(
                        new ArchiveFileResponse(fileId, ArchiveFileStatus.ARCHIVED, "jp2", 16L, null, true, null),
                        new ArchiveFileResponse(b01, null, "tif", null, null, false, null));
    }

    @Test
    void downloadsWholeFileAndRecordsEtag() throws IOException {
        insertQueued("t/a.tif", null);

        assertThat(archiveService.processNext()).isTrue();

        assertThat(row())
                .containsEntry("status", "ARCHIVED")
                .containsEntry("size_bytes", (long) BODY.length)
                .containsEntry("etag", ETAG)
                .containsEntry("extension", "tif");
        assertThat(Files.readAllBytes(properties.root().resolve("t/a.tif"))).isEqualTo(BODY);
        assertThat(archiveService.processNext()).isFalse();
    }

    @Test
    void resumesFromPartWithRange() throws IOException {
        insertQueued("t/a.tif", ETAG);
        writePart("t/a.tif", Arrays.copyOf(BODY, 4));

        archiveService.processNext();

        assertThat(receivedRange).isEqualTo("bytes=4-");
        assertThat(row()).containsEntry("status", "ARCHIVED");
        assertThat(Files.readAllBytes(properties.root().resolve("t/a.tif"))).isEqualTo(BODY);
    }

    // 끊긴 사이에 출처 파일이 바뀌었으면(ETag가 다르면) 처음부터 받는다
    @Test
    void restartsWhenSourceChanged() throws IOException {
        insertQueued("t/a.tif", "\"old\"");
        writePart("t/a.tif", "XXXX".getBytes(StandardCharsets.US_ASCII));

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "ARCHIVED").containsEntry("etag", ETAG);
        assertThat(Files.readAllBytes(properties.root().resolve("t/a.tif"))).isEqualTo(BODY);
    }

    // 다 받지 못하면 실패로 두고 .part는 남겨서 재시도할 때 이어받는다
    @Test
    void failsOnTruncatedBodyAndKeepsPart() {
        truncate = true;
        insertQueued("t/a.tif", null);

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "FAILED");
        assertThat(row().get("failure_reason")).isNotNull();
        assertThat(properties.root().resolve("t/a.tif.part")).exists();
    }

    @Test
    void failsOnErrorStatus() {
        status = 404;
        insertQueued("t/a.tif", null);

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "FAILED");
        assertThat((String) row().get("failure_reason")).contains("404");
        assertThat(requests).isEqualTo(1);
    }

    // 오류 응답 JSON의 error_description을 사유에 붙인다
    @Test
    void addsErrorDescriptionToFailureReason() {
        status = 401;
        errorBody = "{\"error\":\"invalid_token\",\"error_description\":\"Token expired\"}";
        insertQueued("t/a.tif", null);

        archiveService.processNext();

        assertThat(row()).containsEntry("failure_reason", "출처가 401로 응답했습니다. Token expired");
    }

    // 일시적인 오류는 retry-delays 개수만큼 다시 받는다(테스트는 2번, 기다리지 않음)
    @Test
    void retriesTransientErrorsThenArchives() {
        failuresBeforeSuccess = 2;
        insertQueued("t/a.tif", null);

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "ARCHIVED");
        assertThat(requests).isEqualTo(3);
    }

    @Test
    void failsWhenTransientErrorsOutlastRetries() {
        failuresBeforeSuccess = 3;
        insertQueued("t/a.tif", null);

        archiveService.processNext();

        assertThat(row()).containsEntry("status", "FAILED").containsEntry("failure_reason", "출처가 503로 응답했습니다.");
        assertThat(requests).isEqualTo(3);
    }

    // 실패한 파일만 대기열로 돌린다. 이미 돌렸으면 409, 아카이빙을 요청하지 않은 파일은 404
    @Test
    void retryRequeuesOnlyFailedFile() {
        insertQueued("t/a.tif", null);
        jdbc.update("UPDATE archive_file SET status = 'FAILED', failure_reason = 'x' WHERE file_id = ?", fileId);

        archiveService.retry(fileId);

        assertThat(row()).containsEntry("status", "QUEUED").containsEntry("failure_reason", null);
        assertThatThrownBy(() -> archiveService.retry(fileId))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.CONFLICT));
        long notRequested = jdbc.queryForObject(
                "SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B01.tif'", Long.class);
        assertThatThrownBy(() -> archiveService.retry(notRequested))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode())
                        .isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    // 링크에 확장자가 없으면 응답 Content-Type으로 붙인다
    @Test
    void addsExtensionFromContentType() {
        contentType = "image/tiff";
        insertQueued("t/B04", null);

        archiveService.processNext();

        assertThat(row()).containsEntry("archive_path", "t/B04.tif").containsEntry("extension", "tif");
        assertThat(properties.root().resolve("t/B04.tif")).exists();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            requests++;
            receivedRange = exchange.getRequestHeaders().getFirst("Range");
            String ifRange = exchange.getRequestHeaders().getFirst("If-Range");
            if (ETAG.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                exchange.sendResponseHeaders(304, -1);
                return;
            }
            if (failuresBeforeSuccess > 0) {
                failuresBeforeSuccess--;
                exchange.sendResponseHeaders(503, -1);
                return;
            }
            if (status != 200) {
                byte[] error = errorBody == null ? new byte[0] : errorBody.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, error.length == 0 ? -1 : error.length);
                exchange.getResponseBody().write(error);
                return;
            }
            exchange.getResponseHeaders().set("ETag", ETAG);
            if (contentType != null) {
                exchange.getResponseHeaders().set("Content-Type", contentType);
            }
            byte[] body = source;
            int code = 200;
            if (receivedRange != null && ETAG.equals(ifRange)) {
                int from = Integer.parseInt(receivedRange.substring("bytes=".length(), receivedRange.indexOf('-')));
                body = Arrays.copyOfRange(BODY, from, BODY.length);
                code = 206;
                exchange.getResponseHeaders()
                        .set("Content-Range", "bytes " + from + "-" + (BODY.length - 1) + "/" + BODY.length);
            }
            exchange.sendResponseHeaders(code, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(truncate ? Arrays.copyOf(body, body.length / 2) : body);
            } catch (IOException e) {
                // 덜 보낸 응답은 서버가 닫을 때 예외를 낸다(끊긴 다운로드 흉내)
            }
        }
    }

    private void insertQueued(String archivePath, String etag) {
        jdbc.update(
                "INSERT INTO archive_file (file_id, status, archive_path, etag) VALUES (?, 'QUEUED', ?, ?)",
                fileId,
                archivePath,
                etag);
    }

    private Map<String, Object> row() {
        entityManager.flush();
        return jdbc.queryForMap("SELECT * FROM archive_file WHERE file_id = ?", fileId);
    }

    private long trashCount() {
        return jdbc.queryForObject("SELECT count(*) FROM archive_trash", Long.class);
    }

    private void writePart(String archivePath, byte[] bytes) throws IOException {
        Path part = properties.root().resolve(archivePath + ".part");
        Files.createDirectories(part.getParent());
        Files.write(part, bytes);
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
}
