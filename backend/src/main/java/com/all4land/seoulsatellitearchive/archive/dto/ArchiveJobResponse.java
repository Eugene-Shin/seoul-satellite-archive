package com.all4land.seoulsatellitearchive.archive.dto;

import com.all4land.seoulsatellitearchive.archive.ArchiveJobKind;
import com.all4land.seoulsatellitearchive.archive.ArchiveJobRepository.Progress;
import com.fasterxml.jackson.annotation.JsonRawValue;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public record ArchiveJobResponse(
        Long jobId,

        @Schema(description = "REQUEST: 검색 조건으로 요청한 작업, AUTO: 자동 아카이빙이 켜진 수집 대상의 실행 하나가 넣은 파일")
        ArchiveJobKind kind,

        @Schema(type = "object", description = "요청 작업만. 요청 당시 검색 조건(값이 있는 칸만)") @JsonRawValue
        String filter,

        @Schema(description = "자동 작업만. 수집 대상을 지웠으면 null") Long collectRunId,

        @Schema(description = "자동 작업만. 수집한 컬렉션 이름") String collectionTitle,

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
                progress.getKind(),
                progress.getFilter(),
                progress.getCollectRunId(),
                progress.getCollectionTitle(),
                progress.getCreatedAt(),
                progress.getImages(),
                progress.getQueued(),
                progress.getArchiving(),
                progress.getArchived(),
                progress.getFailed());
    }
}
