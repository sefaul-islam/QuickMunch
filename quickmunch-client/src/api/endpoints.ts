/**
 * Centralized API Endpoints for QuickMunch Spring Boot Microservices
 *
 * Microservices routing conventions (via API Gateway or direct service ports):
 * - /api/users/*       -> user-service (:8081)
 * - /api/restaurants/* -> restaurant-service (:8082)
 * - /api/categories/*  -> restaurant-service (:8082)
 * - /api/food-items/*  -> restaurant-service (:8082)
 * - /api/orders/*      -> order-service (:8083)
 * - /api/payments/*    -> payment-service (:8085)
 * - /api/deliveries/*  -> delivery-service (:8086)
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
    BY_NUMBER: (orderNumber: string) => `/api/orders/number/${encodeURIComponent(orderNumber)}`,
    MY: '/api/orders/my',
    BY_RESTAURANT: (restaurantId: string | number) =>
      `/api/orders/restaurant/${encodeURIComponent(String(restaurantId))}`,
    CANCEL: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}/cancel`,
    CONFIRM: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}/confirm`,
    PREPARE: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}/prepare`,
    READY: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}/ready`,
    OUT_FOR_DELIVERY: (id: string | number) =>
      `/api/orders/${encodeURIComponent(String(id))}/out-for-delivery`,
    DELIVER: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}/deliver`,
    STATUS: (id: string | number) => `/api/orders/${encodeURIComponent(String(id))}/status`,
    CART: {
      BASE: '/api/orders/cart',
      ITEMS: '/api/orders/cart/items',
      ITEM_BY_ID: (foodItemId: string | number) =>
        `/api/orders/cart/items/${encodeURIComponent(String(foodItemId))}`,
    },
  },
  PAYMENTS: {
    INITIATE: '/api/payments/initiate',
    MY: '/api/payments/my',
    BY_ORDER: (orderId: string | number) => `/api/payments/order/${encodeURIComponent(String(orderId))}`,
    BY_TRAN_ID: (tranId: string) => `/api/payments/${encodeURIComponent(tranId)}`,
  },
  DELIVERIES: {
    BASE: '/api/deliveries',
    AVAILABLE: '/api/deliveries/available',
    RIDER_ME: '/api/deliveries/rider/me',
    ACCEPT: (deliveryId: string | number) =>
      `/api/deliveries/${encodeURIComponent(String(deliveryId))}/accept`,
    STATUS: (deliveryId: string | number) =>
      `/api/deliveries/${encodeURIComponent(String(deliveryId))}/status`,
    BY_ORDER: (orderId: string | number) =>
      `/api/deliveries/order/${encodeURIComponent(String(orderId))}`,
    TRACKING_BY_ORDER: (orderId: string | number) =>
      `/api/deliveries/order/${encodeURIComponent(String(orderId))}/tracking`,
    TRACKING_BY_ID: (deliveryId: string | number) =>
      `/api/deliveries/${encodeURIComponent(String(deliveryId))}/tracking`,
    STREAM_BY_ORDER: (orderId: string | number) =>
      `/api/deliveries/order/${encodeURIComponent(String(orderId))}/track/stream`,
    STREAM_BY_ID: (deliveryId: string | number) =>
      `/api/deliveries/${encodeURIComponent(String(deliveryId))}/track/stream`,
    RIDERS: {
      ME: '/api/deliveries/riders/me',
      ME_STATUS: '/api/deliveries/riders/me/status',
      ME_LOCATION: '/api/deliveries/riders/me/location',
      NEARBY: '/api/deliveries/riders/nearby',
    },
    PLACES: {
      PROVIDER: '/api/deliveries/places/provider',
      AUTOCOMPLETE: '/api/deliveries/places/autocomplete',
      DETAILS: '/api/deliveries/places/details',
      GEOCODE: '/api/deliveries/places/geocode',
      REVERSE: '/api/deliveries/places/reverse',
    },
  },
} as const;
