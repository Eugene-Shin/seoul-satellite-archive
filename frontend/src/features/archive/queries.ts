import {
    useInfiniteQuery,
    useMutation,
    useQueryClient,
} from "@tanstack/react-query";

import { createArchiveJob, fetchArchiveJobs } from "@/features/archive/api";
import { isJobActive } from "@/features/archive/archiveText";
import type { ImageSearchParams } from "@/features/image/types";

const JOBS_KEY = ["archive", "jobs"];
const ACTIVE_POLL_MS = 5000;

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

// 상세의 파일별 아카이빙 상태도 바뀌므로 함께 다시 받는다
export function useCreateArchiveJob() {
    const queryClient = useQueryClient();

    return useMutation({
        mutationFn: (conditions: ImageSearchParams) =>
            createArchiveJob(conditions),
        onSuccess: () => {
            void queryClient.invalidateQueries({ queryKey: JOBS_KEY });
            void queryClient.invalidateQueries({
                queryKey: ["image", "archive-files"],
            });
        },
    });
}
