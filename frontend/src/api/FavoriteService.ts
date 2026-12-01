import api, { type ApiResponse } from './api';
import type { ProductCard } from './ProductService';

export const favoriteService = {
  async list(signal?: AbortSignal) {
    return (await api.get<ApiResponse<ProductCard[]>>('/favorites', { signal })).data.data;
  },
  async add(id: number) {
    return (await api.put<ApiResponse<ProductCard>>(`/favorites/${id}`)).data.data;
  },
  async remove(id: number) {
    await api.delete(`/favorites/${id}`);
  },
};
