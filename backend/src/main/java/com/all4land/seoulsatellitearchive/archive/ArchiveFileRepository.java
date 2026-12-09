package com.all4land.seoulsatellitearchive.archive;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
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

    @Query("select a from ArchiveFile a where a.file.image.id = :imageId")
    List<ArchiveFile> findByImage(Long imageId);

    // 아카이브 행이 없는 파일도 포함한다
    @Query("""
            select f.id as fileId, f.href as href, a.status as status, a.extension as extension, a.sizeBytes as sizeBytes
            from ImageFile f left join ArchiveFile a on a.fileId = f.id
            where f.image.id = :imageId
            order by f.id
            """)
    List<FileArchive> findFiles(Long imageId);

    interface FileArchive {
        Long getFileId();

        String getHref();

        ArchiveFileStatus getStatus();

        String getExtension();

        Long getSizeBytes();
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
}
