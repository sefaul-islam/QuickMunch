import { afterEach, describe, expect, it, vi } from 'vitest';

const mediaBaseUrl = 'https://media.example.com';

describe('Uploaded media URLs', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.resetModules();
  });

  it('uses the configured media origin for restaurant images, dishes, and application logos', async () => {
    vi.stubEnv('VITE_MEDIA_BASE_URL', `${mediaBaseUrl}/`);
    vi.stubEnv('VITE_S3_BASE_URL', 'https://legacy.example.com');
    const { resolveFoodImageUrl, resolveImageUrl } = await import('../../lib/imageUtils');

    expect(resolveImageUrl('/restaurants/12/banner.jpg')).toBe(
      `${mediaBaseUrl}/restaurants/12/banner.jpg`,
    );
    expect(resolveFoodImageUrl('restaurants/12/dish.jpg')).toBe(
      `${mediaBaseUrl}/restaurants/12/dish.jpg`,
    );
    expect(resolveImageUrl('restaurant-applications/applicant/logo.png')).toBe(
      `${mediaBaseUrl}/restaurant-applications/applicant/logo.png`,
    );
    expect(resolveImageUrl('/favicon.svg')).toBe('/favicon.svg');
  });

  it('supports the legacy base URL when the media origin is unset', async () => {
    vi.stubEnv('VITE_MEDIA_BASE_URL', undefined);
    vi.stubEnv('VITE_S3_BASE_URL', 'https://legacy.example.com');
    const { resolveImageUrl } = await import('../../lib/imageUtils');

    expect(resolveImageUrl('restaurants/12/banner.jpg')).toBe(
      'https://legacy.example.com/restaurants/12/banner.jpg',
    );
  });

  it('resolves keys as root-relative paths when neither base URL is configured', async () => {
    vi.stubEnv('VITE_MEDIA_BASE_URL', '');
    vi.stubEnv('VITE_S3_BASE_URL', undefined);
    const { resolveImageUrl } = await import('../../lib/imageUtils');

    expect(resolveImageUrl('restaurants/12/banner.jpg')).toBe('/restaurants/12/banner.jpg');
  });
});
