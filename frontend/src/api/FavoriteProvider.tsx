import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { useLocation, useNavigate } from 'react-router';
import axios from 'axios';
import { FontAwesomeIcon } from '@fortawesome/react-fontawesome';
import { faHeart, faXmark } from '@fortawesome/free-solid-svg-icons';
import { useAuth } from './AuthContext';
import { FavoriteContext } from './FavoriteContext';
import { favoriteService } from './FavoriteService';
import type { ProductCard } from './ProductService';
import { ROUTES } from '../routes/routes';
import '../css/components/favorites.css';

type Snapshot = { account?: string; products: ProductCard[]; loading: boolean; error: string; pendingIds: number[] };
type Notice = { message: string; error: boolean };
const emptySnapshot: Snapshot = { products: [], loading: false, error: '', pendingIds: [] };

function errorMessage(cause: unknown, fallback: string) {
  return axios.isAxiosError<{ message?: string }>(cause) ? cause.response?.data?.message || fallback : fallback;
}

export function FavoriteProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  const userId = user?.id;
  const navigate = useNavigate();
  const location = useLocation();
  const [snapshot, setSnapshot] = useState<Snapshot>(emptySnapshot);
  const [notice, setNotice] = useState<Notice | null>(null);
  const pending = useRef(new Set<string>());
  const account = useRef<{ id?: string }>({});
  const requestVersion = useRef(0);
  const products = snapshot.account === userId ? snapshot.products : [];
  const error = snapshot.account === userId ? snapshot.error : '';
  const pendingIds = snapshot.account === userId ? snapshot.pendingIds : [];
  const loading = Boolean(userId && (snapshot.account !== userId || snapshot.loading));

  const refresh = useCallback(async (signal?: AbortSignal) => {
    if (!userId || account.current.id !== userId || pending.current.size) return;
    const session = account.current;
    const version = ++requestVersion.current;
    setSnapshot(previous => ({ ...previous, account: userId, loading: true, error: '' }));
    try {
      const saved = await favoriteService.list(signal);
      if (account.current === session && requestVersion.current === version) {
        setSnapshot({ account: userId, products: saved, loading: false, error: '', pendingIds: [] });
      }
    } catch (cause) {
      if (signal?.aborted || account.current !== session || requestVersion.current !== version) return;
      setSnapshot(previous => ({ ...previous, loading: false,
        error: errorMessage(cause, 'Chưa tải được sản phẩm yêu thích. Bạn thử tải lại nhé.') }));
    }
  }, [userId]);

  useEffect(() => {
    account.current = { id: userId };
    pending.current.clear();
    setSnapshot(emptySnapshot);
    setNotice(null);
    const controller = new AbortController();
    void refresh(controller.signal);
    return () => { controller.abort(); };
  }, [userId, refresh]);

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), notice.error ? 6000 : 3000);
    return () => window.clearTimeout(timer);
  }, [notice]);

  const toggle = async (id: number) => {
    if (!userId) { navigate(ROUTES.LOGIN, { state: { from: location } }); return; }
    if (loading || account.current.id !== userId) return;
    const pendingKey = userId + ':' + id;
    if (pending.current.has(pendingKey)) return;
    const session = account.current;
    const removing = products.some(product => product.id === id);
    pending.current.add(pendingKey);
    ++requestVersion.current;
    setSnapshot(previous => ({ ...previous, pendingIds: [...previous.pendingIds, id] }));
    try {
      let saved: ProductCard | null = null;
      if (removing) await favoriteService.remove(id);
      else saved = await favoriteService.add(id);
      if (account.current !== session) return;
      // Ghép từng kết quả để hai sản phẩm được lưu đồng thời không ghi đè nhau.
      setSnapshot(previous => ({ ...previous, products: saved
        ? [saved, ...previous.products.filter(product => product.id !== id)]
        : previous.products.filter(product => product.id !== id) }));
      setNotice({ message: removing ? 'Đã bỏ sản phẩm khỏi yêu thích.' : 'Đã thêm sản phẩm vào yêu thích.', error: false });
    } catch (cause) {
      if (account.current === session) {
        setNotice({ message: errorMessage(cause, 'Chưa cập nhật được yêu thích. Bạn thử lại nhé.'), error: true });
      }
    } finally {
      if (account.current === session) {
        pending.current.delete(pendingKey);
        setSnapshot(previous => ({ ...previous, pendingIds: previous.pendingIds.filter(productId => productId !== id) }));
      }
    }
  };
  return <FavoriteContext.Provider value={{ products, loading, error, pendingIds, refresh, toggle }}>
    {children}
    {notice && <div className={`favorite-notice ${notice.error ? 'is-error' : ''}`} role={notice.error ? 'alert' : 'status'}>
      <FontAwesomeIcon icon={faHeart} aria-hidden="true" />
      <span>{notice.message}</span>
      <button type="button" onClick={() => setNotice(null)} aria-label="Đóng thông báo"><FontAwesomeIcon icon={faXmark} /></button>
    </div>}
  </FavoriteContext.Provider>;
}
