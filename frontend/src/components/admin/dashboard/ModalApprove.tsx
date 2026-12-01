import { DataTableApprove } from "./DataTableApprove";
import { ShieldCheck } from "react-bootstrap-icons";
import { Modal } from "react-bootstrap";
import AdminDialog from "../AdminDialog";
import type { FactoryRegisterResponse } from "../../../dto/factory/FactoryRegister";



interface ModalApproveProps {
    show: boolean;
    onClose: () => void;
    list: FactoryRegisterResponse[];
    onChanged?: () => void;
}

export function ModalApprove({ show, onClose, list, onChanged }: ModalApproveProps) {
    return (

        <AdminDialog show={show} onClose={onClose} titleId="admin-approve-title" className="admin-approve-dialog">
            <Modal.Header closeButton closeLabel="Đóng">
                <div className="d-flex flex-row align-items-center gap-3">
                    <div
                        className="admin-dialog-icon d-flex align-items-center justify-content-center"
                        style={{ width: 44, height: 44 }}
                    >
                        <ShieldCheck size={22} color="#e11d48" />
                    </div>
                    <Modal.Title as="h5" id="admin-approve-title" className="m-0">
                        Phê duyệt xưởng
                    </Modal.Title>
                    <span
                        className="d-inline-flex align-items-center gap-2 rounded-pill border fw-semibold px-2 py-1"
                        style={{ fontSize: 12, color: "#be123c", background: "#fff1f2", borderColor: "#fecdd3" }}
                    >
                        <span className="rounded-circle" style={{ width: 6, height: 6, background: "#e11d48" }} />
                        {`${list.length}`} yêu cầu chờ duyệt
                    </span>
                </div>
            </Modal.Header>

            <Modal.Body>
                <DataTableApprove list={list} onChanged={onChanged} />
            </Modal.Body>
            <Modal.Footer>
                <span className="small text-secondary me-auto">{list.length} hồ sơ chờ duyệt</span>
                <button type="button" className="btn btn-outline-secondary" onClick={onClose}>Đóng</button>
            </Modal.Footer>
        </AdminDialog>
    );
}
