import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { restaurantApplicationsApi } from '../../api/restaurantApplications';
import { ApiError } from '../../api/apiError';
import { queryKeys } from './queryKeys';
import { useAuth } from '../useAuth';
import type {
  AdminApplicationListParams,
  PageResponse,
  RestaurantApplicationResponse,
  SubmitRestaurantApplicationRequest,
  UpdateApplicationStatusRequest,
} from '../../api/types/restaurantApplication';

/**
 * Customer: Fetches the authenticated user's own restaurant application.
 * Treats HTTP 404 (not yet applied) as null instead of retrying or failing.
 */
export function useMyRestaurantApplicationQuery(enabled = true) {
  const { isAuthenticated, user } = useAuth();

  return useQuery<RestaurantApplicationResponse | null, ApiError>({
    queryKey: queryKeys.restaurantApplications.me(String(user?.id ?? 'current')),
    queryFn: async () => {
      try {
        return await restaurantApplicationsApi.getMyRestaurantApplication();
      } catch (err) {
        if (err instanceof ApiError && err.status === 404) {
          return null;
        }
        throw err;
      }
    },
    enabled: isAuthenticated && enabled,
    staleTime: 30000,
  });
}

/**
 * Customer: Submits a new restaurant application and updates/invalidates the user's application query.
 */
export function useSubmitRestaurantApplicationMutation() {
  const queryClient = useQueryClient();
  const { user } = useAuth();

  return useMutation<RestaurantApplicationResponse, ApiError, SubmitRestaurantApplicationRequest>({
    mutationFn: (payload) => restaurantApplicationsApi.submitRestaurantApplication(payload),
    onSuccess: (created) => {
      queryClient.setQueryData(
        queryKeys.restaurantApplications.me(String(user?.id ?? 'current')),
        created,
      );
      queryClient.invalidateQueries({ queryKey: queryKeys.restaurantApplications.all() });
    },
  });
}

/**
 * Admin: Fetches paginated, sorted, status-filtered applications.
 */
export function useAdminRestaurantApplicationsQuery(params: AdminApplicationListParams) {
  const { isAuthenticated } = useAuth();

  return useQuery<PageResponse<RestaurantApplicationResponse>, ApiError>({
    queryKey: queryKeys.restaurantApplications.adminList({
      status: params.status ?? 'ALL',
      page: params.page ?? 0,
      size: params.size ?? 10,
      sort: params.sort ?? 'createdAt,desc',
    }),
    queryFn: () => restaurantApplicationsApi.getRestaurantApplications(params),
    enabled: isAuthenticated,
    staleTime: 15000,
  });
}

/**
 * Admin: Fetches details for a single application by ID.
 */
export function useAdminRestaurantApplicationDetailQuery(applicationId?: number | string | null) {
  const { isAuthenticated } = useAuth();

  return useQuery<RestaurantApplicationResponse, ApiError>({
    queryKey: queryKeys.restaurantApplications.adminDetail(applicationId ?? ''),
    queryFn: () => restaurantApplicationsApi.getRestaurantApplicationById(applicationId!),
    enabled: isAuthenticated && Boolean(applicationId),
    staleTime: 15000,
  });
}

/**
 * Admin: Moves PENDING application to UNDER_REVIEW.
 */
export function useMarkApplicationUnderReviewMutation() {
  const queryClient = useQueryClient();

  return useMutation<RestaurantApplicationResponse, ApiError, number | string>({
    mutationFn: (id) => restaurantApplicationsApi.markApplicationUnderReview(id),
    onSuccess: (updated) => {
      queryClient.setQueryData(
        queryKeys.restaurantApplications.adminDetail(updated.id),
        updated,
      );
      queryClient.invalidateQueries({ queryKey: queryKeys.restaurantApplications.adminLists() });
    },
  });
}

/**
 * Admin: Approves or rejects an application.
 */
export function useUpdateApplicationStatusMutation() {
  const queryClient = useQueryClient();

  return useMutation<
    RestaurantApplicationResponse,
    ApiError,
    { id: number | string; data: UpdateApplicationStatusRequest }
  >({
    mutationFn: ({ id, data }) => restaurantApplicationsApi.updateApplicationStatus(id, data),
    onSuccess: (updated) => {
      queryClient.setQueryData(
        queryKeys.restaurantApplications.adminDetail(updated.id),
        updated,
      );
      queryClient.invalidateQueries({ queryKey: queryKeys.restaurantApplications.adminLists() });
      queryClient.invalidateQueries({ queryKey: queryKeys.restaurants.all() });
    },
    onError: (err, variables) => {
      // HTTP 502 means approval + restaurant creation committed, while Keycloak role sync is pending.
      if (err.status === 502) {
        queryClient.invalidateQueries({
          queryKey: queryKeys.restaurantApplications.adminDetail(variables.id),
        });
        queryClient.invalidateQueries({ queryKey: queryKeys.restaurantApplications.adminLists() });
        queryClient.invalidateQueries({ queryKey: queryKeys.restaurants.all() });
      }
    },
  });
}

/**
 * Admin: Retries Keycloak role assignment for an approved application.
 */
export function useReconcileApplicationRoleMutation() {
  const queryClient = useQueryClient();

  return useMutation<RestaurantApplicationResponse, ApiError, number | string>({
    mutationFn: (id) => restaurantApplicationsApi.reconcileApplicationRole(id),
    onSuccess: (updated) => {
      queryClient.setQueryData(
        queryKeys.restaurantApplications.adminDetail(updated.id),
        updated,
      );
      queryClient.invalidateQueries({ queryKey: queryKeys.restaurantApplications.adminLists() });
    },
  });
}
