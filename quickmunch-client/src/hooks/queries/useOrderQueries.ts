import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ordersApi } from '../../api/orders';
import { ApiError } from '../../api/apiError';
import { queryKeys } from './queryKeys';
import { useAuth } from '../useAuth';
import type {
  CreateOrderRequest,
  OrderConfirmationResponse,
  OrderStatus,
} from '../../api/types/order';

export function useMyOrdersQuery() {
  const { isAuthenticated, user } = useAuth();

  return useQuery<OrderConfirmationResponse[], ApiError>({
    queryKey: queryKeys.orders.list({ scope: 'my', userId: String(user?.id ?? 'current') }),
    queryFn: () => ordersApi.getMyOrders(),
    enabled: isAuthenticated,
    staleTime: 15000,
    refetchOnMount: 'always',
  });
}

export function useCreateOrderMutation() {
  const queryClient = useQueryClient();

  return useMutation<OrderConfirmationResponse, ApiError, CreateOrderRequest>({
    mutationFn: (payload) => ordersApi.createOrder(payload),
    onSuccess: (order) => {
      queryClient.invalidateQueries({ queryKey: queryKeys.orders.all() });
      queryClient.setQueryData(queryKeys.orders.detail(order.id), order);
    },
  });
}

export function useOrderDetailQuery(orderId?: number | string | null) {
  const { isAuthenticated } = useAuth();

  return useQuery<OrderConfirmationResponse, ApiError>({
    queryKey: queryKeys.orders.detail(orderId ?? ''),
    queryFn: () => ordersApi.getOrder(orderId!),
    enabled: isAuthenticated && Boolean(orderId),
  });
}

export function useRestaurantOrdersQuery(restaurantId?: number | string | null) {
  const { isAuthenticated } = useAuth();

  return useQuery<OrderConfirmationResponse[], ApiError>({
    queryKey: queryKeys.orders.list({
      scope: 'restaurant',
      restaurantId: restaurantId ? String(restaurantId) : '',
    }),
    queryFn: () => ordersApi.getRestaurantOrders(restaurantId!),
    enabled: isAuthenticated && Boolean(restaurantId),
    staleTime: 15000,
  });
}

export function useUpdateOrderStatusMutation(restaurantId?: number | string | null) {
  const queryClient = useQueryClient();

  return useMutation<
    OrderConfirmationResponse,
    ApiError,
    { orderId: number | string; status: OrderStatus }
  >({
    mutationFn: ({ orderId, status }) => ordersApi.updateOrderStatus(orderId, status),
    onSuccess: (updated) => {
      queryClient.setQueryData(queryKeys.orders.detail(updated.id), updated);
      if (restaurantId) {
        queryClient.setQueryData<OrderConfirmationResponse[]>(
          queryKeys.orders.list({ scope: 'restaurant', restaurantId: String(restaurantId) }),
          (prev) => (prev ? prev.map((o) => (o.id === updated.id ? updated : o)) : prev),
        );
      }
      queryClient.invalidateQueries({ queryKey: queryKeys.orders.all() });
    },
  });
}

export function useCancelOrderMutation() {
  const queryClient = useQueryClient();

  return useMutation<OrderConfirmationResponse, ApiError, number | string>({
    mutationFn: (orderId) => ordersApi.cancelOrder(orderId),
    onSuccess: (cancelled) => {
      queryClient.setQueryData(queryKeys.orders.detail(cancelled.id), cancelled);
      queryClient.invalidateQueries({ queryKey: queryKeys.orders.all() });
    },
  });
}
