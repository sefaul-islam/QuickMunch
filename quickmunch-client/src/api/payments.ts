import { apiClient } from './client';
import { API_ENDPOINTS } from './endpoints';
import type {
  InitiatePaymentRequest,
  PaymentInitiationResponse,
  PaymentResponse,
} from './types/payment';

export function generateIdempotencyKey(prefix = 'qm-pay'): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
}

export function redirectToGateway(url: string): void {
  const parsed = new URL(url);
  if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
    throw new Error('Invalid payment gateway redirect URL');
  }
  window.location.assign(parsed.toString());
}

export const paymentsApi = {
  initiatePayment: async (
    payload: InitiatePaymentRequest,
    idempotencyKey?: string,
  ): Promise<PaymentInitiationResponse> => {
    const key = idempotencyKey || payload.idempotencyKey || generateIdempotencyKey();
    const response = await apiClient.post<PaymentInitiationResponse>(
      API_ENDPOINTS.PAYMENTS.INITIATE,
      payload,
      {
        headers: {
          'Idempotency-Key': key,
        },
      },
    );
    return response.data;
  },

  getMyPayments: async (): Promise<PaymentResponse[]> => {
    const response = await apiClient.get<PaymentResponse[]>(API_ENDPOINTS.PAYMENTS.MY);
    return response.data;
  },

  getPaymentsByOrder: async (orderId: number | string): Promise<PaymentResponse[]> => {
    const response = await apiClient.get<PaymentResponse[]>(
      API_ENDPOINTS.PAYMENTS.BY_ORDER(orderId),
    );
    return response.data;
  },

  getPaymentByTranId: async (tranId: string): Promise<PaymentResponse> => {
    const response = await apiClient.get<PaymentResponse>(
      API_ENDPOINTS.PAYMENTS.BY_TRAN_ID(tranId),
    );
    return response.data;
  },
};
