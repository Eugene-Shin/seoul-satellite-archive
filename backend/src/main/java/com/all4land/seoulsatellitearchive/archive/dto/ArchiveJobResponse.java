package com.all4land.seoulsatellitearchive.archive.dto;

import com.all4land.seoulsatellitearchive.archive.ArchiveJobRepository.Progress;
import com.fasterxml.jackson.annotation.JsonRawValue;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public record ArchiveJobResponse(
        Long jobId,

        @Schema(type = "object", description = "요청 당시 검색 조건(값이 있는 칸만)") @JsonRawValue
        String filter,

        Instant createdAt,

        @Schema(description = "파일이 있는 영상 수") long images,

        @Schema(description = "QUEUED·ARCHIVING이 0이면 끝난 작업이다")
        long queued,

        long archiving,
        long archived,
        long failed) {

    public static ArchiveJobResponse from(Progress progress) {
        return new ArchiveJobResponse(
                progress.getJobId(),
                progress.getFilter(),
                progress.getCreatedAt(),
                progress.getImages(),
                progress.getQueued(),
                progress.getArchiving(),
                progress.getArchived(),
                progress.getFailed());
    }
}
