"use client";

import { InfoIcon } from "lucide-react";

import { useRetryArchiveFile } from "@/features/archive/queries";
import { RetryIconButton } from "@/features/archive/RetryIconButton";
import type { QueueFile } from "@/features/archive/types";
import { ARCHIVE_STATUS_NAMES } from "@/features/image/imageText";
import { IconButton } from "@/shared/components/IconButton";

type QueueFileRowProps = {
    file: QueueFile;
    // 주면 i 버튼으로 상세 팝업을 연다
    onDetail?: () => void;
    // 실패 사유를 행 아래에 바로 보여준다
    showReason?: boolean;
};

// 영상 이름 · 저장할 파일 이름은 칸을 넘으면 자르고 전체는 툴팁으로. 실패한 파일은 그 자리에서 다시 받는다
export function QueueFileRow({
    file,
    onDetail,
    showReason = false,
}: QueueFileRowProps) {
    const retry = useRetryArchiveFile();
    const name = `${file.imageTitle} · ${file.fileName}`;
    const failed = file.status === "FAILED";
    const inProgress = file.status === "QUEUED" || file.status === "ARCHIVING";
    const statusText = inProgress ? ARCHIVE_STATUS_NAMES[file.status] : null;
    const reason = showReason && failed ? file.failureReason : null;

    return (
        <li className="flex flex-col">
            <div className="flex items-center gap-2">
                <span className="min-w-0 truncate" title={name}>
                    {name}
                </span>
                {statusText && (
                    <span className="shrink-0 text-muted-foreground">
                        {statusText}
                    </span>
                )}
                {onDetail && (
                    <IconButton
                        label={`${name} 상세`}
                        variant="ghost"
                        size="icon-xs"
                        onClick={onDetail}
                    >
                        <InfoIcon />
                    </IconButton>
                )}
                {failed && (
                    <RetryIconButton
                        label={`${name} 재시도`}
                        pending={retry.isPending}
                        onClick={() => retry.mutate(file.fileId)}
                    />
                )}
            </div>
            {reason && <p className="break-all text-destructive">{reason}</p>}
        </li>
    );
}
