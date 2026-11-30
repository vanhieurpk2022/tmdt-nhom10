import { faBuilding, faMagnifyingGlass, faSpinner, faTimes, faBoxOpen, faChevronRight, faArrowRight } from "@fortawesome/free-solid-svg-icons";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router";
import { productService, type FactoryMeta as FactoryDto, type ProductCard } from "../../../api/ProductService";
import { ROUTES } from "../../../routes/routes";

interface FindProps {
    PlaceHolder?: string;
}

const normalizeText = (value: string) => value.normalize("NFD").replace(/\p{M}/gu, "")
    .toLocaleLowerCase("vi-VN").replace(/đ/g, "d");

function SearchImage({ src, factory = false }: { src?: string | null; factory?: boolean }) {
    const [failedSource, setFailedSource] = useState<string | null>(null);
    return <span className={`header-search-image${factory ? " is-factory" : ""}`} aria-hidden="true">
        {src && src !== failedSource ? <img src={src} alt="" loading="lazy" onError={() => setFailedSource(src)} />
            : <FontAwesomeIcon icon={factory ? faBuilding : faBoxOpen} />}
    </span>;
}

export default function SearchBox({ PlaceHolder = "Tìm kiếm tinh dầu, gian hàng xưởng..." }: FindProps) {
    const navigate = useNavigate();
    const [keyword, setKeyword] = useState("");
    const [factories, setFactories] = useState<FactoryDto[]>([]);
    const [result, setResult] = useState<{ query: string; products: ProductCard[]; total: number; error: string }>({
        query: "", products: [], total: 0, error: "",
    });
    const [isOpen, setIsOpen] = useState(false);
    const [activeTab, setActiveTab] = useState<"all" | "factory" | "product">("all");
    const [retry, setRetry] = useState(0);
    const query = keyword.trim().replace(/\s+/g, " ");
    const isLoading = query.length > 0 && result.query !== query;

    const boxRef = useRef<HTMLDivElement>(null);
    const resultsRef = useRef<HTMLDivElement>(null);

    // Metadata xưởng nhỏ; sản phẩm được tìm trực tiếp từ API theo từ khóa.
    useEffect(() => {
        let isMounted = true;
        async function loadInitialData() {
            try {
                const meta = await productService.getFilterMeta();
                if (isMounted) {
                    setFactories(meta.factories || []);
                }
            } catch (err) {
                console.error("Không thể tải dữ liệu tìm kiếm:", err);
            }
        }
        loadInitialData();
        return () => {
            isMounted = false;
        };
    }, []);

    useEffect(() => {
        if (!query) return;
        const controller = new AbortController();
        const timer = window.setTimeout(() => {
            productService.filterProducts({ keyword: query, page: 0, size: 8 }, controller.signal)
                .then(page => {
                    if (!controller.signal.aborted) setResult({ query, products: page.products, total: page.totalElements, error: "" });
                })
                .catch(() => {
                    if (!controller.signal.aborted) setResult({ query, products: [], total: 0, error: "Chưa tải được kết quả tìm kiếm. Vui lòng thử lại." });
                });
        }, 250);
        return () => { window.clearTimeout(timer); controller.abort(); };
    }, [query, retry]);

    // Đóng dropdown khi click ra ngoài
    useEffect(() => {
        function handleClickOutside(e: MouseEvent) {
            if (boxRef.current && !boxRef.current.contains(e.target as Node)) {
                setIsOpen(false);
            }
        }
        document.addEventListener("mousedown", handleClickOutside);
        return () => document.removeEventListener("mousedown", handleClickOutside);
    }, []);

    const words = normalizeText(query).split(/\s+/).filter(Boolean);

    // Lọc gian hàng theo từ khoá
    const matchedFactories = factories.filter((fac) =>
        words.every(word => normalizeText(fac.name).includes(word))
    );

    const matchedProducts = result.query === query ? result.products : [];
    const productTotal = result.query === query ? result.total : 0;

    const showAllProducts = () => {
        if (!query) return;
        setIsOpen(false);
        navigate(`${ROUTES.PRODUCTS}?${new URLSearchParams({ q: query })}`);
    };

    const handleSelectFactory = (factory: FactoryDto) => {
        setIsOpen(false);
        setKeyword("");
        navigate(`${ROUTES.PRODUCTS}?factoryId=${factory.id}`);
    };

    const handleSelectProduct = (productId: number) => {
        setIsOpen(false);
        setKeyword("");
        navigate(`${ROUTES.PRODUCT_DETAIL}/${productId}`);
    };

    const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
        if (e.key === "Enter") {
            if (e.nativeEvent.isComposing) return;
            e.preventDefault();
            showAllProducts();
        } else if (e.key === "Escape") {
            setIsOpen(false);
        }
    };

    const tabs: { key: "all" | "product" | "factory"; label: string; count?: number | string }[] = [
        { key: "all", label: "Tất cả" },
        { key: "product", label: "Sản phẩm", count: isLoading ? "…" : productTotal },
        { key: "factory", label: "Xưởng", count: matchedFactories.length },
    ];
    const showFactories = activeTab !== "product" && matchedFactories.length > 0;
    const showProducts = activeTab !== "factory" && matchedProducts.length > 0;

    return (
        <div className="search-box-container position-relative w-100" ref={boxRef}>
            <div className="search-box d-flex align-items-center px-3">
                <FontAwesomeIcon icon={faMagnifyingGlass} className="search-icon me-2" />
                <input
                    type="search"
                    className="search-input"
                    placeholder={PlaceHolder}
                    value={keyword}
                    maxLength={200}
                    autoComplete="off"
                    spellCheck={false}
                    aria-label="Tìm sản phẩm hoặc xưởng sản xuất"
                    aria-expanded={isOpen}
                    aria-controls="header-search-results"
                    onChange={event => {
                        setKeyword(event.target.value);
                        setIsOpen(event.target.value.trim().length > 0);
                    }}
                    onFocus={() => { if (query) setIsOpen(true); }}
                    onKeyDown={handleKeyDown}
                />
                {keyword && <button type="button" className="header-search-clear" aria-label="Xóa tìm kiếm"
                    onClick={() => { setKeyword(""); setIsOpen(false); }}>
                    <FontAwesomeIcon icon={faTimes} />
                </button>}
            </div>

            {isOpen && query && <div id="header-search-results" className="header-search-panel" role="region" aria-label="Kết quả tìm kiếm">
                <div className="header-search-tabs" role="group" aria-label="Loại kết quả">
                    {tabs.map(tab => <button key={tab.key} type="button"
                        className={activeTab === tab.key ? "header-search-tab is-active" : "header-search-tab"}
                        aria-pressed={activeTab === tab.key}
                        onClick={() => {
                            setActiveTab(tab.key);
                            if (resultsRef.current) resultsRef.current.scrollTop = 0;
                        }}>
                        {tab.label}
                        {tab.count !== undefined && <span>{typeof tab.count === "number" ? tab.count.toLocaleString("vi-VN") : tab.count}</span>}
                    </button>)}
                </div>

                <div ref={resultsRef} className="header-search-body">
                    {isLoading ? <div className="header-search-status" role="status">
                        <FontAwesomeIcon icon={faSpinner} spin /> Đang tìm kiếm…
                    </div> : result.error ? <div className="header-search-status" role="alert">
                        <span>{result.error}</span>
                        <button type="button" className="header-search-text-button" onClick={() => {
                            setResult(previous => ({ ...previous, query: "" }));
                            setRetry(previous => previous + 1);
                        }}>Thử lại</button>
                    </div> : <>
                        {showFactories && <section className="header-search-group" aria-label="Xưởng sản xuất">
                            {activeTab === "all" && <h3 className="header-search-group-title">Xưởng sản xuất</h3>}
                            <ul className="header-search-list">
                                {matchedFactories.map(factory => <li key={factory.id}>
                                    <button type="button" className="header-search-result" onClick={() => handleSelectFactory(factory)}>
                                        <SearchImage src={factory.avatarUrl} factory />
                                        <span className="header-search-copy">
                                            <span className="header-search-name" title={factory.name}>{factory.name}</span>
                                            <span className="header-search-meta">{factory.productCount.toLocaleString("vi-VN")} sản phẩm</span>
                                        </span>
                                        <FontAwesomeIcon icon={faChevronRight} className="header-search-chevron" />
                                    </button>
                                </li>)}
                            </ul>
                        </section>}

                        {showProducts && <section className="header-search-group" aria-label="Sản phẩm">
                            {activeTab === "all" && <h3 className="header-search-group-title">Sản phẩm</h3>}
                            <ul className="header-search-list">
                                {matchedProducts.map(product => <li key={product.id}>
                                    <button type="button" className="header-search-result" onClick={() => handleSelectProduct(product.id)}>
                                        <SearchImage src={product.thumbnailUrl} />
                                        <span className="header-search-copy">
                                            <span className="header-search-name" title={product.name}>{product.name}</span>
                                            <span className="header-search-meta" title={product.factoryName}>{product.factoryName || "Oilia"}</span>
                                        </span>
                                        <span className="header-search-price">{product.price ? product.price.toLocaleString("vi-VN") + "đ" : "Liên hệ"}</span>
                                    </button>
                                </li>)}
                            </ul>
                        </section>}

                        {!showFactories && !showProducts && <div className="header-search-status">
                            <strong>{activeTab === "factory" ? "Không tìm thấy xưởng" : activeTab === "product" ? "Không tìm thấy sản phẩm" : "Không tìm thấy kết quả"}</strong>
                            <span>Thử tên sản phẩm hoặc xưởng khác.</span>
                        </div>}
                    </>}
                </div>

                {!isLoading && !result.error && activeTab !== "factory" && productTotal > 0 &&
                    <div className="header-search-footer">
                        <span>{matchedProducts.length} / {productTotal.toLocaleString("vi-VN")} kết quả</span>
                        <button type="button" className="header-search-text-button" onClick={showAllProducts}
                            aria-label={"Xem tất cả " + productTotal + " sản phẩm"}>
                            Xem tất cả <FontAwesomeIcon icon={faArrowRight} />
                        </button>
                    </div>
                }
            </div>}
        </div>
    );
}

