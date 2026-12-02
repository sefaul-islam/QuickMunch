# React + TypeScript + Vite

This template provides a minimal setup to get React working in Vite with HMR and some ESLint rules.

## AWS frontend deployment

The dev SPA is served by `https://d3co5z5e2n8ze0.cloudfront.net`. The frontend workflow publishes `dist` to the frontend bucket and invalidates the frontend distribution. Use these GitHub Actions settings for the dev stack.

| GitHub Actions setting | Dev stack value |
| --- | --- |
| `FRONTEND_S3_BUCKET` repository variable | `quickmunch-dev-frontend-176972295872` |
| `CLOUDFRONT_DISTRIBUTION_ID` repository variable | `E1D761NWUYBPI0` |
| `AWS_FRONTEND_DEPLOY_ROLE_ARN` repository secret | `arn:aws:iam::176972295872:role/quickmunch-dev-github-frontend-deploy` |
| `VITE_MEDIA_BASE_URL` optional repository variable | `https://d3g29ld237wfcl.cloudfront.net` (workflow default) |

Vite embeds `VITE_MEDIA_BASE_URL` at build time. The client uses it to resolve image object keys against the media distribution, which serves `quickmunch-dev-media-176972295872`. The restaurant service generates presigned S3 URLs for uploads. For local builds, set `VITE_MEDIA_BASE_URL` in `.env`. For Docker builds, pass it as a build argument. Existing local and Docker builds can still use `VITE_S3_BASE_URL` as a fallback.

## Vite template notes

Currently, two official plugins are available:

- [@vitejs/plugin-react](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react) uses [Oxc](https://oxc.rs)
- [@vitejs/plugin-react-swc](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react-swc) uses [SWC](https://swc.rs/)

## React Compiler

The React Compiler is not enabled on this template because of its impact on dev & build performances. To add it, see [this documentation](https://react.dev/learn/react-compiler/installation).

## Expanding the ESLint configuration

If you are developing a production application, we recommend updating the configuration to enable type-aware lint rules:

```js
export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      // Other configs...

      // Remove tseslint.configs.recommended and replace with this
      tseslint.configs.recommendedTypeChecked,
      // Alternatively, use this for stricter rules
      tseslint.configs.strictTypeChecked,
      // Optionally, add this for stylistic rules
      tseslint.configs.stylisticTypeChecked,

      // Other configs...
    ],
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.node.json', './tsconfig.app.json'],
        tsconfigRootDir: import.meta.dirname,
      },
      // other options...
    },
  },
])

```

You can also install [eslint-plugin-react-x](https://npmx.dev/package/eslint-plugin-react-x) and [eslint-plugin-react-dom](https://npmx.dev/package/eslint-plugin-react-dom) for React-specific lint rules:

```js
// eslint.config.js
import reactX from 'eslint-plugin-react-x'
import reactDom from 'eslint-plugin-react-dom'

export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      // Other configs...
      // Enable lint rules for React
      reactX.configs['recommended-typescript'],
      // Enable lint rules for React DOM
      reactDom.configs.recommended,
    ],
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.node.json', './tsconfig.app.json'],
        tsconfigRootDir: import.meta.dirname,
      },
      // other options...
    },
  },
])

```
