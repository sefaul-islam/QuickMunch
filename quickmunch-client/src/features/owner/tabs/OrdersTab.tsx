import React, { useMemo, useState } from 'react';
import {
  ShoppingBag,
  RefreshCw,
  Clock,
  CheckCircle2,
  ChefHat,
  PackageCheck,
  Truck,
  XCircle,
  AlertCircle,
  Store,
  Plus,
} from 'lucide-react';
import type { RestaurantResponse, FoodItemResponse } from '../../../api/types/restaurant';
import type { OrderConfirmationResponse, OrderStatus, PaymentStatus } from '../../../api/types/order';
import type { ApiError } from '../../../api/apiError';
import { Button } from '../../../components/ui/Button';

type OrderFilter = 'ALL' | OrderStatus;

const ORDER_STATUS_LABELS: Record<OrderStatus, string> = {
  PENDING: 'Pending Confirmation',
  CONFIRMED: 'Confirmed',
  PREPARING: 'Preparing',
  READY: 'Ready for Pickup',
  OUT_FOR_DELIVERY: 'Out for Delivery',
  DELIVERED: 'Delivered',
  CANCELLED: 'Cancelled',
};

const ORDER_STATUS_BADGE: Record<OrderStatus, string> = {
  PENDING: 'bg-amber-50 text-amber-800 border-amber-200',
  CONFIRMED: 'bg-sky-50 text-sky-800 border-sky-200',
  PREPARING: 'bg-primary-surface text-primary border-primary/20',
  READY: 'bg-indigo-50 text-indigo-800 border-indigo-200',
  OUT_FOR_DELIVERY: 'bg-violet-50 text-violet-800 border-violet-200',
  DELIVERED: 'bg-emerald-50 text-emerald-800 border-emerald-200',
  CANCELLED: 'bg-rose-50 text-rose-800 border-rose-200',
};

const PAYMENT_STATUS_BADGE: Record<PaymentStatus, string> = {
  PENDING: 'bg-amber-50 text-amber-800 border-amber-200',
  PAID: 'bg-emerald-50 text-emerald-800 border-emerald-200',
  FAILED: 'bg-rose-50 text-rose-800 border-rose-200',
  REFUNDED: 'bg-indigo-50 text-indigo-800 border-indigo-200',
};

const FILTER_OPTIONS: { value: OrderFilter; label: string }[] = [
  { value: 'ALL', label: 'All Orders' },
  { value: 'PENDING', label: 'Pending' },
  { value: 'CONFIRMED', label: 'Confirmed' },
  { value: 'PREPARING', label: 'Preparing' },
  { value: 'READY', label: 'Ready' },
  { value: 'OUT_FOR_DELIVERY', label: 'Out for Delivery' },
  { value: 'DELIVERED', label: 'Delivered' },
  { value: 'CANCELLED', label: 'Cancelled' },
];

export interface OrdersTabProps {
  restaurants: RestaurantResponse[];
  selectedRestaurant: RestaurantResponse | null;
  onSelectRestaurant: (restaurant: RestaurantResponse) => void;
  foodItems: FoodItemResponse[];
  orders: OrderConfirmationResponse[];
  isLoading: boolean;
  isFetching?: boolean;
  error: ApiError | null;
  onRefresh: () => void;
  onUpdateOrderStatus: (orderId: number, nextStatus: OrderStatus) => Promise<void>;
  isUpdatingStatus?: boolean;
  onOpenCreateRestaurant: () => void;
}

export const OrdersTab: React.FC<OrdersTabProps> = ({
  restaurants,
  selectedRestaurant,
  onSelectRestaurant,
  foodItems,
  orders,
  isLoading,
  isFetching = false,
  error,
  onRefresh,
  onUpdateOrderStatus,
  isUpdatingStatus = false,
  onOpenCreateRestaurant,
}) => {
  const [statusFilter, setStatusFilter] = useState<OrderFilter>('ALL');
  const [updatingOrderId, setUpdatingOrderId] = useState<number | null>(null);

  const foodNamesById = useMemo(() => {
    const map = new Map<number, string>();
    for (const item of foodItems) {
      map.set(item.id, item.name);
    }
    return map;
  }, [foodItems]);

  const counts = useMemo(() => {
    const pending = orders.filter((o) => o.status === 'PENDING').length;
    const inProgress = orders.filter((o) =>
      ['CONFIRMED', 'PREPARING', 'READY', 'OUT_FOR_DELIVERY'].includes(o.status),
    ).length;
    const completed = orders.filter((o) => o.status === 'DELIVERED').length;
    const revenue = orders
      .filter((o) => o.status !== 'CANCELLED')
      .reduce((sum, o) => sum + Number(o.totalAmount || 0), 0);
    return { pending, inProgress, completed, revenue };
  }, [orders]);

  const filteredOrders = useMemo(() => {
    if (statusFilter === 'ALL') return orders;
    return orders.filter((o) => o.status === statusFilter);
  }, [orders, statusFilter]);

  const handleTransition = async (orderId: number, nextStatus: OrderStatus) => {
    setUpdatingOrderId(orderId);
    try {
      await onUpdateOrderStatus(orderId, nextStatus);
    } finally {
      setUpdatingOrderId(null);
    }
  };

  if (!selectedRestaurant) {
    return (
      <div className="bg-white rounded-2xl border border-cream-border p-10 text-center space-y-4 shadow-warm-sm">
        <div className="w-16 h-16 rounded-2xl bg-terracotta-surface text-terracotta-dark flex items-center justify-center mx-auto shadow-warm-sm">
          <Store size={30} />
        </div>
        <h3 className="font-serif text-2xl font-bold text-charcoal">
          Select or Register a Restaurant
        </h3>
        <p className="text-xs sm:text-sm text-charcoal-muted max-w-md mx-auto">
          Add your restaurant first to begin receiving and fulfilling customer orders.
        </p>
        <Button
          type="button"
          variant="primary"
          pill
          leftIcon={<Plus size={16} />}
          onClick={onOpenCreateRestaurant}
        >
          Add Restaurant
        </Button>
      </div>
    );
  }

  return (
    <div className="space-y-6 animate-fade-in">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-cream-border/70 pb-5">
        <div>
          <h2 className="font-serif text-2xl sm:text-3xl font-bold text-charcoal tracking-tight">
            Customer Orders
          </h2>
          <p className="text-xs sm:text-sm text-charcoal-muted mt-0.5">
            Track incoming orders and update kitchen fulfillment status for{' '}
            <strong className="text-charcoal">{selectedRestaurant.name}</strong>.
          </p>
        </div>

        <Button
          type="button"
          variant="secondary"
          size="sm"
          pill
          leftIcon={<RefreshCw size={14} className={isFetching ? 'animate-spin' : ''} />}
          onClick={onRefresh}
          disabled={isFetching}
        >
          Refresh Orders
        </Button>
      </div>

      {/* Restaurant Selector when owner manages multiple kitchens */}
      {restaurants.length > 1 && (
        <div className="flex flex-wrap items-center gap-2">
          {restaurants.map((res) => {
            const active = res.id === selectedRestaurant.id;
            return (
              <button
                key={res.id}
                type="button"
                onClick={() => onSelectRestaurant(res)}
                className={`px-3.5 py-1.5 rounded-full text-xs font-semibold border transition-colors cursor-pointer ${
                  active
                    ? 'bg-primary text-cream border-primary shadow-warm-sm'
                    : 'bg-white text-charcoal-muted border-cream-border hover:text-charcoal'
                }`}
              >
                {res.name}
              </button>
            );
          })}
        </div>
      )}

      {/* Summary Cards */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="bg-white rounded-2xl border border-cream-border p-4 shadow-warm-sm">
          <p className="text-xs text-charcoal-muted font-medium">Awaiting Confirmation</p>
          <p className="font-serif text-2xl font-bold text-amber-700 mt-1 tabular-nums">
            {counts.pending}
          </p>
        </div>
        <div className="bg-white rounded-2xl border border-cream-border p-4 shadow-warm-sm">
          <p className="text-xs text-charcoal-muted font-medium">In Kitchen / Delivery</p>
          <p className="font-serif text-2xl font-bold text-primary mt-1 tabular-nums">
            {counts.inProgress}
          </p>
        </div>
        <div className="bg-white rounded-2xl border border-cream-border p-4 shadow-warm-sm">
          <p className="text-xs text-charcoal-muted font-medium">Delivered</p>
          <p className="font-serif text-2xl font-bold text-emerald-700 mt-1 tabular-nums">
            {counts.completed}
          </p>
        </div>
        <div className="bg-white rounded-2xl border border-cream-border p-4 shadow-warm-sm">
          <p className="text-xs text-charcoal-muted font-medium">Order Volume</p>
          <p className="font-serif text-2xl font-bold text-charcoal mt-1 tabular-nums">
            ${counts.revenue.toFixed(2)}
          </p>
        </div>
      </div>

      {/* Status Filter Bar */}
      <div className="flex flex-wrap items-center gap-2">
        {FILTER_OPTIONS.map((opt) => {
          const active = statusFilter === opt.value;
          return (
            <button
              key={opt.value}
              type="button"
              onClick={() => setStatusFilter(opt.value)}
              className={`px-3.5 py-1.5 rounded-full text-xs font-semibold border transition-colors cursor-pointer ${
                active
                  ? 'bg-primary text-cream border-primary shadow-warm-sm'
                  : 'bg-cream-card text-charcoal-muted border-cream-border hover:text-charcoal'
              }`}
            >
              {opt.label}
            </button>
          );
        })}
      </div>

      {/* Loading */}
      {isLoading && (
        <div className="space-y-3">
          {[1, 2, 3].map((i) => (
            <div
              key={i}
              className="bg-white rounded-2xl border border-cream-border p-6 animate-pulse space-y-3"
            >
              <div className="h-5 w-44 bg-cream-border/60 rounded" />
              <div className="h-4 w-72 bg-cream-border/40 rounded" />
            </div>
          ))}
        </div>
      )}

      {/* Error */}
      {!isLoading && error && (
        <div
          role="alert"
          className="bg-white rounded-2xl border border-rose-200 p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4"
        >
          <div className="flex items-start gap-3">
            <AlertCircle size={20} className="text-rose-600 shrink-0 mt-0.5" />
            <div>
              <h3 className="text-sm font-semibold text-charcoal">Could not load orders</h3>
              <p className="text-xs text-charcoal-muted mt-0.5">
                {error.message || 'Unable to retrieve customer orders right now.'}
              </p>
            </div>
          </div>
          <Button type="button" variant="secondary" size="sm" onClick={onRefresh}>
            Try Again
          </Button>
        </div>
      )}

      {/* Empty */}
      {!isLoading && !error && filteredOrders.length === 0 && (
        <div className="bg-white rounded-2xl border border-cream-border p-10 text-center space-y-3 shadow-warm-sm">
          <div className="w-12 h-12 rounded-2xl bg-sage/60 text-primary flex items-center justify-center mx-auto">
            <ShoppingBag size={24} />
          </div>
          <h3 className="font-serif text-xl font-bold text-charcoal">
            {statusFilter === 'ALL' ? 'No customer orders yet' : 'No matching orders'}
          </h3>
          <p className="text-xs sm:text-sm text-charcoal-muted max-w-md mx-auto">
            {statusFilter === 'ALL'
              ? 'New orders placed by customers for this restaurant will appear here.'
              : `No orders currently have status "${ORDER_STATUS_LABELS[statusFilter]}".`}
          </p>
        </div>
      )}

      {/* Orders List */}
      {!isLoading && !error && filteredOrders.length > 0 && (
        <div className="space-y-4">
          {filteredOrders.map((order) => {
            const busy = isUpdatingStatus && updatingOrderId === order.id;
            return (
              <div
                key={order.id}
                className="bg-white rounded-2xl border border-cream-border p-5 sm:p-6 shadow-warm-sm space-y-4"
              >
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-cream-border/60 pb-4">
                  <div className="space-y-1">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <span className="font-serif text-lg font-bold text-charcoal">
                        Order #{order.orderNumber}
                      </span>
                      <span
                        className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-[11px] font-semibold border ${ORDER_STATUS_BADGE[order.status]}`}
                      >
                        {ORDER_STATUS_LABELS[order.status]}
                      </span>
                      <span
                        className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-semibold border ${
                          PAYMENT_STATUS_BADGE[order.paymentStatus] ??
                          'bg-cream-surface text-charcoal-muted border-cream-border'
                        }`}
                      >
                        Payment: {order.paymentStatus}
                      </span>
                    </div>
                    <p className="text-xs text-charcoal-muted flex items-center gap-1.5">
                      <Clock size={12} />
                      <span>
                        Placed {new Date(order.createdAt).toLocaleString()}
                      </span>
                    </p>
                  </div>

                  <div className="text-left sm:text-right">
                    <p className="text-[11px] text-charcoal-muted uppercase tracking-wider font-semibold">
                      Order Total
                    </p>
                    <p className="font-serif text-xl font-bold text-primary tabular-nums">
                      ${Number(order.totalAmount).toFixed(2)}
                    </p>
                  </div>
                </div>

                {/* Items */}
                <div className="bg-cream-surface/60 rounded-xl p-3.5 border border-cream-border/60 space-y-1.5">
                  {order.items.map((item) => (
                    <div
                      key={item.id}
                      className="flex items-center justify-between text-xs text-charcoal"
                    >
                      <span className="font-medium">
                        {foodNamesById.get(item.foodItemId) || `Dish #${item.foodItemId}`} ×{' '}
                        {item.quantity}
                      </span>
                      <span className="tabular-nums font-semibold">
                        ${Number(item.subtotal).toFixed(2)}
                      </span>
                    </div>
                  ))}
                  <div className="pt-2 mt-2 border-t border-cream-border/60 flex flex-wrap justify-between gap-2 text-[11px] text-charcoal-muted">
                    <span>
                      Subtotal ${Number(order.subtotal).toFixed(2)} • Delivery fee $
                      {Number(order.deliveryFee).toFixed(2)}
                    </span>
                  </div>
                </div>

                {/* Status Action Controls */}
                <div className="flex flex-wrap items-center justify-end gap-2 pt-1">
                  {order.status === 'PENDING' && (
                    <>
                      <Button
                        type="button"
                        variant="ghost"
                        size="sm"
                        disabled={busy}
                        leftIcon={<XCircle size={14} className="text-rose-600" />}
                        className="!text-rose-700 hover:!bg-rose-50"
                        onClick={() => handleTransition(order.id, 'CANCELLED')}
                      >
                        Cancel Order
                      </Button>
                      <Button
                        type="button"
                        variant="primary"
                        size="sm"
                        pill
                        isLoading={busy}
                        leftIcon={<CheckCircle2 size={14} />}
                        onClick={() => handleTransition(order.id, 'CONFIRMED')}
                      >
                        Confirm Order
                      </Button>
                    </>
                  )}

                  {order.status === 'CONFIRMED' && (
                    <>
                      <Button
                        type="button"
                        variant="ghost"
                        size="sm"
                        disabled={busy}
                        leftIcon={<XCircle size={14} className="text-rose-600" />}
                        className="!text-rose-700 hover:!bg-rose-50"
                        onClick={() => handleTransition(order.id, 'CANCELLED')}
                      >
                        Cancel Order
                      </Button>
                      <Button
                        type="button"
                        variant="primary"
                        size="sm"
                        pill
                        isLoading={busy}
                        leftIcon={<ChefHat size={14} />}
                        onClick={() => handleTransition(order.id, 'PREPARING')}
                      >
                        Start Preparing
                      </Button>
                    </>
                  )}

                  {order.status === 'PREPARING' && (
                    <Button
                      type="button"
                      variant="primary"
                      size="sm"
                      pill
                      isLoading={busy}
                      leftIcon={<PackageCheck size={14} />}
                      onClick={() => handleTransition(order.id, 'READY')}
                    >
                      Mark Ready for Pickup
                    </Button>
                  )}

                  {order.status === 'READY' && (
                    <Button
                      type="button"
                      variant="primary"
                      size="sm"
                      pill
                      isLoading={busy}
                      leftIcon={<Truck size={14} />}
                      onClick={() => handleTransition(order.id, 'OUT_FOR_DELIVERY')}
                    >
                      Mark Out for Delivery
                    </Button>
                  )}

                  {order.status === 'OUT_FOR_DELIVERY' && (
                    <Button
                      type="button"
                      variant="primary"
                      size="sm"
                      pill
                      isLoading={busy}
                      leftIcon={<CheckCircle2 size={14} />}
                      onClick={() => handleTransition(order.id, 'DELIVERED')}
                    >
                      Mark Delivered
                    </Button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
