package com.all4land.seoulsatellitearchive.archive;

import com.all4land.seoulsatellitearchive.archive.ArchiveDownloader.Downloaded;
import com.all4land.seoulsatellitearchive.archive.ArchiveDownloader.Source;
import com.all4land.seoulsatellitearchive.archive.ArchiveFileRepository.Trash;
import com.all4land.seoulsatellitearchive.archive.ArchivePaths.Scene;
import com.all4land.seoulsatellitearchive.archive.DownloadAccess.SourceFile;
import com.all4land.seoulsatellitearchive.archive.dto.ArchiveFileResponse;
import com.all4land.seoulsatellitearchive.archive.dto.ArchiveSummaryResponse;
import com.all4land.seoulsatellitearchive.archive.dto.QueueFileResponse;
import com.all4land.seoulsatellitearchive.collection.ImageCollection;
import com.all4land.seoulsatellitearchive.global.config.ArchiveProperties;
import com.all4land.seoulsatellitearchive.global.exception.BusinessException;
import com.all4land.seoulsatellitearchive.global.response.CommonErrorCode;
import com.all4land.seoulsatellitearchive.image.ImageFile;
import com.all4land.seoulsatellitearchive.image.ImageFileBand;
import com.all4land.seoulsatellitearchive.image.ImageFileRepository;
import com.all4land.seoulsatellitearchive.image.ImageSar;
import com.all4land.seoulsatellitearchive.image.ImageSarRepository;
import com.all4land.seoulsatellitearchive.image.SatelliteImage;
import com.all4land.seoulsatellitearchive.image.SatelliteImageRepository;
import com.all4land.seoulsatellitearchive.provider.DownloadAuth;
import com.all4land.seoulsatellitearchive.provider.Provider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.databind.json.JsonMapper;

// 영상 파일을 아카이브 대기열(archive_file QUEUED)에 넣고, 워커가 하나씩 받는다.
// 받는 동안은 트랜잭션 밖이라 상태(ARCHIVING)를 먼저 커밋하고, 결과를 따로 커밋한다
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveService {

    private final ArchiveFileRepository archiveFileRepository;
    private final SatelliteImageRepository satelliteImageRepository;
    private final ImageFileRepository imageFileRepository;
    private final ImageSarRepository imageSarRepository;
    private final ArchiveDownloader downloader;
    private final List<DownloadAccess> accesses;
    private final ArchiveProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    private record Claim(Long fileId, SourceFile file, String archivePath, String etag) {}

    // 이 서버가 지금 받는 파일. 하트비트 스레드가 읽는다
    private volatile Long current;

    // 아직 행이 없는 파일만 넣는다. 이미 정한 경로는 다시 계산하지 않으므로 그 이름을 피해서 새 경로를 정한다.
    // 새로 넣은 개수를 돌려준다
    @Transactional
    public int enqueue(Long imageId) {
        SatelliteImage image = satelliteImageRepository
                .findById(imageId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        List<ArchiveFile> existing = archiveFileRepository.findByImage(imageId);
        Set<Long> existingIds = existing.stream().map(ArchiveFile::getFileId).collect(Collectors.toSet());
        List<String> takenNames = existing.stream()
                .map(file ->
                        file.getArchivePath().substring(file.getArchivePath().lastIndexOf('/') + 1))
                .toList();
        List<ImageFile> files = imageFileRepository.findAllByImage_Id(imageId).stream()
                .filter(file -> !existingIds.contains(file.getId()))
                .sorted(Comparator.comparing(ImageFile::getId))
                .toList();
        List<ArchiveFile> created = ArchivePaths.paths(scene(image), files, takenNames).entrySet().stream()
                .map(entry -> new ArchiveFile(entry.getKey(), entry.getValue()))
                .toList();
        archiveFileRepository.saveAll(created);
        return created.size();
    }

    // 출처가 갱신한 영상: 받은·실패한 파일을 다시 받게 되돌리고, 새로 생긴 파일을 넣는다.
    // 내용이 그대로인 파일은 워커가 ETag로 확인하고 받지 않는다
    @Transactional
    public int refresh(Long imageId) {
        archiveFileRepository.requeue(imageId);
        return enqueue(imageId);
    }

    // 실패한 파일 하나를 다시 받게 한다. 이미 실패 상태가 아니면(다른 요청이 먼저 되돌렸거나 받는 중·받음) 409.
    // 행을 잠가서 동시에 온 재시도 중 하나만 되돌린다
    @Transactional
    public void retry(Long fileId) {
        ArchiveFile file = archiveFileRepository
                .findLockedByFileId(fileId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        if (file.getStatus() != ArchiveFileStatus.FAILED) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "아카이빙에 실패한 파일이 아닙니다.");
        }
        file.retry();
    }

    @Transactional(readOnly = true)
    public ArchiveSummaryResponse summary() {
        return ArchiveSummaryResponse.from(archiveFileRepository.summarize());
    }

    @Transactional(readOnly = true)
    public List<QueueFileResponse> failedFiles() {
        return archiveFileRepository.findFailed().stream()
                .map(QueueFileResponse::from)
                .toList();
    }

    // 실패한 파일을 모두 다시 받게 하고 되돌린 개수를 준다. 되돌릴 파일이 없으면 409
    @Transactional
    public int retryFailed() {
        int requeued = archiveFileRepository.requeueAllFailed();
        if (requeued == 0) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "아카이빙에 실패한 파일이 없습니다.");
        }
        return requeued;
    }

    // 영상의 모든 파일. 확장자는 받은 값, 없으면 링크에서 뽑은 값
    @Transactional(readOnly = true)
    public List<ArchiveFileResponse> files(Long imageId) {
        if (!satelliteImageRepository.existsById(imageId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
        }
        Set<Long> mainBands = Set.copyOf(archiveFileRepository.findMainBandFileIds(imageId));
        return archiveFileRepository.findFiles(imageId).stream()
                .map(file -> {
                    String extension =
                            file.getExtension() != null ? file.getExtension() : ArchivePaths.extension(file.getHref());
                    return new ArchiveFileResponse(
                            file.getFileId(),
                            file.getStatus(),
                            extension.isEmpty() ? null : extension,
                            file.getSizeBytes(),
                            file.getFailureReason(),
                            mainBands.contains(file.getFileId()),
                            file.getEntries());
                })
                .toList();
    }

    public record Stored(Resource resource, MediaType mediaType, String filename) {}

    // 받은 파일. 경로가 아카이브 루트 밖을 가리키면 내주지 않는다
    @Transactional(readOnly = true)
    public Stored stored(Long fileId) {
        ArchiveFile file = archiveFileRepository
                .findById(fileId)
                .filter(archive -> archive.getStatus() == ArchiveFileStatus.ARCHIVED)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "아카이빙하지 않은 파일입니다."));
        Path path = diskPath(file);
        Resource resource = new FileSystemResource(path);
        return new Stored(
                resource,
                mediaType(file.getFile().getMediaType(), resource),
                path.getFileName().toString());
    }

    // 담을 파일을 모두 받았을 때만 만든다
    @Transactional(readOnly = true)
    public MainBandZip mainBandZip(Long imageId) {
        SatelliteImage image = satelliteImageRepository
                .findById(imageId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        List<Long> fileIds = archiveFileRepository.findMainBandFileIds(imageId);
        if (fileIds.isEmpty()) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "주요 밴드가 없는 영상입니다.");
        }
        List<ArchiveFile> files = archiveFileRepository.findAllById(fileIds).stream()
                .filter(file -> file.getStatus() == ArchiveFileStatus.ARCHIVED)
                .sorted(Comparator.comparing(ArchiveFile::getFileId))
                .toList();
        if (files.size() < fileIds.size()) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "아직 받지 않은 주요 밴드 파일이 있습니다.");
        }
        List<Path> paths = files.stream().map(this::diskPath).toList();
        ImageCollection collection = image.getCollection();
        String credit = collection.getCreditText() == null
                ? null
                : collection.getCreditText() + " "
                        + image.getAcquiredAt().atZone(ZoneOffset.UTC).getYear();
        List<MainBandZip.ManifestFile> manifestFiles = files.stream()
                .map(file -> new MainBandZip.ManifestFile(
                        Path.of(file.getArchivePath()).getFileName().toString(),
                        file.getFile().getBands().stream()
                                .map(ImageFileBand::getBandName)
                                .toList(),
                        file.getSizeBytes(),
                        file.getFile().getHref()))
                .toList();
        return new MainBandZip(
                image.getTitle() + "_main_bands.zip",
                paths,
                new MainBandZip.Manifest(
                        image.getTitle(),
                        collection.getTitle(),
                        collection.getLicenseName(),
                        collection.getLicenseUrl(),
                        credit,
                        manifestFiles));
    }

    // 경로가 아카이브 루트 밖을 가리키거나 디스크에 없으면 내주지 않는다
    private Path diskPath(ArchiveFile file) {
        Path root = properties.root().toAbsolutePath().normalize();
        Path path = root.resolve(file.getArchivePath()).normalize();
        if (!path.startsWith(root) || !Files.isRegularFile(path)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "서버에 파일이 없습니다.");
        }
        return path;
    }

    // 출처가 준 값, 없거나 잘못됐으면 확장자로 추측
    private static MediaType mediaType(String value, Resource resource) {
        if (value != null) {
            try {
                return MediaType.parseMediaType(value);
            } catch (InvalidMediaTypeException ignored) {
                // 확장자로 넘어간다
            }
        }
        return MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM);
    }

    // 대기열이 비었으면 false
    public boolean processNext() {
        Claim claim = transactionTemplate.execute(status -> archiveFileRepository
                .lockNextQueued()
                .map(file -> {
                    file.start(clock.instant());
                    return new Claim(
                            file.getFileId(), sourceFile(file.getFile()), file.getArchivePath(), file.getEtag());
                })
                .orElse(null));
        if (claim == null) {
            return false;
        }
        current = claim.fileId();
        Path root = properties.root();
        try {
            Downloaded downloaded = downloadRetrying(claim, root);
            String archivePath = root.relativize(downloaded.path()).toString().replace('\\', '/');
            List<ArchiveEntry> entries = entries(downloaded);
            boolean rowExists = update(
                    claim.fileId(),
                    file -> file.archive(
                            archivePath, downloaded.extension(), downloaded.sizeBytes(), entries, clock.instant()));
            if (!rowExists) {
                deleteFiles(root, archivePath);
            }
        } catch (RuntimeException e) {
            log.warn("아카이빙 실패 fileId={} href={}", claim.fileId(), claim.file().href(), e);
            boolean rowExists = update(claim.fileId(), file -> file.fail(reason(e)));
            if (!rowExists) {
                deleteFiles(root, claim.archivePath());
            }
        } finally {
            current = null;
        }
        return true;
    }

    // 출처의 일시적인 오류면 retryDelays만큼 기다렸다가 다시 받는다.
    // 앞선 시도가 받은 ETag를 넘겨서 받다 만 .part를 이어받는다
    private Downloaded downloadRetrying(Claim claim, Path root) {
        List<Duration> delays = properties.retryDelays();
        AtomicReference<String> etag = new AtomicReference<>(claim.etag());
        for (int retries = 0; ; retries++) {
            try {
                Source source = access(claim.file().auth()).source(claim.file());
                return downloader.download(source, root.resolve(claim.archivePath()), etag.get(), received -> {
                    etag.set(received);
                    update(claim.fileId(), file -> file.recordEtag(received));
                });
            } catch (RuntimeException e) {
                if (retries >= delays.size() || !retryable(e)) {
                    throw e;
                }
                log.info("일시적인 오류로 {} 뒤 다시 받음 fileId={}: {}", delays.get(retries), claim.fileId(), reason(e));
                sleep(delays.get(retries), e);
            }
        }
    }

    // 502·503·504이거나, 연결·읽기가 끊겼다(ResourceAccessException)
    private static boolean retryable(RuntimeException e) {
        return e instanceof ArchiveDownloadException download
                ? download.isRetryable()
                : e instanceof ResourceAccessException;
    }

    // 서버가 멈추는 중이면 기다리지 않고 원래 실패로 끝낸다
    private static void sleep(Duration delay, RuntimeException failure) {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw failure;
        }
    }

    // zip이면 목차. 못 읽으면 크기가 출처와 같으니 출처 파일이 깨진 것이라 다시 받지 않고 목록만 비운다
    private static List<ArchiveEntry> entries(Downloaded downloaded) {
        if (!"zip".equalsIgnoreCase(downloaded.extension())) {
            return null;
        }
        try {
            return ArchiveEntry.readZip(downloaded.path());
        } catch (IOException e) {
            log.warn("zip 목차를 읽지 못함 path={}", downloaded.path(), e);
            return null;
        }
    }

    // 받는 중인 파일의 하트비트를 갱신하고, 다른 서버가 받다가 죽은 파일을 대기열로 되돌린다
    public void heartbeat() {
        Instant now = clock.instant();
        Long fileId = current;
        if (fileId != null) {
            archiveFileRepository.beat(fileId, now);
        }
        Integer requeued = transactionTemplate.execute(
                status -> archiveFileRepository.requeueStale(now.minus(properties.staleAfter())));
        if (requeued != null && requeued > 0) {
            log.warn("멈춘 아카이빙 {}건을 대기열로 되돌림", requeued);
        }
    }

    // 지운 archive_file 행의 디스크 파일을 지운다(DB 트리거가 archive_trash에 경로를 남긴다).
    // 같은 경로를 다시 쓰는 행이 있으면 파일은 그 행의 것이라 두고 휴지통 행만 지운다. 못 지우면 다음에 다시 한다
    public void cleanup() {
        for (Trash trash : archiveFileRepository.findTrash()) {
            if (trash.getInUse() || deleteFiles(properties.root(), trash.getArchivePath())) {
                archiveFileRepository.deleteTrash(trash.getTrashId());
            }
        }
    }

    // 파일과 받다 만 .part를 지우고, 비게 된 상위 폴더를 루트 바로 아래까지 지운다. 못 지우면 false
    private static boolean deleteFiles(Path root, String archivePath) {
        Path file = root.resolve(archivePath);
        try {
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.resolveSibling(file.getFileName() + ".part"));
            for (Path dir = file.getParent(); !dir.equals(root) && isEmpty(dir); dir = dir.getParent()) {
                Files.delete(dir);
            }
            return true;
        } catch (IOException e) {
            log.warn("아카이브 파일 삭제 실패 path={}", archivePath, e);
            return false;
        }
    }

    private static boolean isEmpty(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return false;
        }
        try (Stream<Path> entries = Files.list(dir)) {
            return entries.findAny().isEmpty();
        }
    }

    // 받는 동안은 트랜잭션 밖이라 제공 기관 값을 미리 꺼내 둔다
    private static SourceFile sourceFile(ImageFile file) {
        Provider provider = file.getImage().getCollection().getProvider();
        return new SourceFile(
                file.getId(), provider.getCode(), provider.getDownloadAuth(), file.getHref(), file.getMediaType());
    }

    // 인증 방식을 맡은 구현이 없으면(CDSE_OAUTH 등 아직 쓰는 출처가 없는 방식) 받지 않는다
    private DownloadAccess access(DownloadAuth auth) {
        return accesses.stream()
                .filter(access -> access.supports().contains(auth))
                .findFirst()
                .orElseThrow(() -> new ArchiveDownloadException("지원하지 않는 인증 방식입니다(" + auth + ")."));
    }

    private Scene scene(SatelliteImage image) {
        ImageCollection collection = image.getCollection();
        Integer relativeOrbit = imageSarRepository
                .findById(image.getId())
                .map(ImageSar::getRelativeOrbit)
                .orElse(null);
        return new Scene(
                collection.getConstellation(),
                collection.getProductType(),
                collection.getCode(),
                image.getSourceId(),
                image.getAcquiredAt(),
                image.getOrbitDirection() == null
                        ? null
                        : image.getOrbitDirection().name(),
                relativeOrbit,
                JsonMapper.shared().valueToTree(image.getRawMetadata()));
    }

    // 받는 도중에 행이 지워졌으면(영상 삭제) 아무것도 하지 않고 false
    private boolean update(Long fileId, Consumer<ArchiveFile> change) {
        return Boolean.TRUE.equals(transactionTemplate.execute(status -> archiveFileRepository
                .findLockedByFileId(fileId)
                .map(file -> {
                    change.accept(file);
                    return true;
                })
                .orElse(false)));
    }

    private static String reason(RuntimeException e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
