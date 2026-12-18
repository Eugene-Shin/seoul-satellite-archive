import { z } from "zod";

import {
    archiveFileSchema,
    collectionSchema,
    imageDetailSchema,
    imageFilterOptionsSchema,
    imageSearchResultSchema,
} from "@/features/image/schemas";
import type {
    ImageSearchParams,
    ImageWriteRequest,
} from "@/features/image/types";
import { apiGet, apiSend } from "@/shared/api/client";

export function fetchFilterOptions(signal?: AbortSignal) {
    return apiGet(
        "/api/images/filter-options",
        imageFilterOptionsSchema,
        {},
        signal,
    );
}

export function fetchCollections(signal?: AbortSignal) {
    return apiGet("/api/collections", z.array(collectionSchema), {}, signal);
}

export function searchImages(params: ImageSearchParams, signal?: AbortSignal) {
    return apiGet("/api/images", imageSearchResultSchema, params, signal);
}

export function fetchImageDetail(imageId: number, signal?: AbortSignal) {
    return apiGet(`/api/images/${imageId}`, imageDetailSchema, {}, signal);
}

export function fetchArchiveFiles(imageId: number, signal?: AbortSignal) {
    return apiGet(
        `/api/images/${imageId}/archive-files`,
        z.array(archiveFileSchema),
        {},
        signal,
    );
}

export function retryArchiveFile(fileId: number) {
    return apiSend("POST", `/api/files/${fileId}/retry`);
}

export function createImage(request: ImageWriteRequest) {
    return apiSend("POST", "/api/images", request);
}

export function updateImage(imageId: number, request: ImageWriteRequest) {
    return apiSend("PUT", `/api/images/${imageId}`, request);
}

export function deleteImage(imageId: number) {
    return apiSend("DELETE", `/api/images/${imageId}`);
}
