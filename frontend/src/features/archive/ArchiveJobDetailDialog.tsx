"use client";

import { RotateCcwIcon } from "lucide-react";
import type { ReactNode } from "react";
import { toast } from "sonner";

import {
    groupJobFiles,
    isJobActive,
    jobDescription,
    jobTotal,
} from "@/features/archive/archiveText";
import {
    useArchiveJobFiles,
    useRetryArchiveJob,
} from "@/features/archive/queries";
import { QueueFileRow } from "@/features/archive/QueueFileRow";
import type { ArchiveJob } from "@/features/archive/types";
import { DetailDialog, DetailRows } from "@/shared/components/DetailDialog";
import { ErrorMessage } from "@/shared/components/ErrorMessage";
import { Button } from "@/shared/components/ui/button";
import { formatKstDateTime } from "@/shared/utils/date";

export function ArchiveJobDetailDialog({
    job,
    onClose,
}: {
    job: ArchiveJob | null;
    onClose: () => void;
}) {
    const rows: [string, string][] = job
        ? [
              ["등록 시각", formatKstDateTime(job.createdAt)],
              ["작업 정보", jobDescription(job)],
              ["진행", `${job.archived} / ${jobTotal(job)}`],
          ]
        : [];

    return (
        <DetailDialog
            title="아카이빙 작업 상세"
            open={job !== null}
            onClose={onClose}
        >
            <div className="flex min-h-0 flex-col gap-3 overflow-auto text-sm">
                <DetailRows rows={rows} />
                {job && <JobFiles job={job} />}
            </div>
        </DetailDialog>
    );
}

function JobFiles({ job }: { job: ArchiveJob }) {
    const { data, error, refetch } = useArchiveJobFiles(
        job.jobId,
        isJobActive(job),
    );

    if (error) {
        return <ErrorMessage error={error} onRetry={() => refetch()} />;
    }
    if (!data) {
        return (
            <p className="text-muted-foreground">
                파일 목록을 불러오는 중입니다...
            </p>
        );
    }
    const { images, failed, inProgress, archived } = groupJobFiles(data);

    return (
        <>
            <Section title="영상" count={images.length}>
                {images.map((image) => (
                    <li
                        key={image.imageId}
                        className="truncate"
                        title={image.title}
                    >
                        {image.title}
                    </li>
                ))}
            </Section>
            <Section
                title="아카이빙 실패"
                count={failed.length}
                action={
                    <RetryJobButton jobId={job.jobId} count={failed.length} />
                }
            >
                {failed.map((file) => (
                    <QueueFileRow key={file.fileId} file={file} showReason />
                ))}
            </Section>
            <Section title="대기·아카이빙 중" count={inProgress.length}>
                {inProgress.map((file) => (
                    <QueueFileRow key={file.fileId} file={file} />
                ))}
            </Section>
            <Section title="받음" count={archived.length}>
                {archived.map((file) => (
                    <QueueFileRow key={file.fileId} file={file} />
                ))}
            </Section>
        </>
    );
}

// 이 작업의 실패한 파일만 다시 받는다. 실패한 파일이 없으면 숨긴다
function RetryJobButton({ jobId, count }: { jobId: number; count: number }) {
    const retry = useRetryArchiveJob();
    if (count === 0) {
        return null;
    }

    function requestRetry() {
        retry.mutate(jobId, {
            onSuccess: () => toast.success(`${count}개를 다시 받습니다.`),
        });
    }

    return (
        <Button
            variant="outline"
            size="sm"
            disabled={retry.isPending}
            onClick={requestRetry}
        >
            <RotateCcwIcon />
            모두 재시도
        </Button>
    );
}

// 칸마다 따로 스크롤한다. 파일이 많아도 다른 칸이 밀려나지 않게
function Section({
    title,
    count,
    action,
    children,
}: {
    title: string;
    count: number;
    action?: ReactNode;
    children: ReactNode;
}) {
    return (
        <section className="flex flex-col gap-1 rounded-lg border p-2">
            <div className="flex items-center gap-2">
                <h4 className="font-medium">
                    {title} ({count})
                </h4>
                {action}
            </div>
            <ul className="flex max-h-40 flex-col gap-1 overflow-auto">
                {children}
            </ul>
        </section>
    );
}
