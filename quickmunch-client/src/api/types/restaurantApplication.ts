export type ApplicationStatus = 'PENDING' | 'UNDER_REVIEW' | 'APPROVED' | 'REJECTED';

export interface SubmitRestaurantApplicationRequest {
  restaurantName: string;
  description?: string;
  address: string;
  contactNumber: string;
  email: string;
  cuisineType: string;
  logoObjectKey?: string;
  latitude?: number;
  longitude?: number;
}

export interface UpdateApplicationStatusRequest {
  status: 'APPROVED' | 'REJECTED';
  rejectionReason?: string;
}

export interface RestaurantApplicationResponse {
  id: number;
  applicantId: string;
  restaurantName: string;
  description: string | null;
  address: string;
  latitude?: number | null;
  longitude?: number | null;
  contactNumber: string;
  email: string;
  cuisineType: string;
  logoObjectKey: string | null;
  status: ApplicationStatus;
  rejectionReason: string | null;
  restaurantId: number | null;
  reviewedBy: string | null;
  reviewedAt: string | null;
  roleAssigned: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface AdminApplicationListParams {
  status?: ApplicationStatus;
  page?: number;
  size?: number;
  sort?: string;
}
