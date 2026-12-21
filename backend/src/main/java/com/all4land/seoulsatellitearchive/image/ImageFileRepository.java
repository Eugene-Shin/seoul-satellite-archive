package com.all4land.seoulsatellitearchive.image;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ImageFileRepository extends JpaRepository<ImageFile, Long> {

    List<ImageFile> findAllByImage_Id(Long imageId);

    @EntityGraph(attributePaths = "bands")
    List<ImageFile> findAllWithBandsByImage_IdOrderByRoleAscAssetKeyAsc(Long imageId);

    // 브라우저가 열 수 있는 파일(받은 파일 또는 https 링크).
    // https 링크도 인증이 필요해 안 열릴 수 있으므로, 받은 파일을 먼저 두고 같은 조건끼리는 링크 순으로 준다
    @Query("""
            select f.image.id as imageId, f.id as fileId, f.href as href,
                   case when a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.ARCHIVED
                        then true else false end as archived
            from ImageFile f left join ArchiveFile a on a.fileId = f.id
            where f.image.id in :imageIds
              and f.role = com.all4land.seoulsatellitearchive.image.ImageFileRole.THUMBNAIL
              and (f.href like 'https://%'
                   or a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.ARCHIVED)
            order by archived desc, f.href
            """)
    List<ImageFileUrl> findThumbnails(Collection<Long> imageIds);

    @Query("""
            select f.image.id as imageId, f.id as fileId, f.href as href,
                   case when a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.ARCHIVED
                        then true else false end as archived
            from ImageFile f left join ArchiveFile a on a.fileId = f.id
            where f.image.id in :imageIds
              and f.role = com.all4land.seoulsatellitearchive.image.ImageFileRole.PREVIEW
              and f.mediaType like '%profile=cloud-optimized%'
              and (f.href like 'https://%'
                   or a.status = com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus.ARCHIVED)
            order by archived desc, f.href
            """)
    List<ImageFileUrl> findOverlays(Collection<Long> imageIds);

    interface ImageFileUrl {
        Long getImageId();

        Long getFileId();

        String getHref();

        boolean isArchived();

        // 받은 파일은 우리 API, 아니면 출처 링크
        default String url() {
            return isArchived() ? "/api/files/" + getFileId() : getHref();
        }
    }
}
