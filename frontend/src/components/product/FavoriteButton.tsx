import { faHeart as regularHeart } from '@fortawesome/free-regular-svg-icons';
import { faHeart as solidHeart, faSpinner } from '@fortawesome/free-solid-svg-icons';
import { FontAwesomeIcon } from '@fortawesome/react-fontawesome';
import { useAuth } from '../../api/AuthContext';
import { useFavorites } from '../../api/FavoriteContext';

export default function FavoriteButton({ productId, productName, className = '' }: {
  productId: number; productName: string; className?: string;
}) {
  const { loading: authLoading } = useAuth();
  const favorites = useFavorites();
  const selected = favorites.products.some(product => product.id === productId);
  const pending = favorites.pendingIds.includes(productId);
  const label = `${selected ? 'Bỏ yêu thích' : 'Thêm vào yêu thích'}: ${productName}`;

  return <button type="button" className={`favorite-action ${selected ? 'is-favorite' : ''} ${className}`}
    aria-label={label} title={label} aria-pressed={selected} aria-busy={pending}
    disabled={authLoading || favorites.loading || pending} onClick={() => { void favorites.toggle(productId); }}>
    <FontAwesomeIcon icon={pending ? faSpinner : selected ? solidHeart : regularHeart} spin={pending} />
  </button>;
}
