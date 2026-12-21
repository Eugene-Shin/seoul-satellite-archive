import { z } from "zod";

import {
    archiveJobPageSchema,
    archiveJobSchema,
    archiveSummarySchema,
    queueFileSchema,
} from "@/features/archive/schemas";
import type { ImageSearchParams } from "@/features/image/types";
import { apiGet, apiPost, apiSend } from "@/shared/api/client";

const JOBS = "/api/archive-jobs";
const FILES = "/api/archive-files";
const JOB_PAGE_SIZE = 50;

// 검색과 같은 조건을 보낸다. 페이지·정렬 값은 서버가 쓰지 않는다
export function createArchiveJob(conditions: ImageSearchParams) {
    return apiPost(JOBS, archiveJobSchema, conditions);
}

// 최근 작업이 위로. 다음 페이지는 응답의 nextCursor로 받는다
export function fetchArchiveJobs(cursor?: string, signal?: AbortSignal) {
    return apiGet(
        JOBS,
        archiveJobPageSchema,
        { cursor, size: JOB_PAGE_SIZE },
        signal,
    );
}

export function retryArchiveFile(fileId: number) {
    return apiSend("POST", `/api/files/${fileId}/retry`);
}

// 작업에 묶인 파일 중 실패한 파일만 다시 받고, 바뀐 진행률을 받는다
export function retryArchiveJob(jobId: number) {
    return apiPost(`${JOBS}/${jobId}/retry`, archiveJobSchema);
}

export function fetchArchiveSummary(signal?: AbortSignal) {
    return apiGet(`${FILES}/summary`, archiveSummarySchema, {}, signal);
}

export function fetchFailedFiles(signal?: AbortSignal) {
    return apiGet(`${FILES}/failed`, z.array(queueFileSchema), {}, signal);
}

// 같은 영상의 파일끼리 모여서 온다
export function fetchArchiveJobFiles(jobId: number, signal?: AbortSignal) {
    return apiGet(
        `${JOBS}/${jobId}/files`,
        z.array(queueFileSchema),
        {},
        signal,
    );
}

// 되돌린 파일 수를 받는다
export function retryFailedFiles() {
    return apiPost(`${FILES}/retry-failed`, z.number());
}
