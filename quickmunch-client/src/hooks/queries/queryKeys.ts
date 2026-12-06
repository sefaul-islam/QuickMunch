/**
 * Centralized Hierarchical Query Key Factory for QuickMunch
 *
 * Query Key conventions:
 * - Rooted with ['quickmunch']
 * - Partitioned by service domain (users, restaurants, orders)
 * - Structured hierarchically: domain -> scope -> entity ID -> sub-resources
 * - Scoped with authenticated user identifier to prevent cross-account cache leakage
 */
export const queryKeys = {
  all: ['quickmunch'] as const,

  users: {
    all: () => [...queryKeys.all, 'users'] as const,
    me: (userId?: string) => [...queryKeys.users.all(), 'me', userId ?? 'current'] as const,
    profile: (userId: string) => [...queryKeys.users.all(), 'profile', userId] as const,
  },

  restaurants: {
    all: () => [...queryKeys.all, 'restaurants'] as const,
    my: (ownerId?: string) => [...queryKeys.restaurants.all(), 'my', ownerId ?? 'current'] as const,
    lists: () => [...queryKeys.restaurants.all(), 'list'] as const,
    list: (filters?: Record<string, unknown>) => [...queryKeys.restaurants.lists(), filters ?? {}] as const,
    details: () => [...queryKeys.restaurants.all(), 'detail'] as const,
    detail: (id: string | number) => [...queryKeys.restaurants.details(), String(id)] as const,
    menu: (id: string | number) => [...queryKeys.restaurants.detail(id), 'menu'] as const,
    categories: (id: string | number) => [...queryKeys.restaurants.detail(id), 'categories'] as const,
    foods: (id: string | number) => [...queryKeys.restaurants.detail(id), 'foods'] as const,
  },

  orders: {
    all: () => [...queryKeys.all, 'orders'] as const,
    cart: (userId?: string) => [...queryKeys.orders.all(), 'cart', userId ?? 'current'] as const,
    lists: () => [...queryKeys.orders.all(), 'list'] as const,
    list: (filters?: Record<string, unknown>) => [...queryKeys.orders.lists(), filters ?? {}] as const,
    details: () => [...queryKeys.orders.all(), 'detail'] as const,
    detail: (id: string | number) => [...queryKeys.orders.details(), String(id)] as const,
  },

  payments: {
    all: () => [...queryKeys.all, 'payments'] as const,
    my: (userId?: string) => [...queryKeys.payments.all(), 'my', userId ?? 'current'] as const,
    byOrder: (orderId: string | number) => [...queryKeys.payments.all(), 'order', String(orderId)] as const,
    detail: (tranId: string) => [...queryKeys.payments.all(), 'tran', tranId] as const,
  },

  deliveries: {
    all: () => [...queryKeys.all, 'deliveries'] as const,
    riderMe: (userId?: string) => [...queryKeys.deliveries.all(), 'rider-me', userId ?? 'current'] as const,
    available: () => [...queryKeys.deliveries.all(), 'available'] as const,
    myDispatches: (userId?: string) =>
      [...queryKeys.deliveries.all(), 'my-dispatches', userId ?? 'current'] as const,
    trackingByOrder: (orderId: string | number) =>
      [...queryKeys.deliveries.all(), 'tracking-order', String(orderId)] as const,
    trackingById: (deliveryId: string | number) =>
      [...queryKeys.deliveries.all(), 'tracking-id', String(deliveryId)] as const,
  },

  restaurantApplications: {
    all: () => [...queryKeys.all, 'restaurant-applications'] as const,
    me: (userId?: string) =>
      [...queryKeys.restaurantApplications.all(), 'me', userId ?? 'current'] as const,
    adminLists: () => [...queryKeys.restaurantApplications.all(), 'admin-list'] as const,
    adminList: (filters?: Record<string, unknown>) =>
      [...queryKeys.restaurantApplications.adminLists(), filters ?? {}] as const,
    adminDetails: () => [...queryKeys.restaurantApplications.all(), 'admin-detail'] as const,
    adminDetail: (id: string | number) =>
      [...queryKeys.restaurantApplications.adminDetails(), String(id)] as const,
  },
} as const;
