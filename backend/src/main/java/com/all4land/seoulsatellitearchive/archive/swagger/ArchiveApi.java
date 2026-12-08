package com.all4land.seoulsatellitearchive.archive.swagger;

import com.all4land.seoulsatellitearchive.archive.dto.ArchiveFileResponse;
import com.all4land.seoulsatellitearchive.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;

@Tag(name = "Archive", description = "파일 아카이빙 API")
public interface ArchiveApi {

    @Operation(summary = "영상 파일의 아카이빙 상태", description = "영상의 모든 파일을 준다. 아카이빙을 요청하지 않은 파일은 status가 null이다.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "정상 (COMMON_200_001)"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "없는 영상")
    })
    ApiResponse<List<ArchiveFileResponse>> getFiles(Long imageId);
}
