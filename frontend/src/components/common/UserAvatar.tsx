import { useState } from "react";
import "../../css/components/user-avatar.css";

interface Props {
    src?: string | null;
    name?: string;
    size?: number;
    className?: string;
}

export default function UserAvatar({ src, name = "Người dùng", size = 40, className = "" }: Props) {
    const [failedSource, setFailedSource] = useState<string | null>(null);
    const source = src?.trim();
    const showImage = source && source !== failedSource;
    const initial = name.trim().charAt(0).toLocaleUpperCase("vi-VN") || "U";

    return <span className={`user-avatar ${className}`} role="img" aria-label={`Ảnh đại diện của ${name}`}
        style={{ width: size, height: size, fontSize: Math.round(size * 0.4) }}>
        {showImage ? <img key={source} src={source} alt="" width={size} height={size}
            referrerPolicy="no-referrer" onError={() => setFailedSource(source)} /> : initial}
    </span>;
}
