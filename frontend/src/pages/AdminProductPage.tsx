import AdminWorkspace from "../components/admin/AdminWorkspace";
import { useState, useEffect, useMemo, useCallback } from "react";
import { Link } from "react-router";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import {
    faMagnifyingGlass,
    faEye,
    faBoxesStacked,
    faCircleCheck,
    faDownload,
    faRotate,
    faTriangleExclamation,
    faIndustry,
    faTag,
    faReceipt,
} from "@fortawesome/free-solid-svg-icons";

import { ROUTES } from "../routes/routes";
import Breadcrumb from "../components/layout/Breadcrumb";
import { ProductType } from "../enums/ProductType";
import { ProductStatus } from "../enums/ProductStatus";
import { AdminProductStatusBadge } from "../utils/adminProductBadges";
import AdminProductDetailModal, { type AdminProductDetail } from "../components/admin/product/AdminProductDetailModal";
import {
    AdminProductService,
    type AdminProductStats,
} from "../api/AdminProductService";
import { FactoryApiService, type FactoryItem } from "../api/FactoryService";
import "../css/pages/user-admin.css";

const formatVnd = (val?: number) => (val || 0).toLocaleString("vi-VN") + "đ";

export default function AdminProductPage() {

    const [apiError, setApiError] = useState("");
    // Data states
    const [products, setProducts] = useState<AdminProductDetail[]>([]);
    const [factories, setFactories] = useState<FactoryItem[]>([]);
    const [loading, setLoading] = useState<boolean>(false);

    // Filters states
    const [search, setSearch] = useState<string>("");
    const [factoryFilter, setFactoryFilter] = useState<string>("ALL");
    const [categoryFilter, setCategoryFilter] = useState<string>("ALL");
    const [productTypeFilter, setProductTypeFilter] = useState<string>("ALL");
    const [statusFilter, setStatusFilter] = useState<string>("ALL");
    const [sortBy, setSortBy] = useState<string>("createdAt");
    const [sortDir, setSortDir] = useState<"asc" | "desc">("desc");

    // Pagination
    const [page, setPage] = useState<number>(0);
    const pageSize = 10;

    // Modal state
    const [selectedProduct, setSelectedProduct] = useState<AdminProductDetail | null>(null);

    // Toast state
    const [toastMessage, setToastMessage] = useState<{ text: string; type: "success" | "danger" | "info" } | null>(null);

    const showToast = (text: string, type: "success" | "danger" | "info" = "success") => {
        setToastMessage({ text, type });
        setTimeout(() => setToastMessage(null), 4000);
    };

    const [backendStats, setBackendStats] = useState<AdminProductStats | null>(null);

    // Tải danh sách sản phẩm từ backend API
    const fetchProducts = useCallback(async () => {
        setLoading(true);
        setApiError("");
        try {
            const res = await AdminProductService.getProducts(
                0,
                100,
                search,
                factoryFilter,
                categoryFilter,
                productTypeFilter,
                statusFilter,
                sortBy,
                sortDir
            );
            if (res && res.content && res.content.length > 0) {
                const mapped: AdminProductDetail[] = res.content.map((item) => ({
                    id: item.id,
                    code: item.code,
                    name: item.name,
                    category: item.categoryName,
                    productType: item.productType,
                    status: item.status,
                    thumbnailUrl: item.thumbnailUrl,
                    price: item.price,
                    maxPrice: item.maxPrice,
                    totalStock: Number(item.totalStock),
                    totalSold: Number(item.totalSold),
                    rating: item.rating,
                    reviewCount: item.reviewCount,
                    createdAt: item.createdAt,
                    description: item.description,
                    factoryId: item.factoryId || 1,
                    factoryName: item.factoryName,
                    factoryAddress: item.factoryAddress || "Chưa cập nhật địa chỉ",
                    factoryPhone: item.factoryPhone || "Chưa có hotline",
                    factoryEmail: "",
                    factoryRepresentative: item.factoryRepresentative || "Đang cập nhật",
                    variants: [],
                }));
                setProducts(mapped);
            } else {
                setProducts([]);
            }
        } catch (err) {
            console.error("Không tải được sản phẩm:", err);
            setProducts([]);
            setApiError("Không tải được danh sách sản phẩm. Vui lòng thử lại.");
        } finally {
            setLoading(false);
        }
    }, [search, factoryFilter, categoryFilter, productTypeFilter, statusFilter, sortBy, sortDir]);

    // Tải số liệu thống kê tổng hợp từ backend API
    const fetchStats = useCallback(async () => {
        try {
            const s = await AdminProductService.getProductStats();
            if (s) {
                setBackendStats(s);
            }
        } catch (err) {
            console.log("Thống kê nội bộ:", err);
        }
    }, []);

    useEffect(() => {
        fetchProducts();
        fetchStats();
    }, [fetchProducts, fetchStats]);

    // Xem chi tiết sản phẩm (kết nối API chi tiết)
    const handleViewDetail = async (p: AdminProductDetail) => {
        setSelectedProduct(p);
        try {
            const fullDetail = await AdminProductService.getProductDetail(p.id);
            if (fullDetail) {
                setSelectedProduct(fullDetail);
            }
        } catch (err) {
            console.log("Hiển thị dữ liệu chi tiết hiện có:", err);
        }
    };

    // Load actual factories from backend API if available
    useEffect(() => {
        FactoryApiService.getAllFactories()
            .then((list) => {
                if (list && list.length > 0) {
                    setFactories(list);
                }
            })
            .catch((err) => console.log("Lấy danh sách xưởng phụ:", err));
    }, []);

    // Danh sách các danh mục độc nhất
    const categories = useMemo(() => {
        const set = new Set<string>();
        products.forEach((p) => set.add(p.category));
        if (categoryFilter !== "ALL") set.add(categoryFilter);
        return Array.from(set);
    }, [products, categoryFilter]);

    // Danh sách xưởng từ sản phẩm và danh mục xưởng của hệ thống.
    const availableFactories = useMemo(() => {
        const map = new Map<number, string>();
        products.forEach((p) => map.set(p.factoryId, p.factoryName));
        factories.forEach((f) => map.set(f.id, f.name));
        return Array.from(map.entries()).map(([id, name]) => ({ id, name }));
    }, [factories, products]);

    // Lọc và sắp xếp dữ liệu
    const filteredProducts = useMemo(() => {
        return products.filter((p) => {
            // Tìm kiếm
            if (search.trim()) {
                const term = search.trim().toLowerCase();
                const matchCode = p.code.toLowerCase().includes(term);
                const matchName = p.name.toLowerCase().includes(term);
                const matchFactory = p.factoryName.toLowerCase().includes(term);
                const matchCat = p.category.toLowerCase().includes(term);
                if (!matchCode && !matchName && !matchFactory && !matchCat) return false;
            }

            // Lọc Xưởng
            if (factoryFilter !== "ALL" && p.factoryId !== Number(factoryFilter)) {
                return false;
            }

            // Lọc Danh mục
            if (categoryFilter !== "ALL" && p.category !== categoryFilter) {
                return false;
            }

            // Lọc Loại sản phẩm
            if (productTypeFilter !== "ALL" && p.productType !== productTypeFilter) {
                return false;
            }

            // Lọc Trạng thái
            if (statusFilter !== "ALL" && p.status !== statusFilter) {
                return false;
            }

            return true;
        }).sort((a, b) => {
            if (sortBy === "price") {
                return sortDir === "asc" ? a.price - b.price : b.price - a.price;
            }
            if (sortBy === "stock") {
                return sortDir === "asc" ? a.totalStock - b.totalStock : b.totalStock - a.totalStock;
            }
            if (sortBy === "sold") {
                return sortDir === "asc" ? a.totalSold - b.totalSold : b.totalSold - a.totalSold;
            }
            // Mặc định createdAt
            return sortDir === "asc"
                ? new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime()
                : new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime();
        });
    }, [products, search, factoryFilter, categoryFilter, productTypeFilter, statusFilter, sortBy, sortDir]);

    // Phân trang
    const totalPages = Math.ceil(filteredProducts.length / pageSize) || 1;
    const paginatedProducts = useMemo(() => {
        const start = page * pageSize;
        return filteredProducts.slice(start, start + pageSize);
    }, [filteredProducts, page, pageSize]);

    // Thống kê tổng hợp (Metrics)
    const stats = useMemo(() => {
        if (backendStats) {
            return {
                totalProducts: backendStats.totalProducts,
                activeCount: backendStats.activeCount,
                outOfStockCount: backendStats.outOfStockCount,
                customCount: backendStats.customCount,
                totalWorkshops: backendStats.totalWorkshops,
            };
        }
        const total = products.length;
        const active = products.filter((p) => p.status === ProductStatus.ACTIVE).length;
        const outOfStock = products.filter((p) => p.status === ProductStatus.OUT_OF_STOCK || p.totalStock === 0).length;
        const customCount = products.filter((p) => p.productType === ProductType.CUSTOM).length;
        const totalWorkshops = new Set(products.map((p) => p.factoryId)).size;

        return {
            totalProducts: total,
            activeCount: active,
            outOfStockCount: outOfStock,
            customCount,
            totalWorkshops,
        };
    }, [products, backendStats]);

    // Xuất file CSV
    const handleExportCsv = () => {
        if (filteredProducts.length === 0) {
            showToast("Không có sản phẩm nào để xuất file.", "info");
            return;
        }

        const headers = ["Mã SP", "Tên sản phẩm", "Danh mục", "Loại", "Xưởng chế tác", "Địa chỉ xưởng", "Giá bán từ (VNĐ)", "Tồn kho", "Đã bán", "Trạng thái"];
        const rows = filteredProducts.map((p) => [
            `"${p.code}"`,
            `"${p.name.replace(/"/g, '""')}"`,
            `"${p.category}"`,
            `"${p.productType === ProductType.CUSTOM ? "Phối hương" : "Tiêu chuẩn"}"`,
            `"${p.factoryName.replace(/"/g, '""')}"`,
            `"${p.factoryAddress.replace(/"/g, '""')}"`,
            p.price,
            p.totalStock,
            p.totalSold,
            `"${AdminProductStatusBadge[p.status]?.label || p.status}"`,
        ]);

        const csvContent = "\uFEFF" + [headers.join(","), ...rows.map((e) => e.join(","))].join("\n");
        const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8;" });
        const url = URL.createObjectURL(blob);
        const link = document.createElement("a");
        link.setAttribute("href", url);
        link.setAttribute("download", `Danh_sach_san_pham_admin_${new Date().toISOString().slice(0, 10)}.csv`);
        document.body.appendChild(link);
        link.click();
        document.body.removeChild(link);
        showToast(`Đã xuất báo cáo CSV (${filteredProducts.length} sản phẩm)!`, "success");
    };

    return (
        <AdminWorkspace active="product">

            {/* Main Content Area */}
            <div className="flex-grow-1 p-3 p-lg-4" style={{ minWidth: 0 }}>
                {/* Toast Notification */}
                {toastMessage && (
                    <div
                        className={`alert alert-${toastMessage.type === "danger" ? "danger" : toastMessage.type === "info" ? "info" : "success"} d-flex align-items-center justify-content-between mb-3 py-2 px-3 shadow-sm rounded-3`}
                        style={{ fontSize: "13px" }}
                    >
                        <div className="d-flex align-items-center gap-2">
                            <FontAwesomeIcon icon={toastMessage.type === "danger" ? faTriangleExclamation : faCircleCheck} />
                            <span>{toastMessage.text}</span>
                        </div>
                        <button
                            type="button"
                            className="btn-close"
                            aria-label="Close"
                            onClick={() => setToastMessage(null)}
                        />
                    </div>
                )}

                {/* Breadcrumb & Header */}
                <div className="admin-page-header d-flex flex-wrap justify-content-between align-items-center gap-3 mb-4">
                    <div>
                        <Breadcrumb className="mb-1" items={[
                            { label: "Quản trị hệ thống" },
                            { label: "Vận hành lõi" },
                            { label: "Quản lý sản phẩm toàn sàn" },
                        ]} />
                        <h1 className="h4 fw-bold text-dark mb-0">Sản phẩm toàn sàn</h1>
                    </div>

                    <div className="d-flex flex-wrap gap-2">
                        <Link to={ROUTES.ADMIN_ORDER} className="btn-action-secondary text-decoration-none">
                            <FontAwesomeIcon icon={faReceipt} className="me-1" />
                            Quản lý Đơn hàng
                        </Link>

                        <button
                            type="button"
                            className="btn-action-secondary"
                            onClick={() => {
                                fetchProducts();
                                fetchStats();
                                showToast("Đã đồng bộ danh mục sản phẩm và xưởng mới nhất!", "info");
                            }}
                            title="Làm mới dữ liệu"
                        >
                            <FontAwesomeIcon icon={faRotate} className={loading ? "fa-spin" : ""} />
                            <span>Làm mới</span>
                        </button>

                        <button className="btn-header-export" onClick={handleExportCsv} title="Xuất file báo cáo sản phẩm CSV">
                            <FontAwesomeIcon icon={faDownload} />
                            <span>Xuất báo cáo CSV</span>
                        </button>
                    </div>
                </div>

                {apiError && <div className="alert alert-danger" role="alert">{apiError}</div>}

                {/* ── 4 THẺ METRICS (Bố cục chuẩn) ── */}
                <div className="row g-3 mb-4">
                    {/* Thẻ 1: Tổng số sản phẩm */}
                    <div className="col-6 col-xl-3">
                        <div className="metric-card">
                            <div className="metric-card-top">
                                <span className="metric-card-label">Tổng số sản phẩm</span>
                                <span className="metric-card-icon blue">
                                    <FontAwesomeIcon icon={faBoxesStacked} />
                                </span>
                            </div>
                            <div className="metric-card-value">{stats.totalProducts}</div>
                            <div className="metric-card-footer d-flex flex-wrap gap-1 align-items-center">
                                <span className="metric-chip blue">Toàn hệ thống</span>
                                <span className="text-secondary ms-2 small">
                                    {stats.customCount} độc bản, {stats.totalProducts - stats.customCount} chuẩn
                                </span>
                            </div>
                        </div>
                    </div>

                    {/* Thẻ 2: Đang mở bán */}
                    <div className="col-6 col-xl-3">
                        <div className="metric-card">
                            <div className="metric-card-top">
                                <span className="metric-card-label">Đang kinh doanh</span>
                                <span className="metric-card-icon green">
                                    <FontAwesomeIcon icon={faCircleCheck} />
                                </span>
                            </div>
                            <div className="metric-card-value">{stats.activeCount}</div>
                            <div className="metric-card-footer d-flex flex-wrap gap-1 align-items-center">
                                <span className="metric-chip green">Đang mở bán</span>
                                <span className="text-secondary ms-2 small">Hiển thị trên gian hàng</span>
                            </div>
                        </div>
                    </div>

                    {/* Thẻ 3: Hết hàng / Cảnh báo */}
                    <div className="col-6 col-xl-3">
                        <div className="metric-card">
                            <div className="metric-card-top">
                                <span className="metric-card-label">Hết hàng / báo động</span>
                                <span className="metric-card-icon amber">
                                    <FontAwesomeIcon icon={faTriangleExclamation} />
                                </span>
                            </div>
                            <div className="metric-card-value">
                                <span className={stats.outOfStockCount > 0 ? "text-danger" : ""}>
                                    {stats.outOfStockCount}
                                </span>
                            </div>
                            <div className="metric-card-footer d-flex flex-wrap gap-1 align-items-center">
                                <span className="metric-chip red">Cần bù kho</span>
                                <span className="text-secondary ms-2 small">Nhắc xưởng bổ sung</span>
                            </div>
                        </div>
                    </div>

                    {/* Thẻ 4: Xưởng sản xuất liên kết */}
                    <div className="col-6 col-xl-3">
                        <div className="metric-card">
                            <div className="metric-card-top">
                                <span className="metric-card-label">Xưởng sản xuất</span>
                                <span className="metric-card-icon purple">
                                    <FontAwesomeIcon icon={faIndustry} />
                                </span>
                            </div>
                            <div className="metric-card-value">{stats.totalWorkshops} xưởng</div>
                            <div className="metric-card-footer d-flex flex-wrap gap-1 align-items-center">
                                <span className="text-secondary small">Các xưởng có sản phẩm trên sàn</span>
                            </div>
                        </div>
                    </div>
                </div>

                {/* ── THANH TÌM KIẾM & BỘ LỌC ĐA CHIỀU (Filter Card) ── */}
                <div className="filter-card mb-3">
                    <div className="row g-2 align-items-center">
                        {/* Tìm kiếm */}
                        <div className="col-12 col-lg-3">
                            <div className="search-input-wrapper">
                                <FontAwesomeIcon icon={faMagnifyingGlass} />
                                <input
                                    type="text"
                                    placeholder="Tìm mã SP (#PRD-...), tên SP, xưởng..."
                                    value={search}
                                    onChange={(e) => {
                                        setSearch(e.target.value);
                                        setPage(0);
                                    }}
                                />
                            </div>
                        </div>

                        {/* Lọc Xưởng sản xuất (TRỌNG TÂM YÊU CẦU) */}
                        <div className="col-6 col-sm-4 col-lg-3">
                            <select
                                className="filter-select w-100 fw-semibold text-danger"
                                value={factoryFilter}
                                onChange={(e) => {
                                    setFactoryFilter(e.target.value);
                                    setPage(0);
                                }}
                            >
                                <option value="ALL">🏭 Xưởng: Tất cả xưởng chế tác</option>
                                {availableFactories.map((f) => (
                                    <option key={f.id} value={f.id}>
                                        {f.name}
                                    </option>
                                ))}
                            </select>
                        </div>

                        {/* Lọc Danh mục */}
                        <div className="col-6 col-sm-4 col-lg-2">
                            <select
                                className="filter-select w-100"
                                value={categoryFilter}
                                onChange={(e) => {
                                    setCategoryFilter(e.target.value);
                                    setPage(0);
                                }}
                            >
                                <option value="ALL">Danh mục: Tất cả</option>
                                {categories.map((c) => (
                                    <option key={c} value={c}>
                                        {c}
                                    </option>
                                ))}
                            </select>
                        </div>

                        {/* Lọc Loại sản phẩm (Custom vs Normal) */}
                        <div className="col-6 col-sm-4 col-lg-2">
                            <select
                                className="filter-select w-100"
                                value={productTypeFilter}
                                onChange={(e) => {
                                    setProductTypeFilter(e.target.value);
                                    setPage(0);
                                }}
                            >
                                <option value="ALL">Loại: Tất cả</option>
                                <option value={ProductType.CUSTOM}>Phối hương độc bản</option>
                                <option value={ProductType.NORMAL}>Sản phẩm tiêu chuẩn</option>
                            </select>
                        </div>

                        {/* Lọc Trạng thái kinh doanh */}
                        <div className="col-6 col-sm-4 col-lg-2">
                            <select
                                className="filter-select w-100"
                                value={statusFilter}
                                onChange={(e) => {
                                    setStatusFilter(e.target.value);
                                    setPage(0);
                                }}
                            >
                                <option value="ALL">Trạng thái: Tất cả</option>
                                <option value={ProductStatus.ACTIVE}>Đang bán</option>
                                <option value={ProductStatus.OUT_OF_STOCK}>Hết hàng</option>
                                <option value={ProductStatus.INACTIVE}>Tạm ngưng</option>
                            </select>
                        </div>

                        {/* Sắp xếp */}
                        <div className="col-6 col-sm-4 col-lg-2">
                            <select
                                className="filter-select w-100"
                                value={`${sortBy}-${sortDir}`}
                                onChange={(e) => {
                                    const parts = e.target.value.split("-");
                                    setSortBy(parts[0]);
                                    setSortDir(parts[1] as "asc" | "desc");
                                    setPage(0);
                                }}
                            >
                                <option value="createdAt-desc">Mới nhất trước</option>
                                <option value="createdAt-asc">Cũ nhất trước</option>
                                <option value="price-asc">Giá: Thấp đến cao</option>
                                <option value="price-desc">Giá: Cao đến thấp</option>
                                <option value="stock-desc">Tồn kho nhiều</option>
                                <option value="sold-desc">Bán chạy nhất</option>
                            </select>
                        </div>

                        {/* Nút đặt lại bộ lọc */}
                        <div className="col-12 col-sm-4 col-lg-1">
                            <button
                                type="button"
                                className="btn-action-secondary w-100 d-flex align-items-center justify-content-center gap-1"
                                onClick={() => {
                                    setSearch("");
                                    setFactoryFilter("ALL");
                                    setCategoryFilter("ALL");
                                    setProductTypeFilter("ALL");
                                    setStatusFilter("ALL");
                                    setSortBy("createdAt");
                                    setSortDir("desc");
                                    setPage(0);
                                }}
                                style={{ height: "38px" }}
                                title="Đặt lại bộ lọc"
                            >
                                <FontAwesomeIcon icon={faRotate} />
                                <span>Đặt lại</span>
                            </button>
                        </div>
                    </div>
                </div>

                {/* ── BẢNG DỮ LIỆU SẢN PHẨM ── */}
                <div className="table-card">
                    <div className="admin-data-scroll">
                        <table className="admin-order-table admin-data-table admin-actions-table admin-table-product">
                            <thead>
                                <tr>
                                    <th style={{ width: "130px", minWidth: "120px" }}>Mã &amp; Hình ảnh</th>
                                    <th style={{ minWidth: "240px" }}>Tên sản phẩm &amp; Danh mục</th>
                                    <th style={{ width: "230px", minWidth: "220px" }}>
                                        <FontAwesomeIcon icon={faIndustry} className="text-danger me-1" />
                                        Xưởng sản xuất phụ trách
                                    </th>
                                    <th style={{ width: "160px", minWidth: "150px" }}>Dung tích &amp; Giá bán</th>
                                    <th style={{ width: "140px", minWidth: "130px", textAlign: "center" }}>Tồn kho &amp; Đã bán</th>
                                    <th style={{ width: "130px", minWidth: "120px", textAlign: "center" }}>Trạng thái</th>
                                    <th style={{ width: "120px", minWidth: "110px", textAlign: "center" }}>Thao tác</th>
                                </tr>
                            </thead>
                            <tbody>
                                {loading ? (
                                    <tr>
                                        <td colSpan={7} className="text-center py-5">
                                            <span className="spinner-border text-danger me-2" role="status" />
                                            Đang đồng bộ danh mục sản phẩm từ máy chủ...
                                        </td>
                                    </tr>
                                ) : paginatedProducts.length === 0 ? (
                                    <tr>
                                        <td colSpan={7} className="text-center py-5 text-muted">
                                            <FontAwesomeIcon icon={faBoxesStacked} className="fs-2 mb-2 d-block opacity-50" />
                                            Không tìm thấy sản phẩm nào phù hợp với bộ lọc hiện tại.
                                        </td>
                                    </tr>
                                ) : (
                                    paginatedProducts.map((product) => {
                                        const statusConf = AdminProductStatusBadge[product.status] || {
                                            label: product.status,
                                            badge: "bg-secondary text-white",
                                        };

                                        return (
                                            <tr key={product.id}>
                                                {/* Cột 1: Mã & Ảnh đại diện */}
                                                <td>
                                                    <div className="d-flex align-items-center gap-2">
                                                        <img
                                                            src={product.thumbnailUrl}
                                                            alt={product.name}
                                                            className="rounded-3 border object-fit-cover flex-shrink-0"
                                                            style={{ width: "46px", height: "46px" }}
                                                        />
                                                        <div>
                                                            <span className="customer-name font-monospace d-block" style={{ fontSize: "12.5px" }}>
                                                                {product.code}
                                                            </span>
                                                            <span className="text-muted" style={{ fontSize: "11px" }}>
                                                                #{product.id}
                                                            </span>
                                                        </div>
                                                    </div>
                                                </td>

                                                {/* Cột 2: Tên sản phẩm & Danh mục */}
                                                <td>
                                                    <div className="d-flex flex-column" style={{ minWidth: 0 }}>
                                                        <span
                                                            className="fw-bold text-dark text-truncate"
                                                            style={{ fontSize: "13px", maxWidth: "260px" }}
                                                            title={product.name}
                                                        >
                                                            {product.name}
                                                        </span>
                                                        <div className="d-flex align-items-center gap-2 mt-1">
                                                            <span className="text-secondary small" style={{ fontSize: "11.5px" }}>
                                                                <FontAwesomeIcon icon={faTag} className="me-1 text-muted" />
                                                                {product.category}
                                                            </span>
                                                            {product.productType === ProductType.CUSTOM ? (
                                                                <span className="badge bg-purple-subtle text-purple-emphasis" style={{ fontSize: "10px" }}>
                                                                    Phối hương độc bản
                                                                </span>
                                                            ) : (
                                                                <span className="badge bg-primary-subtle text-primary-emphasis" style={{ fontSize: "10px" }}>
                                                                    Tiêu chuẩn
                                                                </span>
                                                            )}
                                                        </div>
                                                    </div>
                                                </td>

                                                {/* Cột 3: XƯỞNG SẢN XUẤT PHỤ TRÁCH (TRỌNG TÂM YÊU CẦU) */}
                                                <td>
                                                    <div className="d-flex flex-column" style={{ minWidth: 0 }}>
                                                        <div className="d-flex align-items-center gap-1">
                                                            <span className="badge bg-danger-subtle text-danger-emphasis fw-bold py-1 px-2">
                                                                <FontAwesomeIcon icon={faIndustry} className="me-1" />
                                                                {product.factoryName}
                                                            </span>
                                                        </div>
                                                        <span
                                                            className="text-secondary text-truncate mt-1"
                                                            style={{ fontSize: "11.5px", maxWidth: "210px" }}
                                                            title={product.factoryAddress}
                                                        >
                                                            {product.factoryAddress}
                                                        </span>
                                                    </div>
                                                </td>

                                                {/* Cột 4: Dung tích & Giá bán */}
                                                <td>
                                                    <div className="ltv-cell">
                                                        <span className="ltv-amount text-danger" style={{ fontSize: "13px" }}>
                                                            {formatVnd(product.price)}
                                                            {product.maxPrice && product.maxPrice > product.price
                                                                ? ` - ${formatVnd(product.maxPrice)}`
                                                                : ""}
                                                        </span>
                                                        <span className="ltv-sub">
                                                            {(product.variants && product.variants.length > 0)
                                                                ? product.variants.map((v) => `${v.mil}ml`).join(" • ")
                                                                : "Tiêu chuẩn"}
                                                        </span>
                                                    </div>
                                                </td>

                                                {/* Cột 5: Tồn kho & Đã bán */}
                                                <td style={{ textAlign: "center" }}>
                                                    <div className="d-flex flex-column align-items-center">
                                                        {product.totalStock > 10 ? (
                                                            <span className="badge bg-success-subtle text-success-emphasis" style={{ fontSize: "11px" }}>
                                                                Kho: {product.totalStock} chai
                                                            </span>
                                                        ) : product.totalStock > 0 ? (
                                                            <span className="badge bg-warning-subtle text-warning-emphasis" style={{ fontSize: "11px" }}>
                                                                Kho: {product.totalStock} (Sắp hết)
                                                            </span>
                                                        ) : (
                                                            <span className="badge bg-danger-subtle text-danger-emphasis" style={{ fontSize: "11px" }}>
                                                                Hết hàng
                                                            </span>
                                                        )}
                                                        <span className="text-secondary mt-1" style={{ fontSize: "11px" }}>
                                                            Đã bán: <strong>{product.totalSold}</strong>
                                                        </span>
                                                    </div>
                                                </td>

                                                {/* Cột 6: Trạng thái */}
                                                <td style={{ textAlign: "center" }}>
                                                    <div className="d-flex justify-content-center">
                                                        <span
                                                            className={`status-pill ${
                                                                product.status === ProductStatus.ACTIVE
                                                                    ? "active"
                                                                    : product.status === ProductStatus.OUT_OF_STOCK
                                                                    ? "banned"
                                                                    : "inactive"
                                                            }`}
                                                        >
                                                            <span className="dot" />
                                                            {statusConf.label}
                                                        </span>
                                                    </div>
                                                </td>

                                                {/* Cột 7: Thao tác - Xem chi tiết */}
                                                <td style={{ textAlign: "center", width: "120px", minWidth: "110px" }}>
                                                    <div className="order-action-group justify-content-center">
                                                        <button
                                                            type="button"
                                                            className="order-action-btn btn-view"
                                                            onClick={() => handleViewDetail(product)}
                                                            title="Xem chi tiết sản phẩm & Xưởng sản xuất"
                                                        >
                                                            <FontAwesomeIcon icon={faEye} />
                                                            <span>Chi tiết</span>
                                                        </button>
                                                    </div>
                                                </td>
                                            </tr>
                                        );
                                    })
                                )}
                            </tbody>
                        </table>
                    </div>

                    {/* Footer phân trang */}
                    <div className="table-footer">
                        <div>
                            Hiển thị <strong>{filteredProducts.length === 0 ? 0 : page * pageSize + 1} - {Math.min((page + 1) * pageSize, filteredProducts.length)}</strong> trên tổng số{" "}
                            <strong>{filteredProducts.length}</strong> sản phẩm
                        </div>
                        <div className="pagination-btns">
                            <button
                                className="pagination-btn"
                                disabled={page === 0}
                                onClick={() => setPage(page - 1)}
                            >
                                Trang trước
                            </button>
                            {Array.from({ length: totalPages }, (_, i) => i + 1).map((pageNum) => (
                                <button
                                    key={pageNum}
                                    className={`pagination-btn ${page === pageNum - 1 ? "active" : ""}`}
                                    onClick={() => setPage(pageNum - 1)}
                                >
                                    {pageNum}
                                </button>
                            ))}
                            <button
                                className="pagination-btn"
                                disabled={page >= totalPages - 1}
                                onClick={() => setPage(page + 1)}
                            >
                                Trang sau
                            </button>
                        </div>
                    </div>
                </div>
            </div>

            {/* Modal xem chi tiết sản phẩm & xưởng chế tác */}
            <AdminProductDetailModal
                product={selectedProduct}
                onClose={() => setSelectedProduct(null)}
            />
        </AdminWorkspace>
    );
}

