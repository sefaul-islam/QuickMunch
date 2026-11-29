import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthContext, type AuthContextValue } from '../../auth/AuthContext';
import { ProtectedRoute } from '../../auth/ProtectedRoute';
import { hasAdminRole, extractAppRoles } from '../../auth/jwt';
import { BecomeRestaurantOwnerPage } from '../../pages/BecomeRestaurantOwnerPage';
import { RestaurantApplicationStatusPage } from '../../pages/RestaurantApplicationStatusPage';
import { AdminRestaurantApplicationsPage } from '../../pages/AdminRestaurantApplicationsPage';
import { AdminRestaurantApplicationDetailPage } from '../../pages/AdminRestaurantApplicationDetailPage';
import { restaurantApplicationsApi } from '../../api/restaurantApplications';
import { restaurantsApi } from '../../api/restaurants';
import { ApiError } from '../../api/apiError';
import { queryClient as appQueryClient, clearUserServerCache } from '../../api/queryClient';
import { queryKeys } from '../../hooks/queries/queryKeys';
import type {
  RestaurantApplicationResponse,
  PageResponse,
} from '../../api/types/restaurantApplication';

vi.mock('../../api/restaurantApplications', () => ({
  restaurantApplicationsApi: {
    getLogoUploadUrl: vi.fn(),
    submitRestaurantApplication: vi.fn(),
    getMyRestaurantApplication: vi.fn(),
    getRestaurantApplications: vi.fn(),
    getRestaurantApplicationById: vi.fn(),
    markApplicationUnderReview: vi.fn(),
    updateApplicationStatus: vi.fn(),
    reconcileApplicationRole: vi.fn(),
  },
}));

vi.mock('../../api/restaurants', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/restaurants')>();
  return {
    ...actual,
    restaurantsApi: {
      ...actual.restaurantsApi,
      uploadFileToS3: vi.fn(),
    },
  };
});

const baseApplication: RestaurantApplicationResponse = {
  id: 42,
  applicantId: 'sub-customer-1',
  restaurantName: 'Saffron & Cedar',
  description: 'Wood-fired Mediterranean grill',
  address: '142 Elmwood Ave, Portland, OR',
  contactNumber: '+1 555-234-5678',
  email: 'kitchen@saffroncedar.com',
  cuisineType: 'Mediterranean',
  logoObjectKey: 'restaurant-applications/sub-customer-1/logo.png',
  status: 'PENDING',
  rejectionReason: null,
  reviewedBy: null,
  reviewedAt: null,
  restaurantId: null,
  roleAssigned: false,
  createdAt: '2026-11-28T10:00:00Z',
  updatedAt: '2026-11-28T10:00:00Z',
};

const createTestQueryClient = () =>
  new QueryClient({
    defaultOptions: {
      queries: { retry: false },
      mutations: { retry: false },
    },
  });

const buildAuth = (overrides: Partial<AuthContextValue> = {}): AuthContextValue => ({
  isAuthenticated: true,
  isLoading: false,
  isLoggingOut: false,
  user: {
    id: 'sub-customer-1',
    firstName: 'Lina',
    lastName: 'Vance',
    email: 'lina@example.com',
    addresses: [],
    roles: ['CUSTOMER'],
  },
  roles: ['CUSTOMER'],
  appRoles: ['CUSTOMER'],
  activeRole: 'CUSTOMER',
  selectRole: vi.fn(),
  clearActiveRole: vi.fn(),
  login: vi.fn().mockResolvedValue(undefined),
  logout: vi.fn().mockResolvedValue(undefined),
  getAccessToken: vi.fn().mockResolvedValue('mock-jwt'),
  refreshProfile: vi.fn().mockResolvedValue(undefined),
  refreshTokens: vi.fn().mockResolvedValue(['CUSTOMER']),
  error: null,
  ...overrides,
});

function renderWithProviders(
  ui: React.ReactElement,
  {
    auth = buildAuth(),
    initialEntries = ['/'],
    client = createTestQueryClient(),
  }: {
    auth?: AuthContextValue;
    initialEntries?: string[];
    client?: QueryClient;
  } = {}
) {
  return render(
    <QueryClientProvider client={client}>
      <AuthContext.Provider value={auth}>
        <MemoryRouter initialEntries={initialEntries}>{ui}</MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>
  );
}

describe('Restaurant Owner Application Workflow', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    if (!URL.createObjectURL) {
      URL.createObjectURL = vi.fn(() => 'blob:mock-preview');
    }
    if (!URL.revokeObjectURL) {
      URL.revokeObjectURL = vi.fn();
    }
  });

  describe('BecomeRestaurantOwnerPage', () => {
    it('validates required fields and uploads S3 logo before submitting application', async () => {
      vi.mocked(restaurantApplicationsApi.getMyRestaurantApplication).mockRejectedValueOnce(
        new ApiError({ message: 'Application not found', status: 404 })
      );
      vi.mocked(restaurantApplicationsApi.getLogoUploadUrl).mockResolvedValueOnce({
        uploadUrl: 'https://s3.mock.local/presigned-put',
        objectKey: 'restaurant-applications/sub-customer-1/new-logo.png',
      });
      vi.mocked(restaurantsApi.uploadFileToS3).mockResolvedValueOnce(undefined);
      vi.mocked(restaurantApplicationsApi.submitRestaurantApplication).mockResolvedValueOnce(
        baseApplication
      );

      renderWithProviders(
        <Routes>
          <Route path="/become-a-restaurant-owner" element={<BecomeRestaurantOwnerPage />} />
          <Route
            path="/restaurant-application/status"
            element={<div>Status Page Destination</div>}
          />
        </Routes>,
        { initialEntries: ['/become-a-restaurant-owner'] }
      );

      const submitBtn = await screen.findByRole('button', { name: /Submit Application/i });
      fireEvent.click(submitBtn);

      expect(await screen.findByText(/Restaurant name is required/i)).toBeTruthy();
      expect(restaurantApplicationsApi.submitRestaurantApplication).not.toHaveBeenCalled();

      fireEvent.change(screen.getByPlaceholderText(/Saffron & Cedar Kitchen/i), {
        target: { value: 'Saffron & Cedar' },
      });
      fireEvent.change(screen.getByPlaceholderText(/Mediterranean, Thai/i), {
        target: { value: 'Mediterranean' },
      });
      fireEvent.change(screen.getByPlaceholderText(/kitchen@example\.com/i), {
        target: { value: 'kitchen@saffroncedar.com' },
      });
      fireEvent.change(screen.getByPlaceholderText(/\+1 \(555\) 234-5678/i), {
        target: { value: '+1 555-234-5678' },
      });
      fireEvent.change(screen.getByPlaceholderText(/142 Elmwood Ave/i), {
        target: { value: '142 Elmwood Ave, Portland, OR' },
      });
      fireEvent.change(screen.getByPlaceholderText(/Tell reviewers about your dishes/i), {
        target: { value: 'Wood-fired Mediterranean grill' },
      });

      const fileInput = document.getElementById('restaurant-application-logo') as HTMLInputElement;
      const logoFile = new File(['png-bytes'], 'logo.png', { type: 'image/png' });
      fireEvent.change(fileInput, { target: { files: [logoFile] } });

      await waitFor(() => {
        expect(restaurantApplicationsApi.getLogoUploadUrl).toHaveBeenCalledWith(
          'logo.png',
          'image/png'
        );
        expect(restaurantsApi.uploadFileToS3).toHaveBeenCalledWith(
          'https://s3.mock.local/presigned-put',
          logoFile,
          expect.any(Function)
        );
      });

      fireEvent.click(screen.getByRole('button', { name: /Submit Application/i }));

      await waitFor(() => {
        expect(restaurantApplicationsApi.submitRestaurantApplication).toHaveBeenCalledWith({
          restaurantName: 'Saffron & Cedar',
          cuisineType: 'Mediterranean',
          email: 'kitchen@saffroncedar.com',
          contactNumber: '+1 555-234-5678',
          address: '142 Elmwood Ave, Portland, OR',
          description: 'Wood-fired Mediterranean grill',
          logoObjectKey: 'restaurant-applications/sub-customer-1/new-logo.png',
        });
      });

      expect(await screen.findByText('Status Page Destination')).toBeTruthy();
    });

    it('prevents duplicate submission when an active application already exists', async () => {
      vi.mocked(restaurantApplicationsApi.getMyRestaurantApplication).mockResolvedValueOnce({
        ...baseApplication,
        status: 'UNDER_REVIEW',
      });

      renderWithProviders(
        <Routes>
          <Route path="/become-a-restaurant-owner" element={<BecomeRestaurantOwnerPage />} />
        </Routes>,
        { initialEntries: ['/become-a-restaurant-owner'] }
      );

      expect(await screen.findByText(/Existing Application On File/i)).toBeTruthy();
      expect(screen.getByRole('button', { name: /View Application Status/i })).toBeTruthy();
      expect(screen.queryByRole('button', { name: /Submit Application/i })).toBeNull();
    });
  });

  describe('RestaurantApplicationStatusPage', () => {
    it('renders empty state CTA when customer has not applied yet', async () => {
      vi.mocked(restaurantApplicationsApi.getMyRestaurantApplication).mockRejectedValueOnce(
        new ApiError({ message: 'Application not found', status: 404 })
      );

      renderWithProviders(
        <Routes>
          <Route path="/restaurant-application/status" element={<RestaurantApplicationStatusPage />} />
        </Routes>,
        { initialEntries: ['/restaurant-application/status'] }
      );

      expect(await screen.findByText(/No Restaurant Application Found/i)).toBeTruthy();
      expect(
        screen.getByRole('button', { name: /Apply to Become a Restaurant Owner/i })
      ).toBeTruthy();
    });

    it('renders REJECTED feedback and reapply action', async () => {
      vi.mocked(restaurantApplicationsApi.getMyRestaurantApplication).mockResolvedValueOnce({
        ...baseApplication,
        status: 'REJECTED',
        rejectionReason: 'Business phone number could not be verified.',
        reviewedAt: '2026-11-28T12:00:00Z',
      });

      renderWithProviders(
        <Routes>
          <Route path="/restaurant-application/status" element={<RestaurantApplicationStatusPage />} />
        </Routes>,
        { initialEntries: ['/restaurant-application/status'] }
      );

      expect(
        await screen.findByText('Business phone number could not be verified.')
      ).toBeTruthy();
      expect(screen.getByRole('button', { name: /Submit New Application/i })).toBeTruthy();
    });

    it('refreshes Keycloak tokens, selects RESTAURANT_OWNER, and navigates to owner dashboard on approval', async () => {
      vi.mocked(restaurantApplicationsApi.getMyRestaurantApplication).mockResolvedValueOnce({
        ...baseApplication,
        status: 'APPROVED',
        restaurantId: 99,
        roleAssigned: true,
      });

      const refreshTokens = vi.fn().mockResolvedValue(['CUSTOMER', 'RESTAURANT_OWNER']);
      const selectRole = vi.fn();
      const auth = buildAuth({ refreshTokens, selectRole });

      renderWithProviders(
        <Routes>
          <Route path="/restaurant-application/status" element={<RestaurantApplicationStatusPage />} />
          <Route path="/owner/dashboard" element={<div>Owner Workspace Ready</div>} />
        </Routes>,
        { auth, initialEntries: ['/restaurant-application/status'] }
      );

      const openOwnerBtn = await screen.findByRole('button', { name: /Open Owner Dashboard/i });
      fireEvent.click(openOwnerBtn);

      await waitFor(() => {
        expect(refreshTokens).toHaveBeenCalledTimes(1);
        expect(selectRole).toHaveBeenCalledWith('RESTAURANT_OWNER');
      });

      expect(await screen.findByText('Owner Workspace Ready')).toBeTruthy();
    });

    it('prompts manual re-login without looping if refreshed token still lacks RESTAURANT_OWNER', async () => {
      vi.mocked(restaurantApplicationsApi.getMyRestaurantApplication).mockResolvedValueOnce({
        ...baseApplication,
        status: 'APPROVED',
        restaurantId: 99,
        roleAssigned: false,
      });

      const refreshTokens = vi.fn().mockResolvedValue(['CUSTOMER']);
      const login = vi.fn().mockResolvedValue(undefined);
      const auth = buildAuth({ refreshTokens, login });

      renderWithProviders(
        <Routes>
          <Route path="/restaurant-application/status" element={<RestaurantApplicationStatusPage />} />
        </Routes>,
        { auth, initialEntries: ['/restaurant-application/status'] }
      );

      const openOwnerBtn = await screen.findByRole('button', { name: /Open Owner Dashboard/i });
      fireEvent.click(openOwnerBtn);

      expect(
        await screen.findByText(/does not reflect the Restaurant Owner role yet/i)
      ).toBeTruthy();
      expect(login).not.toHaveBeenCalled();
    });
  });

  describe('Admin Application Management & Access Control', () => {
    it('enforces admin role via ProtectedRoute requireAdmin without altering operational AppRole rules', () => {
      expect(hasAdminRole(['ADMIN'])).toBe(true);
      expect(hasAdminRole(['ROLE_ADMIN'])).toBe(true);
      expect(hasAdminRole(['CUSTOMER'])).toBe(false);
      expect(extractAppRoles(['ADMIN', 'CUSTOMER'])).toEqual(['CUSTOMER']);

      renderWithProviders(
        <Routes>
          <Route
            path="/admin/restaurant-applications"
            element={
              <ProtectedRoute requireAdmin>
                <div>Secret Admin Console</div>
              </ProtectedRoute>
            }
          />
          <Route path="/unauthorized" element={<div>Unauthorized Access Page</div>} />
        </Routes>,
        {
          auth: buildAuth({ roles: ['CUSTOMER'] }),
          initialEntries: ['/admin/restaurant-applications'],
        }
      );

      expect(screen.getByText('Unauthorized Access Page')).toBeTruthy();
      expect(screen.queryByText('Secret Admin Console')).toBeNull();
    });

    it('lists and filters applications in AdminRestaurantApplicationsPage', async () => {
      const pageOne: PageResponse<RestaurantApplicationResponse> = {
        content: [baseApplication],
        page: 0,
        size: 10,
        totalElements: 1,
        totalPages: 1,
        last: true,
      };
      vi.mocked(restaurantApplicationsApi.getRestaurantApplications).mockResolvedValue(pageOne);

      renderWithProviders(
        <Routes>
          <Route
            path="/admin/restaurant-applications"
            element={<AdminRestaurantApplicationsPage />}
          />
        </Routes>,
        {
          auth: buildAuth({ roles: ['ADMIN'] }),
          initialEntries: ['/admin/restaurant-applications'],
        }
      );

      expect(await screen.findByText('Saffron & Cedar')).toBeTruthy();
      fireEvent.click(screen.getByRole('tab', { name: 'Pending' }));

      await waitFor(() => {
        expect(restaurantApplicationsApi.getRestaurantApplications).toHaveBeenCalledWith({
          status: 'PENDING',
          page: 0,
          size: 10,
          sort: 'createdAt,desc',
        });
      });
    });

    it('handles under-review transition and rejection validation in detail view', async () => {
      vi.mocked(restaurantApplicationsApi.getRestaurantApplicationById)
        .mockResolvedValueOnce(baseApplication)
        .mockResolvedValue({ ...baseApplication, status: 'UNDER_REVIEW' });
      vi.mocked(restaurantApplicationsApi.markApplicationUnderReview).mockResolvedValueOnce({
        ...baseApplication,
        status: 'UNDER_REVIEW',
      });
      vi.mocked(restaurantApplicationsApi.updateApplicationStatus).mockResolvedValueOnce({
        ...baseApplication,
        status: 'REJECTED',
        rejectionReason: 'Missing health permit contact verification.',
      });

      renderWithProviders(
        <Routes>
          <Route
            path="/admin/restaurant-applications/:applicationId"
            element={<AdminRestaurantApplicationDetailPage />}
          />
        </Routes>,
        {
          auth: buildAuth({ roles: ['ADMIN'] }),
          initialEntries: ['/admin/restaurant-applications/42'],
        }
      );

      const moveReviewBtn = await screen.findByRole('button', { name: /Move to Under Review/i });
      fireEvent.click(moveReviewBtn);

      await waitFor(() => {
        expect(restaurantApplicationsApi.markApplicationUnderReview).toHaveBeenCalledWith(42);
      });

      fireEvent.click(screen.getByRole('button', { name: /Reject/i }));
      fireEvent.click(await screen.findByRole('button', { name: /Confirm Rejection/i }));
      expect(await screen.findByText(/Please provide an explanation/i)).toBeTruthy();

      fireEvent.change(screen.getByPlaceholderText(/Explain why the application was rejected/i), {
        target: { value: 'Missing health permit contact verification.' },
      });
      fireEvent.click(screen.getByRole('button', { name: /Confirm Rejection/i }));

      await waitFor(() => {
        expect(restaurantApplicationsApi.updateApplicationStatus).toHaveBeenCalledWith(42, {
          status: 'REJECTED',
          rejectionReason: 'Missing health permit contact verification.',
        });
      });
    });

    it('confirms approval via modal, hides review actions for terminal states, and reconciles pending Keycloak role', async () => {
      const approvedPendingRole: RestaurantApplicationResponse = {
        ...baseApplication,
        status: 'APPROVED',
        restaurantId: 108,
        roleAssigned: false,
      };
      vi.mocked(restaurantApplicationsApi.getRestaurantApplicationById)
        .mockResolvedValueOnce({ ...baseApplication, status: 'UNDER_REVIEW' })
        .mockResolvedValue(approvedPendingRole);
      vi.mocked(restaurantApplicationsApi.updateApplicationStatus).mockResolvedValueOnce(
        approvedPendingRole
      );
      vi.mocked(restaurantApplicationsApi.reconcileApplicationRole).mockResolvedValueOnce({
        ...approvedPendingRole,
        roleAssigned: true,
      });

      renderWithProviders(
        <Routes>
          <Route
            path="/admin/restaurant-applications/:applicationId"
            element={<AdminRestaurantApplicationDetailPage />}
          />
        </Routes>,
        {
          auth: buildAuth({ roles: ['ADMIN'] }),
          initialEntries: ['/admin/restaurant-applications/42'],
        }
      );

      fireEvent.click(await screen.findByRole('button', { name: /^Approve$/i }));
      fireEvent.click(await screen.findByRole('button', { name: /Confirm Approval/i }));

      await waitFor(() => {
        expect(restaurantApplicationsApi.updateApplicationStatus).toHaveBeenCalledWith(42, {
          status: 'APPROVED',
        });
      });

      const reconcileBtn = await screen.findByRole('button', {
        name: /Retry Keycloak Role Sync/i,
      });
      expect(screen.queryByRole('button', { name: /^Approve$/i })).toBeNull();
      expect(screen.queryByRole('button', { name: /^Reject$/i })).toBeNull();

      fireEvent.click(reconcileBtn);

      await waitFor(() => {
        expect(restaurantApplicationsApi.reconcileApplicationRole).toHaveBeenCalledWith(42);
      });
    });
  });

  describe('Cache Cleanup', () => {
    it('purges restaurant application queries on clearUserServerCache', () => {
      appQueryClient.setQueryData(queryKeys.restaurantApplications.me(), baseApplication);
      expect(appQueryClient.getQueryData(queryKeys.restaurantApplications.me())).toEqual(
        baseApplication
      );

      clearUserServerCache();

      expect(appQueryClient.getQueryData(queryKeys.restaurantApplications.me())).toBeUndefined();
    });
  });
});
