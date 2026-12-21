package com.all4land.seoulsatellitearchive.archive.dto;

import com.all4land.seoulsatellitearchive.archive.ArchiveFileRepository.Summary;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "대기열 전체(요청 작업과 자동 아카이빙)의 상태별 파일 수")
public record ArchiveSummaryResponse(long queued, long archiving, long failed) {

    public static ArchiveSummaryResponse from(Summary summary) {
        return new ArchiveSummaryResponse(summary.getQueued(), summary.getArchiving(), summary.getFailed());
    }
}
