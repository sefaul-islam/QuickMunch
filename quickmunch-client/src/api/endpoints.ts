/**
 * Centralized API Endpoints for QuickMunch Spring Boot Microservices
 *
 * Microservices routing conventions (via API Gateway or direct service ports):
 * - /api/users/*       -> user-service (:8081)
 * - /api/restaurants/* -> restaurant-service (:8082)
 * - /api/categories/*  -> restaurant-service (:8082)
 * - /api/food-items/*  -> restaurant-service (:8082)
 * - /api/orders/*      -> order-service (:8083)
 */
export const API_ENDPOINTS = {
  USERS: {
    ME: '/api/users/me',
    BY_ID: (id: string) => `/api/users/${encodeURIComponent(id)}`,
    SYNC: '/api/users/sync',
  },
  RESTAURANTS: {
    BASE: '/api/restaurants',
    BY_ID: (id: string | number) => `/api/restaurants/${encodeURIComponent(String(id))}`,
    MY: '/api/restaurants/my',
    BY_OWNER: (ownerId: string) => `/api/restaurants/owner/${encodeURIComponent(ownerId)}`,
    STATUS: (id: string | number) => `/api/restaurants/${encodeURIComponent(String(id))}/status`,
    CATEGORIES: (restaurantId: string | number) => `/api/restaurants/${encodeURIComponent(String(restaurantId))}/categories`,
    CATEGORY_BY_ID: (restaurantId: string | number, categoryId: string | number) =>
      `/api/restaurants/${encodeURIComponent(String(restaurantId))}/categories/${encodeURIComponent(String(categoryId))}`,
    FOODS: (restaurantId: string | number) => `/api/restaurants/${encodeURIComponent(String(restaurantId))}/foods`,
    FOOD_BY_ID: (restaurantId: string | number, foodId: string | number) =>
      `/api/restaurants/${encodeURIComponent(String(restaurantId))}/foods/${encodeURIComponent(String(foodId))}`,
    FOOD_AVAILABILITY: (restaurantId: string | number, foodId: string | number) =>
      `/api/restaurants/${encodeURIComponent(String(restaurantId))}/foods/${encodeURIComponent(String(foodId))}/availability`,
    UPLOAD_URL: (restaurantId: string | number) =>
      `/api/restaurants/${encodeURIComponent(String(restaurantId))}/images/upload-url`,
  },
  RESTAURANT_APPLICATIONS: {
    BASE: '/api/restaurant-applications',
    ME: '/api/restaurant-applications/me',
    LOGO_UPLOAD_URL: '/api/restaurant-applications/logo/upload-url',
  },
  ADMIN_RESTAURANT_APPLICATIONS: {
    BASE: '/api/admin/restaurant-applications',
    BY_ID: (id: string | number) =>
      `/api/admin/restaurant-applications/${encodeURIComponent(String(id))}`,
    REVIEW: (id: string | number) =>
      `/api/admin/restaurant-applications/${encodeURIComponent(String(id))}/review`,
    STATUS: (id: string | number) =>
      `/api/admin/restaurant-applications/${encodeURIComponent(String(id))}/status`,
    RECONCILE_ROLE: (id: string | number) =>
      `/api/admin/restaurant-applications/${encodeURIComponent(String(id))}/reconcile-role`,
  },
  ORDERS: {
    BASE: '/api/orders',
    BY_ID: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}`,
    MY: '/api/orders/my',
    BY_RESTAURANT: (restaurantId: string | number) =>
      `/api/orders/restaurant/${encodeURIComponent(String(restaurantId))}`,
    CANCEL: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}/cancel`,
    STATUS: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}/status`,
    CART: {
      BASE: '/api/orders/cart',
      ITEMS: '/api/orders/cart/items',
      ITEM_BY_ID: (foodItemId: string | number) =>
        `/api/orders/cart/items/${encodeURIComponent(String(foodItemId))}`,
    },
  },
} as const;
