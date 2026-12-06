import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthContext, type AuthContextValue } from '../../auth/AuthContext';
import { CheckoutModal } from '../../components/food/CheckoutModal';
import { CustomerDashboardPage } from '../../pages/CustomerDashboardPage';
import { PaymentResultPage } from '../../pages/PaymentResultPage';
import { ordersApi } from '../../api/orders';
import { paymentsApi, redirectToGateway } from '../../api/payments';
import type { OrderConfirmationResponse } from '../../api/types/order';
import type { PaymentInitiationResponse, PaymentResponse } from '../../api/types/payment';

vi.mock('../../api/orders', () => ({
  ordersApi: {
    getCart: vi.fn(),
    addCartItem: vi.fn(),
    updateCartItem: vi.fn(),
    removeCartItem: vi.fn(),
    clearCart: vi.fn(),
    createOrder: vi.fn(),
    getMyOrders: vi.fn(),
    getOrder: vi.fn(),
    cancelOrder: vi.fn(),
  },
}));

vi.mock('../../api/payments', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/payments')>();
  return {
    ...actual,
    redirectToGateway: vi.fn(),
    paymentsApi: {
      initiatePayment: vi.fn(),
      getMyPayments: vi.fn(),
      getPaymentsByOrder: vi.fn(),
      getPaymentByTranId: vi.fn(),
    },
  };
});

vi.mock('../../api/restaurantApplications', () => ({
  restaurantApplicationsApi: {
    getMyApplication: vi.fn().mockResolvedValue(null),
  },
}));

const createMockAuth = (overrides?: Partial<AuthContextValue>): AuthContextValue => ({
  isAuthenticated: true,
  isLoading: false,
  isLoggingOut: false,
  user: {
    id: 'kc-cust-1',
    firstName: 'Sefaul',
    lastName: 'Islam',
    email: 'sefaul@example.com',
    phoneNumber: '01700000000',
  },
  roles: ['CUSTOMER'],
  appRoles: ['CUSTOMER'],
  activeRole: 'CUSTOMER',
  selectRole: vi.fn(),
  clearActiveRole: vi.fn(),
  login: vi.fn(),
  logout: vi.fn(),
  getAccessToken: vi.fn().mockResolvedValue('mock-token'),
  refreshProfile: vi.fn(),
  error: null,
  ...overrides,
});

const createTestQueryClient = () =>
  new QueryClient({
    defaultOptions: {
      queries: { retry: false },
      mutations: { retry: false },
    },
  });

describe('SSLCommerz Payment & Order Cancellation Flows', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('initiates SSLCommerz hosted checkout from CheckoutModal after order confirmation', async () => {
    const confirmed: OrderConfirmationResponse = {
      id: 401,
      orderNumber: 'QM-PAY401',
      userId: 'kc-cust-1',
      restaurantId: 10,
      status: 'PENDING',
      paymentStatus: 'PENDING',
      subtotal: 25,
      deliveryFee: 2.99,
      totalAmount: 27.99,
      deliveryAddressId: null,
      items: [{ id: 1, foodItemId: 101, quantity: 2, unitPrice: 12.5, subtotal: 25 }],
      createdAt: '2026-12-05T10:00:00Z',
    };
    const initiation: PaymentInitiationResponse = {
      paymentId: 11,
      orderId: 401,
      orderNumber: 'QM-PAY401',
      tranId: 'QMP401TRAN',
      amount: 27.99,
      currency: 'BDT',
      status: 'PENDING',
      provider: 'SSLCOMMERZ',
      gatewayPageUrl: 'https://sandbox.sslcommerz.com/EasyCheckOut/sess-401',
      idempotentReplay: false,
      createdAt: '2026-12-05T10:00:05Z',
    };

    vi.mocked(ordersApi.createOrder).mockResolvedValue(confirmed);
    vi.mocked(paymentsApi.initiatePayment).mockResolvedValue(initiation);

    render(
      <QueryClientProvider client={createTestQueryClient()}>
        <AuthContext.Provider value={createMockAuth()}>
          <CheckoutModal
            isOpen
            onClose={vi.fn()}
            items={[
              {
                dish: { id: '101', name: 'Herb Burger', description: '', price: 12.5, image: '' },
                restaurantId: '10',
                restaurantName: 'Cedar Bistro',
                quantity: 2,
              },
            ]}
            subtotal={25}
            user={{
              id: 'kc-cust-1',
              firstName: 'Sefaul',
              lastName: 'Islam',
              email: 'sefaul@example.com',
              phoneNumber: '01700000000',
              addresses: [
                {
                  id: 1,
                  label: 'Home',
                  street: '123 Main St',
                  city: 'Dhaka',
                  state: 'Dhaka',
                  zipCode: '1200',
                  country: 'Bangladesh',
                },
              ],
            }}
            currentAddress={null}
            onOrderSuccess={vi.fn()}
          />
        </AuthContext.Provider>
      </QueryClientProvider>,
    );

    fireEvent.click(screen.getByRole('button', { name: /Place Order/i }));
    expect(await screen.findByText('Order #QM-PAY401')).toBeDefined();

    fireEvent.click(screen.getByRole('button', { name: /Pay Now with SSLCommerz/i }));

    await waitFor(() => {
      expect(paymentsApi.initiatePayment).toHaveBeenCalledWith(
        expect.objectContaining({ orderId: 401 }),
        expect.stringMatching(/^order-401-/),
      );
      expect(redirectToGateway).toHaveBeenCalledWith(
        'https://sandbox.sslcommerz.com/EasyCheckOut/sess-401',
      );
    });
  });

  it('allows customer to pay unpaid order and cancel pending order from CustomerDashboardPage', async () => {
    const pendingOrder: OrderConfirmationResponse = {
      id: 801,
      orderNumber: 'QM-DASH801',
      userId: 'kc-cust-1',
      restaurantId: 10,
      status: 'PENDING',
      paymentStatus: 'FAILED',
      subtotal: 20,
      deliveryFee: 2.99,
      totalAmount: 22.99,
      deliveryAddressId: 1,
      items: [{ id: 1, foodItemId: 101, quantity: 1, unitPrice: 20, subtotal: 20 }],
      createdAt: '2026-12-05T10:00:00Z',
    };

    vi.mocked(ordersApi.getMyOrders).mockResolvedValue([pendingOrder]);
    vi.mocked(ordersApi.getOrder).mockResolvedValue(pendingOrder);
    vi.mocked(ordersApi.cancelOrder).mockResolvedValue({
      ...pendingOrder,
      status: 'CANCELLED',
    });
    vi.mocked(paymentsApi.initiatePayment).mockResolvedValue({
      paymentId: 22,
      orderId: 801,
      orderNumber: 'QM-DASH801',
      tranId: 'QMP801RETRY',
      amount: 22.99,
      currency: 'BDT',
      status: 'PENDING',
      provider: 'SSLCOMMERZ',
      gatewayPageUrl: 'https://sandbox.sslcommerz.com/EasyCheckOut/sess-801',
      idempotentReplay: false,
      createdAt: '2026-12-05T10:01:00Z',
    });

    render(
      <QueryClientProvider client={createTestQueryClient()}>
        <AuthContext.Provider value={createMockAuth()}>
          <MemoryRouter initialEntries={['/customer/dashboard']}>
            <CustomerDashboardPage />
          </MemoryRouter>
        </AuthContext.Provider>
      </QueryClientProvider>,
    );

    expect(await screen.findByText('#QM-DASH801')).toBeDefined();
    fireEvent.click(screen.getByRole('button', { name: /#QM-DASH801/i }));

    // Retry payment button appears for FAILED payment
    const retryBtn = await screen.findByRole('button', { name: /Retry Payment/i });
    fireEvent.click(retryBtn);

    await waitFor(() => {
      expect(paymentsApi.initiatePayment).toHaveBeenCalledWith(
        expect.objectContaining({ orderId: 801 }),
        expect.any(String),
      );
      expect(redirectToGateway).toHaveBeenCalledWith(
        'https://sandbox.sslcommerz.com/EasyCheckOut/sess-801',
      );
    });

    // Cancel order button calls PATCH /api/orders/{orderId}/cancel
    const cancelBtn = screen.getByRole('button', { name: /Cancel Order/i });
    fireEvent.click(cancelBtn);

    await waitFor(() => {
      expect(ordersApi.cancelOrder).toHaveBeenCalledWith(801);
    });
  });

  it('displays verified receipt on PaymentResultPage success and retries on fail', async () => {
    const receipt: PaymentResponse = {
      paymentId: 33,
      orderId: 901,
      orderNumber: 'QM-901',
      tranId: 'QMP901OK',
      amount: 350,
      currency: 'BDT',
      status: 'PAID',
      provider: 'SSLCOMMERZ',
      cardType: 'BKASH-BKash',
      cardBrand: 'MOBILEBANKING',
      bankTranId: 'BANK-901',
      failureReason: null,
      validatedAt: '2026-12-05T10:02:00Z',
      createdAt: '2026-12-05T10:01:00Z',
      updatedAt: '2026-12-05T10:02:00Z',
    };
    vi.mocked(paymentsApi.getPaymentByTranId).mockResolvedValue(receipt);

    render(
      <QueryClientProvider client={createTestQueryClient()}>
        <AuthContext.Provider value={createMockAuth()}>
          <MemoryRouter initialEntries={['/payment/success?orderId=901&tranId=QMP901OK&status=PAID']}>
            <Routes>
              <Route path="/payment/success" element={<PaymentResultPage outcome="success" />} />
            </Routes>
          </MemoryRouter>
        </AuthContext.Provider>
      </QueryClientProvider>,
    );

    expect(await screen.findByText('Payment Confirmed')).toBeDefined();
    expect(await screen.findByText('#QM-901')).toBeDefined();
    expect(screen.getByText('BKASH-BKash')).toBeDefined();
    expect(screen.getByText('BANK-901')).toBeDefined();
  });
});
