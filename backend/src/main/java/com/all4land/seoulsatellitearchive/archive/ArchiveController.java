package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.archive.ArchiveService.Stored;
import com.all4land.seoulsatellitearchive.archive.dto.ArchiveFileResponse;
import com.all4land.seoulsatellitearchive.archive.dto.ArchiveJobResponse;
import com.all4land.seoulsatellitearchive.archive.dto.ArchiveSummaryResponse;
import com.all4land.seoulsatellitearchive.archive.dto.QueueFileResponse;
import com.all4land.seoulsatellitearchive.archive.swagger.ArchiveApi;
import com.all4land.seoulsatellitearchive.global.paging.SliceRequest;
import com.all4land.seoulsatellitearchive.global.paging.SliceResponse;
import com.all4land.seoulsatellitearchive.global.response.ApiResponse;
import com.all4land.seoulsatellitearchive.global.response.CommonSuccessCode;
import com.all4land.seoulsatellitearchive.image.dto.ImageSearchRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class ArchiveController implements ArchiveApi {

    private final ArchiveService archiveService;
    private final ArchiveJobService archiveJobService;

    @Override
    @GetMapping("/images/{imageId}/archive-files")
    public ApiResponse<List<ArchiveFileResponse>> getFiles(@PathVariable Long imageId) {
        return ApiResponse.success(CommonSuccessCode.OK, archiveService.files(imageId));
    }

    @Override
    @GetMapping("/files/{fileId}")
    public ResponseEntity<Resource> download(@PathVariable Long fileId) {
        Stored stored = archiveService.stored(fileId);
        return ResponseEntity.ok()
                .contentType(stored.mediaType())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline()
                                .filename(stored.filename(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(stored.resource());
    }

    @Override
    @PostMapping("/files/{fileId}/retry")
    public ApiResponse<Void> retry(@PathVariable Long fileId) {
        archiveService.retry(fileId);
        return ApiResponse.success(CommonSuccessCode.OK);
    }

    @Override
    @GetMapping("/images/{imageId}/main-bands.zip")
    public ResponseEntity<StreamingResponseBody> downloadMainBands(@PathVariable Long imageId) {
        MainBandZip zip = archiveService.mainBandZip(imageId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(zip.filename(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(zip::write);
    }

    @Override
    @PostMapping("/archive-jobs")
    public ApiResponse<ArchiveJobResponse> createJob(@Valid @ParameterObject ImageSearchRequest request) {
        return ApiResponse.success(CommonSuccessCode.CREATED, archiveJobService.create(request));
    }

    @Override
    @GetMapping("/archive-jobs")
    public ApiResponse<SliceResponse<ArchiveJobResponse>> getJobs(@Valid @ParameterObject SliceRequest request) {
        return ApiResponse.success(CommonSuccessCode.OK, archiveJobService.findPage(request));
    }

    @Override
    @GetMapping("/archive-jobs/{jobId}")
    public ApiResponse<ArchiveJobResponse> getJob(@PathVariable Long jobId) {
        return ApiResponse.success(CommonSuccessCode.OK, archiveJobService.get(jobId));
    }

    @Override
    @GetMapping("/archive-jobs/{jobId}/files")
    public ApiResponse<List<QueueFileResponse>> getJobFiles(@PathVariable Long jobId) {
        return ApiResponse.success(CommonSuccessCode.OK, archiveJobService.files(jobId));
    }

    @Override
    @PostMapping("/archive-jobs/{jobId}/retry")
    public ApiResponse<ArchiveJobResponse> retryJob(@PathVariable Long jobId) {
        return ApiResponse.success(CommonSuccessCode.OK, archiveJobService.retry(jobId));
    }

    @Override
    @GetMapping("/archive-files/summary")
    public ApiResponse<ArchiveSummaryResponse> getSummary() {
        return ApiResponse.success(CommonSuccessCode.OK, archiveService.summary());
    }

    @Override
    @GetMapping("/archive-files/failed")
    public ApiResponse<List<QueueFileResponse>> getFailedFiles() {
        return ApiResponse.success(CommonSuccessCode.OK, archiveService.failedFiles());
    }

    @Override
    @PostMapping("/archive-files/retry-failed")
    public ApiResponse<Integer> retryFailed() {
        return ApiResponse.success(CommonSuccessCode.OK, archiveService.retryFailed());
    }
}
