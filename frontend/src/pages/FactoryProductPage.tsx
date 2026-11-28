import { ProductStatusBadge } from "../utils/productBadges";
import { useCallback, useEffect, useMemo, useState } from "react";
import { createColumnHelper, useTable, type PaginationState } from "@tanstack/react-table";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import {
    faEye,
    faPenToSquare,
    faTrash,
} from "@fortawesome/free-solid-svg-icons";
import { useNavigate } from "react-router";

import SideBarFactory from "../components/admin/factory/SideBarFactory";
import ProductOverview, { type FactoryProductTab } from "../components/admin/factory/ProductOverview";
import { ProductHeader } from "../components/admin/factory/ProductHeader";
import { BOTTLE_DESIGN_OPTIONS } from "../data/customScentData";
import AddProductModal from "../components/admin/factory/AddProductModal";
import { useToastContext } from "../components/toasts/ToastContext";
import { features } from "../components/table/features";
import { ProductType } from "../enums/ProductType";
import { ProductStatus } from "../enums/ProductStatus";
import { FactoryServiceManager } from "../api/factory/FactoryService";
import { ROUTES } from "../routes/routes";
import type {
    FactoryProductCreateRequest,
    FactoryProductEditRes,
    FactoryProductItem,
    FactoryProductStats,
} from "../dto/factory/FactoryProductRes";
import ConfirmDeleteModal from "../components/toasts/Confirmdeletemodal";
import axios from "axios";
import "../css/pages/factory/products.css";

const PLACEHOLDER_IMG = "https://placehold.co/80x80";

const columnHelper = createColumnHelper<typeof features, FactoryProductItem>();

export default function FactoryProductPage() {
    const navigate = useNavigate();
    const { showToast } = useToastContext();

    const [products, setProducts] = useState<FactoryProductItem[]>([]);
    const [stats, setStats] = useState<FactoryProductStats>({
        totalProducts: 0,
        forSale: 0,
        outOfStock: 0,
        totalSold: 0,
    });
    const [pagination, setPagination] = useState<PaginationState>({ pageIndex: 0, pageSize: 10 });

    // Tab quản lý sản phẩm: "NORMAL" (Tiêu chuẩn), "CUSTOM" (Phối hương) hoặc "DEFAULT_LABEL" (Nhãn chai mặc định)
    const [activeTab, setActiveTab] = useState<FactoryProductTab>("NORMAL");

    // Modal thêm / sửa
    const [stateModal, setStateModal] = useState(false);
    const [modalDefaultType, setModalDefaultType] = useState<ProductType>(ProductType.NORMAL);
    const [editing, setEditing] = useState<FactoryProductCreateRequest | FactoryProductEditRes | null>(null);

    // Modal xác nhận xóa
    const [deleteTarget, setDeleteTarget] = useState<FactoryProductItem | null>(null);
    const [deleting, setDeleting] = useState(false);

    /* ---------- Tải dữ liệu ---------- */
    const getProducts = useCallback(async () => {
        try {
            const res = await FactoryServiceManager.getProducts();
            if (res.status === 200) {
                setStats(res.data.stats);
                setProducts(res.data.products);
            }
        } catch (error) {
            console.log("Lỗi không tải được dữ liệu", error);
            showToast("Lỗi", "Không tải được danh sách sản phẩm", "danger");
        }
    }, [showToast]);

    useEffect(() => {
        getProducts();
    }, [getProducts]);

    /* ---------- Tách 2 danh sách sản phẩm ---------- */
    const normalProducts = useMemo(
        () => products.filter((p) => p.type !== ProductType.CUSTOM),
        [products]
    );

    const customProducts = useMemo(
        () => products.filter((p) => p.type === ProductType.CUSTOM),
        [products]
    );

    const currentProducts = useMemo(
        () => (activeTab === "CUSTOM" ? customProducts : normalProducts),
        [activeTab, normalProducts, customProducts]
    );

    /* ---------- Reset pagination khi đổi tab ---------- */
    const handleTabChange = (tab: FactoryProductTab) => {
        setActiveTab(tab);
        setPagination({ pageIndex: 0, pageSize: 10 });
    };

    /* ---------- Hành động ---------- */
    const handleView = useCallback(
        (id: number) => navigate(`${ROUTES.FACTORY_PRODUCT_DETAILS}/${id}`),
        [navigate]
    );

    const openAdd = (type?: ProductType) => {
        setEditing(null);
        setModalDefaultType(type || (activeTab === "CUSTOM" ? ProductType.CUSTOM : ProductType.NORMAL));
        setStateModal(true);
    };

    const handleEdit = useCallback(async (id: number) => {
        try {
            const res = await FactoryServiceManager.getProductEdit(id);
            setEditing(res.data);
            setStateModal(true);
        } catch (error) {
            console.log("Lỗi không tải được sản phẩm", error);
            showToast("Lỗi", "Không tải được thông tin sản phẩm", "danger");
        }
    }, [showToast]);

    const handleChangeStatus = useCallback(async (id: number, status: ProductStatus) => {
        try {
            await FactoryServiceManager.changeStatusOfProduct(id, status);
            showToast("Thành công", "Đã cập nhật trạng thái sản phẩm.", "success");
        } catch (error) {
            console.log("Lỗi đổi trạng thái", error);
            showToast("Chưa thể cập nhật", axios.isAxiosError(error)
                ? error.response?.data?.message ?? "Không đổi được trạng thái sản phẩm"
                : "Không đổi được trạng thái sản phẩm", "danger");
        } finally {
            getProducts();
        }
    }, [getProducts, showToast]);

    const confirmDelete = async () => {
        if (!deleteTarget) return;
        try {
            setDeleting(true);
            await FactoryServiceManager.deleteProduct(deleteTarget.id);
            showToast("Thành công", "Đã xóa sản phẩm thành công.", "success");
            setDeleteTarget(null);
            getProducts();
        } catch (error) {
            console.log("Lỗi không xóa được sản phẩm", error);
            showToast("Lỗi", "Không xóa được sản phẩm", "danger");
        } finally {
            setDeleting(false);
        }
    };

    /* ---------- Xuất file CSV danh sách sản phẩm ---------- */
    const handleExportCsv = () => {
        if (activeTab === "DEFAULT_LABEL") {
            const headers = ["ID", "Tên mẫu nhãn", "Mã thiết kế", "Kiểu chai", "Chất liệu vỏ", "Nắp chai", "Phong cách nhãn", "Phụ phí"];
            const rows = BOTTLE_DESIGN_OPTIONS.map((b) => [
                `"${b.id}"`,
                `"${b.title.replace(/"/g, '""')}"`,
                `"${b.styleCode}"`,
                `"${b.bottleShape}"`,
                `"${b.glassStyle}"`,
                `"${b.capStyle}"`,
                `"${b.labelStyle}"`,
                b.extraPrice,
            ]);

            const csvContent = "\uFEFF" + [headers.join(","), ...rows.map((e) => e.join(","))].join("\n");
            const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8;" });
            const url = URL.createObjectURL(blob);
            const link = document.createElement("a");
            link.href = url;
            link.setAttribute(
                "download",
                `nhan_chai_mac_dinh_${new Date().toISOString().slice(0, 10)}.csv`
            );
            document.body.appendChild(link);
            link.click();
            document.body.removeChild(link);
            showToast("Thành công", "Đã xuất file danh sách nhãn chai mặc định.", "success");
            return;
        }

        const listToExport = currentProducts;
        if (listToExport.length === 0) {
            showToast("Thông báo", "Không có sản phẩm nào để xuất file.", "info");
            return;
        }

        const headers = ["Mã SP", "Tên sản phẩm", "Loại", "Danh mục", "Tồn kho", "Đã bán", "Trạng thái", "Ngày tạo"];
        const rows = listToExport.map((p) => [
            `"${p.id}"`,
            `"${p.name.replace(/"/g, '""')}"`,
            `"${p.type === ProductType.CUSTOM ? "Custom" : "Tiêu chuẩn"}"`,
            `"${p.category || ""}"`,
            p.stock || 0,
            p.sold || 0,
            `"${p.status ? ProductStatusBadge[p.status]?.label : ""}"`,
            `"${p.createdAt ? new Date(p.createdAt).toLocaleDateString("vi-VN") : ""}"`,
        ]);

        const csvContent = "\uFEFF" + [headers.join(","), ...rows.map((e) => e.join(","))].join("\n");
        const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8;" });
        const url = URL.createObjectURL(blob);
        const link = document.createElement("a");
        link.href = url;
        link.setAttribute(
            "download",
            `san_pham_${activeTab.toLowerCase()}_${new Date().toISOString().slice(0, 10)}.csv`
        );
        document.body.appendChild(link);
        link.click();
        document.body.removeChild(link);
        showToast("Thành công", "Đã xuất file danh sách sản phẩm thành công.", "success");
    };

    /* ---------- Cột bảng cấu hình động ---------- */
    const columns = useMemo(
        () =>
            columnHelper.columns([
                columnHelper.accessor("name", {
                    header: activeTab === "CUSTOM" ? "Sản phẩm Phối Hương" : "Sản phẩm",
                    cell: (info) => {
                        const row = info.row.original;
                        const isCustom = row.type === ProductType.CUSTOM;

                        return (
                            <div className="factory-products-identity">
                                {!isCustom && (
                                    <img
                                        src={row.thumbnailUrl || PLACEHOLDER_IMG}
                                        alt={row.name}
                                        width={44}
                                        height={44}
                                        className="factory-products-thumbnail"
                                    />
                                )}
                                <div style={{ minWidth: 0 }}>
                                    <div className="factory-products-name" title={row.name}>
                                        {row.name}
                                    </div>
                                    <div className="factory-products-meta">
                                        <span>#{row.id}</span>
                                        {row.category && <span>{row.category}</span>}
                                        {row.createdAt && <time dateTime={row.createdAt}>
                                            {new Date(row.createdAt).toLocaleDateString("vi-VN")}
                                        </time>}
                                    </div>

                                    {/* Hiển thị tóm tắt nốt hương công thức nếu là sản phẩm Custom */}
                                    {isCustom && row.components && row.components.length > 0 && (
                                        <div className="d-flex flex-wrap gap-1 mt-2">
                                            {row.components.slice(0, 3).map((comp, cIdx) => (
                                                <span
                                                    key={cIdx}
                                                    className="badge bg-light text-dark border small"
                                                    style={{ fontSize: "10px", fontWeight: 500 }}
                                                >
                                                    {comp.productName}: {comp.percentage}%
                                                </span>
                                            ))}
                                            {row.components.length > 3 && (
                                                <span className="badge bg-light text-muted border small" style={{ fontSize: "10px" }}>
                                                    +{row.components.length - 3} nốt hương
                                                </span>
                                            )}
                                        </div>
                                    )}
                                </div>
                            </div>
                        );
                    },
                    sortFn: "alphanumeric",
                }),

                ...(activeTab === "CUSTOM" ? [] : [columnHelper.accessor("mixingPricePerMl", {
                    header: "Phối hương",
                    cell: info => (
                        <div className="factory-products-values">
                            {info.getValue() != null && info.getValue()! > 0
                                ? <span className="fw-semibold">{info.getValue()!.toLocaleString("vi-VN", { maximumFractionDigits: 4 })} đ/ml</span>
                                : <span className="text-secondary">Chưa cấu hình giá</span>}
                            <span className="factory-products-secondary">
                                Kho: {(info.row.original.mixingStockMl ?? 0).toLocaleString("vi-VN", { maximumFractionDigits: 4 })} ml
                            </span>
                        </div>
                    ),
                    sortFn: "basic",
                })]),

                columnHelper.accessor("stock", {
                    header: activeTab === "CUSTOM" ? "Khả dụng" : "Bán lẻ",
                    cell: (info) => {
                        const value = info.getValue();
                        const isCustom = info.row.original.type === "CUSTOM";
                        return value === 0 ? (
                            <div className="d-flex flex-column align-items-start gap-1">
                                <span className="badge bg-danger-subtle text-danger-emphasis fw-bold">Hết hàng</span>
                                {isCustom && (
                                    <span className="text-secondary small" style={{ fontSize: "0.72rem" }}>
                                        Theo kho phối
                                    </span>
                                )}
                            </div>
                        ) : (
                            <div className="d-flex flex-column align-items-start">
                                <span className="fw-semibold text-dark">{value} chai</span>
                                {isCustom && (
                                    <span className="text-secondary small" style={{ fontSize: "0.72rem" }}>
                                        Theo kho phối
                                    </span>
                                )}
                            </div>
                        );
                    },
                    sortFn: "basic",
                }),

                columnHelper.accessor("sold", {
                    header: "Đã bán",
                    cell: (info) => <span className="fw-bold text-dark">{info.getValue() || 0}</span>,
                    sortFn: "basic",
                }),

                columnHelper.accessor("status", {
                    header: "Trạng thái",
                    cell: (info) => {
                        const value = info.getValue();
                        const product = info.row.original;
                        const conf = value ? ProductStatusBadge[value] : undefined;

                        const options = Object.values(ProductStatus).filter(
                            (s) => s !== ProductStatus.OUT_OF_STOCK || s === value
                        );

                        return (
                            <select
                                className={`form-select form-select-sm factory-products-status ${conf?.badge ?? "border"}`}
                                value={value ?? ""}
                                onChange={(e) => handleChangeStatus(product.id, e.target.value as ProductStatus)}
                                aria-label={`Trạng thái sản phẩm #${product.id}`}
                            >
                                {!value && <option value="" disabled>Không xác định</option>}
                                {options.map((status) => (
                                    <option key={status} value={status}>
                                        {ProductStatusBadge[status].label}
                                    </option>
                                ))}
                            </select>
                        );
                    },
                    sortFn: "basic",
                }),

                columnHelper.display({
                    id: "actions",
                    header: "Thao tác",
                    cell: (info) => {
                        const product = info.row.original;

                        return (
                            <div className="factory-products-actions">
                                <button
                                    type="button"
                                    className="btn btn-sm btn-outline-primary rounded-2"
                                    title="Xem chi tiết & dung tích"
                                    aria-label={`Xem sản phẩm #${product.id}`}
                                    onClick={() => handleView(product.id)}
                                >
                                    <FontAwesomeIcon icon={faEye} />
                                </button>
                                <button
                                    type="button"
                                    className="btn btn-sm btn-outline-success rounded-2"
                                    title="Chỉnh sửa thông tin"
                                    aria-label={`Sửa sản phẩm #${product.id}`}
                                    onClick={() => handleEdit(product.id)}
                                >
                                    <FontAwesomeIcon icon={faPenToSquare} />
                                </button>
                                <button
                                    type="button"
                                    className="btn btn-sm btn-outline-danger rounded-2"
                                    title="Xóa sản phẩm"
                                    aria-label={`Xóa sản phẩm #${product.id}`}
                                    onClick={() => setDeleteTarget(product)}
                                >
                                    <FontAwesomeIcon icon={faTrash} />
                                </button>
                            </div>
                        );
                    },
                }),
            ]),
        [activeTab, handleView, handleEdit, handleChangeStatus]
    );

    const table = useTable({
        data: currentProducts,
        columns,
        features,
        state: { pagination },
        onPaginationChange: setPagination,
    });

    return (
        <div className="row g-0 min-vh-100 bg-light factory-products-page">
            {/* Sidebar */}
            <aside
                className="col-12 col-xl-2 flex-shrink-0 factory-products-sidebar"
            >
                <SideBarFactory isProduct />
            </aside>

            {/* Nội dung chính */}
            <main className="col-12 col-xl-10 admin-content">
                <div className="p-3 p-lg-4 d-flex flex-column gap-4">
                    <ProductHeader
                        stats={stats}
                    />

                    <ProductOverview
                        pageIndex={pagination.pageIndex}
                        table={table}
                        activeTab={activeTab}
                        onTabChange={handleTabChange}
                        normalCount={normalProducts.length}
                        customCount={customProducts.length}
                        defaultLabelCount={BOTTLE_DESIGN_OPTIONS.length}
                        onProduct={openAdd}
                        onExportCsv={handleExportCsv}
                    />
                </div>
            </main>

            <AddProductModal
                product={editing}
                defaultType={modalDefaultType}
                availableProducts={products}
                show={stateModal}
                onHide={() => setStateModal(false)}
                onSuccess={getProducts}
                onCreated={handleView}
            />

            <ConfirmDeleteModal
                show={deleteTarget !== null}
                itemName={deleteTarget?.name}
                loading={deleting}
                onConfirm={confirmDelete}
                onHide={() => setDeleteTarget(null)}
            />
        </div>
    );
}
