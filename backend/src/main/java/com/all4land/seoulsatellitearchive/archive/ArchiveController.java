package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.archive.dto.ArchiveFileResponse;
import com.all4land.seoulsatellitearchive.archive.swagger.ArchiveApi;
import com.all4land.seoulsatellitearchive.global.response.ApiResponse;
import com.all4land.seoulsatellitearchive.global.response.CommonSuccessCode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class ArchiveController implements ArchiveApi {

    private final ArchiveService archiveService;

    @Override
    @GetMapping("/images/{imageId}/archive-files")
    public ApiResponse<List<ArchiveFileResponse>> getFiles(@PathVariable Long imageId) {
        return ApiResponse.success(CommonSuccessCode.OK, archiveService.files(imageId));
    }
}
