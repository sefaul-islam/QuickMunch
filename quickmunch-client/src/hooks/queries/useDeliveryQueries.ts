import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { deliveriesApi } from '../../api/deliveries';
import { ApiError } from '../../api/apiError';
import { queryKeys } from './queryKeys';
import { useAuth } from '../useAuth';
import type {
  DeliveryResponse,
  DeliveryStatus,
  DeliveryTrackingResponse,
  RiderResponse,
  RiderStatus,
  UpdateRiderLocationRequest,
  UpsertRiderProfileRequest,
} from '../../api/types/delivery';

export function useMyRiderProfileQuery() {
  const { isAuthenticated, user } = useAuth();

  return useQuery<RiderResponse, ApiError>({
    queryKey: queryKeys.deliveries.riderMe(user?.id ? String(user.id) : 'current'),
    queryFn: () => deliveriesApi.getMyRiderProfile(),
    enabled: isAuthenticated,
    retry: (failureCount, error) => error.status !== 404 && failureCount < 1,
  });
}

export function useUpsertRiderProfileMutation() {
  const queryClient = useQueryClient();

  return useMutation<RiderResponse, ApiError, UpsertRiderProfileRequest>({
    mutationFn: (payload) => deliveriesApi.upsertMyRiderProfile(payload),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: queryKeys.deliveries.all() });
    },
  });
}

export function useUpdateRiderShiftMutation() {
  const queryClient = useQueryClient();

  return useMutation<RiderResponse, ApiError, RiderStatus>({
    mutationFn: (status) => deliveriesApi.updateMyShiftStatus(status),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: queryKeys.deliveries.all() });
    },
  });
}

export function useUpdateRiderLocationMutation() {
  const queryClient = useQueryClient();

  return useMutation<RiderResponse, ApiError, UpdateRiderLocationRequest>({
    mutationFn: (payload) => deliveriesApi.updateMyLocation(payload),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: queryKeys.deliveries.all() });
    },
  });
}

export function useAvailableDeliveriesQuery(enabled = true) {
  const { isAuthenticated } = useAuth();

  return useQuery<DeliveryResponse[], ApiError>({
    queryKey: queryKeys.deliveries.available(),
    queryFn: () => deliveriesApi.getAvailableDeliveries(),
    enabled: isAuthenticated && enabled,
    staleTime: 10000,
    refetchInterval: 15000,
  });
}

export function useMyRiderDeliveriesQuery(enabled = true) {
  const { isAuthenticated, user } = useAuth();

  return useQuery<DeliveryResponse[], ApiError>({
    queryKey: queryKeys.deliveries.myDispatches(user?.id ? String(user.id) : 'current'),
    queryFn: () => deliveriesApi.getMyRiderDeliveries(),
    enabled: isAuthenticated && enabled,
    staleTime: 10000,
  });
}

export function useAcceptDeliveryMutation() {
  const queryClient = useQueryClient();

  return useMutation<DeliveryResponse, ApiError, number | string>({
    mutationFn: (deliveryId) => deliveriesApi.acceptDelivery(deliveryId),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: queryKeys.deliveries.all() });
    },
  });
}

export function useUpdateDeliveryStatusMutation() {
  const queryClient = useQueryClient();

  return useMutation<
    DeliveryResponse,
    ApiError,
    { deliveryId: number | string; status: DeliveryStatus; reason?: string }
  >({
    mutationFn: ({ deliveryId, status, reason }) =>
      deliveriesApi.updateDeliveryStatus(deliveryId, status, reason),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: queryKeys.deliveries.all() });
      queryClient.invalidateQueries({ queryKey: queryKeys.orders.all() });
    },
  });
}

export function useOrderDeliveryTrackingQuery(orderId?: number | string | null, enabled = true) {
  const { isAuthenticated } = useAuth();

  return useQuery<DeliveryTrackingResponse, ApiError>({
    queryKey: queryKeys.deliveries.trackingByOrder(orderId ?? ''),
    queryFn: () => deliveriesApi.getTrackingByOrderId(orderId!),
    enabled: isAuthenticated && enabled && Boolean(orderId),
    retry: (failureCount, error) => error.status !== 404 && failureCount < 1,
    staleTime: 5000,
  });
}
