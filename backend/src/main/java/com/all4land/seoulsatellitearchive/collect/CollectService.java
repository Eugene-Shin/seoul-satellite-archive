package com.all4land.seoulsatellitearchive.collect;

import com.all4land.seoulsatellitearchive.archive.ArchiveJobService;
import com.all4land.seoulsatellitearchive.archive.ArchiveService;
import com.all4land.seoulsatellitearchive.collect.ItemMapper.Mapped;
import com.all4land.seoulsatellitearchive.collect.dto.CollectRunResponse;
import com.all4land.seoulsatellitearchive.collect.dto.CollectRunSearchRequest;
import com.all4land.seoulsatellitearchive.collect.dto.CollectRunSkipResponse;
import com.all4land.seoulsatellitearchive.collection.ImageCollection;
import com.all4land.seoulsatellitearchive.collection.ImageCollectionRepository;
import com.all4land.seoulsatellitearchive.global.exception.BusinessException;
import com.all4land.seoulsatellitearchive.global.paging.SliceResponse;
import com.all4land.seoulsatellitearchive.global.response.CommonErrorCode;
import com.all4land.seoulsatellitearchive.image.BandCommonName;
import com.all4land.seoulsatellitearchive.image.BandCommonNameRepository;
import com.all4land.seoulsatellitearchive.image.ImageFile;
import com.all4land.seoulsatellitearchive.image.ImageFileBand;
import com.all4land.seoulsatellitearchive.image.ImageFileDetails;
import com.all4land.seoulsatellitearchive.image.ImageFileRepository;
import com.all4land.seoulsatellitearchive.image.ImageFileRole;
import com.all4land.seoulsatellitearchive.image.ImageService;
import com.all4land.seoulsatellitearchive.image.SatelliteImage;
import com.all4land.seoulsatellitearchive.image.SatelliteImageRepository;
import com.all4land.seoulsatellitearchive.image.dto.ImageWriteRequest;
import com.all4land.seoulsatellitearchive.image.dto.ImageWriteRequest.SarRequest;
import com.all4land.seoulsatellitearchive.provider.MetadataSearchApi;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.locationtech.jts.geom.MultiPolygon;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class CollectService {

    private final CollectTargetRepository collectTargetRepository;
    private final CollectRunRepository collectRunRepository;
    private final ImageCollectionRepository imageCollectionRepository;
    private final SatelliteImageRepository satelliteImageRepository;
    private final ImageFileRepository imageFileRepository;
    private final BandCommonNameRepository bandCommonNameRepository;
    private final CollectBandRuleRepository collectBandRuleRepository;
    private final CollectSarRuleRepository collectSarRuleRepository;
    private final ImageService imageService;
    private final ArchiveService archiveService;
    private final ArchiveJobService archiveJobService;
    private final StacProviderClient stacProviderClient;
    private final CmrProviderClient cmrProviderClient;
    private final Validator validator;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    private static final Duration HEARTBEAT_INTERVAL = Duration.ofMinutes(1);

    private enum SaveResult {
        INSERTED,
        // 출처가 바꾼 영상
        UPDATED,
        // 출처는 바꾸지 않았지만 수집마다 메타데이터 갱신 설정으로 메타데이터를 지금 규칙에 맞춰 다시 저장한 영상
        RECONVERTED,
        UNCHANGED
    }

    // 검색에 필요한 값. 검색은 트랜잭션 밖에서 해서 응답을 기다리는 동안 DB 연결을 잡지 않는다
    private record RunContext(
            Long runId,
            Long targetId,
            Long collectionId,
            MetadataSearchApi searchApi,
            String searchUrl,
            String collectionCode,
            String aoiGeoJson,
            Instant windowFrom,
            Instant windowTo,
            Set<String> commonNames,
            List<CollectBandRule> bandRules,
            List<CollectSarRule> sarRules,
            boolean updateExisting,
            boolean autoArchive) {}

    private record Saved(SaveResult result, Long imageId) {}

    // 실행 하나의 진행 상황. 검색 클라이언트가 페이지마다 부르는 람다 안에서 바꾸므로 지역 변수 대신 객체에 담는다
    private static final class RunProgress {
        int found;
        int inserted;
        int updated;
        int unchanged;
        final List<CollectRunSkip> skips = new ArrayList<>();
        // 취소 요청을 보고 남은 영상을 처리하지 않았다
        boolean stopped;
    }

    public Long enqueue(Long targetId, CollectRunType runType, Instant windowFrom, Instant windowTo) {
        return enqueue(targetId, runType, windowFrom, windowTo, clock.instant());
    }

    // 기간은 단건 실행만 줄 수 있다. 없으면 워커가 시작할 때 정한다.
    // 스케줄러는 판단한 시각을 등록 시각으로 넘겨서 다음 cron 시각 계산과 맞춘다
    Long enqueue(Long targetId, CollectRunType runType, Instant windowFrom, Instant windowTo, Instant createdAt) {
        if (runType == CollectRunType.SCHEDULED && windowFrom != null) {
            throw new IllegalArgumentException("정기 실행은 조회 구간을 지정하지 않습니다.");
        }
        if ((windowFrom == null) != (windowTo == null) || (windowFrom != null && !windowFrom.isBefore(windowTo))) {
            throw new BusinessException(
                    CommonErrorCode.BAD_REQUEST, "windowFrom과 windowTo는 함께 주고, windowFrom이 windowTo보다 앞서야 합니다.");
        }
        return transactionTemplate.execute(status -> {
            CollectTarget target = collectTargetRepository
                    .findById(targetId)
                    .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
            String collectionCode = target.getCollection().getCode();
            if (!ItemMappers.supports(collectionCode)) {
                throw new BusinessException(CommonErrorCode.BAD_REQUEST, "수집할 수 없는 컬렉션입니다: " + collectionCode);
            }
            try {
                return collectRunRepository
                        .saveAndFlush(new CollectRun(target, runType, windowFrom, windowTo, createdAt))
                        .getId();
            } catch (DataIntegrityViolationException e) {
                throw new BusinessException(CommonErrorCode.CONFLICT, "이미 대기 중이거나 실행 중인 수집입니다.");
            }
        });
    }

    // 대기 중이면 바로 취소한다. 실행 중이면 요청만 남기고, 상태는 워커가 확인해서 바꾼다
    public void requestCancel(Long runId) {
        transactionTemplate.executeWithoutResult(status -> {
            Instant now = clock.instant();
            if (collectRunRepository.cancelQueued(runId, now) == 1
                    || collectRunRepository.requestCancelRunning(runId, now) == 1) {
                return;
            }
            if (findRunOrNotFound(runId).getStatus().isFinished()) {
                throw new BusinessException(CommonErrorCode.CONFLICT, "이미 끝난 실행입니다.");
            }
        });
    }

    @Transactional(readOnly = true)
    public CollectRunResponse getRun(Long runId) {
        return CollectRunResponse.from(findRunOrNotFound(runId));
    }

    // 최근 등록이 위로. 한 건 더 가져와서 다음 페이지가 있는지 판단한다
    @Transactional(readOnly = true)
    public SliceResponse<CollectRunResponse> findRuns(CollectRunSearchRequest request) {
        CollectRunCursor cursor = StringUtils.hasText(request.getCursor())
                ? CollectRunCursor.decode(request.getCursor())
                : CollectRunCursor.FIRST;
        int size = request.getSize();
        List<CollectRun> rows = collectRunRepository.findPage(
                request.getTargetId(), cursor.createdAt(), cursor.runId(), Limit.of(size + 1));
        List<CollectRun> page = rows.size() > size ? rows.subList(0, size) : rows;
        String nextCursor =
                rows.size() > size ? CollectRunCursor.of(page.getLast()).encode() : null;
        return new SliceResponse<>(page.stream().map(CollectRunResponse::from).toList(), nextCursor);
    }

    @Transactional(readOnly = true)
    public List<CollectRunSkipResponse> getSkips(Long runId) {
        return findRunOrNotFound(runId).getSkips().stream()
                .map(CollectRunSkipResponse::from)
                .toList();
    }

    private CollectRun findRunOrNotFound(Long runId) {
        return collectRunRepository.findById(runId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    // 대기 중인 실행 하나를 가져가 끝까지 처리한다. 대기열이 비었으면 false
    public boolean processNext() {
        RunContext context = transactionTemplate.execute(status -> claimNext());
        if (context == null) {
            return false;
        }
        execute(context);
        return true;
    }

    private RunContext claimNext() {
        CollectRun run = collectRunRepository.lockNextQueued().orElse(null);
        if (run == null) {
            return null;
        }
        CollectTarget target = run.getTarget();
        ImageCollection collection = target.getCollection();
        Instant now = clock.instant();
        Instant from = run.getWindowFrom();
        Instant to = run.getWindowTo();
        if (from == null) {
            // 실패한 기간을 다음 실행이 다시 조회하도록 마지막으로 성공한 정기 실행에서 이어 간다
            from = collectRunRepository
                    .findLastScheduledSuccess(target.getId())
                    .map(CollectRun::getWindowTo)
                    .orElse(now)
                    .minus(target.getLookback());
            to = now;
        }
        run.start(from, to, now);
        return new RunContext(
                run.getId(),
                target.getId(),
                collection.getId(),
                collection.getProvider().getMetadataSearchApi(),
                collection.getProvider().getMetadataSearchUrl(),
                collection.getCode(),
                target.getAoiGeoJson(),
                from,
                to,
                bandCommonNameRepository.findAll().stream()
                        .map(BandCommonName::getName)
                        .collect(Collectors.toUnmodifiableSet()),
                collectBandRuleRepository.findByCollection(collection.getId()),
                collectSarRuleRepository.findByCollection(collection.getId()),
                run.isUpdateExisting(),
                target.isAutoArchive());
    }

    // 실행 기록과 영상은 각각 따로 커밋한다. 영상 하나가 실패해도 나머지는 저장되고, 실행이 실패해도 기록이 남는다.
    // 취소 요청은 영상마다, 다음 페이지를 받기 전마다 확인한다. 확인하기 전에 끝까지 처리했으면 성공으로 끝낸다
    private void execute(RunContext context) {
        Long runId = context.runId();
        RunProgress progress = new RunProgress();
        try {
            boolean reachedEnd = client(context.searchApi())
                    .search(
                            context.searchUrl(),
                            context.collectionCode(),
                            JsonMapper.shared().readTree(context.aoiGeoJson()),
                            context.windowFrom(),
                            context.windowTo(),
                            items -> {
                                progress.found += items.size();
                                for (JsonNode item : items) {
                                    if (checkpoint(runId)) {
                                        progress.stopped = true;
                                        return false;
                                    }
                                    saveCounting(context, item, progress);
                                }
                                return !checkpoint(runId);
                            });
            boolean canceled = progress.stopped || !reachedEnd;
            transactionTemplate.executeWithoutResult(status -> finish(findRun(runId), canceled, progress));
        } catch (RuntimeException e) {
            log.warn("수집 실패 runId={}", runId, e);
            transactionTemplate.executeWithoutResult(status -> findRun(runId)
                    .fail(
                            reason(e),
                            progress.found,
                            progress.inserted,
                            progress.updated,
                            progress.unchanged,
                            progress.skips,
                            clock.instant()));
        }
    }

    private ProviderClient client(MetadataSearchApi searchApi) {
        return switch (searchApi) {
            case STAC -> stacProviderClient;
            case CMR -> cmrProviderClient;
            default -> throw new IllegalStateException("검색 클라이언트가 없는 방식입니다: " + searchApi);
        };
    }

    // 하트비트를 남기고 취소 요청이 있는지 돌려준다
    private boolean checkpoint(Long runId) {
        Instant now = clock.instant();
        return collectRunRepository.recordHeartbeatAndCheckCancel(runId, now, now.minus(HEARTBEAT_INTERVAL));
    }

    private void saveCounting(RunContext context, JsonNode item, RunProgress progress) {
        Saved saved;
        try {
            saved = transactionTemplate.execute(status -> save(context, item));
        } catch (RuntimeException e) {
            String sourceId = item.path("id").asString("(id 없음)");
            log.warn("영상을 건너뜁니다 runId={} sourceId={}", context.runId(), sourceId, e);
            progress.skips.add(new CollectRunSkip(sourceId, reason(e)));
            return;
        }
        switch (saved.result()) {
            case INSERTED -> progress.inserted++;
            case UPDATED, RECONVERTED -> progress.updated++;
            case UNCHANGED -> progress.unchanged++;
        }
        if (context.autoArchive()) {
            archive(context, saved);
        }
    }

    // 영상 메타데이터와 따로 커밋한다. 아카이빙 요청이 실패해도 저장한 영상 메타데이터는 남는다.
    // 대기열에 넣은 영상의 파일은 이 실행의 자동 작업에 함께 잇는다
    private void archive(RunContext context, Saved saved) {
        try {
            transactionTemplate.executeWithoutResult(status -> {
                boolean queued =
                        switch (saved.result()) {
                            case INSERTED -> archiveService.enqueue(saved.imageId()) > 0;
                            case UPDATED -> {
                                archiveService.refresh(saved.imageId());
                                yield true;
                            }
                            // 출처 파일은 그대로이므로 받은 파일은 두고, 새 규칙으로 목록에 생긴 파일만 넣는다
                            case RECONVERTED -> archiveService.enqueue(saved.imageId()) > 0;
                            case UNCHANGED -> false;
                        };
                if (queued) {
                    archiveJobService.addCollected(context.runId(), context.collectionId(), saved.imageId());
                }
            });
        } catch (RuntimeException e) {
            log.warn("아카이빙 요청 실패 imageId={}", saved.imageId(), e);
        }
    }

    private void finish(CollectRun run, boolean canceled, RunProgress progress) {
        if (canceled) {
            run.cancel(
                    progress.found,
                    progress.inserted,
                    progress.updated,
                    progress.unchanged,
                    progress.skips,
                    clock.instant());
        } else {
            run.succeed(
                    progress.found,
                    progress.inserted,
                    progress.updated,
                    progress.unchanged,
                    progress.skips,
                    clock.instant());
        }
    }

    private void validate(ImageWriteRequest request) {
        Set<ConstraintViolation<ImageWriteRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.stream()
                    .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                    .sorted()
                    .collect(Collectors.joining(", ")));
        }
    }

    // 출처가 바꾸지 않은 기존 영상은 건드리지 않는다. 수집마다 메타데이터 갱신 설정이 켜져 있으면 메타데이터를 지금 규칙으로 다시 저장한다
    private Saved save(RunContext context, JsonNode item) {
        Mapped mapped = ItemMappers.find(context.collectionCode())
                .orElseThrow(() -> new IllegalStateException("매퍼가 없는 컬렉션입니다: " + context.collectionCode()))
                .map(item, context.collectionId());
        ImageWriteRequest request = mapped.request();
        validate(request);
        MultiPolygon footprint = request.toFootprint();
        Optional<SatelliteImage> existing =
                satelliteImageRepository.findByCollection_IdAndSourceId(context.collectionId(), request.getSourceId());
        boolean sourceUnchanged = existing.isPresent() && sourceUnchanged(existing.get(), request);
        if (sourceUnchanged && !context.updateExisting()) {
            return new Saved(SaveResult.UNCHANGED, existing.get().getId());
        }
        SatelliteImage image = existing.orElseGet(
                () -> new SatelliteImage(collectTargetRepository.getReferenceById(context.targetId())));
        image.replaceMetadata(request, imageCollectionRepository.getReferenceById(context.collectionId()), footprint);
        satelliteImageRepository.saveAndFlush(image);
        syncFiles(image, completeBands(mapped.files(), context));
        imageService.replaceSar(image, completeSar(request.getSar(), context));
        if (existing.isEmpty()) {
            return new Saved(SaveResult.INSERTED, image.getId());
        }
        return new Saved(sourceUnchanged ? SaveResult.RECONVERTED : SaveResult.UPDATED, image.getId());
    }

    // 출처 갱신 일시가 같으면 출처가 바꾸지 않은 것이다. 출처가 갱신 일시를 주지 않으면 원본 메타데이터를 통째로 비교한다
    private static boolean sourceUnchanged(SatelliteImage existing, ImageWriteRequest request) {
        Instant sourceUpdatedAt = request.getSourceUpdatedAt() == null
                ? null
                : request.getSourceUpdatedAt().toInstant();
        if (existing.getSourceUpdatedAt() == null && sourceUpdatedAt == null) {
            Map<String, Object> rawMetadata = request.getRawMetadata() == null ? Map.of() : request.getRawMetadata();
            return existing.getRawMetadata().equals(rawMetadata);
        }
        return Objects.equals(existing.getSourceUpdatedAt(), sourceUpdatedAt);
    }

    // 출처가 주지 않은 SAR 해상도는 촬영 모드로 SAR 규칙(collect_sar_rule)에서 채운다
    private static SarRequest completeSar(SarRequest sar, RunContext context) {
        if (sar == null) {
            return null;
        }
        CollectSarRule rule = context.sarRules().stream()
                .filter(candidate -> candidate.getInstrumentMode().equals(sar.instrumentMode()))
                .findFirst()
                .orElse(null);
        if (rule == null) {
            return sar;
        }
        return new SarRequest(
                sar.relativeOrbit(),
                sar.frame(),
                sar.instrumentMode(),
                sar.polarizations(),
                sar.lookDirection(),
                sar.incidenceAngle(),
                sar.resolutionRangeMeters() != null ? sar.resolutionRangeMeters() : rule.getResolutionRangeMeters(),
                sar.resolutionAzimuthMeters() != null
                        ? sar.resolutionAzimuthMeters()
                        : rule.getResolutionAzimuthMeters());
    }

    // 데이터 파일의 밴드는 출처 값을 쓰고, 출처가 주지 않은 값은 밴드 규칙(collect_band_rule)에서 채운다.
    // 규칙은 링크 끝(파일 이름)의 접미사로 찾고, 출처 밴드와는 밴드 이름으로 맞춘다. 순서는 출처가 바꿀 수 있어
    // 맞추지 않는다(잘못 채우느니 비워 둔다). 출처가 밴드를 하나도 주지 않으면 규칙의 밴드를 그 순서대로 붙인다.
    // 규칙이 있는 컬렉션인데 밴드가 하나도 없는 데이터 파일은 출처가 새 레이어를 내놓은 것일 수 있어 경고를 남긴다(영상은 저장한다).
    // 사전에 없는 분류는 저장하면 FK에 걸려 영상 전체가 빠지므로 분류만 비우고 남긴다
    private static Map<String, ImageFileDetails> completeBands(
            Map<String, ImageFileDetails> files, RunContext context) {
        Map<String, ImageFileDetails> completed = new LinkedHashMap<>();
        files.forEach((href, file) -> {
            boolean data = file.role() == ImageFileRole.DATA;
            List<CollectBandRule> fileRules = data ? fileRules(href, context.bandRules()) : List.of();
            List<ImageFileBand> bands = file.bands().isEmpty()
                    ? fileRules.stream().map(CollectService::ruleBand).toList()
                    : file.bands().stream()
                            .map(band -> fillFromRule(band, fileRules))
                            .toList();
            if (data && bands.isEmpty() && !context.bandRules().isEmpty()) {
                log.warn("밴드 규칙에 없는 데이터 파일입니다 collectionId={} file={}", context.collectionId(), file.assetKey());
            }
            completed.put(
                    href,
                    new ImageFileDetails(
                            file.assetKey(),
                            file.role(),
                            file.mediaType(),
                            file.pixelSpacingMeters(),
                            bands.stream()
                                    .map(band -> knownCommonName(band, context.commonNames()))
                                    .toList()));
        });
        return completed;
    }

    // 맞는 접미사가 여럿이면 가장 긴 것(가장 구체적인 규칙)을 쓴다
    private static List<CollectBandRule> fileRules(String href, List<CollectBandRule> rules) {
        String suffix = rules.stream()
                .map(CollectBandRule::getFileSuffix)
                .filter(href::endsWith)
                .max(Comparator.comparingInt(String::length))
                .orElse(null);
        return rules.stream()
                .filter(rule -> rule.getFileSuffix().equals(suffix))
                .toList();
    }

    private static ImageFileBand ruleBand(CollectBandRule rule) {
        return new ImageFileBand(
                rule.getBandIndex(),
                rule.getBandName(),
                rule.getCommonName(),
                rule.getCenterWavelengthUm(),
                null,
                rule.getResolutionMeters());
    }

    private static ImageFileBand fillFromRule(ImageFileBand band, List<CollectBandRule> fileRules) {
        CollectBandRule rule = fileRules.stream()
                .filter(candidate -> candidate.getBandName().equals(band.getBandName()))
                .findFirst()
                .orElse(null);
        if (rule == null) {
            return band;
        }
        return new ImageFileBand(
                band.getBandIndex(),
                band.getBandName(),
                band.getCommonName() != null ? band.getCommonName() : rule.getCommonName(),
                band.getCenterWavelengthUm() != null ? band.getCenterWavelengthUm() : rule.getCenterWavelengthUm(),
                band.getBandwidthUm(),
                band.getResolutionMeters() != null ? band.getResolutionMeters() : rule.getResolutionMeters());
    }

    private static ImageFileBand knownCommonName(ImageFileBand band, Set<String> commonNames) {
        if (band.getCommonName() == null || commonNames.contains(band.getCommonName())) {
            return band;
        }
        log.warn("사전에 없는 common_name을 비웁니다: {}", band.getCommonName());
        return new ImageFileBand(
                band.getBandIndex(),
                band.getBandName(),
                null,
                band.getCenterWavelengthUm(),
                band.getBandwidthUm(),
                band.getResolutionMeters());
    }

    // 같은 링크의 행은 값만 바꾸고(아카이빙 정보 보존), 빠진 링크는 지우고, 새 링크는 추가한다
    private void syncFiles(SatelliteImage image, Map<String, ImageFileDetails> files) {
        Map<String, ImageFileDetails> added = new LinkedHashMap<>(files);
        List<ImageFile> removed = new ArrayList<>();
        for (ImageFile file : imageFileRepository.findAllByImage_Id(image.getId())) {
            ImageFileDetails details = added.remove(file.getHref());
            if (details == null) {
                removed.add(file);
            } else {
                file.replaceDetails(details);
            }
        }
        imageFileRepository.deleteAll(removed);
        imageFileRepository.saveAll(added.entrySet().stream()
                .map(entry -> new ImageFile(image, entry.getKey(), entry.getValue()))
                .toList());
        imageFileRepository.flush();
    }

    private CollectRun findRun(Long runId) {
        return collectRunRepository.findById(runId).orElseThrow();
    }

    private static String reason(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
