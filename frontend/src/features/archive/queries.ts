import {
    useInfiniteQuery,
    useMutation,
    useQuery,
    useQueryClient,
} from "@tanstack/react-query";

import {
    createArchiveJob,
    fetchArchiveJobFiles,
    fetchArchiveJobs,
    fetchArchiveSummary,
    fetchFailedFiles,
    retryArchiveFile,
    retryArchiveJob,
    retryFailedFiles,
} from "@/features/archive/api";
import { isJobActive } from "@/features/archive/archiveText";
import type { ImageSearchParams } from "@/features/image/types";
import { toastError } from "@/shared/components/ErrorMessage";

const JOBS_KEY = ["archive", "jobs"];
const ACTIVE_POLL_MS = 5000;

// 대기 중이거나 받는 중인 파일이 있는 동안만 다시 받는다
export function useArchiveSummary() {
    return useQuery({
        queryKey: ["archive", "summary"],
        queryFn: ({ signal }) => fetchArchiveSummary(signal),
        refetchInterval: (query) => {
            const summary = query.state.data;
            return summary && summary.queued + summary.archiving > 0
                ? ACTIVE_POLL_MS
                : false;
        },
    });
}

// 받는 동안 새로 실패할 수 있으므로 요약과 같이 다시 받는다
export function useFailedFiles(active: boolean) {
    return useQuery({
        queryKey: ["archive", "failed"],
        queryFn: ({ signal }) => fetchFailedFiles(signal),
        refetchInterval: active ? ACTIVE_POLL_MS : false,
    });
}

// 작업 상세 팝업이 열린 동안만 받는다. 받는 중인 작업이면 진행에 맞춰 다시 받는다
export function useArchiveJobFiles(jobId: number | null, active: boolean) {
    return useQuery({
        queryKey: ["archive", "job-files", jobId],
        queryFn: ({ signal }) => fetchArchiveJobFiles(jobId ?? 0, signal),
        enabled: jobId !== null,
        refetchInterval: active ? ACTIVE_POLL_MS : false,
    });
}

// 대기열을 바꾼 뒤(요청, 재시도) 작업 표·요약·실패 목록과 영상 상세의 파일별 상태를 다시 받는다.
// 새 상태를 받을 때까지 요청 중으로 둬서 버튼을 두 번 누르지 않게 한다
function useRefreshArchiveState() {
    const queryClient = useQueryClient();

    return () =>
        Promise.all([
            queryClient.invalidateQueries({ queryKey: ["archive"] }),
            queryClient.invalidateQueries({
                queryKey: ["image", "archive-files"],
            }),
        ]);
}

// 재시도가 거절되면(이미 다른 요청이 되돌림 등) 쓰는 곳마다 처리하지 않고 여기서 알린다
export function useRetryArchiveFile() {
    const refresh = useRefreshArchiveState();

    return useMutation({
        mutationFn: retryArchiveFile,
        onSuccess: refresh,
        onError: toastError,
    });
}

export function useRetryArchiveJob() {
    const refresh = useRefreshArchiveState();

    return useMutation({
        mutationFn: retryArchiveJob,
        onSuccess: refresh,
        onError: toastError,
    });
}

export function useRetryFailedFiles() {
    const refresh = useRefreshArchiveState();

    return useMutation({
        mutationFn: retryFailedFiles,
        onSuccess: refresh,
        onError: toastError,
    });
}

// 받는 중인 작업이 있는 동안만 다시 받는다
export function useArchiveJobs() {
    return useInfiniteQuery({
        queryKey: JOBS_KEY,
        queryFn: ({ pageParam, signal }) => fetchArchiveJobs(pageParam, signal),
        initialPageParam: undefined as string | undefined,
        getNextPageParam: (lastPage) => lastPage.nextCursor,
        refetchInterval: (query) =>
            query.state.data?.pages.some((page) =>
                page.content.some(isJobActive),
            )
                ? ACTIVE_POLL_MS
                : false,
    });
}

// 아카이빙 요청 확인 창은 서버가 받으면 바로 닫는다. 진행 현황·파일 상태는 뒤에서 다시 받는다
export function useCreateArchiveJob() {
    const refresh = useRefreshArchiveState();

    return useMutation({
        mutationFn: (conditions: ImageSearchParams) =>
            createArchiveJob(conditions),
        onSuccess: () => {
            void refresh();
        },
    });
}
