package com.all4land.seoulsatellitearchive.archive.dto;

import com.all4land.seoulsatellitearchive.archive.ArchiveFileRepository.FailedFile;
import io.swagger.v3.oas.annotations.media.Schema;

public record FailedFileResponse(
        Long fileId,
        Long imageId,
        String imageTitle,

        @Schema(description = "서버에 저장할 파일 이름. 데이터 파일은 밴드가 들어 있다(B04_red.tif)")
        String fileName,

        String failureReason) {

    public static FailedFileResponse from(FailedFile file) {
        String path = file.getArchivePath();
        return new FailedFileResponse(
                file.getFileId(),
                file.getImageId(),
                file.getImageTitle(),
                path.substring(path.lastIndexOf('/') + 1),
                file.getFailureReason());
    }
}
