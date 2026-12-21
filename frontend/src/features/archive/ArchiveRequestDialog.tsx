"use client";

import { toast } from "sonner";

import { conditionItems } from "@/features/archive/archiveText";
import { useCreateArchiveJob } from "@/features/archive/queries";
import type { ImageSearchParams } from "@/features/image/types";
import { ErrorMessage } from "@/shared/components/ErrorMessage";
import {
    AlertDialog,
    AlertDialogAction,
    AlertDialogCancel,
    AlertDialogContent,
    AlertDialogDescription,
    AlertDialogFooter,
    AlertDialogHeader,
    AlertDialogTitle,
} from "@/shared/components/ui/alert-dialog";

type ArchiveRequestDialogProps = {
    open: boolean;
    conditions: ImageSearchParams;
    imageCount: number;
    onClose: () => void;
};

export function ArchiveRequestDialog({
    open,
    conditions,
    imageCount,
    onClose,
}: ArchiveRequestDialogProps) {
    // 닫을 때 지난 요청의 오류가 남지 않게, 열려 있을 때만 내용을 그린다
    const confirm = open ? (
        <ArchiveRequestConfirm
            conditions={conditions}
            imageCount={imageCount}
            onRequested={onClose}
        />
    ) : null;

    return (
        // 여는 버튼이 바깥에 있어서 onOpenChange는 닫을 때만 온다
        <AlertDialog open={open} onOpenChange={onClose}>
            <AlertDialogContent>{confirm}</AlertDialogContent>
        </AlertDialog>
    );
}

type ArchiveRequestConfirmProps = {
    conditions: ImageSearchParams;
    imageCount: number;
    onRequested: () => void;
};

function ArchiveRequestConfirm({
    conditions,
    imageCount,
    onRequested,
}: ArchiveRequestConfirmProps) {
    const create = useCreateArchiveJob();
    const items = conditionItems(conditions);

    function request() {
        create.mutate(conditions, {
            onSuccess: () => {
                onRequested();
                toast.success("아카이빙 작업을 등록했습니다.", {
                    description:
                        "진행 현황은 [수집·아카이빙 관리]에서 확인할 수 있습니다.",
                });
            },
        });
    }

    return (
        <>
            <AlertDialogHeader className="gap-3 break-keep">
                <AlertDialogTitle>검색 결과 아카이빙</AlertDialogTitle>
                <AlertDialogDescription>
                    검색 결과 영상 {imageCount}개의 파일을 모두 서버에
                    저장합니다. 이미 받은 파일은 다시 받지 않습니다.
                </AlertDialogDescription>
                <ConditionList items={items} />
            </AlertDialogHeader>
            <ErrorMessage error={create.error} />
            <AlertDialogFooter className="py-2.5">
                <AlertDialogCancel>취소</AlertDialogCancel>
                <AlertDialogAction
                    disabled={create.isPending}
                    onClick={request}
                >
                    {create.isPending ? "요청 중..." : "요청"}
                </AlertDialogAction>
            </AlertDialogFooter>
        </>
    );
}

function ConditionList({
    items,
}: {
    items: ReturnType<typeof conditionItems>;
}) {
    if (items.length === 0) {
        return (
            <p className="text-sm text-muted-foreground">
                검색 조건 없음 (전체 영상)
            </p>
        );
    }
    return (
        <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 rounded-lg bg-muted p-3 text-left text-sm">
            {items.map((item) => (
                <div key={item.label} className="contents">
                    <dt className="text-muted-foreground">{item.label}</dt>
                    <dd className="break-all">{item.value}</dd>
                </div>
            ))}
        </dl>
    );
}
