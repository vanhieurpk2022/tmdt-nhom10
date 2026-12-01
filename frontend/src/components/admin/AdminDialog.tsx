import type { ReactNode } from "react";
import { Modal } from "react-bootstrap";
import "../../css/pages/admin/dialogs.css";

interface Props {
    children: ReactNode;
    onClose: () => void;
    titleId: string;
    show?: boolean;
    busy?: boolean;
    compact?: boolean;
    className?: string;
    backdrop?: true | "static";
}

export default function AdminDialog({ children, onClose, titleId, show = true, busy = false,
    compact = false, className = "", backdrop = true }: Props) {
    return <Modal show={show} onHide={() => { if (!busy) onClose(); }} centered scrollable
        className={`admin-dialog ${compact ? "admin-dialog-compact" : "admin-dialog-wide"} ${className}`}
        contentClassName="admin-dialog-content" aria-labelledby={titleId}
        backdrop={busy ? "static" : backdrop} keyboard={!busy}>
        {children}
    </Modal>;
}
