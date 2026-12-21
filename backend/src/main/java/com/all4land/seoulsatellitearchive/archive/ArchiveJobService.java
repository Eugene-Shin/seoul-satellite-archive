package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.archive.dto.ArchiveJobResponse;
import com.all4land.seoulsatellitearchive.archive.dto.QueueFileResponse;
import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import com.all4land.seoulsatellitearchive.global.exception.BusinessException;
import com.all4land.seoulsatellitearchive.global.paging.SliceRequest;
import com.all4land.seoulsatellitearchive.global.paging.SliceResponse;
import com.all4land.seoulsatellitearchive.global.response.CommonErrorCode;
import com.all4land.seoulsatellitearchive.image.ImageSearchSpecification;
import com.all4land.seoulsatellitearchive.image.SatelliteImage;
import com.all4land.seoulsatellitearchive.image.SatelliteImageRepository;
import com.all4land.seoulsatellitearchive.image.dto.ImageSearchRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

// 대기열에 넣은 파일을 작업으로 묶는다. 요청 작업은 검색 조건에 맞는 영상, 자동 작업은 수집 실행 하나가 넣은 영상. 받는 것은 워커가 한다
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArchiveJobService {

    // 검색 화면의 페이지·정렬 값이라 조건으로 남기지 않는다
    private static final List<String> PAGING_FIELDS = List.of("cursor", "size", "sorts");

    private final ArchiveJobRepository archiveJobRepository;
    private final ArchiveFileRepository archiveFileRepository;
    private final SatelliteImageRepository satelliteImageRepository;
    private final ArchiveService archiveService;
    private final ArchiveProperties properties;

    // 행이 없는 파일은 새로 넣고, 실패한 파일은 다시 넣고, 받은 파일은 그대로 두고 모두 작업에 잇는다
    @Transactional
    public ArchiveJobResponse create(ImageSearchRequest request) {
        Specification<SatelliteImage> spec = ImageSearchSpecification.of(request);
        long count = satelliteImageRepository.count(spec);
        if (count == 0) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "조건에 맞는 영상이 없습니다.");
        }
        if (count > properties.jobMaxImages()) {
            throw new BusinessException(
                    CommonErrorCode.BAD_REQUEST,
                    "조건에 맞는 영상이 %d개입니다. 한 번에 %d개까지 요청할 수 있으니 조건을 좁혀 주세요.".formatted(count, properties.jobMaxImages()));
        }
        List<Long> imageIds = satelliteImageRepository.findAll(spec).stream()
                .map(SatelliteImage::getId)
                .toList();
        imageIds.forEach(archiveService::enqueue);
        archiveFileRepository.requeueFailed(imageIds);
        ArchiveJob job = archiveJobRepository.save(ArchiveJob.request(filter(request)));
        archiveJobRepository.addFiles(job.getJobId(), imageIds);
        return get(job.getJobId());
    }

    // 자동 아카이빙: 수집 실행이 대기열에 넣은 영상의 파일을 그 실행의 작업에 잇는다. 작업은 처음 넣을 때 만든다
    @Transactional
    public void addCollected(Long collectRunId, Long collectionId, Long imageId) {
        ArchiveJob job = archiveJobRepository
                .findByCollectRunId(collectRunId)
                .orElseGet(() -> archiveJobRepository.save(ArchiveJob.auto(collectRunId, collectionId)));
        archiveJobRepository.addFiles(job.getJobId(), List.of(imageId));
    }

    // 작업에 묶인 파일 중 실패한 파일만 다시 받게 한다. 되돌릴 파일이 없으면 409
    @Transactional
    public ArchiveJobResponse retry(Long jobId) {
        if (!archiveJobRepository.existsById(jobId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
        }
        if (archiveFileRepository.requeueFailedOfJob(jobId) == 0) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "아카이빙에 실패한 파일이 없습니다.");
        }
        return get(jobId);
    }

    public List<QueueFileResponse> files(Long jobId) {
        if (!archiveJobRepository.existsById(jobId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
        }
        return archiveFileRepository.findByJob(jobId).stream()
                .map(QueueFileResponse::from)
                .toList();
    }

    public ArchiveJobResponse get(Long jobId) {
        return archiveJobRepository
                .findProgress(jobId)
                .map(ArchiveJobResponse::from)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    // 커서는 앞 페이지 마지막 작업 번호. 한 건 더 가져와서 다음 페이지가 있는지 판단한다
    public SliceResponse<ArchiveJobResponse> findPage(SliceRequest request) {
        long beforeJobId = StringUtils.hasText(request.getCursor()) ? cursor(request.getCursor()) : Long.MAX_VALUE;
        int size = request.getSize();
        List<ArchiveJobResponse> rows = archiveJobRepository.findPage(beforeJobId, size + 1).stream()
                .map(ArchiveJobResponse::from)
                .toList();
        List<ArchiveJobResponse> page = rows.size() > size ? rows.subList(0, size) : rows;
        String nextCursor = rows.size() > size ? String.valueOf(page.getLast().jobId()) : null;
        return new SliceResponse<>(page, nextCursor);
    }

    private static long cursor(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "cursor: 이전 응답의 nextCursor를 그대로 보내야 합니다.");
        }
    }

    // 값이 있는 조건만 남긴다
    private static String filter(ImageSearchRequest request) {
        ObjectNode node = JsonMapper.shared().valueToTree(request);
        node.remove(PAGING_FIELDS);
        node.properties().removeIf(field -> field.getValue().isNull());
        return node.toString();
    }
}
