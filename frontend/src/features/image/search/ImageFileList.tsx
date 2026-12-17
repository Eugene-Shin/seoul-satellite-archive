"use client";

import {
    ARCHIVE_STATUS_NAMES,
    fileSizeText,
    IMAGE_FILE_ROLE_NAMES,
    imageFileDetailText,
} from "@/features/image/imageText";
import { useArchiveFiles, useImageDetail } from "@/features/image/queries";
import { imageFileRoleSchema } from "@/features/image/schemas";
import type { ArchiveFile, ImageFile } from "@/features/image/types";
import { apiUrl } from "@/shared/api/client";
import { ErrorMessage } from "@/shared/components/ErrorMessage";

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
    const status = archive?.status ? ARCHIVE_STATUS_NAMES[archive.status] : "";

    return (
        <li className="flex flex-wrap gap-x-2">
            <FileLink file={file} archived={archive?.status === "ARCHIVED"} />
            {detail && <span className="text-muted-foreground">{detail}</span>}
            {status && <span>{status}</span>}
        </li>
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
