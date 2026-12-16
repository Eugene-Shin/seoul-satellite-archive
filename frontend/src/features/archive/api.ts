import {
    archiveJobPageSchema,
    archiveJobSchema,
} from "@/features/archive/schemas";
import type { ImageSearchParams } from "@/features/image/types";
import { apiGet, apiPost } from "@/shared/api/client";

const JOBS = "/api/archive-jobs";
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
