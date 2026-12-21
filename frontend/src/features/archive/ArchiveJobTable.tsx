"use client";

import { InfoIcon } from "lucide-react";
import { useEffect, useState } from "react";

import { ArchiveJobDetailDialog } from "@/features/archive/ArchiveJobDetailDialog";
import { ArchiveQueueSummary } from "@/features/archive/ArchiveQueueSummary";
import {
    isJobActive,
    jobDescription,
    jobTotal,
} from "@/features/archive/archiveText";
import { useArchiveJobs, useRetryArchiveJob } from "@/features/archive/queries";
import { RetryIconButton } from "@/features/archive/RetryIconButton";
import type { ArchiveJob } from "@/features/archive/types";
import { ErrorMessage } from "@/shared/components/ErrorMessage";
import { IconButton } from "@/shared/components/IconButton";
import { CELL, HEADER_CELL } from "@/shared/components/tableCells";
import { formatKstDateTime } from "@/shared/utils/date";

export function ArchiveJobTable() {
    const { data, error, fetchNextPage, hasNextPage, isFetching, refetch } =
        useArchiveJobs();

    const [detailJobId, setDetailJobId] = useState<number | null>(null);

    const jobs = data ? data.pages.flatMap((page) => page.content) : [];
    const detailJob = jobs.find((job) => job.jobId === detailJobId) ?? null;

    useEffect(() => {
        if (hasNextPage && !isFetching && !error) {
            fetchNextPage();
        }
    }, [hasNextPage, isFetching, error, fetchNextPage]);

    return (
        <div className="flex min-h-0 flex-1 flex-col gap-3">
            <ArchiveQueueSummary />
            <p className="text-sm text-muted-foreground">
                검색 결과에서 [아카이빙]으로 요청하신 작업과, 파일 아카이빙이
                켜진 수집 대상이 수집할 때마다 생기는 자동 아카이빙 작업입니다.
            </p>
            <ErrorMessage error={error} onRetry={() => refetch()} />
            <div className="min-h-0 flex-1 overflow-auto rounded-lg border">
                <table className="w-full text-sm">
                    <thead className="sticky top-0 z-10 bg-muted">
                        <tr>
                            <th className={HEADER_CELL}>등록 시각</th>
                            <th className={HEADER_CELL}>작업 정보</th>
                            <th className={HEADER_CELL}>영상 수</th>
                            <th className={HEADER_CELL}>진행 현황</th>
                            <th className={HEADER_CELL}>실패</th>
                            <th className={HEADER_CELL}>상태</th>
                        </tr>
                    </thead>
                    <tbody>
                        {jobs.map((job) => (
                            <ArchiveJobRow
                                key={job.jobId}
                                job={job}
                                onDetail={() => setDetailJobId(job.jobId)}
                            />
                        ))}
                    </tbody>
                </table>
                <EmptyNotice jobs={data ? jobs : undefined} />
            </div>
            <ArchiveJobDetailDialog
                job={detailJob}
                onClose={() => setDetailJobId(null)}
            />
        </div>
    );
}

function EmptyNotice({ jobs }: { jobs: ArchiveJob[] | undefined }) {
    if (!jobs || jobs.length > 0) {
        return null;
    }
    return (
        <p className="p-4 text-center text-sm text-muted-foreground">
            아카이빙 작업이 없습니다.
        </p>
    );
}

function ArchiveJobRow({
    job,
    onDetail,
}: {
    job: ArchiveJob;
    onDetail: () => void;
}) {
    const conditions = jobDescription(job);
    const total = jobTotal(job);
    const percent = total === 0 ? 0 : Math.round((job.archived / total) * 100);
    const failedClass = job.failed > 0 ? "text-destructive" : "";
    const status = isJobActive(job) ? "진행 중" : "완료";

    return (
        <tr className="border-b">
            <td className={CELL}>{formatKstDateTime(job.createdAt)}</td>
            <td className={CELL}>
                <div className="flex items-center gap-1">
                    <span className="max-w-80 truncate" title={conditions}>
                        {conditions}
                    </span>
                    <IconButton
                        label="아카이빙 작업 상세"
                        variant="ghost"
                        size="icon-xs"
                        onClick={onDetail}
                    >
                        <InfoIcon />
                    </IconButton>
                </div>
            </td>
            <td className={CELL}>{job.images}</td>
            <td className={CELL}>
                <div className="flex items-center gap-2">
                    <div className="h-1.5 w-24 overflow-hidden rounded-full bg-muted">
                        <div
                            className="h-full bg-primary"
                            style={{ width: `${percent}%` }}
                        />
                    </div>
                    <span>
                        {job.archived} / {total}
                    </span>
                </div>
            </td>
            <td className={`${CELL} ${failedClass}`}>
                <FailedCount job={job} />
            </td>
            <td className={CELL}>{status}</td>
        </tr>
    );
}

// 실패한 파일이 있으면 이 작업의 실패한 파일만 다시 받을 수 있다
function FailedCount({ job }: { job: ArchiveJob }) {
    const retry = useRetryArchiveJob();
    if (job.failed === 0) {
        return 0;
    }

    return (
        <span className="flex items-center gap-1">
            {job.failed}
            <RetryIconButton
                label="재시도"
                pending={retry.isPending}
                onClick={() => retry.mutate(job.jobId)}
            />
        </span>
    );
}
