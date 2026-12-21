package com.all4land.seoulsatellitearchive.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import com.all4land.seoulsatellitearchive.global.config.TestcontainersConfiguration;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

// fixture fx-s2-low(S2)의 데이터 파일 중 주요 밴드는 B04(red)뿐이다. B01(coastal)은 아니다
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
@Sql("/fixtures/search-images.sql")
class MainBandZipTest {

    private static final byte[] BODY = "band".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ArchiveProperties properties;

    @AfterEach
    void deleteFile() throws Exception {
        Files.deleteIfExists(properties.root().resolve("zip/B04_red.tif"));
    }

    @Test
    void marksMainBandFiles() throws Exception {
        mockMvc.perform(get("/api/images/" + imageId("fx-s2-low") + "/archive-files"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.data[?(@.mainBand == true)].fileId",
                        contains(fileId("https://fx.test/s2/B04.tif").intValue())));
    }

    @Test
    void zipsMainBandsWithManifest() throws Exception {
        archive("https://fx.test/s2/B04.tif", "zip/B04_red.tif");
        Path file = properties.root().resolve("zip/B04_red.tif");
        Files.createDirectories(file.getParent());
        Files.write(file, BODY);

        MvcResult started = mockMvc.perform(get(zipUrl("fx-s2-low")))
                .andExpect(request().asyncStarted())
                .andReturn();
        byte[] zip = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("fx-s2-low_main_bands.zip")))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        Map<String, byte[]> entries = unzip(zip);
        assertThat(entries).containsOnlyKeys("B04_red.tif", "manifest.json");
        assertThat(entries.get("B04_red.tif")).isEqualTo(BODY);
        assertThat(new String(entries.get("manifest.json"), StandardCharsets.UTF_8))
                .contains(
                        "\"name\" : \"B04_red.tif\"",
                        "\"source\" : \"https://fx.test/s2/B04.tif\"",
                        "Contains modified Copernicus Sentinel data 2026");
    }

    @Test
    void refusesUntilAllMainBandsArchived() throws Exception {
        mockMvc.perform(get(zipUrl("fx-s2-low"))).andExpect(status().isConflict());
        mockMvc.perform(get(zipUrl("fx_s1"))).andExpect(status().isNotFound());
    }

    private String zipUrl(String title) {
        return "/api/images/" + imageId(title) + "/main-bands.zip";
    }

    private Long imageId(String title) {
        return jdbc.queryForObject("SELECT image_id FROM satellite_image WHERE title = ?", Long.class, title);
    }

    private Long fileId(String href) {
        return jdbc.queryForObject("SELECT file_id FROM image_file WHERE href = ?", Long.class, href);
    }

    private void archive(String href, String archivePath) {
        jdbc.update("""
                INSERT INTO archive_file (file_id, status, archive_path, size_bytes, archived_at)
                VALUES (?, 'ARCHIVED', ?, ?, now())
                """, fileId(href), archivePath, BODY.length);
    }

    private static Map<String, byte[]> unzip(byte[] zip) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        }
        return entries;
    }
}
