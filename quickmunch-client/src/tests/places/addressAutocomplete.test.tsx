import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AddressAutocompleteInput } from '../../components/ui/AddressAutocompleteInput';
import { CheckoutModal } from '../../components/food/CheckoutModal';
import { LocationModal } from '../../components/food/LocationModal';
import { RestaurantModal } from '../../features/owner/components/RestaurantModal';
import { placesApi, type PlaceSuggestion } from '../../api/places';
import { ordersApi } from '../../api/orders';
import type { OrderConfirmationResponse } from '../../api/types/order';

vi.mock('../../api/places', () => ({
  placesApi: {
    autocomplete: vi.fn(),
    getDetails: vi.fn(),
    geocode: vi.fn(),
    reverseGeocode: vi.fn(),
  },
}));

vi.mock('../../api/orders', () => ({
  ordersApi: {
    createOrder: vi.fn(),
    getMyOrders: vi.fn(),
    getOrderById: vi.fn(),
    getRestaurantOrders: vi.fn(),
    cancelOrder: vi.fn(),
    updateOrderStatus: vi.fn(),
    getCart: vi.fn(),
    addToCart: vi.fn(),
    updateCartItem: vi.fn(),
    removeCartItem: vi.fn(),
    clearCart: vi.fn(),
  },
}));

function renderWithQueryClient(ui: React.ReactElement) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>);
}

const GOOGLE_PREDICTION: PlaceSuggestion = {
  placeId: 'ChIJGulshan2',
  provider: 'google',
  displayName: '14 Road 71, Gulshan 2, Dhaka 1212, Bangladesh',
  mainText: '14 Road 71, Gulshan 2',
  secondaryText: 'Dhaka 1212, Bangladesh',
  latitude: null,
  longitude: null,
};

const GOOGLE_DETAILS: PlaceSuggestion = {
  placeId: 'ChIJGulshan2',
  provider: 'google',
  displayName: '14 Road 71, Gulshan 2, Dhaka 1212, Bangladesh',
  mainText: '14 Road 71, Gulshan 2',
  secondaryText: 'Dhaka 1212, Bangladesh',
  street: '14 Road 71',
  city: 'Dhaka',
  state: 'DH',
  postalCode: '1212',
  country: 'Bangladesh',
  latitude: 23.7945123,
  longitude: 90.4143219,
};

describe('Address Autocomplete & Coordinate Capture', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('fetches Google Maps suggestions and resolves place details to exact lat/lng on selection', async () => {
    vi.mocked(placesApi.autocomplete).mockResolvedValue([GOOGLE_PREDICTION]);
    vi.mocked(placesApi.getDetails).mockResolvedValue(GOOGLE_DETAILS);

    const onSelectPlace = vi.fn();
    const Wrapper: React.FC = () => {
      const [val, setVal] = React.useState('');
      const [lat, setLat] = React.useState<number | null>(null);
      const [lng, setLng] = React.useState<number | null>(null);
      return (
        <AddressAutocompleteInput
          ariaLabel="Search address"
          debounceMs={10}
          value={val}
          onChange={setVal}
          latitude={lat}
          longitude={lng}
          onSelectPlace={(place) => {
            setVal(place.displayName);
            setLat(place.latitude ?? null);
            setLng(place.longitude ?? null);
            onSelectPlace(place);
          }}
        />
      );
    };

    render(<Wrapper />);
    const input = screen.getByRole('combobox', { name: /search address/i });
    fireEvent.change(input, { target: { value: 'Gulshan 2' } });

    const option = await screen.findByText('14 Road 71, Gulshan 2');
    expect(screen.getByText('Powered by Google Maps')).toBeTruthy();

    fireEvent.mouseDown(option);

    await waitFor(() => {
      expect(placesApi.getDetails).toHaveBeenCalledWith('ChIJGulshan2', expect.any(String));
      expect(onSelectPlace).toHaveBeenCalledWith(GOOGLE_DETAILS);
    });

    expect(await screen.findByText(/23\.79451, 90\.41432/)).toBeTruthy();
  });

  it('auto-fills address fields and submits exact lat/lng in CheckoutModal', async () => {
    vi.mocked(placesApi.autocomplete).mockResolvedValue([GOOGLE_DETAILS]);
    const mockOrder: OrderConfirmationResponse = {
      id: 901,
      orderNumber: 'QM-901',
      userId: 'kc-1',
      restaurantId: 10,
      status: 'PENDING',
      paymentStatus: 'PENDING',
      subtotal: 18,
      deliveryFee: 2.99,
      totalAmount: 20.99,
      deliveryAddressId: null,
      items: [],
      createdAt: new Date().toISOString(),
    };
    vi.mocked(ordersApi.createOrder).mockResolvedValue(mockOrder);

    renderWithQueryClient(
      <CheckoutModal
        isOpen
        onClose={vi.fn()}
        items={[
          {
            dish: { id: '1', name: 'Pasta', description: '', price: 18, image: '' },
            restaurantId: '10',
            restaurantName: 'Hearth',
            quantity: 1,
          },
        ]}
        subtotal={18}
        user={{
          id: 1,
          firstName: 'Nadia',
          lastName: 'Karim',
          email: 'nadia@example.com',
          phoneNumber: '+8801711111111',
          addresses: [],
        }}
        currentAddress={null}
        onOrderSuccess={vi.fn()}
      />,
    );

    const searchBox = screen.getByLabelText(/search delivery location/i);
    fireEvent.change(searchBox, { target: { value: 'Road 71' } });

    const suggestion = await screen.findByText('14 Road 71, Gulshan 2');
    fireEvent.mouseDown(suggestion);

    await waitFor(() => {
      expect(screen.getByDisplayValue('14 Road 71')).toBeTruthy();
      expect(screen.getByDisplayValue('Dhaka')).toBeTruthy();
      expect(screen.getByDisplayValue('1212')).toBeTruthy();
    });

    fireEvent.click(screen.getByRole('button', { name: /place order/i }));

    await waitFor(() => {
      expect(ordersApi.createOrder).toHaveBeenCalledWith(
        expect.objectContaining({
          deliveryAddress: expect.objectContaining({
            street: '14 Road 71',
            city: 'Dhaka',
            postalCode: '1212',
            latitude: 23.7945123,
            longitude: 90.4143219,
          }),
        }),
      );
    });
  });

  it('captures restaurant pickup coordinates via autocomplete in RestaurantModal', async () => {
    vi.mocked(placesApi.autocomplete).mockResolvedValue([GOOGLE_DETAILS]);
    const onSubmit = vi.fn().mockResolvedValue(undefined);

    render(
      <RestaurantModal
        isOpen
        onClose={vi.fn()}
        onSubmit={onSubmit}
      />,
    );

    fireEvent.change(screen.getByPlaceholderText(/hearth & stone/i), {
      target: { value: 'Saffron Grill' },
    });
    fireEvent.change(screen.getByPlaceholderText(/\+1 \(555\)/i), {
      target: { value: '+8801722222222' },
    });

    const addressInput = screen.getByLabelText(/kitchen address/i);
    fireEvent.change(addressInput, { target: { value: 'Gulshan 2' } });

    const suggestion = await screen.findByText('14 Road 71, Gulshan 2');
    fireEvent.mouseDown(suggestion);

    fireEvent.click(screen.getByRole('button', { name: /create restaurant/i }));

    await waitFor(() => {
      expect(onSubmit).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'Saffron Grill',
          address: '14 Road 71, Gulshan 2, Dhaka 1212, Bangladesh',
          latitude: 23.7945123,
          longitude: 90.4143219,
        }),
        undefined,
      );
    });
  });

  it('sets delivery location with pinned GPS coordinates in LocationModal', async () => {
    vi.mocked(placesApi.autocomplete).mockResolvedValue([GOOGLE_DETAILS]);
    const onSelectAddress = vi.fn();

    render(
      <LocationModal
        isOpen
        onClose={vi.fn()}
        addresses={[]}
        currentAddress={null}
        onSelectAddress={onSelectAddress}
      />,
    );

    const searchInput = screen.getByLabelText(/search address or landmark/i);
    fireEvent.change(searchInput, { target: { value: 'Gulshan' } });

    const suggestion = await screen.findByText('14 Road 71, Gulshan 2');
    fireEvent.mouseDown(suggestion);

    fireEvent.click(screen.getByRole('button', { name: /set delivery location/i }));

    expect(onSelectAddress).toHaveBeenCalledWith(
      expect.objectContaining({
        street: '14 Road 71',
        city: 'Dhaka',
        postalCode: '1212',
        latitude: 23.7945123,
        longitude: 90.4143219,
      }),
    );
  });
});
