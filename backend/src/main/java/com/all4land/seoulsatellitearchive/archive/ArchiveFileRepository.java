package com.all4land.seoulsatellitearchive.archive;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface ArchiveFileRepository extends JpaRepository<ArchiveFile, Long> {

    @Query(value = """
            SELECT * FROM archive_file
            WHERE status = 'QUEUED'
            ORDER BY created_at, file_id
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<ArchiveFile> lockNextQueued();

    // 결과를 저장하는 동안 행이 지워지지 않게 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ArchiveFile> findLockedByFileId(Long fileId);

    @Query("select a from ArchiveFile a where a.file.image.id = :imageId")
    List<ArchiveFile> findByImage(Long imageId);

    // 아카이브 행이 없는 파일도 포함한다
    @Query("""
            select f.id as fileId, f.href as href, a.status as status, a.extension as extension, a.sizeBytes as sizeBytes,
                   a.failureReason as failureReason, a.entries as entries
            from ImageFile f left join ArchiveFile a on a.fileId = f.id
            where f.image.id = :imageId
            order by f.id
            """)
    List<FileArchive> findFiles(Long imageId);

    // 주요 밴드 zip에 담을 데이터 파일. 밴드 행이 없는 파일(scl)도 에셋 키로 맞추려고 LEFT JOIN,
    // 층이 여럿인 파일(MODIS .hdf)은 여러 번 나와서 DISTINCT
    @Query(value = """
            SELECT DISTINCT f.file_id
            FROM image_file f
            JOIN satellite_image i ON i.image_id = f.image_id
            JOIN main_band m ON m.collection_id = i.collection_id
            LEFT JOIN image_file_band b ON b.file_id = f.file_id
            WHERE f.image_id = :imageId
              AND f.role = 'DATA'
              AND (m.common_name = b.common_name OR m.name IN (b.band_name, f.asset_key))
            ORDER BY f.file_id
            """, nativeQuery = true)
    List<Long> findMainBandFileIds(Long imageId);

    interface FileArchive {
        Long getFileId();

        String getHref();

        ArchiveFileStatus getStatus();

        String getExtension();

        Long getSizeBytes();

        String getFailureReason();

        List<ArchiveEntry> getEntries();
    }

    // USGS M2M에서 파일이 속한 영상을 찾는 값. entityId는 Landsat STAC의 영상 번호(LC91150342026344LGN00),
    // dataset은 컬렉션·위성의 M2M 데이터셋(정해 두지 않았으면 null)
    @Query(value = """
            SELECT i.satellite AS satellite,
                   i.raw_metadata -> 'properties' ->> 'landsat:scene_id' AS entityId,
                   d.dataset AS dataset
            FROM image_file f
            JOIN satellite_image i ON i.image_id = f.image_id
            LEFT JOIN collection_m2m_dataset d ON d.collection_id = i.collection_id AND d.satellite = i.satellite
            WHERE f.file_id = :fileId
            """, nativeQuery = true)
    Optional<M2mScene> findM2mScene(Long fileId);

    interface M2mScene {
        String getSatellite();

        String getEntityId();

        String getDataset();
    }

    // 받은 파일과 실패한 파일을 다시 받게 한다. 받는 중이거나 이미 대기 중인 파일은 그대로 둔다
    @Modifying(clearAutomatically = true)
    @Query("""
            update ArchiveFile a
            set a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.QUEUED, a.failureReason = null
            where a.fileId in (select f.id from ImageFile f where f.image.id = :imageId)
              and a.status in (com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.ARCHIVED,
                               com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.FAILED)
            """)
    int requeue(Long imageId);

    // 검색 조건 요청: 실패한 파일만 다시 받게 한다. 받은 파일은 그대로 둔다
    @Modifying(clearAutomatically = true)
    @Query("""
            update ArchiveFile a
            set a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.QUEUED, a.failureReason = null
            where a.fileId in (select f.id from ImageFile f where f.image.id in :imageIds)
              and a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.FAILED
            """)
    int requeueFailed(List<Long> imageIds);

    // 작업 재시도: 작업에 묶인 파일 중 실패한 파일만 다시 받게 한다. 대기·받는 중·받은 파일은 그대로 둔다
    @Modifying(clearAutomatically = true)
    @Query(value = """
            UPDATE archive_file SET status = 'QUEUED', failure_reason = NULL
            WHERE status = 'FAILED'
              AND file_id IN (SELECT file_id FROM archive_job_file WHERE job_id = :jobId)
            """, nativeQuery = true)
    int requeueFailedOfJob(Long jobId);

    // 실패한 파일을 모두 다시 받게 한다. 요청 작업과 자동 아카이빙을 가리지 않는다
    @Modifying(clearAutomatically = true)
    @Query(
            value = "UPDATE archive_file SET status = 'QUEUED', failure_reason = NULL WHERE status = 'FAILED'",
            nativeQuery = true)
    int requeueAllFailed();

    // 대기열 전체의 상태별 개수. 요청 작업과 자동 아카이빙을 함께 센다
    @Query(value = """
            SELECT count(*) FILTER (WHERE status = 'QUEUED') AS queued,
                   count(*) FILTER (WHERE status = 'ARCHIVING') AS archiving,
                   count(*) FILTER (WHERE status = 'FAILED') AS failed
            FROM archive_file
            """, nativeQuery = true)
    Summary summarize();

    interface Summary {
        long getQueued();

        long getArchiving();

        long getFailed();
    }

    // 실패한 파일 전체. 먼저 넣은 파일이 위로
    @Query("""
            select a.fileId as fileId, i.id as imageId, i.title as imageTitle, a.archivePath as archivePath,
                   a.status as status, a.failureReason as failureReason
            from ArchiveFile a join a.file f join f.image i
            where a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.FAILED
            order by a.createdAt, a.fileId
            """)
    List<QueueFile> findFailed();

    // 작업에 묶인 파일 전체. 영상끼리 모아 둔다
    @Query(value = """
            SELECT a.file_id AS fileId, i.image_id AS imageId, i.title AS imageTitle, a.archive_path AS archivePath,
                   a.status AS status, a.failure_reason AS failureReason
            FROM archive_job_file j
            JOIN archive_file a ON a.file_id = j.file_id
            JOIN image_file f ON f.file_id = a.file_id
            JOIN satellite_image i ON i.image_id = f.image_id
            WHERE j.job_id = :jobId
            ORDER BY i.image_id, a.file_id
            """, nativeQuery = true)
    List<QueueFile> findByJob(Long jobId);

    interface QueueFile {
        Long getFileId();

        Long getImageId();

        String getImageTitle();

        String getArchivePath();

        ArchiveFileStatus getStatus();

        String getFailureReason();
    }

    @Transactional
    @Modifying
    @Query("""
            update ArchiveFile a set a.heartbeatAt = :now
            where a.fileId = :fileId
              and a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.ARCHIVING
            """)
    void beat(Long fileId, Instant now);

    // 서버가 받다가 죽은 파일. .part가 남아 있어 다음 워커가 이어받는다
    @Modifying(clearAutomatically = true)
    @Query("""
            update ArchiveFile a
            set a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.QUEUED
            where a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.ARCHIVING
              and (a.heartbeatAt is null or a.heartbeatAt < :staleBefore)
            """)
    int requeueStale(Instant staleBefore);

    // inUse: 같은 경로를 다시 쓰는 행이 있다(지운 장면을 다시 수집)
    @Query(value = """
            SELECT t.trash_id AS trashId, t.archive_path AS archivePath,
                   EXISTS (SELECT 1 FROM archive_file a WHERE a.archive_path = t.archive_path) AS inUse
            FROM archive_trash t
            ORDER BY t.trash_id
            """, nativeQuery = true)
    List<Trash> findTrash();

    interface Trash {
        Long getTrashId();

        String getArchivePath();

        boolean getInUse();
    }

    @Transactional
    @Modifying
    @Query(value = "DELETE FROM archive_trash WHERE trash_id = :trashId", nativeQuery = true)
    void deleteTrash(Long trashId);
}
