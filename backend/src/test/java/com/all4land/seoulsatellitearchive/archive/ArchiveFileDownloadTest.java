package com.all4land.seoulsatellitearchive.archive;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import com.all4land.seoulsatellitearchive.global.config.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
@Sql("/fixtures/search-images.sql")
class ArchiveFileDownloadTest {

    private static final byte[] BODY = "0123456789".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ArchiveProperties properties;

    // 아카이브 루트 바로 바깥
    private static final String OUTSIDE = "../ssa-archive-test-outside.jpg";

    @AfterEach
    void deleteFiles() throws Exception {
        Files.deleteIfExists(properties.root().resolve("dl/preview.jpg"));
        Files.deleteIfExists(properties.root().resolve(OUTSIDE));
    }

    @Test
    void sendsArchivedFile() throws Exception {
        long fileId = archive("ARCHIVED", "dl/preview.jpg");
        write("dl/preview.jpg");

        mockMvc.perform(get("/api/files/" + fileId))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/jpeg"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("inline")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("preview.jpg")))
                .andExpect(content().bytes(BODY));
    }

    @Test
    void sendsRequestedRange() throws Exception {
        long fileId = archive("ARCHIVED", "dl/preview.jpg");
        write("dl/preview.jpg");

        mockMvc.perform(get("/api/files/" + fileId).header(HttpHeaders.RANGE, "bytes=2-5"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 2-5/10"))
                .andExpect(content().bytes("2345".getBytes(StandardCharsets.US_ASCII)));
    }

    // 받지 않은 파일, 받았다는데 디스크에 없는 파일, 루트 밖을 가리키는 경로
    @Test
    void refusesFilesNotOnDisk() throws Exception {
        mockMvc.perform(get("/api/files/" + archive("QUEUED", "dl/preview.jpg")))
                .andExpect(status().isNotFound());
        jdbc.update("DELETE FROM archive_file");
        mockMvc.perform(get("/api/files/" + archive("ARCHIVED", "dl/preview.jpg")))
                .andExpect(status().isNotFound());
        jdbc.update("DELETE FROM archive_file");
        write(OUTSIDE);
        mockMvc.perform(get("/api/files/" + archive("ARCHIVED", OUTSIDE))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/files/999999")).andExpect(status().isNotFound());
    }

    private long archive(String status, String archivePath) {
        return jdbc.queryForObject("""
                INSERT INTO archive_file (file_id, status, archive_path, size_bytes, archived_at)
                SELECT file_id, ?, ?, 10, now() FROM image_file WHERE href = 'https://fx.test/s2/preview.jpg'
                RETURNING file_id
                """, Long.class, status, archivePath);
    }

    private void write(String archivePath) throws Exception {
        Path path = properties.root().resolve(archivePath);
        Files.createDirectories(path.getParent());
        Files.write(path, BODY);
    }
}
