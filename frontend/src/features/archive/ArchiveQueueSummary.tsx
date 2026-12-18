"use client";

import { InfoIcon, RotateCcwIcon } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";

import {
    useArchiveSummary,
    useFailedFiles,
    useRetryArchiveFile,
    useRetryFailedFiles,
} from "@/features/archive/queries";
import type { FailedFile } from "@/features/archive/types";
import { DetailDialog, DetailRows } from "@/shared/components/DetailDialog";
import { toastError } from "@/shared/components/ErrorMessage";
import { IconButton } from "@/shared/components/IconButton";
import { Button } from "@/shared/components/ui/button";

// 요청 작업과 자동 아카이빙을 합친 대기열 전체
export function ArchiveQueueSummary() {
    const { data: summary } = useArchiveSummary();
    if (!summary) {
        return null;
    }
    const active = summary.queued + summary.archiving > 0;
    const counts = `대기 ${summary.queued} · 아카이빙 중 ${summary.archiving} · 아카이빙 실패 ${summary.failed}`;

    return (
        <div className="flex flex-col gap-2 text-sm">
            <p>전체: {counts}</p>
            <FailedFileList active={active} failed={summary.failed} />
        </div>
    );
}

function FailedFileList({
    active,
    failed,
}: {
    active: boolean;
    failed: number;
}) {
    const { data: files } = useFailedFiles(active);
    const retryAll = useRetryFailedFiles();
    const [detailFile, setDetailFile] = useState<FailedFile | null>(null);
    const shown = failed === 0 ? [] : (files ?? []);
    const hasFailed = shown.length > 0;

    function requestRetryAll() {
        retryAll.mutate(undefined, {
            onSuccess: (requeued) =>
                toast.success(`${requeued}개를 다시 받습니다.`),
            onError: toastError,
        });
    }

    return (
        <div className="flex flex-col gap-2 rounded-lg border p-2">
            <div className="flex items-center gap-2">
                <span className="font-medium">
                    아카이빙에 실패한 파일 ({shown.length})
                </span>
                {hasFailed && (
                    <Button
                        variant="outline"
                        size="sm"
                        disabled={retryAll.isPending}
                        onClick={requestRetryAll}
                    >
                        <RotateCcwIcon />
                        모두 재시도
                    </Button>
                )}
            </div>
            {hasFailed && (
                <ul className="flex max-h-40 flex-col gap-1 overflow-auto">
                    {shown.map((file) => (
                        <FailedFileRow
                            key={file.fileId}
                            file={file}
                            onDetail={() => setDetailFile(file)}
                        />
                    ))}
                </ul>
            )}
            <FailedFileDetailDialog
                file={detailFile}
                onClose={() => setDetailFile(null)}
            />
        </div>
    );
}

// 영상 이름 · 저장할 파일 이름은 칸을 넘으면 자르고 전체는 툴팁으로. 사유는 상세 팝업에서
function FailedFileRow({
    file,
    onDetail,
}: {
    file: FailedFile;
    onDetail: () => void;
}) {
    const retry = useRetryArchiveFile();
    const name = `${file.imageTitle} · ${file.fileName}`;

    function requestRetry() {
        retry.mutate(file.fileId, { onError: toastError });
    }

    return (
        <li className="flex items-center gap-2">
            <span className="min-w-0 truncate" title={name}>
                {name}
            </span>
            <IconButton
                label={`${name} 상세`}
                variant="ghost"
                size="icon-xs"
                onClick={onDetail}
            >
                <InfoIcon />
            </IconButton>
            <IconButton
                label={`${name} 재시도`}
                variant="ghost"
                size="icon-xs"
                disabled={retry.isPending}
                onClick={requestRetry}
            >
                <RotateCcwIcon />
            </IconButton>
        </li>
    );
}

function FailedFileDetailDialog({
    file,
    onClose,
}: {
    file: FailedFile | null;
    onClose: () => void;
}) {
    const rows: [string, string][] = file
        ? [
              ["영상", file.imageTitle],
              ["저장할 파일", file.fileName],
          ]
        : [];

    return (
        <DetailDialog
            title="아카이빙 실패 상세"
            open={file !== null}
            onClose={onClose}
        >
            <div className="flex flex-col gap-3 text-sm">
                <DetailRows rows={rows} />
                <p className="break-all text-destructive">
                    실패 사유: {file?.failureReason}
                </p>
            </div>
        </DetailDialog>
    );
}
