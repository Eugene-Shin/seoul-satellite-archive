"use client";

import { useVirtualizer } from "@tanstack/react-virtual";
import { ArchiveIcon } from "lucide-react";
import { useEffect, useEffectEvent, useRef, useState } from "react";

import { ArchiveRequestDialog } from "@/features/archive/ArchiveRequestDialog";
import { useImageSearch } from "@/features/image/queries";
import { ImageCard } from "@/features/image/search/ImageCard";
import type { ImageResponse, ImageSearchParams } from "@/features/image/types";
import { ErrorMessage } from "@/shared/components/ErrorMessage";
import { Button } from "@/shared/components/ui/button";

type ImageResultsProps = {
    searchId: number;
    conditions: ImageSearchParams;
    selectedImageId: number | null;
    hoveredImageIds: number[];
    scrollTargetImageId: number | null;
    onSelect: (image: ImageResponse) => void;
    onHover: (imageIds: number[]) => void;
};

const CARD_HEIGHT_ESTIMATE = 250;
const CARD_GAP = 12;
const SEARCH_BUTTON_SPACE = 64;

export function ImageResults({
    searchId,
    conditions,
    selectedImageId,
    hoveredImageIds,
    scrollTargetImageId,
    onSelect,
    onHover,
}: ImageResultsProps) {
    const {
        data,
        error,
        fetchNextPage,
        hasNextPage,
        isPending,
        isFetching,
        isFetchNextPageError,
        refetch,
    } = useImageSearch(searchId, conditions);
    const scrollRef = useRef<HTMLDivElement | null>(null);
    const [archiving, setArchiving] = useState(false);

    const images = data ? data.pages.flatMap((page) => page.content) : [];

    const virtualizer = useVirtualizer({
        count: images.length,
        getScrollElement: () => scrollRef.current,
        estimateSize: () => CARD_HEIGHT_ESTIMATE,
        gap: CARD_GAP,
        // 선택한 카드로 스크롤할 때 패널 하단의 검색 버튼에 가리지 않게 한다 (pb-16과 같은 64px)
        scrollPaddingEnd: SEARCH_BUTTON_SPACE,
    });

    const scrollToImage = useEffectEvent((imageId: number | null) => {
        const index = images.findIndex((image) => image.imageId === imageId);
        if (index !== -1) {
            const reduceMotion = window.matchMedia(
                "(prefers-reduced-motion: reduce)",
            ).matches;
            virtualizer.scrollToIndex(index, {
                behavior: reduceMotion ? "auto" : "smooth",
            });
        }
    });

    useEffect(() => {
        scrollToImage(selectedImageId);
    }, [selectedImageId]);

    useEffect(() => {
        scrollToImage(scrollTargetImageId);
    }, [scrollTargetImageId]);

    useEffect(() => {
        if (hasNextPage && !isFetching && !error) {
            fetchNextPage();
        }
    }, [hasNextPage, isFetching, error, fetchNextPage]);

    function statusMessage(): string | null {
        if (error) {
            return null;
        }

        if (isPending) {
            return "검색 중입니다...";
        }

        if (images.length === 0) {
            return "검색 결과가 없습니다.";
        }

        return hasNextPage
            ? `${images.length}건 불러오는 중...`
            : `총 ${images.length}건`;
    }

    function retry() {
        if (isFetchNextPageError) {
            fetchNextPage();
        } else {
            refetch();
        }
    }

    const status = statusMessage();
    // 다 불러와서 건수가 정해진 뒤에만 요청한다
    const canArchive =
        !error && !isPending && !hasNextPage && images.length > 0;

    return (
        <div className="flex min-h-0 flex-1 flex-col">
            <div className="flex shrink-0 flex-col gap-3 p-4">
                <ErrorMessage error={error} onRetry={retry} />
                <div
                    hidden={status === null}
                    className="flex items-center justify-between gap-2"
                >
                    <p className="text-sm text-muted-foreground">{status}</p>
                    <Button
                        variant="outline"
                        size="sm"
                        disabled={!canArchive}
                        onClick={() => setArchiving(true)}
                    >
                        <ArchiveIcon />
                        아카이빙
                    </Button>
                </div>
            </div>
            <ArchiveRequestDialog
                open={archiving}
                conditions={conditions}
                imageCount={images.length}
                onClose={() => setArchiving(false)}
            />
            <div
                ref={scrollRef}
                className="min-h-0 flex-1 overflow-y-auto px-4 pb-16"
            >
                <ul
                    className="relative"
                    style={{ height: virtualizer.getTotalSize() }}
                >
                    {virtualizer.getVirtualItems().map((item) => {
                        const image = images[item.index];
                        return (
                            <li
                                key={image.imageId}
                                ref={virtualizer.measureElement}
                                data-index={item.index}
                                className="absolute top-0 left-0 w-full"
                                style={{
                                    transform: `translateY(${item.start}px)`,
                                }}
                            >
                                <ImageCard
                                    image={image}
                                    selected={image.imageId === selectedImageId}
                                    hovered={hoveredImageIds.includes(
                                        image.imageId,
                                    )}
                                    onSelect={() => onSelect(image)}
                                    onHoverStart={() =>
                                        onHover([image.imageId])
                                    }
                                    onHoverEnd={() => onHover([])}
                                />
                            </li>
                        );
                    })}
                </ul>
            </div>
        </div>
    );
}
