package com.all4land.seoulsatellitearchive.collect.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record CollectTargetRequest(
        @NotNull @Schema(description = "수집할 컬렉션. collectable인 컬렉션만 고를 수 있고, 만든 뒤에는 바꿀 수 없다", example = "4")
        Long collectionId,

        @NotNull @Schema(
                type = "object",
                description = "수집 영역. 경위도 GeoJSON MultiPolygon. 넓히면 새로 들어온 지역은 lookback 기간만큼만 받는다",
                example =
                        "{\"type\":\"MultiPolygon\",\"coordinates\":[[[[126.9,37.5],[127.1,37.5],[127.1,37.6],[126.9,37.5]]]]}")
        JsonNode aoi,

        @NotBlank @Schema(description = "Spring cron(초 분 시 일 월 요일). 한국 시간으로 해석한다", example = "0 0 3 * * *")
        String scheduleCron,

        @NotNull @Min(value = 1, message = "1~31일이어야 합니다.") @Max(value = 31, message = "1~31일이어야 합니다.") @Schema(description = "늦게 공개·갱신되는 영상을 다시 조회할 일수(1~31)", example = "7")
        Integer lookbackDays,

        @NotNull @Schema(description = "끄면 정기 수집을 하지 않는다. 단건 실행은 할 수 있다", example = "true")
        Boolean enabled,

        @NotNull @Schema(description = "켜면 출처가 바꾸지 않은 기존 영상의 메타데이터도 수집(정기·단건)할 때마다 지금 규칙으로 다시 만들어 갱신한다", example = "false")
        Boolean updateExisting,

        @NotNull @Schema(
                description = "켜면 수집(정기·단건)할 때 찾은 영상의 파일을 서버에 내려받는다. 받은 파일은 다시 받지 않고, 출처가 바꾼 영상의 파일은 다시 받는다",
                example = "false")
        Boolean autoArchive) {}
