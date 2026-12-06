import { apiClient } from './client';
import { API_ENDPOINTS } from './endpoints';

export interface PlaceSuggestion {
  placeId: string;
  provider: string;
  displayName: string;
  mainText: string;
  secondaryText?: string | null;
  street?: string | null;
  city?: string | null;
  state?: string | null;
  postalCode?: string | null;
  country?: string | null;
  latitude?: number | null;
  longitude?: number | null;
}

export interface AutocompleteOptions {
  lat?: number;
  lng?: number;
  sessionToken?: string;
}

export const placesApi = {
  autocomplete: async (
    query: string,
    options?: AutocompleteOptions,
  ): Promise<PlaceSuggestion[]> => {
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      return [];
    }
    const response = await apiClient.get<PlaceSuggestion[]>(
      API_ENDPOINTS.DELIVERIES.PLACES.AUTOCOMPLETE,
      {
        params: {
          q: trimmed,
          ...(options?.lat != null && options?.lng != null
            ? { lat: options.lat, lng: options.lng }
            : {}),
          ...(options?.sessionToken ? { sessionToken: options.sessionToken } : {}),
        },
      },
    );
    return Array.isArray(response.data) ? response.data : [];
  },

  getDetails: async (
    placeId: string,
    sessionToken?: string,
  ): Promise<PlaceSuggestion | null> => {
    const response = await apiClient.get<PlaceSuggestion>(
      API_ENDPOINTS.DELIVERIES.PLACES.DETAILS,
      {
        params: {
          placeId,
          ...(sessionToken ? { sessionToken } : {}),
        },
      },
    );
    return response.data ?? null;
  },

  geocode: async (address: string): Promise<PlaceSuggestion | null> => {
    const trimmed = address.trim();
    if (!trimmed) return null;
    const response = await apiClient.get<PlaceSuggestion>(
      API_ENDPOINTS.DELIVERIES.PLACES.GEOCODE,
      {
        params: { address: trimmed },
      },
    );
    return response.data ?? null;
  },

  reverseGeocode: async (lat: number, lng: number): Promise<PlaceSuggestion | null> => {
    const response = await apiClient.get<PlaceSuggestion>(
      API_ENDPOINTS.DELIVERIES.PLACES.REVERSE,
      {
        params: { lat, lng },
      },
    );
    return response.data ?? null;
  },
};
