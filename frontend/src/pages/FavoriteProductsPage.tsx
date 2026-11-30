import AccountLayout from "../components/layout/AccountLayout";
import CatalogProductCard from "../components/product/CatalogProductCard";
import { useFavorites } from "../api/FavoriteContext";
import { Link } from "react-router";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faHeart } from "@fortawesome/free-regular-svg-icons";
import { ROUTES } from "../routes/routes";

export default function FavoriteProductsPage() {
  const { products, loading, error, pendingIds, refresh } = useFavorites();
  return <AccountLayout breadcrumbCurrent="Sản phẩm yêu thích">
    <div className="favorites-list bg-white rounded-4 p-3 p-md-4">
      <div className="d-flex align-items-start justify-content-between flex-wrap gap-3 mb-4">
        <div><h2 className="h4 mb-1">Sản phẩm yêu thích</h2><p className="text-secondary small mb-0">{products.length} sản phẩm đã lưu · Bấm lại trái tim để bỏ yêu thích.</p></div>
        <button type="button" className="btn btn-sm btn-outline-secondary" disabled={loading || pendingIds.length > 0} onClick={() => { void refresh(); }}>Tải lại</button>
      </div>
      {error && <div className="alert alert-danger small" role="alert">{error}</div>}
      {loading ? <div className="text-center py-5" role="status"><span className="spinner-border spinner-border-sm me-2" />Đang tải sản phẩm yêu thích...</div> : products.length
        ? <div className="row g-3">{products.map(product => <div className="col-12 col-sm-6 col-xl-4" key={product.id}><CatalogProductCard product={product} /></div>)}</div>
        : !error && <div className="favorites-empty"><FontAwesomeIcon icon={faHeart} /><h3 className="h6">Chưa có sản phẩm yêu thích</h3>
          <p>Lưu những mùi hương bạn quan tâm bằng nút trái tim để dễ tìm lại và chọn mua sau.</p>
          <Link to={ROUTES.PRODUCTS} className="btn btn-primary btn-sm px-3">Khám phá sản phẩm</Link></div>}
    </div>
  </AccountLayout>;
}
