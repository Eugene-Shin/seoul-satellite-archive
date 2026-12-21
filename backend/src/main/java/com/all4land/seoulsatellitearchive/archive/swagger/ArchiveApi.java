package com.all4land.seoulsatellitearchive.archive.swagger;

import com.all4land.seoulsatellitearchive.archive.dto.ArchiveFileResponse;
import com.all4land.seoulsatellitearchive.archive.dto.ArchiveJobResponse;
import com.all4land.seoulsatellitearchive.archive.dto.ArchiveSummaryResponse;
import com.all4land.seoulsatellitearchive.archive.dto.QueueFileResponse;
import com.all4land.seoulsatellitearchive.global.paging.SliceRequest;
import com.all4land.seoulsatellitearchive.global.paging.SliceResponse;
import com.all4land.seoulsatellitearchive.global.response.ApiResponse;
import com.all4land.seoulsatellitearchive.image.dto.ImageSearchRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@Tag(name = "Archive", description = "파일 아카이빙 API")
public interface ArchiveApi {

    @Operation(summary = "영상 파일의 아카이빙 상태", description = "영상의 모든 파일을 준다. 아카이빙을 요청하지 않은 파일은 status가 null이다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "없는 영상")
    })
    ApiResponse<List<ArchiveFileResponse>> getFiles(Long imageId);

    @Operation(
            summary = "아카이브 파일 다운로드",
            description = "서버에 받은 파일을 내려준다. Range 헤더를 보내면 그 구간만 206으로 준다. " + "받지 않은 파일은 출처 링크(image_file.href)로 받는다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "파일 전체"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "206", description = "Range로 요청한 구간"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "없는 파일이거나 아직 받지 않은 파일")
    })
    ResponseEntity<Resource> download(Long fileId);

    @Operation(summary = "아카이빙 재시도", description = "아카이빙에 실패한 파일을 대기열에 다시 넣는다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "아카이빙을 요청하지 않은 파일"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "409",
                description = "아카이빙에 실패한 파일이 아님(대기 중, 받는 중, 받음)")
    })
    ApiResponse<Void> retry(Long fileId);

    @Operation(
            summary = "주요 밴드 zip 다운로드",
            description = "컬렉션의 주요 밴드(main_band) 파일과 manifest.json(파일, 밴드, 크기, 출처, 라이선스 표기)을 zip으로 내려준다. "
                    + "담을 파일을 모두 받았을 때만 만든다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "zip"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "404",
                description = "없는 영상이거나 주요 밴드가 없는 영상"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "409",
                description = "아직 받지 않은 주요 밴드 파일이 있음")
    })
    ResponseEntity<StreamingResponseBody> downloadMainBands(Long imageId);

    @Operation(
            summary = "검색 조건으로 아카이빙 요청",
            description = "영상 검색과 같은 조건을 받는다(cursor·size·sorts는 쓰지 않는다). 맞는 영상의 파일을 모두 작업에 잇는다. "
                    + "요청하지 않았던 파일과 실패한 파일은 대기열에 넣고, 받은 파일은 다시 받지 않는다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "생성 (COMMON_201_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "400",
                description = "맞는 영상이 없거나, 한 번에 요청할 수 있는 수(app.archive.job-max-images)를 넘음")
    })
    ApiResponse<ArchiveJobResponse> createJob(ImageSearchRequest request);

    @Operation(
            summary = "아카이빙 작업 목록",
            description = "최근 작업이 위로 온다. 첫 요청은 cursor 없이 보내고, 응답의 nextCursor로 이어 받는다. nextCursor가 null이면 끝이다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "잘못된 cursor")
    })
    ApiResponse<SliceResponse<ArchiveJobResponse>> getJobs(SliceRequest request);

    @Operation(summary = "아카이빙 작업 진행률", description = "연결된 파일의 상태별 개수. queued와 archiving이 0이면 끝난 작업이다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "없는 작업")
    })
    ApiResponse<ArchiveJobResponse> getJob(Long jobId);

    @Operation(summary = "아카이빙 작업의 파일 목록", description = "작업에 묶인 파일을 상태와 함께 전부 준다. 같은 영상의 파일끼리 모여 있다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "없는 작업")
    })
    ApiResponse<List<QueueFileResponse>> getJobFiles(Long jobId);

    @Operation(summary = "아카이빙 작업 재시도", description = "작업에 묶인 파일 중 아카이빙에 실패한 파일만 대기열에 다시 넣고, 바뀐 진행률을 준다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "없는 작업"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "아카이빙에 실패한 파일이 없음")
    })
    ApiResponse<ArchiveJobResponse> retryJob(Long jobId);

    @Operation(summary = "아카이빙 대기열 요약", description = "요청 작업과 자동 아카이빙을 합친 대기열 전체의 상태별 파일 수.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)")
    })
    ApiResponse<ArchiveSummaryResponse> getSummary();

    @Operation(summary = "아카이빙에 실패한 파일 목록", description = "요청 작업과 자동 아카이빙을 가리지 않고 전부 준다. 먼저 넣은 파일이 위로 온다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)")
    })
    ApiResponse<List<QueueFileResponse>> getFailedFiles();

    @Operation(summary = "실패한 파일 모두 재시도", description = "아카이빙에 실패한 파일을 모두 대기열에 다시 넣고, 되돌린 개수를 준다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "아카이빙에 실패한 파일이 없음")
    })
    ApiResponse<Integer> retryFailed();
}
