export type PaymentTransactionStatus =
  | 'INITIATED'
  | 'PENDING'
  | 'PAID'
  | 'FAILED'
  | 'CANCELLED'
  | 'REFUNDED';

export type PaymentProvider = 'SSLCOMMERZ';

export interface InitiatePaymentRequest {
  orderId: number;
  idempotencyKey?: string;
  customerName?: string;
  customerPhone?: string;
  customerAddress?: string;
  customerCity?: string;
  customerCountry?: string;
}

export interface PaymentInitiationResponse {
  paymentId: number;
  orderId: number;
  orderNumber: string;
  tranId: string;
  amount: number;
  currency: string;
  status: PaymentTransactionStatus;
  provider: PaymentProvider;
  gatewayPageUrl: string | null;
  idempotentReplay: boolean;
  createdAt: string;
}

export interface PaymentResponse {
  paymentId: number;
  orderId: number;
  orderNumber: string;
  tranId: string;
  amount: number;
  currency: string;
  status: PaymentTransactionStatus;
  provider: PaymentProvider;
  cardType: string | null;
  cardBrand: string | null;
  bankTranId: string | null;
  failureReason: string | null;
  validatedAt: string | null;
  createdAt: string;
  updatedAt: string;
}
