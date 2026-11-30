import { useEffect, useState } from "react";
import { Link } from "react-router";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faCheck, faClock, faXmark } from "@fortawesome/free-solid-svg-icons";
import { orderService, type CheckoutResponse } from "../../api/OrderService";
import Breadcrumb from "../layout/Breadcrumb";
import CheckoutOrders from "./CheckoutOrders";
import { ROUTES } from "../../routes/routes";

export default function CheckoutSuccess({ id }: { id: number }) {
    const [checkout, setCheckout] = useState<CheckoutResponse | null>(null);
    const [error, setError] = useState("");
    const [version, setVersion] = useState(0);
    useEffect(() => {
        let active = true;
        orderService.getCheckout(id).then(result => { if (active) { setCheckout(result); setError(""); } })
            .catch(() => { if (active) setError("Chưa tải được các đơn hàng thuộc tài khoản của bạn."); });
        return () => { active = false; };
    }, [id, version]);

    const cancelled = checkout?.orders.every(order => order.status === "CANCELLED");
    const awaiting = checkout?.orders.some(order => order.status === "PENDING_PAYMENT");
    const tone = cancelled ? "danger" : awaiting ? "warning" : "success";

    return <main className="order-success-page order-details-page">
        <div className="container-fluid px-4 px-lg-5"><div className="order-success-content">
            <Breadcrumb items={[
                { label: "Trang chủ", to: ROUTES.HOME }, { label: "Đơn hàng của tôi", to: ROUTES.ORDERS },
                { label: "Kết quả đặt hàng" },
            ]} />
            <section className="account-panel">
                {error && <div role="alert" className="alert alert-warning">{error}
                    <button type="button" className="btn btn-link btn-sm" onClick={() => setVersion(value => value + 1)}>Thử lại</button>
                </div>}
                {!checkout && !error && <p role="status">Đang tải đơn hàng…</p>}
                {checkout && <>
                    <header className="account-heading mb-4">
                        <div className="d-flex align-items-center gap-3 mb-3">
                            <span className={`order-details-result-icon bg-${tone}-subtle text-${tone}`} aria-hidden="true">
                                <FontAwesomeIcon icon={cancelled ? faXmark : awaiting ? faClock : faCheck} />
                            </span>
                            <h1 className={`mb-0 text-${tone}`}>{cancelled ? "Các đơn hàng đã hủy" : awaiting ? "Đang chờ thanh toán" : "Đặt hàng thành công"}</h1>
                        </div>
                        <p>Đợt đặt hàng #{checkout.id} · {checkout.orders.length} đơn theo xưởng. Bạn có thể theo dõi và hủy riêng từng đơn.</p>
                    </header>
                    <CheckoutOrders checkout={checkout} />
                    <div className="order-success-summary-total border-top pt-3 mb-4">
                        <span>Tổng giá trị đặt hàng</span>
                        <strong className="fw-bold">{checkout.totalPrice.toLocaleString("vi-VN")} ₫</strong>
                    </div>
                    <p className="small text-secondary">{checkout.paymentMethod === "COD"
                        ? "Thanh toán riêng khi nhận từng đơn hàng."
                        : "VNPay thanh toán chung cho các đơn. Nếu hủy một đơn đã thanh toán, cửa hàng xử lý hoàn tiền riêng cho đơn đó."}</p>
                    <div className="d-grid d-sm-flex flex-wrap justify-content-sm-end gap-2">
                        {awaiting && <Link className="btn btn-primary account-button" to={`${ROUTES.VNPAY_RESULT}?orderId=${checkout.orders[0].id}`}>Kiểm tra / tiếp tục thanh toán</Link>}
                        <Link className="btn btn-outline-primary account-button" to={ROUTES.ORDERS}>Đơn hàng của tôi</Link>
                        <Link className="btn btn-light border account-button" to={ROUTES.PRODUCTS}>Tiếp tục mua sắm</Link>
                    </div>
                </>}
            </section>
        </div></div>
    </main>;
}
