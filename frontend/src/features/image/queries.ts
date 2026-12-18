import {
    keepPreviousData,
    useInfiniteQuery,
    useMutation,
    useQuery,
    useQueryClient,
} from "@tanstack/react-query";

import {
    type ImageFormValues,
    toWriteRequest,
} from "@/features/image/admin/imageFormValues";
import {
    createImage,
    deleteImage,
    fetchArchiveFiles,
    fetchCollections,
    fetchFilterOptions,
    fetchImageDetail,
    retryArchiveFile,
    searchImages,
    updateImage,
} from "@/features/image/api";
import { isArchiveActive } from "@/features/image/imageText";
import type { ImageSearchParams } from "@/features/image/types";

const FILTER_OPTIONS_STALE_TIME = 5 * 60 * 1000;

export function useFilterOptions() {
    return useQuery({
        queryKey: ["image", "filter-options"],
        queryFn: ({ signal }) => fetchFilterOptions(signal),
        staleTime: FILTER_OPTIONS_STALE_TIME,
    });
}

const COLLECTIONS_STALE_TIME = 5 * 60 * 1000;

export function useCollections() {
    return useQuery({
        queryKey: ["collections"],
        queryFn: ({ signal }) => fetchCollections(signal),
        staleTime: COLLECTIONS_STALE_TIME,
    });
}

const SEARCH_PAGE_SIZE = 100;

export function useImageSearch(
    searchId: number,
    conditions: ImageSearchParams,
) {
    return useInfiniteQuery({
        queryKey: ["image", "search", searchId, conditions],
        queryFn: ({ pageParam, signal }) =>
            searchImages(
                { ...conditions, cursor: pageParam, size: SEARCH_PAGE_SIZE },
                signal,
            ),
        initialPageParam: undefined as string | undefined,
        getNextPageParam: (lastPage) => lastPage.nextCursor,
    });
}

const ADMIN_PAGE_SIZE = 100;

export function useAdminImages(conditions: ImageSearchParams) {
    return useInfiniteQuery({
        queryKey: ["image", "admin", conditions],
        queryFn: ({ pageParam, signal }) =>
            searchImages(
                { ...conditions, cursor: pageParam, size: ADMIN_PAGE_SIZE },
                signal,
            ),
        initialPageParam: undefined as string | undefined,
        getNextPageParam: (lastPage) => lastPage.nextCursor,
        placeholderData: keepPreviousData,
    });
}

export function useImageDetail(imageId: number) {
    return useQuery({
        queryKey: ["image", "detail", imageId],
        queryFn: ({ signal }) => fetchImageDetail(imageId, signal),
    });
}

const ARCHIVE_POLL_MS = 10_000;

// 대기 중·아카이빙 중인 파일이 있는 동안만 다시 받는다
export function useArchiveFiles(imageId: number) {
    return useQuery({
        queryKey: ["image", "archive-files", imageId],
        queryFn: ({ signal }) => fetchArchiveFiles(imageId, signal),
        refetchInterval: (query) =>
            query.state.data?.some((file) => isArchiveActive(file.status))
                ? ARCHIVE_POLL_MS
                : false,
    });
}

// 새 상태(대기 중)를 받을 때까지 요청 중으로 둬서 버튼을 두 번 누르지 않게 한다
export function useRetryArchiveFile() {
    const queryClient = useQueryClient();

    return useMutation({
        mutationFn: retryArchiveFile,
        onSuccess: () =>
            queryClient.invalidateQueries({
                queryKey: ["image", "archive-files"],
            }),
    });
}

// 쓰기 뒤 검색 결과·관리 목록·선택지·상세를 모두 다시 받게 한다
function useInvalidateImages() {
    const queryClient = useQueryClient();

    return () => {
        // 기다리지 않는다: 관리 목록 전체를 다시 받는 동안 팝업을 붙잡아 두지 않게
        void queryClient.invalidateQueries({ queryKey: ["image"] });
    };
}

// 변환도 mutationFn 안에서 해서 JSON 문법 오류와 서버 오류가 같은 error로 모인다
export function useCreateImage() {
    const invalidateImages = useInvalidateImages();

    return useMutation({
        mutationFn: (form: ImageFormValues) =>
            createImage(toWriteRequest(form)),
        onSuccess: invalidateImages,
    });
}

export function useUpdateImage(imageId: number) {
    const invalidateImages = useInvalidateImages();

    return useMutation({
        mutationFn: (form: ImageFormValues) =>
            updateImage(imageId, toWriteRequest(form)),
        onSuccess: invalidateImages,
    });
}

export function useDeleteImage(imageId: number) {
    const invalidateImages = useInvalidateImages();

    return useMutation({
        mutationFn: () => deleteImage(imageId),
        onSuccess: invalidateImages,
    });
}
