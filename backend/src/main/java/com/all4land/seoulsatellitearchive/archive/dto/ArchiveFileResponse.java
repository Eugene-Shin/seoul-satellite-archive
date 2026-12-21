package com.all4land.seoulsatellitearchive.archive.dto;

import com.all4land.seoulsatellitearchive.archive.ArchiveEntry;
import com.all4land.seoulsatellitearchive.archive.ArchiveFileStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record ArchiveFileResponse(
        Long fileId,
        @Schema(description = "아카이빙을 요청하지 않은 파일은 null") ArchiveFileStatus status,
        @Schema(description = "받기 전에는 링크에서 뽑은 값. 모르면 null") String extension,
        @Schema(description = "받은 파일만") Long sizeBytes,
        @Schema(description = "아카이빙에 실패한 파일만") String failureReason,
        @Schema(description = "주요 밴드 zip에 담기는 파일") boolean mainBand,

        @Schema(description = "받은 원본 묶음(zip)의 내부 파일. 폴더는 빼고 크기는 압축을 푼 크기. 묶음이 아니거나 받기 전이면 null")
        List<ArchiveEntry> entries) {}
