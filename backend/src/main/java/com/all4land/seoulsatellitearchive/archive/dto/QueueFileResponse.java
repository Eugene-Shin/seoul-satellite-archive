package com.all4land.seoulsatellitearchive.archive.dto;

import com.all4land.seoulsatellitearchive.archive.ArchiveFileRepository.QueueFile;
import com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus;
import io.swagger.v3.oas.annotations.media.Schema;

public record QueueFileResponse(
        Long fileId,
        Long imageId,
        String imageTitle,

        @Schema(description = "서버에 저장할 파일 이름. 데이터 파일은 밴드가 들어 있다(B04_red.tif)")
        String fileName,

        ArchiveFileStatus status,

        @Schema(description = "아카이빙에 실패한 파일만 값이 있다") String failureReason) {

    public static QueueFileResponse from(QueueFile file) {
        String path = file.getArchivePath();
        return new QueueFileResponse(
                file.getFileId(),
                file.getImageId(),
                file.getImageTitle(),
                path.substring(path.lastIndexOf('/') + 1),
                file.getStatus(),
                file.getFailureReason());
    }
}
