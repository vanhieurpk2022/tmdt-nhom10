import { useEffect, useRef, useState, type ChangeEvent } from "react";
import { Modal } from "react-bootstrap";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faArrowUpFromBracket, faSpinner } from "@fortawesome/free-solid-svg-icons";
import UserAvatar from "../common/UserAvatar";
import { cloudinaryService, type UploadedAsset } from "../../api/UploadApi";
import { profileService, type UserProfile } from "../../api/ProfileService";
import { toApiError } from "../../utils/apiError";

interface Props {
    name: string;
    currentAvatar?: string | null;
    onClose: () => void;
    onSaved: (profile: UserProfile) => void;
}

export default function ChangeAvatarModal({ name, currentAvatar, onClose, onSaved }: Props) {
    const [file, setFile] = useState<File | null>(null);
    const [preview, setPreview] = useState("");
    const [loadedPreview, setLoadedPreview] = useState("");
    const [failedPreview, setFailedPreview] = useState("");
    const [error, setError] = useState("");
    const [saving, setSaving] = useState(false);
    const [stage, setStage] = useState("");
    const input = useRef<HTMLInputElement>(null);
    const objectUrl = useRef<string | null>(null);
    const uploaded = useRef<{ file: File; asset: UploadedAsset } | null>(null);
    const submitting = useRef(false);

    useEffect(() => () => {
        if (objectUrl.current) URL.revokeObjectURL(objectUrl.current);
    }, []);

    function chooseImage(event: ChangeEvent<HTMLInputElement>) {
        const selected = event.target.files?.[0];
        event.target.value = "";
        if (!selected) return;
        if (!["image/jpeg", "image/png", "image/webp"].includes(selected.type)) {
            setError("Vui lòng chọn ảnh JPG, PNG hoặc WEBP.");
            return;
        }
        if (!selected.size || selected.size > 10 * 1024 * 1024) {
            setError("Ảnh không hợp lệ hoặc vượt quá 10 MB. Vui lòng chọn ảnh khác.");
            return;
        }
        if (objectUrl.current) URL.revokeObjectURL(objectUrl.current);
        objectUrl.current = URL.createObjectURL(selected);
        uploaded.current = null;
        setFile(selected);
        setPreview(objectUrl.current);
        setLoadedPreview("");
        setError("");
    }

    async function save() {
        if (!file || preview !== loadedPreview || submitting.current) return;
        submitting.current = true;
        setSaving(true);
        setError("");
        try {
            setStage("Đang tải ảnh…");
            if (uploaded.current?.file !== file) {
                uploaded.current = { file, asset: await cloudinaryService.upload(file) };
            }
            setStage("Đang lưu ảnh…");
            const updated = await profileService.updateProfile({ avatarUrl: uploaded.current.asset.url });
            onSaved(updated);
        } catch (cause) {
            setError(toApiError(cause).response?.data?.message || "Chưa lưu được ảnh đại diện. Vui lòng thử lại.");
        } finally {
            submitting.current = false;
            setSaving(false);
        }
    }

    return <Modal show onHide={() => { if (!saving) onClose(); }} centered scrollable
        backdrop={saving ? "static" : true} keyboard={!saving}
        className="account-modal account-modal-compact avatar-modal" aria-labelledby="change-avatar-title">
        <Modal.Header>
            <Modal.Title id="change-avatar-title">Thay ảnh đại diện</Modal.Title>
            <button type="button" className="btn-close" aria-label="Đóng" onClick={onClose} disabled={saving} />
        </Modal.Header>
        <Modal.Body>
            {error && <div className="alert alert-danger py-2" role="alert">{error}</div>}
            <div className="avatar-picker-preview">
                {preview && preview !== failedPreview ? <img key={preview} src={preview} alt="Xem trước ảnh đại diện mới"
                    onLoad={() => setLoadedPreview(preview)} onError={() => {
                        setLoadedPreview("");
                        setFailedPreview(preview);
                        setError("Không đọc được ảnh này. Vui lòng chọn ảnh khác.");
                    }} /> : <UserAvatar src={preview ? undefined : currentAvatar} name={name} size={128} />}
            </div>
            <p className="text-center text-secondary small mb-3">Chọn ảnh rõ nét để mọi người dễ nhận ra bạn.</p>
            <input ref={input} type="file" accept="image/jpeg,image/png,image/webp" className="d-none"
                aria-label="Chọn ảnh đại diện" onChange={chooseImage} disabled={saving} />
            <button type="button" className="btn btn-outline-primary account-button w-100" disabled={saving}
                onClick={() => input.current?.click()}><FontAwesomeIcon icon={faArrowUpFromBracket} />
                {file ? "Chọn ảnh khác" : "Chọn ảnh từ máy"}
            </button>
            <p className="small text-secondary text-center mt-2 mb-0 avatar-picker-filename">
                {file ? file.name : "JPG, PNG, WEBP · Tối đa 10 MB"}
            </p>
        </Modal.Body>
        <Modal.Footer>
            <button type="button" className="btn btn-outline-secondary account-button" disabled={saving} onClick={onClose}>Hủy</button>
            <button type="button" className="btn btn-primary account-button" disabled={saving || !file || preview !== loadedPreview}
                onClick={() => void save()}>{saving && <FontAwesomeIcon icon={faSpinner} spin />}{saving ? stage : "Lưu ảnh đại diện"}</button>
        </Modal.Footer>
    </Modal>;
}
