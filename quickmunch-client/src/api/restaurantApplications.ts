import { apiClient } from './client';
import { API_ENDPOINTS } from './endpoints';
import type { UploadUrlRequest, UploadUrlResponse } from './types/restaurant';
import type {
  AdminApplicationListParams,
  PageResponse,
  RestaurantApplicationResponse,
  SubmitRestaurantApplicationRequest,
  UpdateApplicationStatusRequest,
} from './types/restaurantApplication';

export const restaurantApplicationsApi = {
  /**
   * Requests a presigned S3 upload URL for an applicant's restaurant logo
   * Endpoint: POST /api/restaurant-applications/logo/upload-url
   */
  getLogoUploadUrl: async (
    fileName: string,
    contentType: string,
  ): Promise<UploadUrlResponse> => {
    const payload: UploadUrlRequest = { fileName, contentType };
    const response = await apiClient.post<UploadUrlResponse>(
      API_ENDPOINTS.RESTAURANT_APPLICATIONS.LOGO_UPLOAD_URL,
      payload,
    );
    return response.data;
  },

  /**
   * Submits a new restaurant owner application for the authenticated CUSTOMER
   * Endpoint: POST /api/restaurant-applications
   */
  submitRestaurantApplication: async (
    payload: SubmitRestaurantApplicationRequest,
  ): Promise<RestaurantApplicationResponse> => {
    const response = await apiClient.post<RestaurantApplicationResponse>(
      API_ENDPOINTS.RESTAURANT_APPLICATIONS.BASE,
      payload,
    );
    return response.data;
  },

  /**
   * Retrieves the authenticated applicant's latest restaurant application
   * Endpoint: GET /api/restaurant-applications/me
   */
  getMyRestaurantApplication: async (): Promise<RestaurantApplicationResponse> => {
    const response = await apiClient.get<RestaurantApplicationResponse>(
      API_ENDPOINTS.RESTAURANT_APPLICATIONS.ME,
    );
    return response.data;
  },

  /**
   * Admin: Retrieves paginated/sorted/filtered restaurant applications
   * Endpoint: GET /api/admin/restaurant-applications
   */
  getRestaurantApplications: async (
    params: AdminApplicationListParams = {},
  ): Promise<PageResponse<RestaurantApplicationResponse>> => {
    const queryParams: Record<string, string | number> = {
      page: params.page ?? 0,
      size: params.size ?? 10,
      sort: params.sort ?? 'createdAt,desc',
    };
    if (params.status) {
      queryParams.status = params.status;
    }

    const response = await apiClient.get<PageResponse<RestaurantApplicationResponse>>(
      API_ENDPOINTS.ADMIN_RESTAURANT_APPLICATIONS.BASE,
      { params: queryParams },
    );
    return response.data;
  },

  /**
   * Admin: Retrieves details for a single restaurant application
   * Endpoint: GET /api/admin/restaurant-applications/{id}
   */
  getRestaurantApplicationById: async (
    id: number | string,
  ): Promise<RestaurantApplicationResponse> => {
    const response = await apiClient.get<RestaurantApplicationResponse>(
      API_ENDPOINTS.ADMIN_RESTAURANT_APPLICATIONS.BY_ID(id),
    );
    return response.data;
  },

  /**
   * Admin: Moves a PENDING application to UNDER_REVIEW
   * Endpoint: PATCH /api/admin/restaurant-applications/{id}/review
   */
  markApplicationUnderReview: async (
    id: number | string,
  ): Promise<RestaurantApplicationResponse> => {
    const response = await apiClient.patch<RestaurantApplicationResponse>(
      API_ENDPOINTS.ADMIN_RESTAURANT_APPLICATIONS.REVIEW(id),
    );
    return response.data;
  },

  /**
   * Admin: Approves or rejects a restaurant application
   * Endpoint: PATCH /api/admin/restaurant-applications/{id}/status
   */
  updateApplicationStatus: async (
    id: number | string,
    payload: UpdateApplicationStatusRequest,
  ): Promise<RestaurantApplicationResponse> => {
    const response = await apiClient.patch<RestaurantApplicationResponse>(
      API_ENDPOINTS.ADMIN_RESTAURANT_APPLICATIONS.STATUS(id),
      payload,
    );
    return response.data;
  },

  /**
   * Admin: Retries Keycloak RESTAURANT_OWNER role assignment for an approved application
   * Endpoint: POST /api/admin/restaurant-applications/{id}/reconcile-role
   */
  reconcileApplicationRole: async (
    id: number | string,
  ): Promise<RestaurantApplicationResponse> => {
    const response = await apiClient.post<RestaurantApplicationResponse>(
      API_ENDPOINTS.ADMIN_RESTAURANT_APPLICATIONS.RECONCILE_ROLE(id),
    );
    return response.data;
  },
};
