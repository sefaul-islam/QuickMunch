import { API_BASE_URL, apiClient } from './client';
import { API_ENDPOINTS } from './endpoints';
import type {
  DeliveryResponse,
  DeliveryStatus,
  DeliveryTrackingResponse,
  LiveTrackingUpdate,
  RiderResponse,
  RiderStatus,
  UpdateRiderLocationRequest,
  UpsertRiderProfileRequest,
} from './types/delivery';

export const deliveriesApi = {
  getMyRiderProfile: async (): Promise<RiderResponse> => {
    const response = await apiClient.get<RiderResponse>(API_ENDPOINTS.DELIVERIES.RIDERS.ME);
    return response.data;
  },

  upsertMyRiderProfile: async (payload: UpsertRiderProfileRequest): Promise<RiderResponse> => {
    const response = await apiClient.post<RiderResponse>(API_ENDPOINTS.DELIVERIES.RIDERS.ME, payload);
    return response.data;
  },

  updateMyShiftStatus: async (status: RiderStatus): Promise<RiderResponse> => {
    const response = await apiClient.patch<RiderResponse>(
      API_ENDPOINTS.DELIVERIES.RIDERS.ME_STATUS,
      { status },
    );
    return response.data;
  },

  updateMyLocation: async (payload: UpdateRiderLocationRequest): Promise<RiderResponse> => {
    const response = await apiClient.post<RiderResponse>(
      API_ENDPOINTS.DELIVERIES.RIDERS.ME_LOCATION,
      payload,
    );
    return response.data;
  },

  getAvailableDeliveries: async (): Promise<DeliveryResponse[]> => {
    const response = await apiClient.get<DeliveryResponse[]>(API_ENDPOINTS.DELIVERIES.AVAILABLE);
    return response.data;
  },

  getMyRiderDeliveries: async (): Promise<DeliveryResponse[]> => {
    const response = await apiClient.get<DeliveryResponse[]>(API_ENDPOINTS.DELIVERIES.RIDER_ME);
    return response.data;
  },

  acceptDelivery: async (deliveryId: number | string): Promise<DeliveryResponse> => {
    const response = await apiClient.post<DeliveryResponse>(
      API_ENDPOINTS.DELIVERIES.ACCEPT(deliveryId),
    );
    return response.data;
  },

  updateDeliveryStatus: async (
    deliveryId: number | string,
    status: DeliveryStatus,
    reason?: string,
  ): Promise<DeliveryResponse> => {
    const response = await apiClient.patch<DeliveryResponse>(
      API_ENDPOINTS.DELIVERIES.STATUS(deliveryId),
      { status, reason },
    );
    return response.data;
  },

  getTrackingByOrderId: async (orderId: number | string): Promise<DeliveryTrackingResponse> => {
    const response = await apiClient.get<DeliveryTrackingResponse>(
      API_ENDPOINTS.DELIVERIES.TRACKING_BY_ORDER(orderId),
    );
    return response.data;
  },

  getTrackingByDeliveryId: async (
    deliveryId: number | string,
  ): Promise<DeliveryTrackingResponse> => {
    const response = await apiClient.get<DeliveryTrackingResponse>(
      API_ENDPOINTS.DELIVERIES.TRACKING_BY_ID(deliveryId),
    );
    return response.data;
  },
};

export interface TrackingStreamCallbacks {
  onSnapshot?: (snapshot: DeliveryTrackingResponse) => void;
  onUpdate?: (update: LiveTrackingUpdate) => void;
  onConnectionChange?: (connected: boolean) => void;
}

/**
 * Subscribes to Server-Sent Events (SSE) for real-time GPS rider tracking using
 * Bearer token authentication (avoiding sensitive tokens in URL query parameters).
 */
export function subscribeToOrderTrackingStream(
  orderId: number | string,
  getAccessToken: () => Promise<string | null>,
  callbacks: TrackingStreamCallbacks,
): () => void {
  const controller = new AbortController();

  const start = async () => {
    try {
      const token = await getAccessToken();
      if (!token || controller.signal.aborted) return;

      const base = API_BASE_URL.replace(/\/$/, '');
      const url = `${base}${API_ENDPOINTS.DELIVERIES.STREAM_BY_ORDER(orderId)}`;
      const response = await fetch(url, {
        method: 'GET',
        headers: {
          Authorization: `Bearer ${token}`,
          Accept: 'text/event-stream',
        },
        signal: controller.signal,
      });

      if (!response.ok || !response.body) {
        callbacks.onConnectionChange?.(false);
        return;
      }

      callbacks.onConnectionChange?.(true);
      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';

      while (!controller.signal.aborted) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });

        const frames = buffer.split('\n\n');
        buffer = frames.pop() ?? '';

        for (const frame of frames) {
          let eventName = 'message';
          const dataLines: string[] = [];

          for (const line of frame.split('\n')) {
            if (line.startsWith('event:')) {
              eventName = line.slice(6).trim();
            } else if (line.startsWith('data:')) {
              dataLines.push(line.slice(5).trim());
            }
          }

          if (dataLines.length === 0) continue;
          const rawJson = dataLines.join('\n');
          try {
            const parsed = JSON.parse(rawJson);
            if (eventName === 'tracking-snapshot') {
              callbacks.onSnapshot?.(parsed as DeliveryTrackingResponse);
            } else if (eventName === 'location-update' || eventName === 'status-update') {
              callbacks.onUpdate?.(parsed as LiveTrackingUpdate);
            }
          } catch {
            // Ignore heartbeat or non-JSON comment frames
          }
        }
      }
    } catch {
      if (!controller.signal.aborted) {
        callbacks.onConnectionChange?.(false);
      }
    }
  };

  void start();

  return () => {
    controller.abort();
    callbacks.onConnectionChange?.(false);
  };
}
