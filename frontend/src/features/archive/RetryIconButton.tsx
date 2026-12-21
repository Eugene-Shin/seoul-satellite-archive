"use client";

import { RotateCcwIcon } from "lucide-react";

import { IconButton } from "@/shared/components/IconButton";

type RetryIconButtonProps = {
    // 화면 읽기 프로그램이 읽는 이름. 툴팁은 "재시도"로 같다
    label: string;
    // 요청이 끝날 때까지 다시 누르지 못하게 한다
    pending: boolean;
    onClick: () => void;
};

export function RetryIconButton({
    label,
    pending,
    onClick,
}: RetryIconButtonProps) {
    return (
        <IconButton
            label={label}
            title="재시도"
            variant="ghost"
            size="icon-xs"
            disabled={pending}
            onClick={onClick}
        >
            <RotateCcwIcon />
        </IconButton>
    );
}
