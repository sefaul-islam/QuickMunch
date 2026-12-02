# Stage 1: Build static React + Vite bundle (skipping Vitest tests)
FROM node:22-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

ARG VITE_KEYCLOAK_URL=http://localhost:8080
ARG VITE_KEYCLOAK_REALM=quickmunch
ARG VITE_KEYCLOAK_CLIENT_ID=quickmunch-client
ARG VITE_API_BASE_URL=http://localhost:8090
ARG VITE_API_TIMEOUT_MS=15000
ARG VITE_MEDIA_BASE_URL=
ARG VITE_S3_BASE_URL=

ENV VITE_KEYCLOAK_URL=$VITE_KEYCLOAK_URL \
    VITE_KEYCLOAK_REALM=$VITE_KEYCLOAK_REALM \
    VITE_KEYCLOAK_CLIENT_ID=$VITE_KEYCLOAK_CLIENT_ID \
    VITE_API_BASE_URL=$VITE_API_BASE_URL \
    VITE_API_TIMEOUT_MS=$VITE_API_TIMEOUT_MS \
    VITE_MEDIA_BASE_URL=$VITE_MEDIA_BASE_URL \
    VITE_S3_BASE_URL=$VITE_S3_BASE_URL

COPY . .
RUN npm run build

# Stage 2: Minimal Nginx runtime for static SPA delivery
FROM nginx:1.27-alpine

RUN rm -rf /usr/share/nginx/html/*
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
