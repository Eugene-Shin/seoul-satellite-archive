import type { z } from "zod";

import { apiResponseSchema } from "@/shared/api/schemas";

type QueryValue = string | number | boolean | null | undefined;

export type QueryParams = Record<string, QueryValue | QueryValue[]>;

export class ApiError extends Error {
    readonly status: number | null;
    readonly code: string | null;
    readonly details: string[];

    constructor(
        message: string,
        {
            status = null,
            code = null,
            details = [],
        }: {
            status?: number | null;
            code?: string | null;
            details?: string[];
        } = {},
    ) {
        super(message);
        this.name = "ApiError";
        this.status = status;
        this.code = code;
        this.details = details;
    }
}

function toSearchParams(params: QueryParams): URLSearchParams {
    const searchParams = new URLSearchParams();

    for (const [key, value] of Object.entries(params)) {
        const values = Array.isArray(value) ? value : [value];
        for (const item of values) {
            if (item !== null && item !== undefined && item !== "") {
                searchParams.append(key, String(item));
            }
        }
    }

    return searchParams;
}

// 우리 API 경로를 주소로 바꾼다. 이미 전체 주소(출처 링크)면 그대로 둔다
export function apiUrl(path: string): URL {
    const baseUrl = process.env.NEXT_PUBLIC_API_URL;

    if (!baseUrl) {
        throw new Error("NEXT_PUBLIC_API_URL이 설정되지 않았습니다.");
    }

    return new URL(path, baseUrl);
}

async function request(
    path: string,
    init: RequestInit,
    params: QueryParams = {},
): Promise<unknown> {
    const url = apiUrl(path);
    url.search = toSearchParams(params).toString();

    let response: Response;
    try {
        response = await fetch(url, init);
    } catch (error) {
        if (init.signal?.aborted) {
            throw error;
        }
        throw new ApiError(
            "서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.",
        );
    }

    const envelope = apiResponseSchema.safeParse(await readJson(response));

    if (!envelope.success) {
        throw new ApiError(
            `서버 응답을 처리할 수 없습니다. (${response.status})`,
            { status: response.status },
        );
    }

    const body = envelope.data;

    if (!body.success) {
        throw new ApiError(body.message, {
            status: response.status,
            code: body.code,
            details: body.errorDetail ?? [],
        });
    }

    return body.data;
}

export async function apiGet<S extends z.ZodType>(
    path: string,
    schema: S,
    params: QueryParams = {},
    signal?: AbortSignal,
): Promise<z.infer<S>> {
    return parse(schema, await request(path, { signal }, params));
}

// 응답 data를 쓰는 POST. 본문 없이 보내고, 조건은 쿼리 파라미터로 보낸다
export async function apiPost<S extends z.ZodType>(
    path: string,
    schema: S,
    params: QueryParams = {},
): Promise<z.infer<S>> {
    return parse(schema, await request(path, { method: "POST" }, params));
}

function parse<S extends z.ZodType>(schema: S, body: unknown): z.infer<S> {
    const data = schema.safeParse(body);

    if (!data.success) {
        throw new ApiError("서버 응답 형식이 올바르지 않습니다.", {
            details: data.error.issues.map(
                (issue) => `${issue.path.join(".")}: ${issue.message}`,
            ),
        });
    }

    return data.data;
}

// 쓰기 요청은 응답 data가 없어서 성공/실패(ApiError)만 알린다
export async function apiSend(
    method: "POST" | "PUT" | "DELETE",
    path: string,
    body?: unknown,
): Promise<void> {
    await request(path, {
        method,
        headers:
            body === undefined
                ? undefined
                : { "Content-Type": "application/json" },
        body: body === undefined ? undefined : JSON.stringify(body),
    });
}

async function readJson(response: Response): Promise<unknown> {
    try {
        return await response.json();
    } catch {
        return undefined;
    }
}
