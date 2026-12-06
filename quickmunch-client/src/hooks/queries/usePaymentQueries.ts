import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { paymentsApi } from '../../api/payments';
import { ApiError } from '../../api/apiError';
import { queryKeys } from './queryKeys';
import { useAuth } from '../useAuth';
import type {
  InitiatePaymentRequest,
  PaymentInitiationResponse,
  PaymentResponse,
} from '../../api/types/payment';

export interface InitiatePaymentMutationInput {
  payload: InitiatePaymentRequest;
  idempotencyKey?: string;
}

export function useInitiatePaymentMutation() {
  const queryClient = useQueryClient();

  return useMutation<PaymentInitiationResponse, ApiError, InitiatePaymentMutationInput>({
    mutationFn: ({ payload, idempotencyKey }) =>
      paymentsApi.initiatePayment(payload, idempotencyKey),
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: queryKeys.payments.byOrder(data.orderId) });
      queryClient.invalidateQueries({ queryKey: queryKeys.orders.all() });
    },
  });
}

export function usePaymentByTranIdQuery(tranId?: string | null) {
  const { isAuthenticated } = useAuth();

  return useQuery<PaymentResponse, ApiError>({
    queryKey: queryKeys.payments.detail(tranId ?? ''),
    queryFn: () => paymentsApi.getPaymentByTranId(tranId!),
    enabled: isAuthenticated && Boolean(tranId),
    staleTime: 10000,
    refetchOnMount: 'always',
  });
}

export function useOrderPaymentsQuery(orderId?: number | string | null) {
  const { isAuthenticated } = useAuth();

  return useQuery<PaymentResponse[], ApiError>({
    queryKey: queryKeys.payments.byOrder(orderId ?? ''),
    queryFn: () => paymentsApi.getPaymentsByOrder(orderId!),
    enabled: isAuthenticated && Boolean(orderId),
    staleTime: 15000,
  });
}

export function useMyPaymentsQuery() {
  const { isAuthenticated, user } = useAuth();

  return useQuery<PaymentResponse[], ApiError>({
    queryKey: queryKeys.payments.my(user?.id ? String(user.id) : 'current'),
    queryFn: () => paymentsApi.getMyPayments(),
    enabled: isAuthenticated,
    staleTime: 15000,
  });
}
