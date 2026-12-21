"use client";

import { DownloadIcon } from "lucide-react";

import { useRetryArchiveFile } from "@/features/archive/queries";
import { RetryIconButton } from "@/features/archive/RetryIconButton";
import {
    ARCHIVE_STATUS_NAMES,
    fileSizeText,
    IMAGE_FILE_ROLE_NAMES,
    imageFileDetailText,
} from "@/features/image/imageText";
import { useArchiveFiles, useImageDetail } from "@/features/image/queries";
import { imageFileRoleSchema } from "@/features/image/schemas";
import { ArchiveEntryList } from "@/features/image/search/ArchiveEntryList";
import type { ArchiveFile, ImageFile } from "@/features/image/types";
import { apiUrl } from "@/shared/api/client";
import { ErrorMessage } from "@/shared/components/ErrorMessage";
import { Button, buttonVariants } from "@/shared/components/ui/button";

export function ImageFileList({ imageId }: { imageId: number }) {
    const { data, isPending, error, refetch } = useImageDetail(imageId);
    // 상태를 못 받아도 파일 목록은 보여준다(아카이브 칸만 빈칸)
    const { data: archiveFiles } = useArchiveFiles(imageId);
    const archives = new Map(
        archiveFiles?.map((archive) => [archive.fileId, archive]),
    );

    if (error) {
        return <ErrorMessage error={error} onRetry={() => refetch()} />;
    }
    if (isPending) {
        return (
            <p className="text-sm text-muted-foreground">
                파일 목록을 불러오는 중입니다...
            </p>
        );
    }

    return (
        <section className="flex flex-col gap-3">
            <h3 className="font-semibold">파일 ({data.files.length})</h3>
            <MainBandDownload imageId={imageId} archiveFiles={archiveFiles} />
            {imageFileRoleSchema.options.map((role) => {
                const files = data.files.filter((file) => file.role === role);
                if (files.length === 0) {
                    return null;
                }
                return (
                    <div key={role} className="flex flex-col gap-1 text-sm">
                        <h4 className="font-medium">
                            {IMAGE_FILE_ROLE_NAMES[role]} ({files.length})
                        </h4>
                        <ul className="flex flex-col gap-1">
                            {files.map((file) => (
                                <FileRow
                                    key={file.fileId}
                                    file={file}
                                    archive={archives.get(file.fileId)}
                                />
                            ))}
                        </ul>
                    </div>
                );
            })}
        </section>
    );
}

// 담을 파일을 모두 받았을 때만 받을 수 있다. 주요 밴드가 없는 영상(SAR 원본 묶음)은 보이지 않는다
function MainBandDownload({
    imageId,
    archiveFiles,
}: {
    imageId: number;
    archiveFiles: ArchiveFile[] | undefined;
}) {
    const mainBands = archiveFiles?.filter((file) => file.mainBand) ?? [];
    if (mainBands.length === 0) {
        return null;
    }
    const archived = mainBands.filter((file) => file.status === "ARCHIVED");
    const ready = archived.length === mainBands.length;
    const totalBytes = archived.reduce(
        (sum, file) => sum + (file.sizeBytes ?? 0),
        0,
    );
    const summary = [
        `주요 밴드 파일 ${archived.length}/${mainBands.length}개 받음`,
        ready ? fileSizeText(totalBytes) : "",
    ]
        .filter(Boolean)
        .join(" · ");

    return (
        <div className="flex flex-wrap items-center gap-2 text-sm">
            <MainBandButton imageId={imageId} ready={ready} />
            <span className="text-muted-foreground">{summary}</span>
        </div>
    );
}

// 저장은 서버의 attachment 헤더가 한다(다른 출처 링크라 download 속성은 무시된다)
function MainBandButton({
    imageId,
    ready,
}: {
    imageId: number;
    ready: boolean;
}) {
    if (!ready) {
        return (
            <Button variant="outline" size="sm" disabled>
                <DownloadIcon />
                주요 밴드 zip 다운로드
            </Button>
        );
    }

    return (
        <a
            href={apiUrl(`/api/images/${imageId}/main-bands.zip`).href}
            className={buttonVariants({ variant: "outline", size: "sm" })}
        >
            <DownloadIcon />
            주요 밴드 zip 다운로드
        </a>
    );
}

// 에셋 · 밴드 · 확장자 · 크기 · 상태. 값이 없는 칸은 빼고 보여준다
function FileRow({
    file,
    archive,
}: {
    file: ImageFile;
    archive: ArchiveFile | undefined;
}) {
    const detail = [
        imageFileDetailText(file),
        archive?.extension ?? "",
        fileSizeText(archive?.sizeBytes ?? null),
    ]
        .filter(Boolean)
        .join(" · ");

    return (
        <li className="flex flex-col">
            <div className="flex flex-wrap items-center gap-x-2">
                <FileLink
                    file={file}
                    archived={archive?.status === "ARCHIVED"}
                />
                {detail && (
                    <span className="text-muted-foreground">{detail}</span>
                )}
                <ArchiveStatusText archive={archive} />
            </div>
            <ArchiveEntryList entries={archive?.entries ?? null} />
        </li>
    );
}

// 실패하면 사유를 괄호로 붙이고 그 자리에서 다시 받게 한다. 길면 한 줄로 자르고 전체는 툴팁으로
function ArchiveStatusText({ archive }: { archive: ArchiveFile | undefined }) {
    const retry = useRetryArchiveFile();
    if (!archive?.status) {
        return null;
    }
    const status = ARCHIVE_STATUS_NAMES[archive.status];
    if (archive.status !== "FAILED") {
        return <span>{status}</span>;
    }

    const failed = archive.failureReason
        ? `${status} (${archive.failureReason})`
        : status;

    return (
        <>
            <span className="max-w-72 truncate text-destructive" title={failed}>
                {failed}
            </span>
            <RetryIconButton
                label="재시도"
                pending={retry.isPending}
                onClick={() => retry.mutate(archive.fileId)}
            />
        </>
    );
}

// 받은 파일은 우리 서버에서, 아니면 출처 링크로 받는다. 브라우저가 열 수 없는 링크(s3 등)는 글자만
function FileLink({ file, archived }: { file: ImageFile; archived: boolean }) {
    if (!archived && !file.href.startsWith("http")) {
        return (
            <span className="break-all text-muted-foreground" title={file.href}>
                {file.assetKey}
            </span>
        );
    }
    const href = archived
        ? apiUrl(`/api/files/${file.fileId}`).href
        : file.href;

    return (
        <a
            href={href}
            target="_blank"
            rel="noopener noreferrer"
            className="break-all underline"
            title={file.href}
        >
            {file.assetKey}
        </a>
    );
}
