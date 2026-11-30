import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useLocation } from 'react-router';
import { Modal } from 'react-bootstrap';
import { FontAwesomeIcon } from '@fortawesome/react-fontawesome';
import { faStar } from '@fortawesome/free-solid-svg-icons';
import type { OrderResponse, OrderItemResponse } from '../../api/OrderService';
import { productReviewService, type OrderItemReview } from '../../api/ProductReviewService';
import { toApiError } from '../../utils/apiError';
import { fallbackCartImage } from '../../data/cartData';
import '../../css/components/product-reviews.css';

const ratingLabels = ['', 'Rất không hài lòng', 'Không hài lòng', 'Bình thường', 'Hài lòng', 'Rất hài lòng'];

export default function OrderProductReviews({ order }: { order: OrderResponse }) {
  const location = useLocation();
  const section = useRef<HTMLElement>(null);
  const [rows, setRows] = useState<OrderItemReview[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [version, setVersion] = useState(0);
  const [selected, setSelected] = useState<OrderItemResponse | null>(null);
  const [message, setMessage] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    productReviewService.list(order.id, controller.signal).then(result => {
      if (!controller.signal.aborted) { setRows(result); setError(''); }
    }).catch(cause => {
      if (!controller.signal.aborted) setError(toApiError(cause).response?.data?.message || 'Chưa tải được thông tin đánh giá. Bạn thử lại nhé.');
    }).finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [order.id, version]);

  useEffect(() => {
    if (location.hash === '#product-reviews') section.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }, [location.hash]);

  function saved(result: OrderItemReview) {
    setRows(previous => previous.map(row => row.orderItemId === result.orderItemId ? result : row));
    setSelected(null);
    setMessage('Cảm ơn bạn! Đánh giá sản phẩm đã được lưu.');
  }

  return <section ref={section} id="product-reviews" className="order-reviews-panel" aria-labelledby="order-review-title">
    <div className="order-reviews-heading"><div><h2 id="order-review-title">Đánh giá sản phẩm</h2>
      <p>Chia sẻ trải nghiệm sau khi nhận hàng. Mỗi sản phẩm trong đơn được đánh giá một lần.</p></div>
      <button type="button" className="btn btn-sm btn-outline-secondary" disabled={loading || selected !== null}
        onClick={() => { setLoading(true); setVersion(value => value + 1); }}>Tải lại</button></div>
    {message && <div className="alert alert-success py-2 small" role="status">{message}</div>}
    {error && <div className="alert alert-danger py-2 small" role="alert">{error}</div>}
    {loading ? <p className="text-secondary small mb-0" role="status">Đang tải đánh giá...</p> : !error && <div className="order-review-items">
      {order.items.map(item => {
        const row = rows.find(result => result.orderItemId === item.id);
        const review = row?.review;
        return <article className="order-review-item" key={item.id}>
          <div className="order-review-product"><img src={item.thumbnailUrl || fallbackCartImage} alt="" onError={event => {
            if (!event.currentTarget.src.endsWith(fallbackCartImage)) event.currentTarget.src = fallbackCartImage;
          }} /><div><h3>{item.productName}</h3><span>{item.mil ? `${item.mil}ml · ` : ''}Số lượng: {item.quantity}</span></div>
            {!review && <button type="button" className="btn btn-sm btn-outline-primary" disabled={!row?.canReview}
              onClick={() => { setSelected(item); setMessage(''); }}>Viết đánh giá</button>}
            {review && <span className="order-review-saved">Đã đánh giá</span>}
          </div>
          {review && <div className="order-review-content"><div className="d-flex flex-wrap align-items-center gap-2">
            <span className="review-stars" aria-label={`${review.rating} trên 5 sao`}>{[1, 2, 3, 4, 5].map(star =>
              <FontAwesomeIcon key={star} icon={faStar} className={star <= review.rating ? 'selected' : ''} />)}</span>
            <span className="text-secondary small">{ratingLabels[review.rating]}</span>
          </div>{review.comment && <p>{review.comment}</p>}
            {review.createdAt && <small className="text-secondary">{new Date(review.createdAt).toLocaleDateString('vi-VN')}</small>}
          </div>}
        </article>;
      })}
    </div>}
    {selected && <ReviewForm key={selected.id} orderId={order.id} item={selected} onClose={() => setSelected(null)} onSaved={saved} />}
  </section>;
}

function ReviewForm({ orderId, item, onClose, onSaved }: {
  orderId: number; item: OrderItemResponse; onClose: () => void; onSaved: (review: OrderItemReview) => void;
}) {
  const [rating, setRating] = useState(0);
  const [comment, setComment] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const submitting = useRef(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (submitting.current) return;
    if (rating < 1 || rating > 5) { setError('Vui lòng chọn số sao cho sản phẩm.'); return; }
    submitting.current = true; setSaving(true); setError('');
    try { onSaved(await productReviewService.create(orderId, item.id, { rating, comment: comment.trim() })); }
    catch (cause) { setError(toApiError(cause).response?.data?.message || 'Chưa gửi được đánh giá. Bạn thử lại nhé.'); }
    finally { submitting.current = false; setSaving(false); }
  }

  return <Modal show onHide={() => { if (!saving) onClose(); }} centered scrollable
    className="product-review-modal" backdrop={saving ? 'static' : true} keyboard={!saving} aria-labelledby="product-review-modal-title">
    <form onSubmit={event => { void submit(event); }}>
      <Modal.Header closeButton={!saving}><Modal.Title id="product-review-modal-title">Đánh giá sản phẩm</Modal.Title></Modal.Header>
      <Modal.Body><div className="order-review-product mb-4"><img src={item.thumbnailUrl || fallbackCartImage} alt="" />
        <div><h3>{item.productName}</h3><span>{item.mil ? `${item.mil}ml · ` : ''}Đã giao thành công</span></div></div>
        {error && <div className="alert alert-danger small py-2" role="alert">{error}</div>}
        <fieldset className="review-rating-picker" disabled={saving}><legend>Mức độ hài lòng <span className="text-danger">*</span></legend>
          <div>{[1, 2, 3, 4, 5].map(value => <label key={value} title={ratingLabels[value]}>
            <input type="radio" name="product-rating" value={value} checked={rating === value} onChange={() => setRating(value)} required />
            <FontAwesomeIcon icon={faStar} className={value <= rating ? 'selected' : ''} />
            <span className="visually-hidden">{value} sao · {ratingLabels[value]}</span>
          </label>)}</div><p aria-live="polite">{ratingLabels[rating] || 'Chọn từ 1 đến 5 sao'}</p>
        </fieldset>
        <label htmlFor="product-review-comment" className="form-label fw-semibold small">Nhận xét của bạn <span className="text-secondary fw-normal">(không bắt buộc)</span></label>
        <textarea id="product-review-comment" rows={4} className="form-control" value={comment} disabled={saving} maxLength={2000}
          onChange={event => setComment(event.target.value)} placeholder="Bạn cảm nhận thế nào về mùi hương, chất lượng và cách đóng gói?" />
        <div className="text-end text-secondary small mt-1">{comment.length}/2.000</div>
        <p className="text-secondary small mt-3 mb-0">Đánh giá sẽ hiển thị cùng tên tài khoản của bạn trên sản phẩm.</p>
      </Modal.Body>
      <Modal.Footer><button type="button" className="btn btn-outline-secondary" onClick={onClose} disabled={saving}>Hủy</button>
        <button type="submit" className="btn btn-primary" disabled={saving || rating === 0}>{saving ? 'Đang gửi...' : 'Gửi đánh giá'}</button></Modal.Footer>
    </form>
  </Modal>;
}
