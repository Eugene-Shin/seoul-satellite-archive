package com.all4land.seoulsatellitearchive.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.all4land.seoulsatellitearchive.global.config.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// fixture 중 keyword=fx-s2는 영상 3개이고, 그중 fx-s2-low만 파일이 5개 있다. 테스트 상한은 3개
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
@Sql("/fixtures/search-images.sql")
class ArchiveJobControllerTest {

    private static final String BASE = "/api/archive-jobs";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    // 새 파일과 실패한 파일은 대기열에, 받은 파일은 그대로 두고 모두 잇는다
    @Test
    void createsJobFromSearchConditions() throws Exception {
        jdbc.update("""
                INSERT INTO archive_file (file_id, status, archive_path, size_bytes, archived_at)
                SELECT file_id, 'ARCHIVED', 't/a.tif', 1, now() FROM image_file WHERE href = 'https://fx.test/s2/B04.tif'
                """);
        jdbc.update("""
                INSERT INTO archive_file (file_id, status, archive_path, failure_reason)
                SELECT file_id, 'FAILED', 't/b.tif', '출처가 500으로 응답했습니다.'
                FROM image_file WHERE href = 'https://fx.test/s2/B01.tif'
                """);

        String created = mockMvc.perform(post(BASE).param("keyword", "fx-s2").param("size", "5"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("REQUEST"))
                .andExpect(jsonPath("$.data.collectRunId").doesNotExist())
                .andExpect(jsonPath("$.data.filter.keyword").value("fx-s2"))
                .andExpect(jsonPath("$.data.filter.size").doesNotExist())
                .andExpect(jsonPath("$.data.filter.cloudMax").doesNotExist())
                .andExpect(jsonPath("$.data.images").value(1))
                .andExpect(jsonPath("$.data.queued").value(4))
                .andExpect(jsonPath("$.data.archiving").value(0))
                .andExpect(jsonPath("$.data.archived").value(1))
                .andExpect(jsonPath("$.data.failed").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long jobId = ((Number) JsonPath.read(created, "$.data.jobId")).longValue();

        assertThat(jdbc.queryForObject("""
                        SELECT status || ' ' || coalesce(failure_reason, '-') FROM archive_file a
                        JOIN image_file f ON f.file_id = a.file_id WHERE f.href = 'https://fx.test/s2/B01.tif'
                        """, String.class)).isEqualTo("QUEUED -");
        mockMvc.perform(get(BASE + "/" + jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.queued").value(4))
                .andExpect(jsonPath("$.data.archived").value(1));
    }

    @Test
    void listsRecentJobsFirstWithCursor() throws Exception {
        long first = createJob("fx-s2-low");
        long second = createJob("fx-hls");

        mockMvc.perform(get(BASE).param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].jobId").value(second))
                .andExpect(jsonPath("$.data.nextCursor").value(String.valueOf(second)));
        mockMvc.perform(get(BASE).param("size", "1").param("cursor", String.valueOf(second)))
                .andExpect(jsonPath("$.data.content[0].jobId").value(first))
                .andExpect(jsonPath("$.data.nextCursor").doesNotExist());
    }

    // 작업에 묶인 파일 중 실패한 파일만 대기열로 돌리고, 돌릴 파일이 없으면 409
    @Test
    void retryRequeuesOnlyFailedFilesOfJob() throws Exception {
        long jobId = createJob("fx-s2-low");
        jdbc.update("""
                UPDATE archive_file SET status = 'ARCHIVED', size_bytes = 1, archived_at = now()
                WHERE file_id = (SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B04.tif')
                """);
        jdbc.update("""
                UPDATE archive_file SET status = 'FAILED', failure_reason = '출처가 502로 응답했습니다.'
                WHERE file_id = (SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B01.tif')
                """);

        mockMvc.perform(post(BASE + "/" + jobId + "/retry"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.queued").value(4))
                .andExpect(jsonPath("$.data.archived").value(1))
                .andExpect(jsonPath("$.data.failed").value(0));
        mockMvc.perform(post(BASE + "/" + jobId + "/retry"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorDetail[0]").value("아카이빙에 실패한 파일이 없습니다."));
        mockMvc.perform(post(BASE + "/-1/retry")).andExpect(status().isNotFound());
    }

    // 작업에 묶인 파일을 상태와 함께 준다. 실패 사유는 실패한 파일에만 있다
    @Test
    void listsFilesOfJobWithStatus() throws Exception {
        long jobId = createJob("fx-s2-low");
        jdbc.update("""
                UPDATE archive_file SET status = 'ARCHIVED', size_bytes = 1, archived_at = now()
                WHERE file_id = (SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B04.tif')
                """);
        jdbc.update("""
                UPDATE archive_file SET status = 'FAILED', failure_reason = '출처가 502로 응답했습니다.'
                WHERE file_id = (SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B01.tif')
                """);

        mockMvc.perform(get(BASE + "/" + jobId + "/files"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[?(@.status == 'QUEUED')]", hasSize(3)))
                .andExpect(jsonPath("$.data[?(@.status == 'ARCHIVED')].failureReason", contains(nullValue())))
                .andExpect(jsonPath("$.data[?(@.status == 'FAILED')].failureReason", contains("출처가 502로 응답했습니다.")))
                .andExpect(jsonPath("$.data[0].imageTitle").isNotEmpty());
        mockMvc.perform(get(BASE + "/-1/files")).andExpect(status().isNotFound());
    }

    // 요약·실패 목록·모두 재시도는 작업과 상관없이 대기열 전체를 본다. 어느 작업에도 묶이지 않은 파일
    // (자동 아카이빙을 작업으로 묶기 전에 넣은 파일)도 포함한다
    @Test
    void summarizesAndRetriesAllFailedFiles() throws Exception {
        createJob("fx-s2-low");
        jdbc.update("""
                UPDATE archive_file SET status = 'FAILED', failure_reason = '출처가 502로 응답했습니다.'
                WHERE file_id = (SELECT file_id FROM image_file WHERE href = 'https://fx.test/s2/B01.tif')
                """);
        jdbc.update("""
                INSERT INTO archive_file (file_id, status, archive_path, failure_reason)
                SELECT f.file_id, 'FAILED', 't/s1.zip', '로그인 페이지'
                FROM image_file f JOIN satellite_image i ON i.image_id = f.image_id WHERE i.source_id = 'fx_s1'
                """);

        mockMvc.perform(get("/api/archive-files/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.queued").value(4))
                .andExpect(jsonPath("$.data.archiving").value(0))
                .andExpect(jsonPath("$.data.failed").value(2));
        mockMvc.perform(get("/api/archive-files/failed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].imageTitle").isNotEmpty())
                .andExpect(jsonPath("$.data[*].fileName", hasItem("s1.zip")))
                .andExpect(jsonPath("$.data[*].failureReason", hasItem("출처가 502로 응답했습니다.")));

        mockMvc.perform(post("/api/archive-files/retry-failed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(2));
        mockMvc.perform(post("/api/archive-files/retry-failed"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorDetail[0]").value("아카이빙에 실패한 파일이 없습니다."));
    }

    @Test
    void rejectsInvalidRequests() throws Exception {
        mockMvc.perform(post(BASE).param("keyword", "fx"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorDetail[0]").value(containsString("5개")));
        mockMvc.perform(post(BASE).param("keyword", "no-such-image"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorDetail[0]").value("조건에 맞는 영상이 없습니다."));
        mockMvc.perform(get(BASE).param("cursor", "abc")).andExpect(status().isBadRequest());
        mockMvc.perform(get(BASE + "/-1")).andExpect(status().isNotFound());
    }

    private long createJob(String keyword) throws Exception {
        String body = mockMvc.perform(post(BASE).param("keyword", keyword))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(body, "$.data.jobId")).longValue();
    }
}
