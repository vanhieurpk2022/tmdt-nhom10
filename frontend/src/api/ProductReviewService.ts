import api, { type ApiResponse } from './api';
import type { ReviewItem } from './ProductService';

export interface OrderItemReview {
  orderItemId: number;
  productId: number | null;
  canReview: boolean;
  review: ReviewItem | null;
}

export const productReviewService = {
  async list(orderId: number, signal?: AbortSignal) {
    return (await api.get<ApiResponse<OrderItemReview[]>>(`/orders/${orderId}/reviews`, { signal })).data.data;
  },
  async create(orderId: number, itemId: number, data: { rating: number; comment: string }) {
    return (await api.post<ApiResponse<OrderItemReview>>(`/orders/${orderId}/items/${itemId}/review`, data)).data.data;
  },
};
