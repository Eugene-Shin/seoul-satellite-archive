package com.all4land.seoulsatellitearchive.archive;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ArchiveJobRepository extends JpaRepository<ArchiveJob, Long> {

    // 영상들의 아카이브 행을 모두 작업에 잇는다
    @Modifying
    @Query(value = """
            INSERT INTO archive_job_file (job_id, file_id)
            SELECT :jobId, a.file_id
            FROM archive_file a JOIN image_file f ON f.file_id = a.file_id
            WHERE f.image_id IN (:imageIds)
            """, nativeQuery = true)
    int addFiles(Long jobId, List<Long> imageIds);

    String PROGRESS = """
            SELECT j.job_id AS jobId, CAST(j.filter AS text) AS filter, j.created_at AS createdAt,
                   count(DISTINCT f.image_id) AS images,
                   count(a.file_id) FILTER (WHERE a.status = 'QUEUED') AS queued,
                   count(a.file_id) FILTER (WHERE a.status = 'ARCHIVING') AS archiving,
                   count(a.file_id) FILTER (WHERE a.status = 'ARCHIVED') AS archived,
                   count(a.file_id) FILTER (WHERE a.status = 'FAILED') AS failed
            FROM archive_job j
                     LEFT JOIN archive_job_file jf ON jf.job_id = j.job_id
                     LEFT JOIN archive_file a ON a.file_id = jf.file_id
                     LEFT JOIN image_file f ON f.file_id = jf.file_id
            """;

    @Query(value = PROGRESS + "WHERE j.job_id = :jobId GROUP BY j.job_id", nativeQuery = true)
    Optional<Progress> findProgress(Long jobId);

    // 최근 작업이 위로. beforeJobId보다 앞선 작업만
    @Query(
            value = PROGRESS + "WHERE j.job_id < :beforeJobId GROUP BY j.job_id ORDER BY j.job_id DESC LIMIT :limit",
            nativeQuery = true)
    List<Progress> findPage(long beforeJobId, int limit);

    interface Progress {
        Long getJobId();

        String getFilter();

        Instant getCreatedAt();

        long getImages();

        long getQueued();

        long getArchiving();

        long getArchived();

        long getFailed();
    }
}
