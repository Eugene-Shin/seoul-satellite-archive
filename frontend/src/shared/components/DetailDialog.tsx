"use client";

import type { ReactNode } from "react";

import {
    Dialog,
    DialogContent,
    DialogHeader,
    DialogTitle,
} from "@/shared/components/ui/dialog";

type DetailDialogProps = {
    title: string;
    open: boolean;
    onClose: () => void;
    children: ReactNode;
};

// 표의 i 버튼으로 여는 상세 팝업
export function DetailDialog({
    title,
    open,
    onClose,
    children,
}: DetailDialogProps) {
    return (
        // 여는 버튼이 없어서 onOpenChange는 닫을 때만 온다
        <Dialog open={open} onOpenChange={onClose}>
            <DialogContent className="flex max-h-[80vh] flex-col sm:max-w-2xl">
                <DialogHeader>
                    <DialogTitle>{title}</DialogTitle>
                </DialogHeader>
                {children}
            </DialogContent>
        </Dialog>
    );
}

// 이름 / 값 목록
export function DetailRows({ rows }: { rows: [string, string][] }) {
    return (
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1">
            {rows.map(([label, value]) => (
                <div key={label} className="contents">
                    <dt className="text-muted-foreground">{label}</dt>
                    <dd className="break-all">{value}</dd>
                </div>
            ))}
        </dl>
    );
}
