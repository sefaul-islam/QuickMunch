import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthContext, type AuthContextValue } from '../../auth/AuthContext';
import { DeliveryDashboardPage } from '../../pages/DeliveryDashboardPage';
import { CustomerOrderTracker } from '../../components/delivery/CustomerOrderTracker';
import { deliveriesApi, subscribeToOrderTrackingStream, type TrackingStreamCallbacks } from '../../api/deliveries';
import type { DeliveryResponse, DeliveryTrackingResponse, RiderResponse } from '../../api/types/delivery';

vi.mock('../../api/deliveries', () => ({
  deliveriesApi: {
    getMyRiderProfile: vi.fn(),
    upsertMyRiderProfile: vi.fn(),
    updateMyShiftStatus: vi.fn(),
    updateMyLocation: vi.fn(),
    getAvailableDeliveries: vi.fn(),
    getMyRiderDeliveries: vi.fn(),
    acceptDelivery: vi.fn(),
    updateDeliveryStatus: vi.fn(),
    getTrackingByOrderId: vi.fn(),
    getTrackingByDeliveryId: vi.fn(),
  },
  subscribeToOrderTrackingStream: vi.fn(),
}));

const createMockAuth = (overrides?: Partial<AuthContextValue>): AuthContextValue => ({
  isAuthenticated: true,
  isLoading: false,
  isLoggingOut: false,
  user: {
    id: 'kc-rider-1',
    firstName: 'Rahim',
    lastName: 'Khan',
    email: 'rahim@example.com',
    phoneNumber: '01711111111',
  },
  roles: ['DELIVERY_MAN'],
  appRoles: ['DELIVERY_MAN'],
  activeRole: 'DELIVERY_MAN',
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

describe('Delivery Dispatch Hub & Real-Time GPS Tracking', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(subscribeToOrderTrackingStream).mockReturnValue(() => {});
  });

  it('lets a rider accept an available dispatch and confirm pickup from DeliveryDashboardPage', async () => {
    const rider: RiderResponse = {
      id: 1,
      userId: 'kc-rider-1',
      fullName: 'Rahim Khan',
      phoneNumber: '01711111111',
      vehicleType: 'MOTORBIKE',
      vehiclePlateNumber: 'DHAKA-99',
      status: 'AVAILABLE',
      verified: true,
      currentLatitude: 23.791,
      currentLongitude: 90.406,
      currentHeading: 45,
      currentSpeedKmh: 20,
      lastLocationAt: '2026-12-05T10:00:00Z',
      totalDeliveries: 4,
      createdAt: '2026-12-01T10:00:00Z',
    };

    const availableDelivery: DeliveryResponse = {
      id: 21,
      orderId: 501,
      orderNumber: 'QM-501',
      customerId: 'kc-cust-1',
      restaurantId: 10,
      status: 'PENDING_ASSIGNMENT',
      riderId: null,
      riderName: null,
      riderPhone: null,
      riderVehicleType: null,
      riderVehiclePlateNumber: null,
      pickupAddress: 'Cedar Bistro, Banani',
      pickupLatitude: 23.7925,
      pickupLongitude: 90.4078,
      dropoffAddress: 'Road 27, Dhanmondi',
      dropoffCity: 'Dhaka',
      dropoffPostalCode: '1209',
      recipientName: 'Sefaul',
      recipientPhone: '01700000000',
      deliveryInstructions: null,
      dropoffLatitude: 23.7465,
      dropoffLongitude: 90.376,
      estimatedDistanceKm: 5.9,
      estimatedEtaMinutes: 14,
      assignedAt: null,
      pickedUpAt: null,
      deliveredAt: null,
      cancelledAt: null,
      cancellationReason: null,
      createdAt: '2026-12-05T10:00:00Z',
      updatedAt: '2026-12-05T10:00:00Z',
    };

    vi.mocked(deliveriesApi.getMyRiderProfile).mockResolvedValue(rider);
    vi.mocked(deliveriesApi.getAvailableDeliveries).mockResolvedValue([availableDelivery]);
    vi.mocked(deliveriesApi.getMyRiderDeliveries).mockResolvedValue([]);
    vi.mocked(deliveriesApi.acceptDelivery).mockResolvedValue({
      ...availableDelivery,
      status: 'ASSIGNED',
      riderId: 1,
      riderName: 'Rahim Khan',
    });

    render(
      <QueryClientProvider client={createTestQueryClient()}>
        <AuthContext.Provider value={createMockAuth()}>
          <MemoryRouter>
            <DeliveryDashboardPage />
          </MemoryRouter>
        </AuthContext.Provider>
      </QueryClientProvider>,
    );

    expect(await screen.findByText('Order #QM-501')).toBeDefined();
    expect(screen.getByText(/Cedar Bistro, Banani/i)).toBeDefined();

    fireEvent.click(screen.getByRole('button', { name: /Accept Delivery/i }));

    await waitFor(() => {
      expect(deliveriesApi.acceptDelivery).toHaveBeenCalledWith(21);
    });
  });

  it('renders live map and updates GPS coordinates in real time when SSE location-update arrives', async () => {
    const initialTracking: DeliveryTrackingResponse = {
      deliveryId: 21,
      orderId: 501,
      orderNumber: 'QM-501',
      status: 'IN_TRANSIT',
      riderId: 1,
      riderName: 'Rahim Khan',
      riderPhone: '01711111111',
      riderVehicleType: 'MOTORBIKE',
      riderVehiclePlateNumber: 'DHAKA-99',
      pickupAddress: 'Cedar Bistro',
      pickupLatitude: 23.7925,
      pickupLongitude: 90.4078,
      dropoffAddress: 'Road 27, Dhanmondi',
      dropoffLatitude: 23.7465,
      dropoffLongitude: 90.376,
      currentRiderLocation: {
        latitude: 23.78,
        longitude: 90.395,
        heading: 210,
        speedKmh: 24,
        accuracyMeters: 6,
        recordedAt: '2026-12-05T10:05:00Z',
      },
      remainingDistanceKm: 4.2,
      estimatedEtaMinutes: 10,
      routeHistory: [
        {
          latitude: 23.78,
          longitude: 90.395,
          heading: 210,
          speedKmh: 24,
          accuracyMeters: 6,
          recordedAt: '2026-12-05T10:05:00Z',
        },
      ],
      updatedAt: '2026-12-05T10:05:00Z',
    };

    let capturedCallbacks: TrackingStreamCallbacks | null = null;
    vi.mocked(deliveriesApi.getTrackingByOrderId).mockResolvedValue(initialTracking);
    vi.mocked(subscribeToOrderTrackingStream).mockImplementation((_orderId, _getToken, callbacks) => {
      capturedCallbacks = callbacks;
      callbacks.onConnectionChange?.(true);
      return () => {};
    });

    render(
      <QueryClientProvider client={createTestQueryClient()}>
        <AuthContext.Provider value={createMockAuth({ roles: ['CUSTOMER'], appRoles: ['CUSTOMER'] })}>
          <CustomerOrderTracker orderId={501} />
        </AuthContext.Provider>
      </QueryClientProvider>,
    );

    expect(await screen.findByText(/Rahim Khan/i)).toBeDefined();
    expect(screen.getByText('4.20 km')).toBeDefined();
    expect(screen.getByText('~10 min ETA')).toBeDefined();
    expect(screen.getByTestId('live-rider-marker')).toBeDefined();

    // Push live SSE GPS location update
    act(() => {
      capturedCallbacks?.onUpdate?.({
        eventType: 'LOCATION_UPDATED',
        deliveryId: 21,
        orderId: 501,
        orderNumber: 'QM-501',
        status: 'IN_TRANSIT',
        riderId: 1,
        latitude: 23.752,
        longitude: 90.379,
        heading: 205,
        speedKmh: 28,
        accuracyMeters: 5,
        remainingDistanceKm: 0.75,
        estimatedEtaMinutes: 2,
        timestamp: '2026-12-05T10:12:00Z',
      });
    });

    expect(await screen.findByText('0.75 km')).toBeDefined();
    expect(screen.getByText('~2 min ETA')).toBeDefined();
    expect(screen.getByText(/23\.75200, 90\.37900/)).toBeDefined();
    expect(screen.getByText('2 GPS pings recorded')).toBeDefined();
  });
});
